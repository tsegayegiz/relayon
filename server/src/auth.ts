import type { FastifyReply, FastifyRequest } from 'fastify';
import { sha256 } from './lib/crypto.js';
import { ApiError } from './lib/errors.js';
import type { DeviceRow } from './device/hub.js';

export const SESSION_COOKIE = 'rly_session';
export const SESSION_DAYS = 30;

export interface SessionUser {
  id: string;
  accountId: string;
  email: string;
  role: 'owner' | 'admin';
}

declare module 'fastify' {
  interface FastifyRequest {
    user?: SessionUser;
    apiAccountId?: string;
    device?: DeviceRow;
  }
}

/** Dashboard routes: a valid session cookie is required. */
export async function requireUser(req: FastifyRequest, _reply: FastifyReply) {
  const token = req.cookies[SESSION_COOKIE];
  if (!token) throw new ApiError(401, 'unauthorized', 'Please log in');
  const [u] = await req.server.sql<SessionUser[]>`
    select u.id, u.account_id, u.email, u.role from sessions s join users u on u.id = s.user_id
    where s.token_hash = ${sha256(token)} and s.expires_at > now()`;
  if (!u) throw new ApiError(401, 'unauthorized', 'Your session has ended. Please log in again.');
  req.user = u;
}

/** Platform admin routes (the Relayon owner). */
export async function requireAdmin(req: FastifyRequest, reply: FastifyReply) {
  await requireUser(req, reply);
  if (req.user?.role !== 'admin') throw new ApiError(403, 'forbidden', 'Admins only');
}

/** Public API: `Authorization: Bearer rly_…`. */
export async function requireApiKey(req: FastifyRequest, _reply: FastifyReply) {
  const key = /^Bearer\s+(rly_[\w-]+)$/i.exec(req.headers.authorization ?? '')?.[1];
  if (!key) throw new ApiError(401, 'unauthorized', 'Missing API key. Send "Authorization: Bearer rly_…".');
  const [k] = await req.server.sql<{ id: string; accountId: string }[]>`
    update api_keys set last_used_at = now()
    where key_hash = ${sha256(key)} and revoked_at is null
    returning id, account_id`;
  if (!k) throw new ApiError(401, 'unauthorized', 'Invalid or revoked API key');
  req.apiAccountId = k.accountId;
}

/** Phone routes: the device token issued at pairing. */
export async function deviceFromToken(req: FastifyRequest, token: string | undefined): Promise<DeviceRow> {
  if (!token) throw new ApiError(401, 'unauthorized', 'Missing device token');
  const [d] = await req.server.sql<DeviceRow[]>`
    select id, account_id, name, daily_cap, paused, revoked_at from devices where token_hash = ${sha256(token)}`;
  if (!d || d.revokedAt) throw new ApiError(401, 'device_unlinked', 'This phone was unlinked. Link it again from the dashboard.');
  return d;
}

export function bearer(req: FastifyRequest): string | undefined {
  return /^Bearer\s+(\S+)$/i.exec(req.headers.authorization ?? '')?.[1];
}
