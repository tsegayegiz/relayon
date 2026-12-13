-- telebirr subscription payments: one row per transaction ID being checked.
-- The accepted payment itself lives in `payments` (reference is UNIQUE, so it can never be used twice).
create table payment_checks (
  reference     text primary key,
  account_id    uuid not null references accounts on delete cascade,
  plan          text not null,
  months        integer not null,
  status        text not null,              -- checking | waiting | passed | failed | gave_up
  attempts      integer not null default 0, -- real answers from the checker (service failures don't count)
  last_error    text,
  last_kind     text,                       -- not_found | rejected | unavailable
  receipt       jsonb,
  next_at       timestamptz,                -- next background try while the service is failing
  round_started_at timestamptz not null default now(),
  created_at    timestamptz not null default now(),
  updated_at    timestamptz not null default now()
);
create index payment_checks_due on payment_checks (next_at) where status = 'waiting';
