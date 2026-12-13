import type { FastifyInstance } from 'fastify';
import { z } from 'zod';
import { requireUser } from '../auth.js';
import { badRequest, notFound } from '../lib/errors.js';
import { renderTemplate } from '../lib/sms.js';
import { type MessageRow, type NewMessage, cancelMessage, enqueue, publicMessage } from '../services/queue.js';

const STATUSES = ['queued', 'assigned', 'sent', 'delivered', 'failed', 'cancelled', 'blocked'] as const;

export default async function messageRoutes(app: FastifyInstance) {
  app.addHook('preHandler', requireUser);

  app.get('/api/messages', async (req) => {
    const q = z
      .object({
        status: z.enum(STATUSES).optional(),
        search: z.string().max(100).optional(),
        page: z.coerce.number().int().min(1).default(1),
      })
      .parse(req.query);
    const like = q.search ? `%${q.search.replace(/[%_]/g, '')}%` : null;
    const rows = await app.sql<(MessageRow & { total: number; contactName: string | null })[]>`
      select m.*, c.name as contact_name, count(*) over()::int as total
      from messages m left join contacts c on c.id = m.contact_id
      where m.account_id = ${req.user!.accountId}
        and (${q.status ?? null}::text is null or m.status = ${q.status ?? null})
        and (${like}::text is null or m.to_phone like ${like} or m.body ilike ${like} or c.name ilike ${like})
      order by m.created_at desc limit 50 offset ${(q.page - 1) * 50}`;
    return { messages: rows.map((m) => ({ ...publicMessage(m), contactName: m.contactName })), total: rows[0]?.total ?? 0 };
  });

  /**
   * Send from the dashboard: to chosen contacts and/or typed numbers, with free text or a template
   * ({name} and contact fields are filled per recipient), now or at a chosen time.
   */
  app.post('/api/messages', async (req, reply) => {
    const body = z
      .object({
        contactIds: z.array(z.string().uuid()).max(5000).default([]),
        numbers: z.array(z.string().max(40)).max(1000).default([]),
        text: z.string().max(2000).optional(),
        templateId: z.string().uuid().optional(),
        sendAt: z.coerce.date().optional(),
      })
      .parse(req.body);
    const accountId = req.user!.accountId;

    let text = body.text;
    if (body.templateId) {
      const [t] = await app.sql<{ body: string }[]>`select body from templates where id = ${body.templateId} and account_id = ${accountId}`;
      if (!t) throw notFound('Template not found');
      text = t.body;
    }
    if (!text?.trim()) throw badRequest('Write a message or choose a template');
    if (body.contactIds.length + body.numbers.length === 0) throw badRequest('Choose at least one recipient');

    const contacts = body.contactIds.length
      ? await app.sql<{ id: string; name: string; phone: string; fields: Record<string, unknown> }[]>`
          select id, name, phone, fields from contacts where account_id = ${accountId} and id in ${app.sql(body.contactIds)}`
      : [];
    const items: NewMessage[] = [
      ...contacts.map((c) => ({ to: c.phone, body: renderTemplate(text!, c), sendAt: body.sendAt, contactId: c.id })),
      ...body.numbers.map((n) => ({ to: n, body: renderTemplate(text!, { phone: n }), sendAt: body.sendAt })),
    ];
    const queued = await enqueue(app.sql, accountId, 'dashboard', items);
    await app.hub.nudgeAccount(accountId);
    return reply.code(201).send({ queued: queued.length, messages: queued.slice(0, 50).map(publicMessage) });
  });

  app.post('/api/messages/:id/cancel', async (req) => {
    const { id } = z.object({ id: z.string().uuid() }).parse(req.params);
    const m = await cancelMessage(app.sql, req.user!.accountId, id);
    if (!m) throw notFound('Message not found or already sent');
    if (m.deviceId) app.hub.cancel(m.deviceId, [m.id]);
    return publicMessage(m);
  });

  /** Replies received on the business's phones. */
  app.get('/api/inbound', async (req) => {
    const q = z.object({ page: z.coerce.number().int().min(1).default(1) }).parse(req.query);
    return app.sql`
      select i.id, i.from_phone, i.body, i.received_at, c.name as contact_name, c.opted_out_at is not null as opted_out
      from inbound i left join contacts c on c.id = i.contact_id
      where i.account_id = ${req.user!.accountId}
      order by i.received_at desc limit 50 offset ${(q.page - 1) * 50}`;
  });

  // --- Templates -----------------------------------------------------------------------------

  const templateBody = z.object({ name: z.string().trim().min(1).max(60), body: z.string().trim().min(1).max(2000) });

  app.get('/api/templates', async (req) =>
    app.sql`select id, name, body, updated_at from templates where account_id = ${req.user!.accountId} order by name`,
  );

  app.post('/api/templates', async (req, reply) => {
    const b = templateBody.parse(req.body);
    const [t] = await app.sql`
      insert into templates (account_id, name, body) values (${req.user!.accountId}, ${b.name}, ${b.body}) returning id, name, body, updated_at`;
    return reply.code(201).send(t);
  });

  app.put('/api/templates/:id', async (req) => {
    const { id } = z.object({ id: z.string().uuid() }).parse(req.params);
    const b = templateBody.parse(req.body);
    const [t] = await app.sql`
      update templates set name = ${b.name}, body = ${b.body}, updated_at = now()
      where id = ${id} and account_id = ${req.user!.accountId} returning id, name, body, updated_at`;
    if (!t) throw notFound('Template not found');
    return t;
  });

  app.delete('/api/templates/:id', async (req) => {
    const { id } = z.object({ id: z.string().uuid() }).parse(req.params);
    const [used] = await app.sql`select 1 from automations where template_id = ${id}`;
    if (used) throw badRequest('This template is used by an automation. Change or delete the automation first.');
    const r = await app.sql`delete from templates where id = ${id} and account_id = ${req.user!.accountId}`;
    if (r.count === 0) throw notFound('Template not found');
    return { ok: true };
  });
}
