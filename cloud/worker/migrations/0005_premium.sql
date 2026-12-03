-- Testimone T2 — entitlements, wallet_ledger, stripe_events, retention_runs.
-- Additiva e idempotente: nessuna tabella esistente viene modificata o cancellata.

CREATE TABLE IF NOT EXISTS entitlements (
  account_id             TEXT PRIMARY KEY,
  plan                   TEXT NOT NULL DEFAULT 'free',      -- free | trial | premium_monthly | premium_yearly
  status                 TEXT NOT NULL DEFAULT 'inactive',  -- trial | active | read_only | past_due | inactive
  trial_started_at       TEXT,
  trial_ends_at          TEXT,
  read_only_until        TEXT,
  premium_until          TEXT,
  credits                INTEGER NOT NULL DEFAULT 0,
  unlimited              INTEGER NOT NULL DEFAULT 0,
  stripe_customer_id     TEXT,
  stripe_subscription_id TEXT,
  updated_at             TEXT NOT NULL DEFAULT (datetime('now'))
);

CREATE TABLE IF NOT EXISTS wallet_ledger (
  id              TEXT PRIMARY KEY,
  account_id      TEXT NOT NULL,
  kind            TEXT NOT NULL,                 -- grant | debit | purchase | refund
  amount          INTEGER NOT NULL,
  reason          TEXT,
  idempotency_key TEXT NOT NULL,
  created_at      TEXT NOT NULL DEFAULT (datetime('now'))
);
CREATE UNIQUE INDEX IF NOT EXISTS idx_wallet_ledger_idem ON wallet_ledger(account_id, idempotency_key);

CREATE TABLE IF NOT EXISTS stripe_events (
  id           TEXT PRIMARY KEY,                -- event.id Stripe
  type         TEXT NOT NULL,
  received_at  TEXT NOT NULL DEFAULT (datetime('now')),
  processed_at TEXT
);

CREATE TABLE IF NOT EXISTS retention_runs (
  id               TEXT PRIMARY KEY,
  account_id       TEXT,
  ran_at           TEXT NOT NULL DEFAULT (datetime('now')),
  deleted_audio    INTEGER NOT NULL DEFAULT 0,
  deleted_messages INTEGER NOT NULL DEFAULT 0,
  freed_bytes      INTEGER NOT NULL DEFAULT 0,
  reason           TEXT
);

