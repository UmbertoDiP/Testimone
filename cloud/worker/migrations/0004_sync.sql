-- 0004_sync.sql — sync bidirezionale metadati, dispositivi, gruppi, entitlements, monete, retention.
-- Additiva: nessuna tabella esistente si tocca, nessun dato si perde.
-- Nessuna colonna di contenuto in chiaro (PII/testi/audio vivono solo nel cifrato R2).

CREATE TABLE IF NOT EXISTS sync_devices (
  id            TEXT PRIMARY KEY,              -- deviceId (es. 24 hex) dell'app o browser
  account_id    TEXT NOT NULL,
  platform      TEXT NOT NULL DEFAULT 'android',
  app_version   TEXT,
  created_at    TEXT NOT NULL DEFAULT (datetime('now')),
  last_seen_at  TEXT NOT NULL DEFAULT (datetime('now')),
  revoked_at    TEXT
);
CREATE INDEX IF NOT EXISTS idx_sync_devices_account ON sync_devices(account_id, revoked_at, last_seen_at);

CREATE TABLE IF NOT EXISTS sync_ops (
  id             TEXT PRIMARY KEY,             -- uuid dell'op (idempotenza)
  account_id     TEXT NOT NULL,
  device_id      TEXT NOT NULL,
  entity         TEXT NOT NULL,                -- group|group_member|folder|assignment|recording_meta|message_meta|recording|message
  entity_id      TEXT NOT NULL,                -- id locale o fingerprint
  op             TEXT NOT NULL,                -- upsert|delete
  version        INTEGER NOT NULL DEFAULT 1,   -- clock per entita' (LWW)
  payload_sha256 TEXT,                         -- impronta del record cifrato (mai plaintext)
  backup_id      TEXT,                         -- riga backups che contiene il blob (se c'e')
  server_seq     INTEGER,                      -- ordine totale per account assegnato dal server
  created_at     TEXT NOT NULL DEFAULT (datetime('now'))
);
CREATE UNIQUE INDEX IF NOT EXISTS idx_sync_ops_idem ON sync_ops(account_id, id);
CREATE UNIQUE INDEX IF NOT EXISTS idx_sync_ops_ver ON sync_ops(account_id, entity, entity_id, device_id, version);
CREATE INDEX IF NOT EXISTS idx_sync_ops_seq ON sync_ops(account_id, server_seq);
CREATE INDEX IF NOT EXISTS idx_sync_ops_entity ON sync_ops(account_id, entity, entity_id, server_seq);

CREATE TABLE IF NOT EXISTS groups (
  id            TEXT PRIMARY KEY,
  account_id    TEXT NOT NULL,
  name          TEXT NOT NULL,
  kind          TEXT NOT NULL DEFAULT 'custom', -- work|family|friends|custom
  confidence    REAL NOT NULL DEFAULT 0,
  confirmed     INTEGER NOT NULL DEFAULT 0,
  created_at    TEXT NOT NULL DEFAULT (datetime('now')),
  updated_at    TEXT NOT NULL DEFAULT (datetime('now')),
  deleted_at    TEXT
);
CREATE INDEX IF NOT EXISTS idx_groups_account ON groups(account_id, deleted_at);

CREATE TABLE IF NOT EXISTS group_members (
  account_id    TEXT NOT NULL,
  group_id      TEXT NOT NULL,
  thread_key    TEXT NOT NULL,
  confidence    REAL NOT NULL DEFAULT 0,
  confirmed     INTEGER NOT NULL DEFAULT 0,
  updated_at    TEXT NOT NULL DEFAULT (datetime('now')),
  deleted_at    TEXT,
  PRIMARY KEY (account_id, group_id, thread_key)
);

CREATE TABLE IF NOT EXISTS track_group_daily (
  owner_key     TEXT NOT NULL,
  group_id      TEXT NOT NULL,
  day           TEXT NOT NULL,
  calls         INTEGER NOT NULL DEFAULT 0,
  calls_seconds INTEGER NOT NULL DEFAULT 0,
  messages      INTEGER NOT NULL DEFAULT 0,
  media         INTEGER NOT NULL DEFAULT 0,
  last_event_ms INTEGER NOT NULL DEFAULT 0,
  updated_at    TEXT NOT NULL,
  PRIMARY KEY (owner_key, group_id, day)
);

CREATE TABLE IF NOT EXISTS entitlements (
  account_id             TEXT PRIMARY KEY,
  plan                   TEXT NOT NULL DEFAULT 'free',      -- free|pass|career
  status                 TEXT NOT NULL DEFAULT 'inactive',  -- active|inactive|past_due
  premium_until          TEXT,
  credits                INTEGER NOT NULL DEFAULT 0,
  unlimited              INTEGER NOT NULL DEFAULT 0,
  stripe_customer_id     TEXT,
  stripe_subscription_id TEXT,
  updated_at             TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS wallet_ledger (
  id              TEXT PRIMARY KEY,
  account_id      TEXT NOT NULL,
  kind            TEXT NOT NULL,                 -- grant|debit|purchase|refund
  amount          INTEGER NOT NULL,
  reason          TEXT,
  idempotency_key TEXT NOT NULL,
  created_at      TEXT NOT NULL DEFAULT (datetime('now'))
);
CREATE UNIQUE INDEX IF NOT EXISTS idx_wallet_ledger_idem ON wallet_ledger(account_id, idempotency_key);

CREATE TABLE IF NOT EXISTS stripe_events (
  id            TEXT PRIMARY KEY,                -- event.id Stripe
  type          TEXT NOT NULL,
  received_at   TEXT NOT NULL DEFAULT (datetime('now')),
  processed_at  TEXT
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

