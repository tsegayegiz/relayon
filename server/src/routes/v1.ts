import type { FastifyInstance } from 'fastify';
import { z } from 'zod';
import { requireApiKey } from '../auth.js';
import { badRequest, notFound } from '../lib/errors.js';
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

  app.get('/v1/account', async (req) => {
    const [a] = await app.sql<{ name: string; plan: string; status: string; monthlyQuota: number; planExpiresAt: Date | null }[]>`
      select name, plan, status, monthly_quota, plan_expires_at from accounts where id = ${req.apiAccountId!}`;
    return { data: { ...a, usedThisMonth: await usedThisMonth(app.sql, req.apiAccountId!) } };
  });
}
