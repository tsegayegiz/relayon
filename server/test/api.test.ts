import type { FastifyInstance } from 'fastify';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { buildApp } from '../src/app.js';
import { loadConfig } from '../src/config.js';
import { type Sql, connect, migrate } from '../src/db.js';

// Needs a real Postgres (GitHub Actions provides one). Skipped when DATABASE_URL isn't set.
const url = process.env.DATABASE_URL;

describe.skipIf(!url)('gateway flow', () => {
  let app: FastifyInstance;
  let sql: Sql;
  let cookie = '';

  beforeAll(async () => {
    sql = connect(url!);
    await sql`drop schema public cascade`;
    await sql`create schema public`;
    await migrate(sql);
    app = await buildApp(loadConfig({ ...process.env, NODE_ENV: 'test', ADMIN_EMAILS: 'admin@relayon.et' }), sql);
    await app.ready();
  });

  afterAll(async () => {
    await app?.close();
    await sql?.end();
  });

  const call = (method: 'GET' | 'POST' | 'PATCH' | 'DELETE', path: string, body?: unknown, headers: Record<string, string> = {}) =>
    app.inject({ method, url: path, payload: body as never, headers: { cookie, ...headers } });

  it('signs up and logs in', async () => {
    const res = await call('POST', '/api/auth/signup', { businessName: 'Selam Salon', email: 'Owner@Salon.et', password: 'very-secret-1' });
    expect(res.statusCode).toBe(201);
    cookie = String(res.headers['set-cookie']).split(';')[0]!;
    const me = await call('GET', '/api/auth/me');
    expect(me.json().user.email).toBe('owner@salon.et');
    const dup = await call('POST', '/api/auth/signup', { businessName: 'Another', email: 'owner@salon.et', password: 'another-pass' });
    expect(dup.statusCode).toBe(409);
    const bad = await app.inject({ method: 'POST', url: '/api/auth/login', payload: { email: 'owner@salon.et', password: 'wrong-pass' } });
    expect(bad.statusCode).toBe(401);
  });

  let deviceToken = '';
  let apiKey = '';

  it('links a phone with a pairing code', async () => {
    const p = await call('POST', '/api/devices/pairing');
    expect(p.statusCode).toBe(200);
    const { code, qr } = p.json();
    expect(qr).toContain(code);
    const pair = await app.inject({ method: 'POST', url: '/device/v1/pair', payload: { code, name: 'Front desk phone' } });
    expect(pair.statusCode).toBe(200);
    deviceToken = pair.json().token;
    const again = await app.inject({ method: 'POST', url: '/device/v1/pair', payload: { code, name: 'Second' } });
    expect(again.statusCode).toBe(400); // one use only
    const second = await call('POST', '/api/devices/pairing');
    expect(second.statusCode).toBe(402); // trial plan: one phone
  });

  it('sends through the public API and the phone picks it up', async () => {
    const k = await call('POST', '/api/keys', { name: 'Booking system' });
    apiKey = k.json().key;
    expect(apiKey).toMatch(/^rly_/);

    const auth = { authorization: `Bearer ${apiKey}` };
    const send = await app.inject({ method: 'POST', url: '/v1/messages', headers: auth, payload: { to: '0911223344', text: 'Your booking is tomorrow at 10:00', idempotencyKey: 'booking-42' } });
    expect(send.statusCode).toBe(202);
    const msg = send.json().data[0];
    expect(msg.to).toBe('+251911223344');

    const repeat = await app.inject({ method: 'POST', url: '/v1/messages', headers: auth, payload: { to: '0911223344', text: 'Your booking is tomorrow at 10:00', idempotencyKey: 'booking-42' } });
    expect(repeat.json().data[0].id).toBe(msg.id); // same message, not sent twice

    const dev = { authorization: `Bearer ${deviceToken}` };
    const pull = await app.inject({ method: 'POST', url: '/device/v1/events', headers: dev, payload: { events: [{ t: 'hello', appVersion: '1.5.0', battery: 80 }] } });
    const jobs = pull.json().replies[0].jobs;
    // The send time may be moved to 08:00 if the test runs in quiet hours; within 24 h it is still handed over.
    expect(jobs.map((j: { id: string }) => j.id)).toContain(msg.id);

    const report = await app.inject({ method: 'POST', url: '/device/v1/events', headers: dev, payload: { events: [{ t: 'status', eid: 'e1', id: msg.id, status: 'sent' }] } });
    expect(report.json().replies).toEqual([{ t: 'ack', eid: 'e1' }]);
    const status = await app.inject({ method: 'GET', url: `/v1/messages/${msg.id}`, headers: auth });
    expect(status.json().data.status).toBe('sent');
  });

  it('confirms payments by reference and automatically', async () => {
    const dev = { authorization: `Bearer ${deviceToken}` };
    const auth = { authorization: `Bearer ${apiKey}` };
    // Way 2: the shop expects 500 ETB from a telebirr number ending 0217.
    const reqRes = await app.inject({ method: 'POST', url: '/v1/payment-requests', headers: auth, payload: { amount: 500, payerPhone: '0911220217', orderId: 'A-1' } });
    expect(reqRes.statusCode).toBe(201);
    const pr = reqRes.json().data;
    expect(pr.status).toBe('pending');

    // The phone receives the telebirr SMS and uploads it.
    const up = await app.inject({ method: 'POST', url: '/device/v1/events', headers: dev, payload: { events: [
      { t: 'payment', eid: 'p1', bank: 'telebirr', amount: '500.00', payerName: 'Natnael Yirga', payerPhone: '2519****0217', reference: 'DJJ928K0V3', fingerprint: 'fp-telebirr-1' },
    ] } });
    expect(up.json().replies).toEqual([{ t: 'ack', eid: 'p1' }]);
    const after = await app.inject({ method: 'GET', url: `/v1/payment-requests/${pr.id}`, headers: auth });
    expect(after.json().data.status).toBe('paid');
    expect(after.json().data.payment.reference).toBe('DJJ928K0V3');

    // The same payment can't confirm another order.
    const reuse = await app.inject({ method: 'POST', url: '/v1/payments/verify', headers: auth, payload: { reference: 'DJJ928K0V3', orderId: 'B-2' } });
    expect(reuse.json().data.status).toBe('used');
    const same = await app.inject({ method: 'POST', url: '/v1/payments/verify', headers: auth, payload: { reference: 'DJJ928K0V3', orderId: 'A-1' } });
    expect(same.json().data.status).toBe('paid');

    // Way 1: the customer types a reference before the SMS has arrived → pending, then paid.
    const early = await app.inject({ method: 'POST', url: '/v1/payments/verify', headers: auth, payload: { reference: 'FT26163H5W1N', amount: 1000 } });
    expect(early.json().data.status).toBe('pending');
    await app.inject({ method: 'POST', url: '/device/v1/events', headers: dev, payload: { events: [
      { t: 'payment', bank: 'CBE', amount: '1,000.00', payerName: 'Elias Y.', reference: 'FT26163H5W1N', account: '2468', fingerprint: 'fp-cbe-1' },
    ] } });
    const later = await app.inject({ method: 'GET', url: `/v1/payment-requests/${early.json().data.request.id}`, headers: auth });
    expect(later.json().data.status).toBe('paid');

    // Duplicate SMS upload is ignored.
    await app.inject({ method: 'POST', url: '/device/v1/events', headers: dev, payload: { events: [
      { t: 'payment', bank: 'CBE', amount: '1,000.00', reference: 'FT26163H5W1N', fingerprint: 'fp-cbe-1' },
    ] } });
    const list = await app.inject({ method: 'GET', url: '/v1/payments', headers: auth });
    expect(list.json().data).toHaveLength(2);

    // Unique amounts keep two equal orders apart.
    const u1 = (await app.inject({ method: 'POST', url: '/v1/payment-requests', headers: auth, payload: { amount: 300, uniqueAmount: true } })).json().data;
    const u2 = (await app.inject({ method: 'POST', url: '/v1/payment-requests', headers: auth, payload: { amount: 300, uniqueAmount: true } })).json().data;
    expect([u1.amount, u2.amount]).toEqual([300, 301]);
  });

  it('honours STOP replies', async () => {
    const dev = { authorization: `Bearer ${deviceToken}` };
    await app.inject({ method: 'POST', url: '/device/v1/events', headers: dev, payload: { events: [{ t: 'inbound', from: '0911223344', body: 'STOP' }] } });
    const auth = { authorization: `Bearer ${apiKey}` };
    const send = await app.inject({ method: 'POST', url: '/v1/messages', headers: auth, payload: { to: '+251911223344', text: 'Promo' } });
    expect(send.json().data[0].status).toBe('blocked');
  });

  it('enforces the monthly quota', async () => {
    const auth = { authorization: `Bearer ${apiKey}` };
    const many = Array.from({ length: 100 }, (_, i) => `09110000${String(i).padStart(2, '0')}`);
    const res = await app.inject({ method: 'POST', url: '/v1/messages', headers: auth, payload: { to: many, text: 'Hello' } });
    expect(res.statusCode).toBe(402);
    expect(res.json().error.code).toBe('quota_exceeded');
  });

  it('rejects bad keys and unlinked phones', async () => {
    const res = await app.inject({ method: 'GET', url: '/v1/account', headers: { authorization: 'Bearer rly_nope' } });
    expect(res.statusCode).toBe(401);
    const devices = (await call('GET', '/api/devices')).json();
    await call('DELETE', `/api/devices/${devices[0].id}`);
    const after = await app.inject({ method: 'POST', url: '/device/v1/events', headers: { authorization: `Bearer ${deviceToken}` }, payload: { events: [{ t: 'pull' }] } });
    expect(after.statusCode).toBe(401);
  });

  it('keeps accounts apart and protects admin pages', async () => {
    const other = await app.inject({ method: 'POST', url: '/api/auth/signup', payload: { businessName: 'Other Shop', email: 'other@shop.et', password: 'other-secret-1' } });
    const otherCookie = String(other.headers['set-cookie']).split(';')[0]!;
    const list = await app.inject({ method: 'GET', url: '/api/messages', headers: { cookie: otherCookie } });
    expect(list.json().total).toBe(0);
    const admin = await app.inject({ method: 'GET', url: '/api/admin/accounts', headers: { cookie: otherCookie } });
    expect(admin.statusCode).toBe(403);
  });
});
