-- Testimone — schema D1 minimo per le API del pannello.
-- Nessuna colonna di contenuto: i backup stanno in R2 (ciphertext) e qui c'e' solo il riferimento.
-- Nessun dato personale oltre all'email dell'account (necessaria per riconoscere il titolare del
-- backup): il pannello la mostra SEMPRE mascherata (`maskEmail` nel Worker).

CREATE TABLE IF NOT EXISTS accounts (
  id            TEXT PRIMARY KEY,
  provider      TEXT NOT NULL DEFAULT 'google',
  email         TEXT NOT NULL,
  status        TEXT NOT NULL DEFAULT 'active',   -- active | suspended
  created_at    TEXT NOT NULL DEFAULT (datetime('now')),
  last_seen_at  TEXT,
  deleted_at    TEXT
);
CREATE INDEX IF NOT EXISTS idx_accounts_last_seen ON accounts(last_seen_at);

CREATE TABLE IF NOT EXISTS backups (
  id          TEXT PRIMARY KEY,
  account_id  TEXT NOT NULL,
  created_at  TEXT NOT NULL DEFAULT (datetime('now')),
  bytes       INTEGER NOT NULL DEFAULT 0,
  cipher      TEXT NOT NULL DEFAULT 'AES-256-GCM',
  sha256      TEXT,
  r2_key      TEXT,
  status      TEXT NOT NULL DEFAULT 'unverified', -- verified | unverified | failed
  deleted_at  TEXT
);
CREATE INDEX IF NOT EXISTS idx_backups_account ON backups(account_id, created_at);
CREATE INDEX IF NOT EXISTS idx_backups_status ON backups(status, created_at);

CREATE TABLE IF NOT EXISTS versions (
  id             TEXT PRIMARY KEY,
  channel        TEXT NOT NULL DEFAULT 'stable',  -- stable | beta
  version        TEXT NOT NULL,
  build          INTEGER NOT NULL DEFAULT 0,
  published_at   TEXT NOT NULL DEFAULT (datetime('now')),
  min_supported  TEXT
);

CREATE TABLE IF NOT EXISTS incidents (
  id             TEXT PRIMARY KEY,
  code           TEXT NOT NULL,                   -- firma tecnica, mai testo libero di una persona
  severity       TEXT NOT NULL DEFAULT 'medium',  -- low | medium | high | critical
  status         TEXT NOT NULL DEFAULT 'open',    -- open | fixing | closed
  occurrences    INTEGER NOT NULL DEFAULT 1,
  first_seen_at  TEXT NOT NULL DEFAULT (datetime('now')),
  last_seen_at   TEXT NOT NULL DEFAULT (datetime('now'))
);
CREATE INDEX IF NOT EXISTS idx_incidents_status ON incidents(status, severity);
