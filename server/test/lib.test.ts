import { describe, expect, it } from 'vitest';
import { isOptOut, normalizePhone, renderTemplate, smsSegments } from '../src/lib/sms.js';
import { addDays, addisHour, outsideQuietHours, parseDateField } from '../src/lib/time.js';

describe('phone numbers', () => {
  it('normalises Ethiopian formats to E.164', () => {
    expect(normalizePhone('0911223344')).toBe('+251911223344');
    expect(normalizePhone('0711223344')).toBe('+251711223344');
    expect(normalizePhone('911 22 33 44')).toBe('+251911223344');
    expect(normalizePhone('251911223344')).toBe('+251911223344');
    expect(normalizePhone('+251-911-223344')).toBe('+251911223344');
  });
  it('keeps international numbers and rejects junk', () => {
    expect(normalizePhone('+254712345678')).toBe('+254712345678');
    expect(normalizePhone('12345')).toBeNull();
    expect(normalizePhone('hello')).toBeNull();
  });
});

describe('SMS parts', () => {
  it('counts GSM text in 160/153 parts', () => {
    expect(smsSegments('a'.repeat(160))).toBe(1);
    expect(smsSegments('a'.repeat(161))).toBe(2);
    expect(smsSegments('a'.repeat(306))).toBe(2);
    expect(smsSegments('a'.repeat(307))).toBe(3);
  });
  it('counts Amharic in 70/67 parts', () => {
    expect(smsSegments('ሰላም'.repeat(23))).toBe(1);
    expect(smsSegments('ሰ'.repeat(71))).toBe(2);
  });
  it('counts extension characters twice', () => {
    expect(smsSegments('€'.repeat(80))).toBe(1);
    expect(smsSegments('€'.repeat(81))).toBe(2);
  });
});

describe('opt-out words', () => {
  it('recognises STOP in English and Amharic', () => {
    for (const w of ['STOP', 'stop', ' Stop. ', 'unsubscribe', 'አቁም']) expect(isOptOut(w)).toBe(true);
    for (const w of ['please stop by tomorrow', 'ok', 'stopped']) expect(isOptOut(w)).toBe(false);
  });
});

describe('templates', () => {
  it('fills name, phone and contact fields', () => {
    const text = renderTemplate('Hi {name}, your package ends {expiry_date}. {unknown}', {
      name: 'Abebe', phone: '+251911223344', fields: { expiry_date: '2026-12-31' },
    });
    expect(text).toBe('Hi Abebe, your package ends 2026-12-31. {unknown}');
  });
});

describe('time', () => {
  it('moves sends out of quiet hours (21:00–08:00 Addis)', () => {
    const late = new Date('2026-12-13T20:30:00Z'); // 23:30 Addis
    const moved = outsideQuietHours(late, 21, 8);
    expect(moved.toISOString()).toBe('2026-12-14T05:00:00.000Z'); // 08:00 Addis next day
    const early = new Date('2026-12-14T02:00:00Z'); // 05:00 Addis
    expect(outsideQuietHours(early, 21, 8).toISOString()).toBe('2026-12-14T05:00:00.000Z');
    const day = new Date('2026-12-14T09:00:00Z'); // 12:00 Addis
    expect(outsideQuietHours(day, 21, 8)).toEqual(day);
  });
  it('reads Addis hours and dates', () => {
    expect(addisHour(new Date('2026-12-13T21:00:00Z'))).toBe(0);
    expect(parseDateField('31/12/2026')).toBe('2026-12-31');
    expect(parseDateField('2026-1-5')).toBe('2026-01-05');
    expect(parseDateField('soon')).toBeNull();
    expect(addDays('2026-12-30', 3)).toBe('2027-01-02');
  });
});
