import { createHash, createHmac, randomBytes, timingSafeEqual } from 'node:crypto';

/** URL-safe random token. 32 bytes = 256 bits. */
export function randomToken(bytes = 32): string {
  return randomBytes(bytes).toString('base64url');
}

/** Tokens and API keys are stored only as SHA-256; the plain value is shown once. */
export function sha256(value: string): string {
  return createHash('sha256').update(value).digest('hex');
}

export function hmacSha256(secret: string, body: string): string {
  return createHmac('sha256', secret).update(body).digest('hex');
}

export function safeEqual(a: string, b: string): boolean {
  const x = Buffer.from(a);
  const y = Buffer.from(b);
  return x.length === y.length && timingSafeEqual(x, y);
}

/** API key shown to the business once: "rly_" + 40 random chars. The first 12 chars are kept to recognise it. */
export function newApiKey(): { key: string; prefix: string; hash: string } {
  const key = 'rly_' + randomToken(30);
  return { key, prefix: key.slice(0, 12), hash: sha256(key) };
}

/** Short pairing code typed or scanned on the phone, e.g. "K7Q2-M4XP". No 0/O/1/I to avoid misreading. */
export function pairingCode(): string {
  const alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  const bytes = randomBytes(8);
  let s = '';
  for (let i = 0; i < 8; i++) s += alphabet[bytes[i]! % alphabet.length];
  return s.slice(0, 4) + '-' + s.slice(4);
}
