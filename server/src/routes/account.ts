import type { FastifyInstance } from 'fastify';
import { z } from 'zod';
import { requireUser } from '../auth.js';
import { PLANS } from '../config.js';
import { newApiKey, randomToken } from '../lib/crypto.js';
import { notFound } from '../lib/errors.js';
import { usedThisMonth } from '../services/queue.js';

export default async function accountRoutes(app: FastifyInstance) {
  app.addHook('preHandler', requireUser);

  app.get('/api/account', async (req) => {
    const id = req.user!.accountId;
    const [a] = await app.sql`
      select id, name, plan, status, monthly_quota, plan_expires_at, quiet_start, quiet_end, webhook_url, webhook_secret, receiving_accounts, created_at
      from accounts where id = ${id}`;
    if (!a) throw notFound('Account not found');
    const [stats] = await app.sql<{ today: number; month: number; delivered: number; failed: number }[]>`
      select
        count(*) filter (where created_at >= date_trunc('day', now() at time zone 'Africa/Addis_Ababa') at time zone 'Africa/Addis_Ababa')::int as today,
        count(*) filter (where created_at >= date_trunc('month', now() at time zone 'Africa/Addis_Ababa') at time zone 'Africa/Addis_Ababa')::int as month,
        count(*) filter (where status = 'delivered' and created_at >= now() - interval '30 days')::int as delivered,
        count(*) filter (where status = 'failed' and created_at >= now() - interval '30 days')::int as failed
      from messages where account_id = ${id}`;
    return {
      account: a,
      plan: PLANS[a.plan as keyof typeof PLANS] ?? null,
      plans: PLANS,
      usage: { usedThisMonth: await usedThisMonth(app.sql, id), ...stats },
    };
  });

  app.patch('/api/account', async (req) => {
    const body = z
      .object({
        name: z.string().trim().min(2).max(100).optional(),
        quietStart: z.number().int().min(0).max(23).optional(),
        quietEnd: z.number().int().min(0).max(23).optional(),
        webhookUrl: z.string().url().startsWith('https://', 'Webhook address must start with https://').nullable().optional(),
        receivingAccounts: z.array(z.string().regex(/^\d{3,8}$/, 'Use the last 3–8 digits of each account')).max(10).optional(),
      })
      .parse(req.body);
    const id = req.user!.accountId;
    if (body.name !== undefined) await app.sql`update accounts set name = ${body.name} where id = ${id}`;
    if (body.quietStart !== undefined) await app.sql`update accounts set quiet_start = ${body.quietStart} where id = ${id}`;
    if (body.quietEnd !== undefined) await app.sql`update accounts set quiet_end = ${body.quietEnd} where id = ${id}`;
    if (body.receivingAccounts !== undefined) await app.sql`update accounts set receiving_accounts = ${body.receivingAccounts} where id = ${id}`;
    if (body.webhookUrl !== undefined) {
      await app.sql`
        update accounts set webhook_url = ${body.webhookUrl},
          webhook_secret = case when ${body.webhookUrl}::text is null then null else coalesce(webhook_secret, ${'whsec_' + randomToken(24)}) end
        where id = ${id}`;
    }
    return { ok: true };
  });

  app.post('/api/account/webhook-secret', async (req) => {
    const secret = 'whsec_' + randomToken(24);
    await app.sql`update accounts set webhook_secret = ${secret} where id = ${req.user!.accountId} and webhook_url is not null`;
    return { secret };
  });

  // --- API keys ------------------------------------------------------------------------------

  app.get('/api/keys', async (req) =>
    app.sql`
      select id, name, prefix, last_used_at, revoked_at, created_at from api_keys
      where account_id = ${req.user!.accountId} order by created_at desc`,
  );

  /** The full key is returned only here, once. */
  app.post('/api/keys', async (req, reply) => {
    const { name } = z.object({ name: z.string().trim().min(1).max(60) }).parse(req.body);
    const k = newApiKey();
    const [row] = await app.sql`
      insert into api_keys (account_id, name, prefix, key_hash) values (${req.user!.accountId}, ${name}, ${k.prefix}, ${k.hash})
      returning id, name, prefix, created_at`;
    return reply.code(201).send({ ...row, key: k.key });
  });

  app.delete('/api/keys/:id', async (req) => {
    const { id } = z.object({ id: z.string().uuid() }).parse(req.params);
    const r = await app.sql`
      update api_keys set revoked_at = now() where id = ${id} and account_id = ${req.user!.accountId} and revoked_at is null`;
    if (r.count === 0) throw notFound('API key not found');
    return { ok: true };
  });
}
