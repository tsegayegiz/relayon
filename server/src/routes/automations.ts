import type { FastifyInstance } from 'fastify';
import { z } from 'zod';
import { requireUser } from '../auth.js';
import { notFound } from '../lib/errors.js';
import { addDays, addisDate, parseDateField } from '../lib/time.js';

const body = z.object({
  name: z.string().trim().min(1).max(80),
  templateId: z.string().uuid(),
  dateField: z.string().regex(/^[a-zA-Z0-9_]{1,40}$/),
  offsetDays: z.number().int().min(-365).max(365),
  sendHour: z.number().int().min(6).max(20),
  enabled: z.boolean().default(true),
});

export default async function automationRoutes(app: FastifyInstance) {
  app.addHook('preHandler', requireUser);

  app.get('/api/automations', async (req) =>
    app.sql`
      select a.id, a.name, a.template_id, t.name as template_name, a.date_field, a.offset_days, a.send_hour, a.enabled, a.last_run_on, a.created_at,
        (select count(*)::int from messages m where m.automation_id = a.id) as sent_total
      from automations a join templates t on t.id = a.template_id
      where a.account_id = ${req.user!.accountId} order by a.created_at`,
  );

  app.post('/api/automations', async (req, reply) => {
    const b = body.parse(req.body);
    const [t] = await app.sql`select 1 from templates where id = ${b.templateId} and account_id = ${req.user!.accountId}`;
    if (!t) throw notFound('Template not found');
    const [a] = await app.sql`
      insert into automations (account_id, name, template_id, date_field, offset_days, send_hour, enabled)
      values (${req.user!.accountId}, ${b.name}, ${b.templateId}, ${b.dateField}, ${b.offsetDays}, ${b.sendHour}, ${b.enabled})
      returning *`;
    return reply.code(201).send(a);
  });

  app.put('/api/automations/:id', async (req) => {
    const { id } = z.object({ id: z.string().uuid() }).parse(req.params);
    const b = body.parse(req.body);
    const [a] = await app.sql`
      update automations set name = ${b.name}, template_id = ${b.templateId}, date_field = ${b.dateField},
        offset_days = ${b.offsetDays}, send_hour = ${b.sendHour}, enabled = ${b.enabled}
      where id = ${id} and account_id = ${req.user!.accountId} returning *`;
    if (!a) throw notFound('Automation not found');
    return a;
  });

  app.delete('/api/automations/:id', async (req) => {
    const { id } = z.object({ id: z.string().uuid() }).parse(req.params);
    const r = await app.sql`delete from automations where id = ${id} and account_id = ${req.user!.accountId}`;
    if (r.count === 0) throw notFound('Automation not found');
    return { ok: true };
  });

  /** Who would get this reminder in the next 30 days (so the owner can check before switching it on). */
  app.post('/api/automations/preview', async (req) => {
    const b = body.pick({ dateField: true, offsetDays: true }).parse(req.body);
    const contacts = await app.sql<{ name: string; phone: string; fields: Record<string, unknown> }[]>`
      select name, phone, fields from contacts
      where account_id = ${req.user!.accountId} and opted_out_at is null and fields ? ${b.dateField}`;
    const today = addisDate(new Date());
    const upcoming = contacts
      .map((c) => {
        const date = parseDateField(c.fields[b.dateField]);
        return date ? { name: c.name, phone: c.phone, date, sendOn: addDays(date, b.offsetDays) } : null;
      })
      .filter((x): x is NonNullable<typeof x> => !!x && x.sendOn >= today && x.sendOn <= addDays(today, 30))
      .sort((x, y) => x.sendOn.localeCompare(y.sendOn));
    return { count: upcoming.length, upcoming: upcoming.slice(0, 50), unreadable: contacts.filter((c) => !parseDateField(c.fields[b.dateField])).length };
  });
}
