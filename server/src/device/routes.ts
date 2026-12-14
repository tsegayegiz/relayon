import type { FastifyInstance } from 'fastify';
import { z } from 'zod';
import { bearer, deviceFromToken } from '../auth.js';
import { randomToken, sha256 } from '../lib/crypto.js';
import { ApiError } from '../lib/errors.js';
import type { DeviceEvent } from './hub.js';

const eventSchema = z.discriminatedUnion('t', [
  z.object({ t: z.literal('hello'), appVersion: z.string().max(30).optional(), sims: z.unknown().optional(), battery: z.number().int().min(0).max(100).optional(), model: z.string().max(80).optional() }),
  z.object({ t: z.literal('pull') }),
  z.object({ t: z.literal('ping') }),
  z.object({ t: z.literal('status'), eid: z.string().max(40).optional(), id: z.string().uuid(), status: z.enum(['sent', 'failed', 'delivered']), error: z.string().max(300).optional(), at: z.string().datetime().optional() }),
  z.object({
    t: z.literal('payment'), eid: z.string().max(40).optional(), bank: z.string().min(1).max(60), amount: z.string().max(20),
    payerName: z.string().max(80).optional(), payerPhone: z.string().max(20).optional(), reference: z.string().max(40).optional(),
    account: z.string().max(8).optional(), at: z.string().datetime().optional(), fingerprint: z.string().min(8).max(80), test: z.boolean().optional(),
  }),
  z.object({ t: z.literal('inbound'), eid: z.string().max(40).optional(), from: z.string().min(1).max(40), body: z.string().max(2000), at: z.string().datetime().optional() }),
]);

/** Endpoints used by the Relayon app in "SMS gateway" mode. */
export default async function deviceRoutes(app: FastifyInstance) {
  /** Exchange a pairing code (from the dashboard QR) for this phone's own long-lived token. */
  app.post('/device/v1/pair', { config: { rateLimit: { max: 10, timeWindow: '10 minutes' } } }, async (req) => {
    const b = z
      .object({ code: z.string().trim().toUpperCase().regex(/^[A-Z0-9]{4}-?[A-Z0-9]{4}$/), name: z.string().trim().min(1).max(60), model: z.string().max(80).optional() })
      .parse(req.body);
    const code = b.code.includes('-') ? b.code : b.code.slice(0, 4) + '-' + b.code.slice(4);
    const token = 'dev_' + randomToken();
    const device = await app.sql.begin(async (tx) => {
      const [p] = await tx<{ accountId: string }[]>`
        update pairing_codes set used_at = now()
        where code_hash = ${sha256(code)} and used_at is null and expires_at > now()
        returning account_id`;
      if (!p) throw new ApiError(400, 'invalid_code', 'This code is wrong or expired. Make a new one in the dashboard.');
      const [d] = await tx<{ id: string; name: string; accountId: string }[]>`
        insert into devices (account_id, name, model, token_hash) values (${p.accountId}, ${b.name}, ${b.model ?? null}, ${sha256(token)})
        returning id, name, account_id`;
      return d!;
    });
    const [acct] = await app.sql<{ name: string }[]>`select name from accounts where id = ${device.accountId}`;
    return { deviceId: device.id, token, account: acct?.name ?? '' };
  });

  /**
   * Live connection: the server pushes {t:"jobs"} as soon as messages are queued; the phone reports
   * {t:"status"} and {t:"inbound"}. Authenticated with `Authorization: Bearer dev_…`.
   */
  app.get('/device/v1/ws', { websocket: true }, async (socket, req) => {
    let device;
    try {
      device = await deviceFromToken(req, bearer(req));
    } catch (err) {
      socket.close(4401, (err as Error).message.slice(0, 120));
      return;
    }
    app.hub.attach(device.id, socket);
    socket.on('message', async (raw) => {
      try {
        const ev = eventSchema.parse(JSON.parse(raw.toString())) as DeviceEvent;
        // Reload so pause / cap changes apply immediately.
        const fresh = await deviceFromToken(req, bearer(req));
        const reply = await app.hub.handle(fresh, ev);
        if (reply) socket.send(JSON.stringify(reply));
      } catch (err) {
        if (err instanceof ApiError && err.status === 401) socket.close(4401, err.message.slice(0, 120));
        else socket.send(JSON.stringify({ t: 'error', message: 'Bad event' }));
      }
    });
  });

  /** Fallback for when a live connection isn't possible: the app posts events and gets replies back. */
  app.post('/device/v1/events', async (req) => {
    const device = await deviceFromToken(req, bearer(req));
    const { events } = z.object({ events: z.array(eventSchema).max(200) }).parse(req.body);
    const replies: unknown[] = [];
    for (const ev of events) {
      const r = await app.hub.handle(device, ev as DeviceEvent);
      if (r) replies.push(r);
    }
    return { replies };
  });
}
