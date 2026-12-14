import { buildApp } from './app.js';
import { loadConfig } from './config.js';
import { connect, migrate } from './db.js';
import { runAutomations } from './services/automations.js';

const config = loadConfig();
const sql = connect(config.DATABASE_URL);

const applied = await migrate(sql);
const app = await buildApp(config, sql);
if (applied.length) app.log.info({ applied }, 'database migrated');

/** Background work. Single server instance, so simple timers are enough. */
function every(ms: number, name: string, job: () => Promise<unknown>) {
  const run = () => job().catch((err) => app.log.error({ err }, `${name} failed`));
  const t = setInterval(run, ms);
  t.unref();
}

every(60_000, 'requeue', () => app.hub.requeueStale());
every(20_000, 'payments', () => app.billing.retryWaiting());
every(60_000, 'payment-requests', () => app.payments.expire());
every(5 * 60_000, 'automations', () => runAutomations(sql, app.hub, app.log));
every(6 * 60 * 60_000, 'cleanup', async () => {
  // History older than 90 days is removed; expired sessions and pairing codes too.
  await sql`delete from messages where created_at < now() - interval '90 days'`;
  await sql`delete from inbound where created_at < now() - interval '90 days'`;
  await sql`delete from sessions where expires_at < now()`;
  await sql`delete from pairing_codes where expires_at < now() - interval '1 day'`;
});

const shutdown = async () => {
  await app.close();
  await sql.end({ timeout: 5 });
  process.exit(0);
};
process.on('SIGTERM', shutdown);
process.on('SIGINT', shutdown);

await app.listen({ host: '0.0.0.0', port: config.PORT });
