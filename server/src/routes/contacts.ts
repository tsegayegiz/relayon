import type { FastifyInstance } from 'fastify';
import { z } from 'zod';
import { requireUser } from '../auth.js';
import { badRequest, notFound } from '../lib/errors.js';
import { normalizePhone } from '../lib/sms.js';

const fieldsSchema = z.record(z.string().regex(/^[a-zA-Z0-9_]{1,40}$/), z.union([z.string().max(200), z.number(), z.null()]));

export default async function contactRoutes(app: FastifyInstance) {
  app.addHook('preHandler', requireUser);

  app.get('/api/contacts', async (req) => {
    const q = z
      .object({ search: z.string().max(100).optional(), page: z.coerce.number().int().min(1).default(1), optedOut: z.enum(['true', 'false']).optional() })
      .parse(req.query);
    const like = q.search ? `%${q.search.replace(/[%_]/g, '')}%` : null;
    const rows = await app.sql`
      select id, name, phone, fields, opted_out_at, created_at, count(*) over()::int as total from contacts
      where account_id = ${req.user!.accountId}
        and (${like}::text is null or name ilike ${like} or phone like ${like})
        and (${q.optedOut ?? null}::text is null or (opted_out_at is not null) = ${q.optedOut === 'true'})
      order by created_at desc limit 50 offset ${(q.page - 1) * 50}`;
    return { contacts: rows.map(({ total: _t, ...c }) => c), total: rows[0]?.total ?? 0 };
  });

  /** All field names used by this account's contacts (for templates and automations). */
  app.get('/api/contacts/fields', async (req) => {
    const rows = await app.sql<{ key: string }[]>`
      select distinct jsonb_object_keys(fields) as key from contacts where account_id = ${req.user!.accountId} order by 1`;
    return rows.map((r) => r.key);
  });

  app.post('/api/contacts', async (req, reply) => {
    const body = z.object({ name: z.string().trim().max(100).default(''), phone: z.string(), fields: fieldsSchema.default({}) }).parse(req.body);
    const phone = normalizePhone(body.phone);
    if (!phone) throw badRequest('Invalid phone number');
    const [c] = await app.sql`
      insert into contacts (account_id, name, phone, fields) values (${req.user!.accountId}, ${body.name}, ${phone}, ${app.sql.json(body.fields)})
      on conflict (account_id, phone) do update set name = excluded.name, fields = contacts.fields || excluded.fields
      returning id, name, phone, fields, opted_out_at, created_at`;
    return reply.code(201).send(c);
  });

  /**
   * Bulk import from Excel/CSV (the dashboard reads the file in the browser and sends rows).
   * Existing numbers are updated, not duplicated. Bad numbers are reported back.
   */
  app.post('/api/contacts/import', { bodyLimit: 5 * 1024 * 1024 }, async (req) => {
    const { rows } = z
      .object({ rows: z.array(z.object({ name: z.string().max(100).optional(), phone: z.string().max(40), fields: fieldsSchema.optional() })).max(10_000) })
      .parse(req.body);
    const valid: { account_id: string; name: string; phone: string; fields: ReturnType<typeof app.sql.json> }[] = [];
    const invalid: string[] = [];
    const seen = new Set<string>();
    for (const r of rows) {
      const phone = normalizePhone(r.phone);
      if (!phone) {
        invalid.push(r.phone);
        continue;
      }
      if (seen.has(phone)) continue;
      seen.add(phone);
      valid.push({ account_id: req.user!.accountId, name: (r.name ?? '').trim(), phone, fields: app.sql.json((r.fields ?? {}) as never) });
    }
    let imported = 0;
    for (let i = 0; i < valid.length; i += 500) {
      const chunk = valid.slice(i, i + 500);
      const res = await app.sql`
        insert into contacts ${app.sql(chunk)}
        on conflict (account_id, phone) do update set name = case when excluded.name = '' then contacts.name else excluded.name end,
          fields = contacts.fields || excluded.fields`;
      imported += res.count;
    }
    return { imported, invalid: invalid.slice(0, 50), invalidCount: invalid.length };
  });

  app.patch('/api/contacts/:id', async (req) => {
    const { id } = z.object({ id: z.string().uuid() }).parse(req.params);
    const body = z
      .object({ name: z.string().trim().max(100).optional(), fields: fieldsSchema.optional(), optedOut: z.boolean().optional() })
      .parse(req.body);
    const [c] = await app.sql`
      update contacts set
        name = coalesce(${body.name ?? null}, name),
        fields = case when ${body.fields ? app.sql.json(body.fields) : null}::jsonb is null then fields else ${body.fields ? app.sql.json(body.fields) : null}::jsonb end,
        opted_out_at = case when ${body.optedOut ?? null}::boolean is null then opted_out_at
                            when ${body.optedOut ?? null}::boolean then coalesce(opted_out_at, now()) else null end
      where id = ${id} and account_id = ${req.user!.accountId}
      returning id, name, phone, fields, opted_out_at, created_at`;
    if (!c) throw notFound('Contact not found');
    return c;
  });

  app.delete('/api/contacts/:id', async (req) => {
    const { id } = z.object({ id: z.string().uuid() }).parse(req.params);
    const r = await app.sql`delete from contacts where id = ${id} and account_id = ${req.user!.accountId}`;
    if (r.count === 0) throw notFound('Contact not found');
    return { ok: true };
  });
}
