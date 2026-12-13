import type { FastifyInstance } from 'fastify';
import { z } from 'zod';
import { requireAdmin } from '../auth.js';
import { PLANS } from '../config.js';
import { notFound } from '../lib/errors.js';

/** The Relayon owner's view of every business: usage, plan, and activate / suspend. */
export default async function adminRoutes(app: FastifyInstance) {
  app.addHook('preHandler', requireAdmin);

  app.get('/api/admin/accounts', async () =>
    app.sql`
      select a.id, a.name, a.plan, a.status, a.monthly_quota, a.plan_expires_at, a.created_at,
        (select string_agg(email, ', ') from users u where u.account_id = a.id) as emails,
        (select count(*)::int from devices d where d.account_id = a.id and d.revoked_at is null) as devices,
        (select max(last_seen_at) from devices d where d.account_id = a.id) as last_seen_at,
        (select count(*)::int from messages m where m.account_id = a.id
           and m.created_at >= date_trunc('month', now() at time zone 'Africa/Addis_Ababa') at time zone 'Africa/Addis_Ababa') as sent_this_month,
        (select coalesce(sum(amount), 0) from payments p where p.account_id = a.id) as paid_total
      from accounts a order by a.created_at desc`,
  );

  app.patch('/api/admin/accounts/:id', async (req) => {
    const { id } = z.object({ id: z.string().uuid() }).parse(req.params);
    const b = z
      .object({
        plan: z.enum(Object.keys(PLANS) as [keyof typeof PLANS, ...(keyof typeof PLANS)[]]).optional(),
        status: z.enum(['active', 'suspended']).optional(),
        monthlyQuota: z.number().int().min(0).max(1_000_000).optional(),
        planExpiresAt: z.coerce.date().nullable().optional(),
        extendMonths: z.number().int().min(1).max(24).optional(),
      })
      .parse(req.body);
    const quota = b.monthlyQuota ?? (b.plan ? PLANS[b.plan].monthlyQuota : null);
    const [a] = await app.sql`
      update accounts set
        plan = coalesce(${b.plan ?? null}, plan),
        status = coalesce(${b.status ?? null}, status),
        monthly_quota = coalesce(${quota}, monthly_quota),
        plan_expires_at = case
          when ${b.extendMonths ?? null}::int is not null
            then greatest(coalesce(plan_expires_at, now()), now()) + make_interval(months => ${b.extendMonths ?? 0})
          when ${b.planExpiresAt === undefined}::boolean then plan_expires_at
          else ${b.planExpiresAt ?? null}::timestamptz end
      where id = ${id} returning *`;
    if (!a) throw notFound('Account not found');
    return a;
  });

  app.get('/api/admin/payments', async () =>
    app.sql`
      select p.id, p.reference, p.amount, p.plan, p.months, p.payer, p.verified_at, a.name as account_name
      from payments p join accounts a on a.id = p.account_id order by p.verified_at desc limit 200`,
  );
}
