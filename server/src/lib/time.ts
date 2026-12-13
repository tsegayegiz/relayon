/** Time helpers in Ethiopian time (Africa/Addis_Ababa, UTC+3, no daylight saving). */

const OFFSET_MS = 3 * 60 * 60 * 1000;

/** Hour of day (0–23) in Addis Ababa. */
export function addisHour(d: Date): number {
  return new Date(d.getTime() + OFFSET_MS).getUTCHours();
}

/** "YYYY-MM-DD" of the Addis Ababa calendar day. */
export function addisDate(d: Date): string {
  return new Date(d.getTime() + OFFSET_MS).toISOString().slice(0, 10);
}

/** Start of the Addis Ababa day containing [d], as a real instant. */
export function addisStartOfDay(d: Date): Date {
  const local = new Date(d.getTime() + OFFSET_MS);
  local.setUTCHours(0, 0, 0, 0);
  return new Date(local.getTime() - OFFSET_MS);
}

/** An instant at [hour]:00 Addis time on the Addis day of [d]. */
export function addisAt(d: Date, hour: number): Date {
  return new Date(addisStartOfDay(d).getTime() + hour * 60 * 60 * 1000);
}

/**
 * Moves a send time out of the quiet hours (e.g. 21→8): a reminder due at 23:00 goes at 08:00 next
 * morning. Handles windows that wrap midnight and windows that don't.
 */
export function outsideQuietHours(at: Date, quietStart: number, quietEnd: number): Date {
  if (quietStart === quietEnd) return at;
  const h = addisHour(at);
  const inQuiet = quietStart < quietEnd ? h >= quietStart && h < quietEnd : h >= quietStart || h < quietEnd;
  if (!inQuiet) return at;
  let end = addisAt(at, quietEnd);
  if (end.getTime() <= at.getTime()) end = new Date(end.getTime() + 24 * 60 * 60 * 1000);
  return end;
}

/** Parses "2026-12-31", "31/12/2026" or "31-12-2026" into "YYYY-MM-DD", or null. */
export function parseDateField(value: unknown): string | null {
  if (typeof value !== 'string') return null;
  const v = value.trim();
  let m = /^(\d{4})-(\d{1,2})-(\d{1,2})$/.exec(v);
  if (m) return `${m[1]}-${m[2]!.padStart(2, '0')}-${m[3]!.padStart(2, '0')}`;
  m = /^(\d{1,2})[/.-](\d{1,2})[/.-](\d{4})$/.exec(v);
  if (m) return `${m[3]}-${m[2]!.padStart(2, '0')}-${m[1]!.padStart(2, '0')}`;
  return null;
}

/** Adds whole days to a "YYYY-MM-DD" string. */
export function addDays(date: string, days: number): string {
  const d = new Date(date + 'T00:00:00Z');
  d.setUTCDate(d.getUTCDate() + days);
  return d.toISOString().slice(0, 10);
}
