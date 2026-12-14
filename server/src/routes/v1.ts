import type { FastifyInstance } from 'fastify';
import { z } from 'zod';
import { requireApiKey } from '../auth.js';
import { badRequest, notFound } from '../lib/errors.js';
import { publicPayment } from '../services/payments.js';
import { type MessageRow, cancelMessage, enqueue, publicMessage, usedThisMonth } from '../services/queue.js';

/**
 * Public API for businesses' own systems. Authenticate with `Authorization: Bearer rly_…`.
 * Docs: GET /v1 (also in the dashboard under API keys).
 */
export default async function v1Routes(app: FastifyInstance) {
  app.addHook('preHandler', requireApiKey);
  const limited = { config: { rateLimit: { max: 120, timeWindow: '1 minute', keyGenerator: (r: import('fastify').FastifyRequest) => r.apiAccountId ?? r.ip } } };

  /**
   * Send one or more SMS.
   * { "to": "0911223344" | ["…"], "text": "Hi…", "sendAt"?: ISO time, "idempotencyKey"?: string }
   */
  app.post('/v1/messages', limited, async (req, reply) => {
    const b = z
      .object({
        to: z.union([z.string().max(40), z.array(z.string().max(40)).min(1).max(100)]),
        text: z.string().min(1).max(2000),
        sendAt: z.coerce.date().optional(),
        idempotencyKey: z.string().min(1).max(100).optional(),
      })
      .parse(req.body);
    const recipients = Array.isArray(b.to) ? b.to : [b.to];
    if (b.idempotencyKey && recipients.length > 1) throw badRequest('idempotencyKey works with a single recipient');
    const messages = await enqueue(
      app.sql,
      req.apiAccountId!,
      'api',
      recipients.map((to) => ({ to, body: b.text, sendAt: b.sendAt, idempotencyKey: b.idempotencyKey })),
    );
    await app.hub.nudgeAccount(req.apiAccountId!);
    return reply.code(202).send({ data: messages.map(publicMessage) });
  });

  app.get('/v1/messages/:id', async (req) => {
    const { id } = z.object({ id: z.string().uuid() }).parse(req.params);
    const [m] = await app.sql<MessageRow[]>`select * from messages where id = ${id} and account_id = ${req.apiAccountId!}`;
    if (!m) throw notFound('Message not found');
    return { data: publicMessage(m) };
  });

  app.get('/v1/messages', async (req) => {
    const q = z
      .object({ status: z.string().optional(), limit: z.coerce.number().int().min(1).max(100).default(50), before: z.coerce.date().optional() })
      .parse(req.query);
    const rows = await app.sql<MessageRow[]>`
      select * from messages where account_id = ${req.apiAccountId!}
        and (${q.status ?? null}::text is null or status = ${q.status ?? null})
        and (${q.before ?? null}::timestamptz is null or created_at < ${q.before ?? null})
      order by created_at desc limit ${q.limit}`;
    return { data: rows.map(publicMessage) };
  });

  app.delete('/v1/messages/:id', async (req) => {
    const { id } = z.object({ id: z.string().uuid() }).parse(req.params);
    const m = await cancelMessage(app.sql, req.apiAccountId!, id);
    if (!m) throw notFound('Message not found or already sent');
    if (m.deviceId) app.hub.cancel(m.deviceId, [m.id]);
    return { data: publicMessage(m) };
  });

  // --- Payment confirmation ------------------------------------------------------------------

  /**
   * Way 1: the customer typed the transaction number from their payment SMS.
   * { "reference": "DJJ928K0V3", "amount"?: 500, "orderId"?: "A-1042" }
   * → status: paid | pending (confirmed automatically when the bank SMS arrives) | used | amount_too_low
   */
  app.post('/v1/payments/verify', limited, async (req) => {
    const b = z
      .object({
        reference: z.string().min(6).max(40),
        amount: z.number().positive().max(10_000_000).optional(),
        orderId: z.string().min(1).max(100).optional(),
        expiresInMinutes: z.number().int().min(5).max(1440).optional(),
      })
      .parse(req.body);
    return { data: await app.payments.verifyReference(req.apiAccountId!, b) };
  });

  /**
   * Way 2: expect a payment and get it confirmed automatically.
   * { "amount": 500, "payerPhone"?: "0911223344", "payerName"?: "Abebe Kebede", "orderId"?: "A-1042",
   *   "uniqueAmount"?: true, "expiresInMinutes"?: 30 }
   * With uniqueAmount the customer is asked to pay `amount` (e.g. 501 instead of 500), so payments can be
   * told apart even when the bank shows no payer details.
   */
  app.post('/v1/payment-requests', limited, async (req, reply) => {
    const b = z
      .object({
        amount: z.number().positive().max(10_000_000),
        payerPhone: z.string().max(20).optional(),
        payerName: z.string().max(80).optional(),
        orderId: z.string().min(1).max(100).optional(),
        uniqueAmount: z.boolean().optional(),
        expiresInMinutes: z.number().int().min(5).max(1440).optional(),
      })
      .parse(req.body);
    return reply.code(201).send({ data: await app.payments.createRequest(req.apiAccountId!, b) });
  });

  app.get('/v1/payment-requests/:id', async (req) => {
    const { id } = z.object({ id: z.string().uuid() }).parse(req.params);
    const r = await app.payments.get(req.apiAccountId!, id);
    if (!r) throw notFound('Payment request not found');
    return { data: r };
  });

  app.delete('/v1/payment-requests/:id', async (req) => {
    const { id } = z.object({ id: z.string().uuid() }).parse(req.params);
    const r = await app.payments.cancel(req.apiAccountId!, id);
    if (!r) throw notFound('Payment request not found or no longer pending');
    return { data: r };
  });

  /** Payments received recently (newest first). */
  app.get('/v1/payments', async (req) => {
    const q = z.object({ limit: z.coerce.number().int().min(1).max(100).default(50) }).parse(req.query);
    const rows = await app.sql<import('../services/payments.js').BankPayment[]>`
      select * from bank_payments where account_id = ${req.apiAccountId!} order by received_at desc limit ${q.limit}`;
    return { data: rows.map(publicPayment) };
  });

  app.get('/v1/account', async (req) => {
    const [a] = await app.sql<{ name: string; plan: string; status: string; monthlyQuota: number; planExpiresAt: Date | null }[]>`
      select name, plan, status, monthly_quota, plan_expires_at from accounts where id = ${req.apiAccountId!}`;
    return { data: { ...a, usedThisMonth: await usedThisMonth(app.sql, req.apiAccountId!) } };
  });
}
