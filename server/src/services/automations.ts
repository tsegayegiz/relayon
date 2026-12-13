import type { FastifyBaseLogger } from 'fastify';
import type { Sql } from '../db.js';
import { renderTemplate } from '../lib/sms.js';
import { addDays, addisAt, addisDate, addisHour, parseDateField } from '../lib/time.js';
import type { DeviceHub } from '../device/hub.js';
import { enqueue } from './queue.js';

interface AutomationRow {
  id: string;
  accountId: string;
  templateId: string;
  dateField: string;
  offsetDays: number;
  sendHour: number;
  lastRunOn: string | null;
}

/**
 * Date-based reminders, e.g. "3 days before {expiry_date}". Runs every few minutes; each automation
 * fires once per day at its hour, for every contact whose date matches. The idempotency key
 * (automation + contact + date) guarantees nobody gets the same reminder twice.
 */
export async function runAutomations(sql: Sql, hub: DeviceHub, log: FastifyBaseLogger, now = new Date()) {
  const today = addisDate(now);
  const due = await sql<AutomationRow[]>`
    select a.id, a.account_id, a.template_id, a.date_field, a.offset_days, a.send_hour, a.last_run_on::text
    from automations a join accounts acc on acc.id = a.account_id
    where a.enabled and acc.status = 'active' and (a.last_run_on is null or a.last_run_on < ${today}::date)`;

  for (const a of due) {
    if (addisHour(now) < a.sendHour) continue;
    const [t] = await sql<{ body: string }[]>`select body from templates where id = ${a.templateId}`;
    if (!t) continue;
    // A reminder "3 days before" the date fires today for contacts whose date is today + 3.
    const target = addDays(today, -a.offsetDays);
    const contacts = await sql<{ id: string; name: string; phone: string; fields: Record<string, unknown> }[]>`
      select id, name, phone, fields from contacts
      where account_id = ${a.accountId} and opted_out_at is null and fields ? ${a.dateField}`;
    const matching = contacts.filter((c) => parseDateField(c.fields[a.dateField]) === target);
    try {
      if (matching.length) {
        await enqueue(
          sql,
          a.accountId,
          'automation',
          matching.map((c) => ({
            to: c.phone,
            body: renderTemplate(t.body, c),
            sendAt: addisAt(now, a.sendHour),
            contactId: c.id,
            automationId: a.id,
            idempotencyKey: `auto:${a.id}:${c.id}:${today}`,
          })),
        );
        await hub.nudgeAccount(a.accountId);
      }
      await sql`update automations set last_run_on = ${today}::date where id = ${a.id}`;
      if (matching.length) log.info({ automation: a.id, sent: matching.length }, 'automation ran');
    } catch (err) {
      // Quota or plan problems: try again on the next run, and the dashboard shows the account state.
      log.warn({ automation: a.id, err: (err as Error).message }, 'automation skipped');
    }
  }
}
