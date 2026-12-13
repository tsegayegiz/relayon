/** Phone numbers and SMS text rules shared by the API, dashboard and automations. */

/**
 * Accepts 09…, 07…, 9…, 2519…, +2519… (Ethiopia) or any +international number and returns E.164
 * (+251911223344). Returns null when the input can't be a phone number.
 */
export function normalizePhone(input: string): string | null {
  const d = input.replace(/[^\d+]/g, '');
  if (/^0[79]\d{8}$/.test(d)) return '+251' + d.slice(1);
  if (/^[79]\d{8}$/.test(d)) return '+251' + d;
  if (/^251[79]\d{8}$/.test(d)) return '+' + d;
  if (/^\+\d{8,15}$/.test(d)) return d;
  return null;
}

// GSM 03.38 basic set plus the extension table (which costs two characters each).
const GSM_BASIC =
  '@£$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞÆæßÉ !"#¤%&\'()*+,-./0123456789:;<=>?¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§¿abcdefghijklmnopqrstuvwxyzäöñüà';
const GSM_EXT = '^{}\\[~]|€\f';

/** How many SMS parts a text costs. Any non-GSM character (Amharic, emoji) switches to 70-character parts. */
export function smsSegments(text: string): number {
  let gsmLength = 0;
  let unicode = false;
  for (const ch of text) {
    if (GSM_BASIC.includes(ch)) gsmLength += 1;
    else if (GSM_EXT.includes(ch)) gsmLength += 2;
    else {
      unicode = true;
      break;
    }
  }
  if (unicode) {
    const length = [...text].length;
    return length <= 70 ? 1 : Math.ceil(length / 67);
  }
  return gsmLength <= 160 ? 1 : Math.ceil(gsmLength / 153);
}

/** "Reply STOP" style opt-out words, in English and Amharic. */
export function isOptOut(body: string): boolean {
  return /^\s*(stop|stopall|unsubscribe|cancel|end|quit|አቁም|አቁሙ|ይቁም)\s*[.!]*\s*$/i.test(body);
}

/** Fills {name}, {phone} and any contact field like {expiry_date}. Unknown placeholders are left visible. */
export function renderTemplate(body: string, contact: { name?: string | null; phone: string; fields?: Record<string, unknown> }): string {
  return body.replace(/\{([a-zA-Z0-9_]+)\}/g, (whole, key: string) => {
    if (key === 'name') return contact.name ?? '';
    if (key === 'phone') return contact.phone;
    const v = contact.fields?.[key];
    return v === undefined || v === null ? whole : String(v);
  });
}
