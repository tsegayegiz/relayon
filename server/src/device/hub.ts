import type { FastifyBaseLogger } from 'fastify';
import type { WebSocket } from 'ws';
import type { Sql } from '../db.js';
import { isOptOut, normalizePhone } from '../lib/sms.js';
import { addisStartOfDay } from '../lib/time.js';
import { type MessageRow, publicMessage } from '../services/queue.js';
import type { Payments } from '../services/payments.js';
import { sendWebhook } from '../services/webhooks.js';

/** Jobs are handed to the phone up to this far ahead, so scheduled reminders survive outages. */
const LOOKAHEAD_MS = 24 * 60 * 60 * 1000;
/** Most jobs held by one phone at a time. */
const BATCH = 50;
/** An assigned job not reported within this time after its send time goes back to the queue. */
const STALE_MS = 2 * 60 * 60 * 1000;
const MAX_ATTEMPTS = 3;

export interface DeviceRow {
  id: string;
  accountId: string;
  name: string;
  dailyCap: number;
  paused: boolean;
  revokedAt: Date | null;
}

export interface Job {
  id: string;
  to: string;
  body: string;
  sendAt: string;
}

/** Events a phone sends, over the WebSocket or the HTTP fallback. */
export type DeviceEvent =
  | { t: 'hello'; appVersion?: string; sims?: unknown; battery?: number; model?: string }
  | { t: 'pull' }
  | { t: 'ping' }
  | { t: 'status'; eid?: string; id: string; status: 'sent' | 'failed' | 'delivered'; error?: string; at?: string }
  | {
      t: 'payment'; eid?: string; bank: string; amount: string; payerName?: string; payerPhone?: string; reference?: string;
      account?: string; at?: string; fingerprint: string; test?: boolean;
    }
  | { t: 'inbound'; eid?: string; from: string; body: string; at?: string };

/**
 * Keeps track of connected phones and hands them work. A phone pulls a batch of due (and up to
 * 24 h ahead) messages; each message is claimed for one phone with SKIP LOCKED, so two phones of
 * the same business never send the same message.
 */
export class DeviceHub {
  private sockets = new Map<string, Set<WebSocket>>();

  constructor(
    private sql: Sql,
    private log: FastifyBaseLogger,
    private payments: Payments,
  ) {}

  attach(deviceId: string, ws: WebSocket) {
    let set = this.sockets.get(deviceId);
    if (!set) this.sockets.set(deviceId, (set = new Set()));
    set.add(ws);
    ws.on('close', () => {
      set!.delete(ws);
      if (set!.size === 0) this.sockets.delete(deviceId);
    });
  }

  isOnline(deviceId: string): boolean {
    return (this.sockets.get(deviceId)?.size ?? 0) > 0;
  }

  private send(deviceId: string, payload: unknown) {
    const text = JSON.stringify(payload);
    for (const ws of this.sockets.get(deviceId) ?? []) if (ws.readyState === ws.OPEN) ws.send(text);
  }

  /** Claims due messages for this phone, respecting pause and its daily cap. */
  async claimJobs(device: DeviceRow): Promise<Job[]> {
    if (device.paused || device.revokedAt) return [];
    const dayStart = addisStartOfDay(new Date());
    const [{ n } = { n: 0 }] = await this.sql<{ n: number }[]>`
      select count(*)::int as n from messages where device_id = ${device.id} and assigned_at >= ${dayStart}`;
    const room = Math.min(BATCH, device.dailyCap - n);
    if (room <= 0) return [];
    const horizon = new Date(Date.now() + LOOKAHEAD_MS);
    const rows = await this.sql<MessageRow[]>`
      update messages set status = 'assigned', device_id = ${device.id}, assigned_at = now(), attempts = attempts + 1, updated_at = now()
      where id in (
        select id from messages
        where account_id = ${device.accountId} and status = 'queued' and send_at <= ${horizon}
        order by send_at
        limit ${room}
        for update skip locked
      )
      returning *`;
    // Jobs this phone already holds but hasn't reported (e.g. after a reconnect) are sent again;
    // the phone ignores ids it already scheduled.
    const held = await this.sql<MessageRow[]>`
      select * from messages where device_id = ${device.id} and status = 'assigned' and id not in ${this.sql(rows.length ? rows.map((r) => r.id) : ['00000000-0000-0000-0000-000000000000'])}
      order by send_at limit ${BATCH}`;
    return [...rows, ...held].map((m) => ({ id: m.id, to: m.toPhone, body: m.body, sendAt: m.sendAt.toISOString() }));
  }

  /** Pushes fresh work to every connected phone of an account (after new messages are queued). */
  async nudgeAccount(accountId: string) {
    const devices = await this.sql<DeviceRow[]>`
      select id, account_id, name, daily_cap, paused, revoked_at from devices where account_id = ${accountId} and revoked_at is null`;
    for (const d of devices) {
      if (!this.isOnline(d.id)) continue;
      const jobs = await this.claimJobs(d);
      if (jobs.length) this.send(d.id, { t: 'jobs', jobs });
    }
  }

  cancel(deviceId: string, ids: string[]) {
    if (ids.length) this.send(deviceId, { t: 'cancel', ids });
  }

  config(device: { id: string; paused: boolean; dailyCap: number }) {
    this.send(device.id, { t: 'config', paused: device.paused, dailyCap: device.dailyCap });
  }

  /** Handles one event from a phone. Returns a reply to send back (jobs for "hello"/"pull"). */
  async handle(device: DeviceRow, ev: DeviceEvent): Promise<unknown | null> {
    await this.sql`update devices set last_seen_at = now() where id = ${device.id}`;
    switch (ev.t) {
      case 'ping':
        return { t: 'pong' };
      case 'hello':
        await this.sql`
          update devices set app_version = ${ev.appVersion ?? null}, sims = ${ev.sims ? this.sql.json(ev.sims as never) : null},
            battery = ${typeof ev.battery === 'number' ? ev.battery : null}, model = coalesce(${ev.model ?? null}, model)
          where id = ${device.id}`;
        return { t: 'jobs', jobs: await this.claimJobs(device), paused: device.paused, dailyCap: device.dailyCap };
      case 'pull':
        return { t: 'jobs', jobs: await this.claimJobs(device) };
      // Reports carry an event id; the ack lets the phone delete its copy only once it's stored here.
      case 'status':
        await this.onStatus(device, ev);
        return ev.eid ? { t: 'ack', eid: ev.eid } : null;
      // A bank payment the phone received (payment confirmation).
      case 'payment':
        await this.payments.record(device.accountId, device.id, ev);
        return ev.eid ? { t: 'ack', eid: ev.eid } : null;
      case 'inbound':
        await this.onInbound(device, ev);
        return ev.eid ? { t: 'ack', eid: ev.eid } : null;
      default:
        return null;
    }
  }

  private async onStatus(device: DeviceRow, ev: Extract<DeviceEvent, { t: 'status' }>) {
    const at = ev.at ? new Date(ev.at) : new Date();
    let rows: MessageRow[];
    if (ev.status === 'sent') {
      rows = await this.sql<MessageRow[]>`
        update messages set status = 'sent', sent_at = ${at}, error = null, updated_at = now()
        where id = ${ev.id} and device_id = ${device.id} and status in ('assigned', 'queued') returning *`;
    } else if (ev.status === 'delivered') {
      rows = await this.sql<MessageRow[]>`
        update messages set status = 'delivered', delivered_at = ${at}, sent_at = coalesce(sent_at, ${at}), updated_at = now()
        where id = ${ev.id} and device_id = ${device.id} and status in ('assigned', 'sent') returning *`;
    } else {
      rows = await this.sql<MessageRow[]>`
        update messages set status = 'failed', error = ${(ev.error ?? 'Phone could not send').slice(0, 300)}, updated_at = now()
        where id = ${ev.id} and device_id = ${device.id} and status in ('assigned', 'sent') returning *`;
    }
    for (const m of rows) void sendWebhook(this.sql, m.accountId, 'message.status', publicMessage(m)).catch(() => {});
  }

  private async onInbound(device: DeviceRow, ev: Extract<DeviceEvent, { t: 'inbound' }>) {
    const from = normalizePhone(ev.from) ?? ev.from;
    const body = ev.body.slice(0, 2000);
    const receivedAt = ev.at ? new Date(ev.at) : new Date();
    const [contact] = await this.sql<{ id: string }[]>`
      select id from contacts where account_id = ${device.accountId} and phone = ${from}`;
    let contactId = contact?.id ?? null;
    if (isOptOut(body)) {
      // STOP: never message this number again (creates the contact if needed so the block sticks).
      const [c] = await this.sql<{ id: string }[]>`
        insert into contacts (account_id, phone, opted_out_at) values (${device.accountId}, ${from}, now())
        on conflict (account_id, phone) do update set opted_out_at = coalesce(contacts.opted_out_at, now())
        returning id`;
      contactId = c?.id ?? contactId;
      await this.sql`
        update messages set status = 'blocked', error = 'Recipient replied STOP', updated_at = now()
        where account_id = ${device.accountId} and to_phone = ${from} and status = 'queued'`;
    }
    const [row] = await this.sql<{ id: string }[]>`
      insert into inbound (account_id, device_id, contact_id, from_phone, body, received_at)
      values (${device.accountId}, ${device.id}, ${contactId}, ${from}, ${body}, ${receivedAt}) returning id`;
    void sendWebhook(this.sql, device.accountId, 'message.received', {
      id: row?.id, from, text: body, receivedAt, optOut: isOptOut(body),
    }).catch(() => {});
  }

  /**
   * Housekeeping: jobs a phone took but never reported (phone lost, app uninstalled) go back to the
   * queue for another try, and fail after a few attempts so the business sees it.
   */
  async requeueStale() {
    const cutoff = new Date(Date.now() - STALE_MS);
    const failed = await this.sql<MessageRow[]>`
      update messages set status = 'failed', error = 'The phone did not confirm sending', updated_at = now()
      where status = 'assigned' and send_at < ${cutoff} and assigned_at < ${cutoff} and attempts >= ${MAX_ATTEMPTS}
      returning *`;
    for (const m of failed) void sendWebhook(this.sql, m.accountId, 'message.status', publicMessage(m)).catch(() => {});
    const back = await this.sql<{ accountId: string }[]>`
      update messages set status = 'queued', device_id = null, updated_at = now()
      where status = 'assigned' and send_at < ${cutoff} and assigned_at < ${cutoff} and attempts < ${MAX_ATTEMPTS}
      returning account_id`;
    for (const a of new Set(back.map((b) => b.accountId))) await this.nudgeAccount(a);
    if (back.length || failed.length) this.log.info({ requeued: back.length, failed: failed.length }, 'stale jobs handled');
  }
}
