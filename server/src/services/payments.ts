import type { Sql } from '../db.js';
import { ApiError, badRequest } from '../lib/errors.js';
import { sendWebhook } from './webhooks.js';

/**
 * Payment confirmation. The business's linked phone uploads each real bank payment it receives
 * (amount, payer, reference, time; never the balance). Payment requests are what the business is
 * waiting for. A request is confirmed when exactly one payment fits it:
 *
 *  - Way 1, reference: the customer typed the transaction number → same reference, enough money.
 *  - Way 2, automatic: amount + payer hints (phone last digits or name), or a unique amount.
 *
 * Every payment can confirm at most one request, and an ambiguous case is never guessed: it stays
 * open for the business to match by hand in the dashboard.
 */

export interface BankPayment {
  id: string;
  accountId: string;
  bank: string;
  amount: string; // numeric from Postgres
  payerName: string | null;
  payerPhone: string | null;
  reference: string | null;
  accountLast: string | null;
  receivedAt: Date;
  isTest: boolean;
  requestId: string | null;
}

export interface PaymentRequest {
  id: string;
  accountId: string;
  amount: string | null;
  baseAmount: string | null;
  reference: string | null;
  payerPhone: string | null;
  payerName: string | null;
  orderId: string | null;
  status: string;
  paymentId: string | null;
  expiresAt: Date;
  paidAt: Date | null;
  createdAt: Date;
}

/** A payment can only be for a request made at most this long before the payment arrived… */
const EARLY_MS = 10 * 60_000;

const num = (v: string | number | null | undefined) => (v === null || v === undefined ? null : Number(v));
const digits = (s: string | null | undefined) => (s ?? '').replace(/\D/g, '');
const words = (s: string | null | undefined) =>
  (s ?? '').toLowerCase().replace(/[^\p{L}\s]/gu, ' ').split(/\s+/).filter((w) => w.length > 1);

/** How specific a match is: used to pick the best request when several could fit. */
export type MatchStrength = 0 | 1 | 2 | 3; // 0 = no match, 1 = amount only, 2 = name, 3 = phone or reference

/**
 * Whether [p] can confirm [r]. Pure, so it is unit-tested directly.
 * [receivingAccounts]: optional last digits of the business's own accounts.
 */
export function matchStrength(r: PaymentRequest, p: BankPayment, receivingAccounts: string[] = []): MatchStrength {
  if (r.accountId !== p.accountId || r.status !== 'pending' || p.requestId) return 0;
  const got = Number(p.amount);
  const want = num(r.amount);
  if (p.accountLast && receivingAccounts.length && !receivingAccounts.some((a) => a.endsWith(p.accountLast!) || p.accountLast!.endsWith(a))) return 0;

  // Way 1: the reference decides, and the amount must be enough when the business gave one.
  if (r.reference) {
    if (!p.reference || p.reference.toUpperCase() !== r.reference.toUpperCase()) return 0;
    return want === null || got + 0.001 >= want ? 3 : 0;
  }

  // Way 2: only payments in the request's time window.
  const t = p.receivedAt.getTime();
  if (t < r.createdAt.getTime() - EARLY_MS || t > r.expiresAt.getTime()) return 0;
  if (want === null) return 0;

  const phoneHint = digits(r.payerPhone).slice(-4);
  const phoneSeen = digits(p.payerPhone).slice(-4);
  if (phoneHint.length === 4 && phoneSeen.length === 4) {
    return phoneHint === phoneSeen && got + 0.001 >= want ? 3 : 0;
  }
  const hint = words(r.payerName);
  const seen = words(p.payerName);
  if (hint.length && seen.length) {
    // "Elias Y." from CBE matches "Elias Yohannes": same first name, and initials agree.
    const sameFirst = hint[0] === seen[0];
    const rest = seen.slice(1).every((w) => hint.some((h) => h.startsWith(w) || w.startsWith(h)));
    return sameFirst && rest && got + 0.001 >= want ? 2 : 0;
  }
  // No usable payer details on one side: only an exact amount can decide (see unique amounts).
  return Math.abs(got - want) < 0.005 ? 1 : 0;
}

/** Among candidates, the single best one; null when the best is shared (ambiguous) or none fit. */
export function pickBest<T>(scored: { item: T; strength: MatchStrength }[]): T | null {
  const fit = scored.filter((s) => s.strength > 0);
  if (!fit.length) return null;
  const top = Math.max(...fit.map((s) => s.strength));
  const best = fit.filter((s) => s.strength === top);
  return best.length === 1 ? best[0]!.item : null;
}

export function publicPayment(p: BankPayment) {
  return {
    id: p.id,
    bank: p.bank,
    amount: Number(p.amount),
    payerName: p.payerName,
    payerPhone: p.payerPhone,
    reference: p.reference,
    receivedAt: p.receivedAt,
    test: p.isTest,
    requestId: p.requestId,
  };
}

export function publicRequest(r: PaymentRequest, payment?: BankPayment | null) {
  return {
    id: r.id,
    status: r.status,
    amount: num(r.amount),
    baseAmount: num(r.baseAmount),
    reference: r.reference,
    payerPhone: r.payerPhone,
    payerName: r.payerName,
    orderId: r.orderId,
    expiresAt: r.expiresAt,
    paidAt: r.paidAt,
    createdAt: r.createdAt,
    payment: payment ? publicPayment(payment) : undefined,
  };
}

export class Payments {
  constructor(private sql: Sql) {}

  private async receivingAccounts(accountId: string): Promise<string[]> {
    const [a] = await this.sql<{ receivingAccounts: string[] }[]>`select receiving_accounts from accounts where id = ${accountId}`;
    return a?.receivingAccounts ?? [];
  }

  /** Links one payment to one request, atomically; false if either was taken meanwhile. */
  private async link(requestId: string, paymentId: string): Promise<boolean> {
    return this.sql.begin(async (tx) => {
      const p = await tx`update bank_payments set request_id = ${requestId} where id = ${paymentId} and request_id is null returning id`;
      if (!p.length) return false;
      const r = await tx`
        update payment_requests set status = 'paid', payment_id = ${paymentId}, paid_at = now()
        where id = ${requestId} and status = 'pending' returning id`;
      if (!r.length) throw new Error('request no longer pending'); // rolls back the payment update
      return true;
    }).catch(() => false);
  }

  private async confirmed(requestId: string) {
    const [r] = await this.sql<PaymentRequest[]>`select * from payment_requests where id = ${requestId}`;
    const [p] = r?.paymentId ? await this.sql<BankPayment[]>`select * from bank_payments where id = ${r.paymentId}` : [];
    if (r) void sendWebhook(this.sql, r.accountId, 'payment.confirmed', publicRequest(r, p)).catch(() => {});
    return { r: r!, p: p ?? null };
  }

  /** A payment SMS uploaded by a phone. Returns null for a duplicate. */
  async record(accountId: string, deviceId: string, ev: {
    bank: string; amount: string; payerName?: string; payerPhone?: string; reference?: string; account?: string;
    at?: string; fingerprint: string; test?: boolean;
  }): Promise<BankPayment | null> {
    const amount = Number(ev.amount.replace(/,/g, ''));
    if (!Number.isFinite(amount) || amount <= 0) return null;
    const [p] = await this.sql<BankPayment[]>`
      insert into bank_payments (account_id, device_id, bank, amount, payer_name, payer_phone, reference, account_last, received_at, fingerprint, is_test)
      values (${accountId}, ${deviceId}, ${ev.bank.slice(0, 60)}, ${amount}, ${ev.payerName?.slice(0, 80) ?? null}, ${ev.payerPhone?.slice(0, 20) ?? null},
              ${ev.reference?.toUpperCase().slice(0, 40) ?? null}, ${ev.account?.slice(0, 8) ?? null},
              ${ev.at ? new Date(ev.at) : new Date()}, ${ev.fingerprint.slice(0, 80)}, ${ev.test ?? false})
      on conflict (account_id, fingerprint) do nothing
      returning *`;
    if (!p) return null;
    void sendWebhook(this.sql, accountId, 'payment.received', publicPayment(p)).catch(() => {});

    const requests = await this.sql<PaymentRequest[]>`
      select * from payment_requests where account_id = ${accountId} and status = 'pending' and expires_at > now() - interval '5 minutes'`;
    const accounts = await this.receivingAccounts(accountId);
    const best = pickBest(requests.map((r) => ({ item: r, strength: matchStrength(r, p, accounts) })));
    if (best && (await this.link(best.id, p.id))) await this.confirmed(best.id);
    return p;
  }

  /** Tries to confirm one request against payments already received. */
  private async matchRequest(r: PaymentRequest): Promise<boolean> {
    const since = new Date(r.createdAt.getTime() - EARLY_MS);
    const payments = r.reference
      ? await this.sql<BankPayment[]>`
          select * from bank_payments where account_id = ${r.accountId} and request_id is null and reference = ${r.reference.toUpperCase()}
            and received_at > now() - interval '7 days'`
      : await this.sql<BankPayment[]>`
          select * from bank_payments where account_id = ${r.accountId} and request_id is null and received_at >= ${since}`;
    const accounts = await this.receivingAccounts(r.accountId);
    const best = pickBest(payments.map((p) => ({ item: p, strength: matchStrength(r, p, accounts) })));
    if (best && (await this.link(r.id, best.id))) {
      await this.confirmed(r.id);
      return true;
    }
    return false;
  }

  /** Picks an amount no other open automatic request is using: 500 → 500, 501, 502 … */
  private async uniqueAmount(accountId: string, base: number): Promise<number> {
    const taken = new Set(
      (await this.sql<{ amount: string }[]>`
        select amount from payment_requests where account_id = ${accountId} and status = 'pending' and reference is null and amount is not null`)
        .map((r) => Number(r.amount).toFixed(2)),
    );
    for (let k = 0; k < 100; k++) {
      const a = base + k;
      if (!taken.has(a.toFixed(2))) return a;
    }
    throw new ApiError(409, 'busy', 'Too many open payments for this amount. Try again in a few minutes.');
  }

  /** Way 2: "expecting 500 ETB from 0911…/Abebe within 30 minutes". */
  async createRequest(accountId: string, b: {
    amount: number; payerPhone?: string; payerName?: string; orderId?: string; uniqueAmount?: boolean; expiresInMinutes?: number;
  }) {
    if (b.amount <= 0) throw badRequest('amount must be more than 0');
    const amount = b.uniqueAmount ? await this.uniqueAmount(accountId, b.amount) : b.amount;
    const expiresAt = new Date(Date.now() + (b.expiresInMinutes ?? 30) * 60_000);
    let r: PaymentRequest | undefined;
    try {
      [r] = await this.sql<PaymentRequest[]>`
        insert into payment_requests (account_id, amount, base_amount, payer_phone, payer_name, order_id, expires_at)
        values (${accountId}, ${amount}, ${b.amount}, ${b.payerPhone ? digits(b.payerPhone).slice(-9) : null}, ${b.payerName?.slice(0, 80) ?? null},
                ${b.orderId?.slice(0, 100) ?? null}, ${expiresAt})
        returning *`;
    } catch (e) {
      if ((e as { code?: string }).code === '23505') throw new ApiError(409, 'order_exists', 'This orderId already has an open or paid payment request');
      throw e;
    }
    await this.matchRequest(r!);
    return this.get(accountId, r!.id);
  }

  /**
   * Way 1: the customer typed a transaction reference. Answers "paid", "pending" (the SMS may still
   * be on its way; it will be confirmed automatically when it arrives) or "used" (that payment
   * already confirmed another order).
   */
  async verifyReference(accountId: string, b: { reference: string; amount?: number; orderId?: string; expiresInMinutes?: number }) {
    const reference = b.reference.trim().toUpperCase();
    if (!/^[A-Z0-9-]{6,40}$/.test(reference)) throw badRequest('That does not look like a transaction number');

    const [used] = await this.sql<{ requestId: string; orderId: string | null }[]>`
      select p.request_id, r.order_id from bank_payments p join payment_requests r on r.id = p.request_id
      where p.account_id = ${accountId} and p.reference = ${reference}`;
    if (used) {
      // The same order asking again gets its confirmation back; anyone else is refused.
      if (b.orderId && used.orderId === b.orderId) return { status: 'paid' as const, request: await this.get(accountId, used.requestId) };
      return { status: 'used' as const, request: null };
    }
    const [open] = await this.sql<PaymentRequest[]>`
      select * from payment_requests where account_id = ${accountId} and reference = ${reference} and status = 'pending'`;
    let r = open;
    if (!r) {
      [r] = await this.sql<PaymentRequest[]>`
        insert into payment_requests (account_id, amount, base_amount, reference, order_id, expires_at)
        values (${accountId}, ${b.amount ?? null}, ${b.amount ?? null}, ${reference}, ${b.orderId?.slice(0, 100) ?? null},
                ${new Date(Date.now() + (b.expiresInMinutes ?? 30) * 60_000)})
        returning *`;
    }
    const paid = await this.matchRequest(r!);
    const request = await this.get(accountId, r!.id);
    if (!paid && request?.amount !== null && request) {
      // A payment with this reference that is too small is reported clearly.
      const [small] = await this.sql<{ amount: string }[]>`
        select amount from bank_payments where account_id = ${accountId} and reference = ${reference} and request_id is null`;
      if (small) return { status: 'amount_too_low' as const, request, received: Number(small.amount) };
    }
    return { status: paid ? ('paid' as const) : ('pending' as const), request };
  }

  async get(accountId: string, id: string) {
    const [r] = await this.sql<PaymentRequest[]>`select * from payment_requests where id = ${id} and account_id = ${accountId}`;
    if (!r) return null;
    const [p] = r.paymentId ? await this.sql<BankPayment[]>`select * from bank_payments where id = ${r.paymentId}` : [];
    return publicRequest(r, p ?? null);
  }

  async cancel(accountId: string, id: string) {
    const [r] = await this.sql<PaymentRequest[]>`
      update payment_requests set status = 'cancelled' where id = ${id} and account_id = ${accountId} and status = 'pending' returning *`;
    return r ? publicRequest(r) : null;
  }

  /** The business matches by hand from the dashboard (e.g. a payer who didn't give details). */
  async matchByHand(accountId: string, requestId: string, paymentId: string) {
    const [r] = await this.sql`select 1 from payment_requests where id = ${requestId} and account_id = ${accountId} and status in ('pending', 'expired')`;
    const [p] = await this.sql`select 1 from bank_payments where id = ${paymentId} and account_id = ${accountId} and request_id is null`;
    if (!r || !p) throw badRequest('This payment or request is no longer open');
    await this.sql`update payment_requests set status = 'pending' where id = ${requestId} and status = 'expired'`;
    if (!(await this.link(requestId, paymentId))) throw badRequest('This payment or request is no longer open');
    await this.confirmed(requestId);
    return this.get(accountId, requestId);
  }

  /** Background: requests whose time ran out. */
  async expire() {
    const rows = await this.sql<PaymentRequest[]>`
      update payment_requests set status = 'expired' where status = 'pending' and expires_at < now() returning *`;
    for (const r of rows) void sendWebhook(this.sql, r.accountId, 'payment.expired', publicRequest(r)).catch(() => {});
  }
}
