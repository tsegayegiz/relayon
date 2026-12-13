import { z } from 'zod';

const schema = z.object({
  DATABASE_URL: z.string().min(1),
  PUBLIC_URL: z.string().url().default('http://localhost:8080'),
  PORT: z.coerce.number().int().default(8080),
  ADMIN_EMAILS: z.string().default(''),
  PAYMENT_VERIFY_URL: z.string().default(''),
  PAYMENT_VERIFY_KEY: z.string().default(''),
  TELEBIRR_RECEIVER_PHONE: z.string().default(''),
  TELEBIRR_RECEIVER_NAME: z.string().default(''),
  NODE_ENV: z.string().default('development'),
});

export type Config = z.infer<typeof schema> & { adminEmails: Set<string>; production: boolean };

export function loadConfig(env: NodeJS.ProcessEnv = process.env): Config {
  const c = schema.parse(env);
  return {
    ...c,
    adminEmails: new Set(c.ADMIN_EMAILS.split(',').map((e) => e.trim().toLowerCase()).filter(Boolean)),
    production: c.NODE_ENV === 'production',
  };
}

/**
 * Plans. Prices are in ETB per month and are the owner's to set; the free trial is a one-time
 * allowance. Change here, redeploy, done.
 */
export const PLANS = {
  trial: { name: 'Free trial', monthlyQuota: 100, priceEtb: 0, devices: 1 },
  starter: { name: 'Starter', monthlyQuota: 1_000, priceEtb: 300, devices: 1 },
  business: { name: 'Business', monthlyQuota: 5_000, priceEtb: 900, devices: 3 },
} as const;

export type PlanId = keyof typeof PLANS;
