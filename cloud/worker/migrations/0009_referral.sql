-- Migrazione 0009: programma referral e commissioni (30% per 12 mesi, sconto 20%, payout solo EUR).
-- Nessun accredito sul wallet monete interno (entitlements.credits rimane intatto).

CREATE TABLE IF NOT EXISTS referral_codes (
  account_id TEXT PRIMARY KEY,
  code TEXT NOT NULL UNIQUE,
  created_at TEXT NOT NULL
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_referral_codes_code ON referral_codes(code);

CREATE TABLE IF NOT EXISTS referral_attributions (
  invitee_account_id TEXT PRIMARY KEY,
  inviter_account_id TEXT NOT NULL,
  code TEXT NOT NULL,
  claimed_at TEXT NOT NULL,
  first_paid_at TEXT,
  expires_at TEXT
);

CREATE INDEX IF NOT EXISTS idx_referral_attributions_inviter ON referral_attributions(inviter_account_id);

CREATE TABLE IF NOT EXISTS referral_commissions (
  id TEXT PRIMARY KEY,
  inviter_account_id TEXT NOT NULL,
  invitee_account_id TEXT NOT NULL,
  stripe_event_id TEXT NOT NULL UNIQUE,
  gross_cents INTEGER NOT NULL,
  commission_cents INTEGER NOT NULL,
  currency TEXT NOT NULL DEFAULT 'eur',
  status TEXT NOT NULL DEFAULT 'pending',
  available_at TEXT NOT NULL,
  paid_at TEXT,
  created_at TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_referral_commissions_inviter ON referral_commissions(inviter_account_id, created_at DESC);

