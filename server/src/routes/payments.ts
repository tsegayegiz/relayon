import type { FastifyInstance } from 'fastify';
import { z } from 'zod';
import { requireUser } from '../auth.js';
import { notFound } from '../lib/errors.js';
import { type BankPayment, type PaymentRequest, publicPayment, publicRequest } from '../services/payments.js';

/** Dashboard: payments received by the linked phones, and payments the business is waiting for. */
export default async function paymentRoutes(app: FastifyInstance) {
  app.addHook('preHandler', requireUser);

  app.get('/api/payments', async (req) => {
    const q = z.object({ filter: z.enum(['all', 'unmatched', 'matched']).default('all'), page: z.coerce.number().int().min(1).default(1) }).parse(req.query);
    const rows = await app.sql<(BankPayment & { orderId: string | null; total: number })[]>`
      select p.*, r.order_id, count(*) over()::int as total
      from bank_payments p left join payment_requests r on r.id = p.request_id
      where p.account_id = ${req.user!.accountId}
        and (${q.filter} = 'all' or (${q.filter} = 'matched') = (p.request_id is not null))
      order by p.received_at desc limit 50 offset ${(q.page - 1) * 50}`;
    return { payments: rows.map((p) => ({ ...publicPayment(p), orderId: p.orderId })), total: rows[0]?.total ?? 0 };
  });

  app.get('/api/payment-requests', async (req) => {
    const q = z.object({ status: z.enum(['pending', 'paid', 'expired', 'cancelled']).optional() }).parse(req.query);
    const rows = await app.sql<PaymentRequest[]>`
      select * from payment_requests where account_id = ${req.user!.accountId}
        and (${q.status ?? null}::text is null or status = ${q.status ?? null})
      order by created_at desc limit 100`;
    return rows.map((r) => publicRequest(r));
  });

  /** A quick request from the dashboard (to test, or for a walk-in customer). */
  app.post('/api/payment-requests', async (req, reply) => {
    const b = z
      .object({
        amount: z.number().positive().max(10_000_000),
        payerPhone: z.string().max(20).optional(),
        payerName: z.string().max(80).optional(),
        orderId: z.string().max(100).optional(),
        uniqueAmount: z.boolean().optional(),
      })
      .parse(req.body);
    return reply.code(201).send(await app.payments.createRequest(req.user!.accountId, { ...b, orderId: b.orderId || undefined }));
  });

  app.post('/api/payments/verify', async (req) => {
    const b = z.object({ reference: z.string().min(6).max(40), amount: z.number().positive().optional() }).parse(req.body);
    return app.payments.verifyReference(req.user!.accountId, b);
  });

  app.post('/api/payment-requests/:id/match', async (req) => {
    const { id } = z.object({ id: z.string().uuid() }).parse(req.params);
    const { paymentId } = z.object({ paymentId: z.string().uuid() }).parse(req.body);
    return app.payments.matchByHand(req.user!.accountId, id, paymentId);
  });

  app.post('/api/payment-requests/:id/cancel', async (req) => {
    const { id } = z.object({ id: z.string().uuid() }).parse(req.params);
    const r = await app.payments.cancel(req.user!.accountId, id);
    if (!r) throw notFound('Payment request not found or no longer pending');
    return r;
  });
}
