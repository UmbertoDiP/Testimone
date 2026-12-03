CREATE TABLE IF NOT EXISTS track_daily (
  owner_key TEXT NOT NULL,
  day TEXT NOT NULL,
  calls INTEGER NOT NULL DEFAULT 0,
  calls_seconds INTEGER NOT NULL DEFAULT 0,
  messages INTEGER NOT NULL DEFAULT 0,
  media INTEGER NOT NULL DEFAULT 0,
  last_event_ms INTEGER NOT NULL DEFAULT 0,
  updated_at TEXT NOT NULL,
  PRIMARY KEY (owner_key, day)
);

CREATE UNIQUE INDEX IF NOT EXISTS index_track_daily_owner_day ON track_daily (owner_key, day);

CREATE TABLE IF NOT EXISTS track_idempotency (
  owner_key TEXT NOT NULL,
  idempotency_key TEXT NOT NULL,
  day TEXT NOT NULL,
  created_at TEXT NOT NULL,
  PRIMARY KEY (owner_key, idempotency_key)
);

