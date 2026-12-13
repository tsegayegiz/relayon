-- Relayon gateway: first schema.
create extension if not exists pgcrypto;

create table accounts (
  id               uuid primary key default gen_random_uuid(),
  name             text not null,
  plan             text not null default 'trial',
  status           text not null default 'active',          -- active | suspended
  monthly_quota    integer not null default 100,
  plan_expires_at  timestamptz,
  quiet_start      smallint not null default 21,             -- no SMS from 21:00 …
  quiet_end        smallint not null default 8,              -- … until 08:00 (Addis time)
  webhook_url      text,
  webhook_secret   text,
  created_at       timestamptz not null default now()
);

create table users (
  id             uuid primary key default gen_random_uuid(),
  account_id     uuid not null references accounts on delete cascade,
  email          text not null unique,
  password_hash  text not null,
  role           text not null default 'owner',               -- owner | admin (platform)
  created_at     timestamptz not null default now()
);

create table sessions (
  token_hash  text primary key,
  user_id     uuid not null references users on delete cascade,
  expires_at  timestamptz not null,
  created_at  timestamptz not null default now()
);

create table api_keys (
  id            uuid primary key default gen_random_uuid(),
  account_id    uuid not null references accounts on delete cascade,
  name          text not null,
  prefix        text not null,
  key_hash      text not null unique,
  last_used_at  timestamptz,
  revoked_at    timestamptz,
  created_at    timestamptz not null default now()
);

create table devices (
  id            uuid primary key default gen_random_uuid(),
  account_id    uuid not null references accounts on delete cascade,
  name          text not null,
  model         text,
  token_hash    text not null unique,
  app_version   text,
  sims          jsonb,
  battery       smallint,
  daily_cap     integer not null default 300,
  paused        boolean not null default false,
  last_seen_at  timestamptz,
  revoked_at    timestamptz,
  created_at    timestamptz not null default now()
);

create table pairing_codes (
  code_hash   text primary key,
  account_id  uuid not null references accounts on delete cascade,
  expires_at  timestamptz not null,
  used_at     timestamptz
);

create table contacts (
  id            uuid primary key default gen_random_uuid(),
  account_id    uuid not null references accounts on delete cascade,
  name          text not null default '',
  phone         text not null,
  fields        jsonb not null default '{}',
  opted_out_at  timestamptz,
  created_at    timestamptz not null default now(),
  unique (account_id, phone)
);

create table templates (
  id          uuid primary key default gen_random_uuid(),
  account_id  uuid not null references accounts on delete cascade,
  name        text not null,
  body        text not null,
  created_at  timestamptz not null default now(),
  updated_at  timestamptz not null default now()
);

create table automations (
  id           uuid primary key default gen_random_uuid(),
  account_id   uuid not null references accounts on delete cascade,
  name         text not null,
  template_id  uuid not null references templates on delete restrict,
  date_field   text not null,                                  -- contact field holding a date, e.g. expiry_date
  offset_days  integer not null,                               -- -3 = three days before the date
  send_hour    smallint not null default 9,
  enabled      boolean not null default true,
  last_run_on  date,
  created_at   timestamptz not null default now()
);

create table messages (
  id               uuid primary key default gen_random_uuid(),
  account_id       uuid not null references accounts on delete cascade,
  device_id        uuid references devices on delete set null,
  contact_id       uuid references contacts on delete set null,
  automation_id    uuid references automations on delete set null,
  to_phone         text not null,
  body             text not null,
  segments         smallint not null,
  send_at          timestamptz not null default now(),
  status           text not null default 'queued',  -- queued | assigned | sent | delivered | failed | cancelled | blocked
  attempts         smallint not null default 0,
  error            text,
  source           text not null,                   -- dashboard | api | automation
  idempotency_key  text,
  created_at       timestamptz not null default now(),
  assigned_at      timestamptz,
  sent_at          timestamptz,
  delivered_at     timestamptz,
  updated_at       timestamptz not null default now()
);
create unique index messages_idempotency on messages (account_id, idempotency_key) where idempotency_key is not null;
create index messages_queue on messages (account_id, status, send_at) where status in ('queued', 'assigned');
create index messages_account_created on messages (account_id, created_at desc);
create index messages_device_assigned on messages (device_id, assigned_at);

create table inbound (
  id           uuid primary key default gen_random_uuid(),
  account_id   uuid not null references accounts on delete cascade,
  device_id    uuid references devices on delete set null,
  contact_id   uuid references contacts on delete set null,
  from_phone   text not null,
  body         text not null,
  received_at  timestamptz not null,
  created_at   timestamptz not null default now()
);
create index inbound_account_created on inbound (account_id, created_at desc);

create table payments (
  id           uuid primary key default gen_random_uuid(),
  account_id   uuid not null references accounts on delete cascade,
  reference    text not null unique,
  amount       numeric(12, 2) not null,
  plan         text not null,
  months       integer not null,
  payer        text,
  verified_at  timestamptz not null default now(),
  raw          jsonb
);
