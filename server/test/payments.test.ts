import { describe, expect, it } from 'vitest';
import { type BankPayment, type PaymentRequest, matchStrength, pickBest } from '../src/services/payments.js';

const T0 = new Date('2026-12-14T09:00:00Z');
const min = (n: number) => new Date(T0.getTime() + n * 60_000);

const req = (o: Partial<PaymentRequest>): PaymentRequest => ({
  id: 'r1', accountId: 'a', amount: '500', baseAmount: '500', reference: null, payerPhone: null, payerName: null,
  orderId: null, status: 'pending', paymentId: null, expiresAt: min(30), paidAt: null, createdAt: T0, ...o,
});
const pay = (o: Partial<BankPayment>): BankPayment => ({
  id: 'p1', accountId: 'a', bank: 'telebirr', amount: '500', payerName: null, payerPhone: null, reference: null,
  accountLast: null, receivedAt: min(3), isTest: false, requestId: null, ...o,
});

describe('way 1: reference', () => {
  it('matches the same reference with enough money', () => {
    expect(matchStrength(req({ reference: 'DJJ928K0V3' }), pay({ reference: 'djj928k0v3' }))).toBe(3);
    expect(matchStrength(req({ reference: 'DJJ928K0V3', amount: null }), pay({ reference: 'DJJ928K0V3', amount: '1' }))).toBe(3);
  });
  it('refuses another reference or too little money', () => {
    expect(matchStrength(req({ reference: 'DJJ928K0V3' }), pay({ reference: 'DJJ928K0V4' }))).toBe(0);
    expect(matchStrength(req({ reference: 'DJJ928K0V3' }), pay({ reference: 'DJJ928K0V3', amount: '450' }))).toBe(0);
  });
  it('accepts an older payment (the customer may enter it later)', () => {
    expect(matchStrength(req({ reference: 'FT26163H5W1N', createdAt: min(600), expiresAt: min(630) }), pay({ reference: 'FT26163H5W1N' }))).toBe(3);
  });
});

describe('way 2: automatic', () => {
  it('matches telebirr by the last 4 digits of the payer phone', () => {
    expect(matchStrength(req({ payerPhone: '0911220217' }), pay({ payerPhone: '2519****0217' }))).toBe(3);
    expect(matchStrength(req({ payerPhone: '0911220217' }), pay({ payerPhone: '2519****9999' }))).toBe(0);
  });
  it('matches CBE/Awash by name, including initials', () => {
    expect(matchStrength(req({ payerName: 'Elias Yohannes' }), pay({ bank: 'CBE', payerName: 'Elias Y.' }))).toBe(2);
    expect(matchStrength(req({ payerName: 'tsegahun assefa' }), pay({ bank: 'Awash', payerName: 'Tsegahun Assefa' }))).toBe(2);
    expect(matchStrength(req({ payerName: 'Abebe Kebede' }), pay({ payerName: 'Elias Y.' }))).toBe(0);
  });
  it('uses the exact amount when the bank shows no payer (unique amounts)', () => {
    expect(matchStrength(req({ amount: '501' }), pay({ bank: 'Dashen', amount: '501.00' }))).toBe(1);
    expect(matchStrength(req({ amount: '501' }), pay({ bank: 'Dashen', amount: '500.00' }))).toBe(0);
  });
  it('only within the time window', () => {
    expect(matchStrength(req({}), pay({ receivedAt: min(45) }))).toBe(0);
    expect(matchStrength(req({}), pay({ receivedAt: min(-20) }))).toBe(0);
  });
  it('checks the receiving account when the business set its digits', () => {
    expect(matchStrength(req({}), pay({ accountLast: '4821' }), ['4821'])).toBe(1);
    expect(matchStrength(req({}), pay({ accountLast: '1111' }), ['4821'])).toBe(0);
  });
  it('never matches a used payment or a closed request', () => {
    expect(matchStrength(req({}), pay({ requestId: 'other' }))).toBe(0);
    expect(matchStrength(req({ status: 'paid' }), pay({}))).toBe(0);
  });
});

describe('choosing', () => {
  it('takes the single strongest match', () => {
    expect(pickBest([{ item: 'a', strength: 1 }, { item: 'b', strength: 3 }])).toBe('b');
  });
  it('never guesses between equal matches', () => {
    expect(pickBest([{ item: 'a', strength: 1 }, { item: 'b', strength: 1 }])).toBeNull();
    expect(pickBest([{ item: 'a', strength: 0 }])).toBeNull();
  });
});
