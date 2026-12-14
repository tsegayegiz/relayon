import type { Sql } from '../db.js';
import { hmacSha256 } from '../lib/crypto.js';

export type WebhookEvent = 'message.status' | 'message.received' | 'payment.received' | 'payment.confirmed' | 'payment.expired';

/**
 * Tells the business's own system about status changes and replies. The body is signed with the
 * account's webhook secret: header `X-Relayon-Signature: sha256=<hex HMAC of the raw body>`.
 * Best effort with three tries; the dashboard and API stay the source of truth.
 */
export async function sendWebhook(sql: Sql, accountId: string, event: WebhookEvent, data: unknown): Promise<void> {
  const [acct] = await sql<{ webhookUrl: string | null; webhookSecret: string | null }[]>`
    select webhook_url, webhook_secret from accounts where id = ${accountId}`;
  if (!acct?.webhookUrl || !acct.webhookSecret) return;
  const body = JSON.stringify({ event, data, sentAt: new Date().toISOString() });
  const signature = 'sha256=' + hmacSha256(acct.webhookSecret, body);

  for (let attempt = 0; attempt < 3; attempt++) {
    try {
      const res = await fetch(acct.webhookUrl, {
        method: 'POST',
        headers: { 'content-type': 'application/json', 'x-relayon-signature': signature, 'user-agent': 'Relayon-Webhook/1' },
        body,
        signal: AbortSignal.timeout(10_000),
      });
      if (res.ok) return;
    } catch {
      // retry below
    }
    await new Promise((r) => setTimeout(r, (attempt + 1) * 5_000));
  }
}
