/** Tiny fetch wrapper for the dashboard API. Errors carry the server's friendly message. */

export class ApiError extends Error {
  constructor(
    public status: number,
    public code: string,
    message: string,
  ) {
    super(message);
  }
}

export async function api<T = unknown>(method: string, path: string, body?: unknown): Promise<T> {
  const res = await fetch(path, {
    method,
    credentials: 'same-origin',
    headers: body !== undefined ? { 'content-type': 'application/json' } : undefined,
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    const err = (data as { error?: { code?: string; message?: string } }).error;
    if (res.status === 401 && !path.startsWith('/api/auth/')) window.dispatchEvent(new Event('relayon:logout'));
    throw new ApiError(res.status, err?.code ?? 'error', err?.message ?? 'Something went wrong. Please try again.');
  }
  return data as T;
}

export const get = <T>(path: string) => api<T>('GET', path);
export const post = <T>(path: string, body?: unknown) => api<T>('POST', path, body ?? {});
export const patch = <T>(path: string, body: unknown) => api<T>('PATCH', path, body);
export const put = <T>(path: string, body: unknown) => api<T>('PUT', path, body);
export const del = <T>(path: string) => api<T>('DELETE', path);

// ---- Shared types -------------------------------------------------------------------------------

export interface User { id: string; accountId: string; email: string; role: 'owner' | 'admin' }

export interface Message {
  id: string; to: string; text: string; segments: number; status: string; error: string | null; source: string;
  sendAt: string; createdAt: string; sentAt: string | null; deliveredAt: string | null; contactName?: string | null;
}

export interface Contact { id: string; name: string; phone: string; fields: Record<string, string | number | null>; optedOutAt: string | null; createdAt: string }
export interface Template { id: string; name: string; body: string; updatedAt: string }

export interface Device {
  id: string; name: string; model: string | null; appVersion: string | null; battery: number | null; dailyCap: number;
  paused: boolean; lastSeenAt: string | null; online: boolean; sentToday: number; createdAt: string;
}

export interface Plan { name: string; monthlyQuota: number; priceEtb: number; devices: number }

export interface AccountInfo {
  account: { id: string; name: string; plan: string; status: string; monthlyQuota: number; planExpiresAt: string | null; quietStart: number; quietEnd: number; webhookUrl: string | null; webhookSecret: string | null; receivingAccounts: string[] };
  plan: Plan | null;
  plans: Record<string, Plan>;
  usage: { usedThisMonth: number; today: number; month: number; delivered: number; failed: number };
}

// ---- Formatting ---------------------------------------------------------------------------------

const dtf = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit', timeZone: 'Africa/Addis_Ababa' });
export const when = (iso: string | null | undefined) => (iso ? dtf.format(new Date(iso)) : '—');

export function ago(iso: string | null | undefined): string {
  if (!iso) return 'never';
  const s = (Date.now() - new Date(iso).getTime()) / 1000;
  if (s < 60) return 'just now';
  if (s < 3600) return `${Math.floor(s / 60)} min ago`;
  if (s < 86400) return `${Math.floor(s / 3600)} h ago`;
  return `${Math.floor(s / 86400)} d ago`;
}

export const nf = new Intl.NumberFormat('en-US');

/** Same rule as the server: GSM text 160/153 per SMS, anything else (Amharic, emoji) 70/67. */
export function segments(text: string): { parts: number; unicode: boolean } {
  const gsm = /^[\n\r @£$¥èéùìòÇØøÅåΔ_ΦΓΛΩΠΨΣΘΞÆæßÉ!"#¤%&'()*+,\-./0-9:;<=>?¡A-ZÄÖÑÜ§¿a-zäöñüà^{}\\[~\]|€]*$/.test(text);
  const ext = (text.match(/[\^{}\\[~\]|€]/g) ?? []).length;
  const len = gsm ? text.length + ext : [...text].length;
  if (len === 0) return { parts: 0, unicode: !gsm };
  if (gsm) return { parts: len <= 160 ? 1 : Math.ceil(len / 153), unicode: false };
  return { parts: len <= 70 ? 1 : Math.ceil(len / 67), unicode: true };
}
