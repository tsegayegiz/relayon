-- Payment confirmation: bank payments seen by the business's phone, and payments the business expects.

-- Money that arrived in the business's account, read from a real bank SMS on its linked phone.
-- Only the facts needed to confirm a payment are stored: never the balance or the full SMS.
create table bank_payments (
  id            uuid primary key default gen_random_uuid(),
  account_id    uuid not null references accounts on delete cascade,
  device_id     uuid references devices on delete set null,
  bank          text not null,
  amount        numeric(14, 2) not null,
  payer_name    text,
  payer_phone   text,          -- masked as the bank shows it, e.g. 2519****0217
  reference     text,          -- uppercased transaction number when the SMS has one
  account_last  text,          -- last digits of the receiving account
  received_at   timestamptz not null,
  fingerprint   text not null, -- same value the phone uses to drop duplicate SMS
  is_test       boolean not null default false,
  request_id    uuid,          -- the payment request it confirmed, if any
  created_at    timestamptz not null default now(),
  unique (account_id, fingerprint)
);
create index bank_payments_reference on bank_payments (account_id, reference) where reference is not null;
create index bank_payments_unmatched on bank_payments (account_id, received_at) where request_id is null;

-- A payment the business is waiting for (one per order).
-- Way 1: the customer typed a transaction reference. Way 2: amount + payer hints, matched automatically.
create table payment_requests (
  id            uuid primary key default gen_random_uuid(),
  account_id    uuid not null references accounts on delete cascade,
  amount        numeric(14, 2),         -- amount to pay (already including any unique offset)
  base_amount   numeric(14, 2),         -- the order amount before a unique offset
  reference     text,                   -- way 1: the reference the customer entered
  payer_phone   text,                   -- way 2: last digits of the payer's phone
  payer_name    text,                   -- way 2: payer's name as the customer typed it
  order_id      text,                   -- the business's own order number, returned in webhooks
  status        text not null default 'pending', -- pending | paid | expired | cancelled
  payment_id    uuid references bank_payments on delete set null,
  expires_at    timestamptz not null,
  paid_at       timestamptz,
  created_at    timestamptz not null default now()
);
create index payment_requests_pending on payment_requests (account_id, status, expires_at) where status = 'pending';
create unique index payment_requests_order on payment_requests (account_id, order_id) where order_id is not null and status in ('pending', 'paid');

alter table bank_payments add constraint bank_payments_request_fk foreign key (request_id) references payment_requests on delete set null;

-- Last digits of the business's receiving accounts (optional extra check).
alter table accounts add column receiving_accounts text[] not null default '{}';
