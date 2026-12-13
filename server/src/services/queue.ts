import type { Sql } from '../db.js';
import { ApiError, badRequest } from '../lib/errors.js';
import { normalizePhone, smsSegments } from '../lib/sms.js';
import { addisStartOfDay, outsideQuietHours } from '../lib/time.js';

export interface MessageRow {
  id: string;
  accountId: string;
  deviceId: string | null;
  contactId: string | null;
  toPhone: string;
  body: string;
  segments: number;
  sendAt: Date;
  status: string;
  attempts: number;
  error: string | null;
  source: string;
  idempotencyKey: string | null;
  createdAt: Date;
  sentAt: Date | null;
  deliveredAt: Date | null;
}

export interface NewMessage {
  to: string;
  body: string;
  sendAt?: Date;
  contactId?: string | null;
  automationId?: string | null;
  idempotencyKey?: string | null;
}

export const MAX_BODY = 918; // 6 GSM parts; longer texts are refused rather than silently split into many SMS

/** Public shape of a message for the API, dashboard and webhooks. */
export function publicMessage(m: MessageRow) {
  return {
    id: m.id,
    to: m.toPhone,
    text: m.body,
    segments: m.segments,
    status: m.status,
    error: m.error,
    source: m.source,
    sendAt: m.sendAt,
    createdAt: m.createdAt,
    sentAt: m.sentAt,
    deliveredAt: m.deliveredAt,
    idempotencyKey: m.idempotencyKey,
  };
}

/** Messages that count against the monthly quota this calendar month. */
export async function usedThisMonth(sql: Sql, accountId: string): Promise<number> {
  const now = new Date();
  const monthStart = addisStartOfDay(new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), 1, 3)));
  const [r] = await sql<{ n: number }[]>`
    select coalesce(sum(segments), 0)::int as n from messages
    where account_id = ${accountId} and created_at >= ${monthStart} and status not in ('cancelled', 'blocked', 'failed')`;
  return r?.n ?? 0;
}

/**
 * Queues messages for an account. Checks the account is active and within its monthly quota,
 * normalises numbers, moves send times out of quiet hours, and marks opted-out numbers as
 * "blocked" instead of sending. An idempotency key makes retried API calls safe.
 */
export async function enqueue(sql: Sql, accountId: string, source: string, items: NewMessage[]): Promise<MessageRow[]> {
  if (items.length === 0) return [];
  const [acct] = await sql<{ status: string; monthlyQuota: number; quietStart: number; quietEnd: number; planExpiresAt: Date | null; plan: string }[]>`
    select status, monthly_quota, quiet_start, quiet_end, plan_expires_at, plan from accounts where id = ${accountId}`;
  if (!acct) throw new ApiError(404, 'not_found', 'Account not found');
  if (acct.status !== 'active') throw new ApiError(403, 'account_suspended', 'This account is suspended');
  if (acct.plan !== 'trial' && acct.planExpiresAt && acct.planExpiresAt < new Date()) {
    throw new ApiError(402, 'plan_expired', 'Your plan has expired. Renew it in Billing to keep sending.');
  }

  const prepared = items.map((it) => {
    const to = normalizePhone(it.to);
    if (!to) throw badRequest(`Invalid phone number: ${it.to}`);
    const body = it.body.trim();
    if (!body) throw badRequest('Message text is empty');
    if (body.length > MAX_BODY) throw badRequest(`Message is too long (max ${MAX_BODY} characters)`);
    const sendAt = outsideQuietHours(it.sendAt ?? new Date(), acct.quietStart, acct.quietEnd);
    return { ...it, to, body, sendAt, segments: smsSegments(body) };
  });

  const needed = prepared.reduce((n, p) => n + p.segments, 0);
  const used = await usedThisMonth(sql, accountId);
  if (used + needed > acct.monthlyQuota) {
    throw new ApiError(402, 'quota_exceeded', `Monthly limit reached (${used}/${acct.monthlyQuota} SMS). Upgrade your plan to send more.`);
  }

  const numbers = [...new Set(prepared.map((p) => p.to))];
  const optedOut = new Set(
    (await sql<{ phone: string }[]>`
      select phone from contacts where account_id = ${accountId} and opted_out_at is not null and phone in ${sql(numbers)}`).map((r) => r.phone),
  );

  const rows = prepared.map((p) => ({
    account_id: accountId,
    contact_id: p.contactId ?? null,
    automation_id: p.automationId ?? null,
    to_phone: p.to,
    body: p.body,
    segments: p.segments,
    send_at: p.sendAt,
    status: optedOut.has(p.to) ? 'blocked' : 'queued',
    error: optedOut.has(p.to) ? 'Recipient replied STOP' : null,
    source,
    idempotency_key: p.idempotencyKey ?? null,
  }));

  // On a repeated idempotency key, return the original message instead of sending twice.
  const inserted = await sql<MessageRow[]>`
    insert into messages ${sql(rows)}
    on conflict (account_id, idempotency_key) where idempotency_key is not null do nothing
    returning *`;
  const keys = rows.map((r) => r.idempotency_key).filter((k): k is string => !!k);
  if (inserted.length === rows.length || keys.length === 0) return inserted;
  const existing = await sql<MessageRow[]>`
    select * from messages where account_id = ${accountId} and idempotency_key in ${sql(keys)}`;
  const byId = new Map([...inserted, ...existing].map((m) => [m.id, m]));
  return [...byId.values()];
}

/** Cancels a message that hasn't been handed to the phone's radio yet. */
export async function cancelMessage(sql: Sql, accountId: string, id: string): Promise<MessageRow | null> {
  const [m] = await sql<MessageRow[]>`
    update messages set status = 'cancelled', updated_at = now()
    where id = ${id} and account_id = ${accountId} and status in ('queued', 'assigned')
    returning *`;
  return m ?? null;
}
