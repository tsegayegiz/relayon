import type { FastifyInstance } from 'fastify';
import { z } from 'zod';
import { requireUser } from '../auth.js';
import { PLANS, type PlanId } from '../config.js';

export default async function billingRoutes(app: FastifyInstance) {
  app.addHook('preHandler', requireUser);

  /** What to pay and where. The receiving telebirr number and name are shown to the business. */
  app.get('/api/billing', async (req) => {
    const id = req.user!.accountId;
    const [a] = await app.sql`select plan, plan_expires_at, monthly_quota from accounts where id = ${id}`;
    const payments = await app.sql`
      select reference, amount, plan, months, verified_at from payments where account_id = ${id} order by verified_at desc limit 20`;
    return {
      enabled: app.billing.enabled,
      payTo: app.billing.enabled
        ? { phone: app.config.TELEBIRR_RECEIVER_PHONE.split(',')[0]!.trim(), name: app.config.TELEBIRR_RECEIVER_NAME }
        : null,
      current: a,
      plans: Object.entries(PLANS)
        .filter(([pid]) => pid !== 'trial')
        .map(([pid, p]) => ({ id: pid, ...p })),
      payments,
      pending: await app.billing.pending(id),
    };
  });

  /** "I paid": paste the telebirr transaction ID or the whole SMS. */
  app.post('/api/billing/verify', { config: { rateLimit: { max: 10, timeWindow: '10 minutes' } } }, async (req) => {
    const b = z
      .object({
        input: z.string().trim().min(8).max(2000),
        plan: z.enum(Object.keys(PLANS) as [PlanId, ...PlanId[]]),
        months: z.number().int().refine((m) => [1, 3, 6, 12].includes(m), 'Choose 1, 3, 6 or 12 months'),
      })
      .parse(req.body);
    return app.billing.verify(req.user!.accountId, b.input, b.plan, b.months);
  });
}
