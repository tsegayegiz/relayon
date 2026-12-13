import type { FastifyBaseLogger } from 'fastify';
import type { Config, PlanId } from '../config.js';
import { PLANS } from '../config.js';
import type { Sql } from '../db.js';

/**
 * Subscription payments by telebirr. The business pays our telebirr number and pastes the
 * transaction ID (or the whole SMS); the server asks the payment-check service whether that payment
 * really happened, to us, for enough money, recently. If it did, the plan is extended on the
 * server immediately. Nobody approves anything by hand, and one payment can never be used twice.
 *
 * Customer-facing text never names the checking service.
 */

export type CheckResult =
  | { state: 'passed'; plan: PlanId; months: number; expiresAt: Date }
  | { state: 'checking'; message: string }
  | { state: 'refused'; message: string }
  | { state: 'unavailable'; message: string };

interface Receipt {
  payerName?: string;
  creditedPartyName?: string;
  creditedPartyAccountNo?: string;
  transactionStatus?: string;
  receiptNo?: string;
  paymentDate?: string;
  settledAmount?: string;
}

type ServiceAnswer =
  | { kind: 'receipt'; receipt: Receipt }
  | { kind: 'not_found' }
  | { kind: 'rejected' }
  | { kind: 'broken' } // our key or plan with the service is wrong: tell the owner
  | { kind: 'retry' }; // the service or telebirr behind it is failing: try again later

const MAX_AGE_MS = 24 * 60 * 60 * 1000;
const CLOCK_SLACK_MS = 15 * 60 * 1000;
const MAX_REAL_ANSWERS = 6;
const GIVE_UP_MS = 6 * 60 * 60 * 1000;

/** Pulls the 10-character telebirr transaction ID out of whatever the customer pasted. */
export function extractReference(input: string): string | null {
  const text = input.trim();
  if (/^[A-Za-z0-9]{10}$/.test(text)) return text.toUpperCase();
  const patterns = [
    /\/receipt\/([A-Za-z0-9]{10})\b/i,
    /transaction number(?: is)?\s*[:-]?\s*([A-Za-z0-9]{10})\b/i,
    /(?:reference|receipt no)\.?\s*[:-]?\s*([A-Za-z0-9]{10})\b/i,
  ];
  for (const p of patterns) {
    const m = p.exec(text);
    if (m?.[1]) return m[1].toUpperCase();
  }
  // Last resort: a standalone 10-char token mixing letters and digits (skips phone numbers).
  const token = text.match(/\b(?=[A-Za-z0-9]*[A-Za-z])(?=[A-Za-z0-9]*\d)[A-Za-z0-9]{10}\b/);
  return token ? token[0].toUpperCase() : null;
}

function money(s: string | undefined): number {
  const n = Number((s ?? '').replace(/[^\d.]/g, ''));
  return Number.isFinite(n) ? n : 0;
}

/** "05-12-2026 16:45:12" (Ethiopian time) → Date. */
function paymentDate(s: string | undefined): Date | null {
  const m = /^(\d{2})-(\d{2})-(\d{4}) (\d{2}):(\d{2}):(\d{2})$/.exec(s ?? '');
  if (!m) return null;
  return new Date(Date.UTC(+m[3]!, +m[2]! - 1, +m[1]!, +m[4]! - 3, +m[5]!, +m[6]!));
}

async function askService(config: Config, reference: string): Promise<ServiceAnswer> {
  try {
    const res = await fetch(config.PAYMENT_VERIFY_URL.replace(/\/$/, '') + '/verify-telebirr', {
      method: 'POST',
      headers: { 'content-type': 'application/json', 'x-api-key': config.PAYMENT_VERIFY_KEY },
      body: JSON.stringify({ reference }),
      signal: AbortSignal.timeout(15_000),
    });
    if (res.status === 404) return { kind: 'not_found' };
    if (res.status === 401 || res.status === 402 || res.status === 403) return { kind: 'broken' };
    if (res.status === 400 || res.status === 409 || res.status === 422) return { kind: 'rejected' };
    if (!res.ok) return { kind: 'retry' };
    const body = (await res.json().catch(() => null)) as { success?: boolean; data?: Receipt } | null;
    if (!body) return { kind: 'retry' };
    if (body.success && body.data) return { kind: 'receipt', receipt: body.data };
    return { kind: 'not_found' };
  } catch {
    return { kind: 'retry' };
  }
}

/** The four rules. Returns a reason when the receipt doesn't qualify. */
export function checkReceipt(config: Config, reference: string, r: Receipt, plan: PlanId, months: number, now = new Date()): string | null {
  if ((r.receiptNo ?? '').toUpperCase() !== reference) return 'This receipt belongs to a different transaction.';
  const ours = config.TELEBIRR_RECEIVER_PHONE.split(',').map((p) => p.replace(/\D/g, '').slice(-4)).filter(Boolean);
  const last4 = (r.creditedPartyAccountNo ?? '').replace(/\D/g, '').slice(-4);
  const nameWords = config.TELEBIRR_RECEIVER_NAME.toUpperCase().split(/\s+/).filter(Boolean);
  const credited = (r.creditedPartyName ?? '').toUpperCase();
  if (!ours.includes(last4) || !nameWords.every((w) => credited.includes(w))) {
    return `This payment was sent to a different number. Please pay ${config.TELEBIRR_RECEIVER_PHONE.split(',')[0]} (${config.TELEBIRR_RECEIVER_NAME}).`;
  }
  if (!/completed|success|paid/i.test(r.transactionStatus ?? '')) return 'This payment is not completed yet.';
  const price = PLANS[plan].priceEtb * months;
  const paid = money(r.settledAmount);
  if (paid + 0.001 < price) return `The amount is too low: ${paid} ETB paid, ${price} ETB needed for ${months} month${months > 1 ? 's' : ''} of ${PLANS[plan].name}.`;
  const at = paymentDate(r.paymentDate);
  if (!at || now.getTime() - at.getTime() > MAX_AGE_MS + CLOCK_SLACK_MS) return 'This payment is older than 24 hours. Contact us to activate it.';
  return null;
}

/**
 * Accepts the payment and extends the plan, atomically. The UNIQUE reference makes a second use
 * impossible even if two requests arrive at the same moment.
 */
async function activate(sql: Sql, accountId: string, reference: string, plan: PlanId, months: number, receipt: Receipt): Promise<Date | null> {
  return sql.begin(async (tx) => {
    const inserted = await tx`
      insert into payments (account_id, reference, amount, plan, months, payer, raw)
      values (${accountId}, ${reference}, ${money(receipt.settledAmount)}, ${plan}, ${months}, ${receipt.payerName ?? null}, ${tx.json(receipt as never)})
      on conflict (reference) do nothing returning id`;
    if (inserted.length === 0) return null;
    const [a] = await tx<{ planExpiresAt: Date }[]>`
      update accounts set
        plan = ${plan},
        monthly_quota = ${PLANS[plan].monthlyQuota},
        status = 'active',
        plan_expires_at = greatest(coalesce(plan_expires_at, now()), now()) + make_interval(months => ${months})
      where id = ${accountId} returning plan_expires_at`;
    await tx`update payment_checks set status = 'passed', receipt = ${tx.json(receipt as never)}, updated_at = now() where reference = ${reference}`;
    return a!.planExpiresAt;
  });
}

export class Billing {
  constructor(
    private sql: Sql,
    private config: Config,
    private log: FastifyBaseLogger,
  ) {}

  get enabled() {
    return !!(this.config.PAYMENT_VERIFY_URL && this.config.PAYMENT_VERIFY_KEY && this.config.TELEBIRR_RECEIVER_PHONE && this.config.TELEBIRR_RECEIVER_NAME);
  }

  /** Called when the business presses "Verify payment". */
  async verify(accountId: string, input: string, plan: PlanId, months: number): Promise<CheckResult> {
    if (!this.enabled) return { state: 'unavailable', message: 'Online payment is not available yet. Please contact us to activate your plan.' };
    if (plan === 'trial') return { state: 'refused', message: 'Choose a paid plan.' };
    const reference = extractReference(input);
    if (!reference) return { state: 'refused', message: 'We could not find a transaction ID. Paste the 10-character ID from your telebirr SMS.' };

    const [used] = await this.sql<{ accountId: string; plan: PlanId; months: number }[]>`
      select account_id, plan, months from payments where reference = ${reference}`;
    if (used) {
      if (used.accountId !== accountId) return { state: 'refused', message: 'This transaction ID has already been used.' };
      const [a] = await this.sql<{ planExpiresAt: Date }[]>`select plan_expires_at from accounts where id = ${accountId}`;
      return { state: 'passed', plan: used.plan, months: used.months, expiresAt: a!.planExpiresAt };
    }

    const [existing] = await this.sql<{ accountId: string; status: string; lastKind: string | null; lastError: string | null; receipt: Receipt | null; attempts: number; updatedAt: Date }[]>`
      select account_id, status, last_kind, last_error, receipt, attempts, updated_at from payment_checks where reference = ${reference}`;
    if (existing && existing.accountId !== accountId) return { state: 'refused', message: 'This transaction ID is being used by another account.' };
    if (existing?.status === 'waiting') return { state: 'checking', message: "We're still checking this payment. Don't pay again. Your plan will start automatically." };

    // A stored receipt is re-checked against the plan chosen now, without asking the service again.
    if (existing?.receipt) return this.decide(accountId, reference, existing.receipt, plan, months);
    // "Not found" is remembered for 10 minutes (telebirr can be slow to show a new payment).
    if (existing?.lastKind === 'not_found' && Date.now() - existing.updatedAt.getTime() < 10 * 60_000) {
      return { state: 'refused', message: "We couldn't find this transaction. Check the ID and try again in a few minutes." };
    }
    if ((existing?.attempts ?? 0) >= MAX_REAL_ANSWERS) return { state: 'refused', message: 'This transaction was checked too many times. Please contact us.' };

    await this.sql`
      insert into payment_checks (reference, account_id, plan, months, status)
      values (${reference}, ${accountId}, ${plan}, ${months}, 'checking')
      on conflict (reference) do update set plan = excluded.plan, months = excluded.months, status = 'checking', updated_at = now()`;

    // Two tries while the customer waits, then the background worker keeps going.
    for (let i = 0; i < 2; i++) {
      const answer = await askService(this.config, reference);
      const result = await this.handleAnswer(accountId, reference, plan, months, answer);
      if (result) return result;
      if (i === 0) await new Promise((r) => setTimeout(r, 3_000));
    }
    await this.sql`
      update payment_checks set status = 'waiting', next_at = now() + interval '1 minute', round_started_at = now(), updated_at = now()
      where reference = ${reference}`;
    return { state: 'checking', message: "We're still checking this payment. Don't pay again. Your plan will start automatically." };
  }

  /** Returns a final result, or null when the service failed and we should try again. */
  private async handleAnswer(accountId: string, reference: string, plan: PlanId, months: number, a: ServiceAnswer): Promise<CheckResult | null> {
    switch (a.kind) {
      case 'retry':
        return null;
      case 'broken':
        this.log.error({ reference }, 'payment checker key or plan is not working');
        await this.sql`update payment_checks set status = 'failed', last_kind = 'unavailable', updated_at = now() where reference = ${reference}`;
        return { state: 'unavailable', message: 'Payment checking is not available right now. Please try again later.' };
      case 'not_found':
      case 'rejected':
        await this.sql`
          update payment_checks set status = 'failed', attempts = attempts + 1, last_kind = ${a.kind === 'not_found' ? 'not_found' : 'rejected'}, updated_at = now()
          where reference = ${reference}`;
        return {
          state: 'refused',
          message: a.kind === 'not_found' ? "We couldn't find this transaction. Check the ID and try again in a few minutes." : 'This payment could not be checked.',
        };
      case 'receipt':
        await this.sql`
          update payment_checks set attempts = attempts + 1, receipt = ${this.sql.json(a.receipt as never)}, updated_at = now() where reference = ${reference}`;
        return this.decide(accountId, reference, a.receipt, plan, months);
    }
  }

  private async decide(accountId: string, reference: string, receipt: Receipt, plan: PlanId, months: number): Promise<CheckResult> {
    const reason = checkReceipt(this.config, reference, receipt, plan, months);
    if (reason) {
      await this.sql`update payment_checks set status = 'failed', last_kind = 'rejected', last_error = ${reason}, updated_at = now() where reference = ${reference}`;
      return { state: 'refused', message: reason };
    }
    const expiresAt = await activate(this.sql, accountId, reference, plan, months, receipt);
    if (!expiresAt) return { state: 'refused', message: 'This transaction ID has already been used.' };
    this.log.info({ accountId, plan, months }, 'subscription paid');
    return { state: 'passed', plan, months, expiresAt };
  }

  /** Background: keeps checking payments while the service is failing (1 min for 30 min, then 5 min, up to 6 h). */
  async retryWaiting() {
    if (!this.enabled) return;
    const due = await this.sql<{ reference: string; accountId: string; plan: PlanId; months: number; roundStartedAt: Date }[]>`
      update payment_checks set next_at = now() + interval '2 minutes'
      where reference in (select reference from payment_checks where status = 'waiting' and next_at <= now() order by next_at limit 10 for update skip locked)
      returning reference, account_id, plan, months, round_started_at`;
    for (const c of due) {
      const age = Date.now() - c.roundStartedAt.getTime();
      const result = await this.handleAnswer(c.accountId, c.reference, c.plan, c.months, await askService(this.config, c.reference));
      if (result) continue;
      if (age > GIVE_UP_MS) {
        await this.sql`update payment_checks set status = 'gave_up', updated_at = now() where reference = ${c.reference}`;
      } else {
        const wait = age < 30 * 60_000 ? '1 minute' : '5 minutes';
        await this.sql`update payment_checks set next_at = now() + ${wait}::interval, updated_at = now() where reference = ${c.reference}`;
      }
    }
  }

  /** What the billing page shows for checks still in progress or given up. */
  async pending(accountId: string) {
    return this.sql`
      select reference, plan, months, status, last_error, created_at from payment_checks
      where account_id = ${accountId} and status in ('waiting', 'gave_up', 'failed') and created_at > now() - interval '7 days'
      order by created_at desc limit 10`;
  }
}
