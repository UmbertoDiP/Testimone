-- Testimone — indice unico su (channel, version) per l'upsert idempotente di POST /api/versions.
-- Additiva e reversibile: non tocca righe esistenti (oggi `versions` e' vuota), non rinomina colonne.
-- Senza questo indice ON CONFLICT(channel, version) fallisce e un secondo POST creerebbe un duplicato.
-- Applicare sia in locale sia in remoto (vedi cloud/README.md §4).
CREATE UNIQUE INDEX IF NOT EXISTS idx_versions_channel_version ON versions (channel, version);
