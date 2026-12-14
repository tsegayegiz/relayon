import { existsSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import cookie from '@fastify/cookie';
import helmet from '@fastify/helmet';
import rateLimit from '@fastify/rate-limit';
import fastifyStatic from '@fastify/static';
import websocket from '@fastify/websocket';
import Fastify, { type FastifyInstance } from 'fastify';
import { ZodError } from 'zod';
import type { Config } from './config.js';
import type { Sql } from './db.js';
import { DeviceHub } from './device/hub.js';
import deviceRoutes from './device/routes.js';
import { ApiError } from './lib/errors.js';
import accountRoutes from './routes/account.js';
import billingRoutes from './routes/billing.js';
import { Billing } from './services/billing.js';
import { Payments } from './services/payments.js';
import paymentRoutes from './routes/payments.js';
import adminRoutes from './routes/admin.js';
import authRoutes from './routes/auth.js';
import automationRoutes from './routes/automations.js';
import contactRoutes from './routes/contacts.js';
import dashboardDeviceRoutes from './routes/devices.js';
import messageRoutes from './routes/messages.js';
import v1Routes from './routes/v1.js';

declare module 'fastify' {
  interface FastifyInstance {
    sql: Sql;
    hub: DeviceHub;
    billing: Billing;
    payments: Payments;
    config: Config;
  }
}

/** The built dashboard (web/dist), copied next to the server in the Docker image. */
const WEB_DIR = fileURLToPath(new URL('../public/', import.meta.url));

export async function buildApp(config: Config, sql: Sql): Promise<FastifyInstance> {
  const app = Fastify({
    logger: config.production ? { level: 'info' } : { level: 'info', transport: { target: 'pino-pretty' } },
    trustProxy: true, // behind Traefik / Cloudflare
    bodyLimit: 1024 * 1024,
  });

  app.decorate('sql', sql);
  app.decorate('config', config);
  app.decorate('payments', new Payments(sql));
  app.decorate('hub', new DeviceHub(sql, app.log, app.payments));
  app.decorate('billing', new Billing(sql, config, app.log));

  await app.register(helmet, {
    contentSecurityPolicy: {
      directives: {
        defaultSrc: ["'self'"],
        imgSrc: ["'self'", 'data:'],
        styleSrc: ["'self'", "'unsafe-inline'"],
        connectSrc: ["'self'"],
        fontSrc: ["'self'", 'data:'],
      },
    },
  });
  await app.register(cookie);
  await app.register(rateLimit, { global: false });
  await app.register(websocket, { options: { maxPayload: 256 * 1024 } });

  app.setErrorHandler((err, req, reply) => {
    if (err instanceof ApiError) return reply.code(err.status).send({ error: { code: err.code, message: err.message } });
    if (err instanceof ZodError) {
      const first = err.issues[0];
      const where = first?.path.length ? `${first.path.join('.')}: ` : '';
      return reply.code(400).send({ error: { code: 'invalid_input', message: where + (first?.message ?? 'Invalid input') } });
    }
    const e = err as Error & { statusCode?: number };
    const status = e.statusCode ?? 500;
    if (status >= 500) req.log.error(e);
    return reply.code(status).send({ error: { code: status === 429 ? 'rate_limited' : 'error', message: status >= 500 ? 'Something went wrong' : e.message } });
  });

  app.get('/health', async () => {
    await sql`select 1`;
    return { ok: true };
  });

  await app.register(authRoutes);
  await app.register(accountRoutes);
  await app.register(dashboardDeviceRoutes);
  await app.register(contactRoutes);
  await app.register(messageRoutes);
  await app.register(automationRoutes);
  await app.register(billingRoutes);
  await app.register(paymentRoutes);
  await app.register(adminRoutes);
  await app.register(v1Routes);
  await app.register(deviceRoutes);

  // Dashboard (single-page app): files from public/, and index.html for its client-side routes.
  if (existsSync(WEB_DIR)) {
    await app.register(fastifyStatic, { root: WEB_DIR, wildcard: false });
    app.setNotFoundHandler((req, reply) => {
      if (req.method === 'GET' && !/^\/(api|v1|device)\//.test(req.url)) return reply.sendFile('index.html');
      return reply.code(404).send({ error: { code: 'not_found', message: 'Not found' } });
    });
  }

  return app;
}
