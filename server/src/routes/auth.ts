import { hash, verify } from '@node-rs/argon2';
import type { FastifyInstance } from 'fastify';
import { z } from 'zod';
import { SESSION_COOKIE, SESSION_DAYS, requireUser } from '../auth.js';
import { randomToken, sha256 } from '../lib/crypto.js';
import { ApiError } from '../lib/errors.js';

const credentials = z.object({
  email: z.string().trim().toLowerCase().email().max(200),
  password: z.string().min(8, 'Password must be at least 8 characters').max(200),
});

const signupBody = credentials.extend({
  businessName: z.string().trim().min(2).max(100),
});

// Same cost for unknown emails, so response time doesn't reveal which emails have accounts.
const DUMMY_HASH = await hash('relayon-timing-guard');

export default async function authRoutes(app: FastifyInstance) {
  const limited = { config: { rateLimit: { max: 10, timeWindow: '15 minutes' } } };

  async function startSession(reply: import('fastify').FastifyReply, userId: string) {
    const token = randomToken();
    await app.sql`
      insert into sessions (token_hash, user_id, expires_at)
      values (${sha256(token)}, ${userId}, now() + ${SESSION_DAYS + ' days'}::interval)`;
    reply.setCookie(SESSION_COOKIE, token, {
      path: '/',
      httpOnly: true,
      sameSite: 'lax',
      secure: app.config.production,
      maxAge: SESSION_DAYS * 24 * 60 * 60,
    });
  }

  app.post('/api/auth/signup', limited, async (req, reply) => {
    const body = signupBody.parse(req.body);
    const role = app.config.adminEmails.has(body.email) ? 'admin' : 'owner';
    const passwordHash = await hash(body.password);
    const user = await app.sql.begin(async (tx) => {
      const [exists] = await tx`select 1 from users where email = ${body.email}`;
      if (exists) throw new ApiError(409, 'email_taken', 'An account with this email already exists. Log in instead.');
      const [acct] = await tx<{ id: string }[]>`insert into accounts (name) values (${body.businessName}) returning id`;
      const [u] = await tx<{ id: string; accountId: string; email: string; role: string }[]>`
        insert into users (account_id, email, password_hash, role) values (${acct!.id}, ${body.email}, ${passwordHash}, ${role})
        returning id, account_id, email, role`;
      return u!;
    });
    await startSession(reply, user.id);
    return reply.code(201).send({ user });
  });

  app.post('/api/auth/login', limited, async (req, reply) => {
    const body = credentials.parse(req.body);
    const [u] = await app.sql<{ id: string; accountId: string; email: string; role: string; passwordHash: string }[]>`
      select id, account_id, email, role, password_hash from users where email = ${body.email}`;
    const ok = await verify(u?.passwordHash ?? DUMMY_HASH, body.password);
    if (!u || !ok) throw new ApiError(401, 'invalid_login', 'Wrong email or password');
    if (u.role !== 'admin' && app.config.adminEmails.has(u.email)) {
      await app.sql`update users set role = 'admin' where id = ${u.id}`;
      u.role = 'admin';
    }
    await startSession(reply, u.id);
    return { user: { id: u.id, accountId: u.accountId, email: u.email, role: u.role } };
  });

  app.post('/api/auth/logout', async (req, reply) => {
    const token = req.cookies[SESSION_COOKIE];
    if (token) await app.sql`delete from sessions where token_hash = ${sha256(token)}`;
    reply.clearCookie(SESSION_COOKIE, { path: '/' });
    return { ok: true };
  });

  app.get('/api/auth/me', { preHandler: requireUser }, async (req) => ({ user: req.user }));

  app.post('/api/auth/password', { preHandler: requireUser, ...limited }, async (req) => {
    const body = z.object({ current: z.string(), next: z.string().min(8).max(200) }).parse(req.body);
    const [u] = await app.sql<{ passwordHash: string }[]>`select password_hash from users where id = ${req.user!.id}`;
    if (!u || !(await verify(u.passwordHash, body.current))) throw new ApiError(400, 'wrong_password', 'Current password is wrong');
    await app.sql`update users set password_hash = ${await hash(body.next)} where id = ${req.user!.id}`;
    // Sign out every other session.
    const token = req.cookies[SESSION_COOKIE]!;
    await app.sql`delete from sessions where user_id = ${req.user!.id} and token_hash <> ${sha256(token)}`;
    return { ok: true };
  });
}
