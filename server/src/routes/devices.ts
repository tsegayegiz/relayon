import type { FastifyInstance } from 'fastify';
import { z } from 'zod';
import { requireUser } from '../auth.js';
import { PLANS } from '../config.js';
import { pairingCode, sha256 } from '../lib/crypto.js';
import { ApiError, notFound } from '../lib/errors.js';

const PAIRING_MINUTES = 10;

export default async function deviceRoutes(app: FastifyInstance) {
  app.addHook('preHandler', requireUser);

  app.get('/api/devices', async (req) => {
    const rows = await app.sql<{ id: string }[]>`
      select d.id, d.name, d.model, d.app_version, d.sims, d.battery, d.daily_cap, d.paused, d.last_seen_at, d.created_at,
        (select count(*)::int from messages m where m.device_id = d.id and m.sent_at >= now() - interval '1 day') as sent_today
      from devices d where d.account_id = ${req.user!.accountId} and d.revoked_at is null order by d.created_at`;
    return rows.map((r) => ({ ...r, online: app.hub.isOnline(r.id) }));
  });

  /**
   * Starts linking a phone. The dashboard shows the code as a QR (payload `relayon://pair?…`);
   * the app scans it, or the owner types the code. Valid for 10 minutes, once.
   */
  app.post('/api/devices/pairing', async (req) => {
    const accountId = req.user!.accountId;
    const [acct] = await app.sql<{ plan: string }[]>`select plan from accounts where id = ${accountId}`;
    const limit = PLANS[(acct?.plan ?? 'trial') as keyof typeof PLANS]?.devices ?? 1;
    const [{ n } = { n: 0 }] = await app.sql<{ n: number }[]>`
      select count(*)::int as n from devices where account_id = ${accountId} and revoked_at is null`;
    if (n >= limit) {
      throw new ApiError(402, 'device_limit', `Your plan allows ${limit} phone${limit === 1 ? '' : 's'}. Unlink one or upgrade.`);
    }
    const code = pairingCode();
    const expiresAt = new Date(Date.now() + PAIRING_MINUTES * 60_000);
    await app.sql`insert into pairing_codes (code_hash, account_id, expires_at) values (${sha256(code)}, ${accountId}, ${expiresAt})`;
    const server = app.config.PUBLIC_URL.replace(/\/$/, '');
    return { code, expiresAt, qr: `relayon://pair?server=${encodeURIComponent(server)}&code=${code}` };
  });

  app.patch('/api/devices/:id', async (req) => {
    const { id } = z.object({ id: z.string().uuid() }).parse(req.params);
    const body = z
      .object({
        name: z.string().trim().min(1).max(60).optional(),
        dailyCap: z.number().int().min(1).max(2000).optional(),
        paused: z.boolean().optional(),
      })
      .parse(req.body);
    const [d] = await app.sql<{ id: string; paused: boolean; dailyCap: number }[]>`
      update devices set
        name = coalesce(${body.name ?? null}, name),
        daily_cap = coalesce(${body.dailyCap ?? null}, daily_cap),
        paused = coalesce(${body.paused ?? null}, paused)
      where id = ${id} and account_id = ${req.user!.accountId} and revoked_at is null
      returning id, paused, daily_cap`;
    if (!d) throw notFound('Phone not found');
    app.hub.config(d);
    if (!d.paused) await app.hub.nudgeAccount(req.user!.accountId);
    return { ok: true };
  });

  /** Unlinks a phone: its token stops working and its unsent jobs go back to the queue. */
  app.delete('/api/devices/:id', async (req) => {
    const { id } = z.object({ id: z.string().uuid() }).parse(req.params);
    const r = await app.sql`
      update devices set revoked_at = now() where id = ${id} and account_id = ${req.user!.accountId} and revoked_at is null`;
    if (r.count === 0) throw notFound('Phone not found');
    await app.sql`update messages set status = 'queued', device_id = null where device_id = ${id} and status = 'assigned'`;
    await app.hub.nudgeAccount(req.user!.accountId);
    return { ok: true };
  });
}
