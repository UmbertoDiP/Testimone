-- 0010_device_read_only.sql — colonna mancante usata dal codice dei dispositivi.
-- `devices.js` legge e scrive `sync_devices.read_only` (limite di 3 dispositivi attivi), ma nessuna
-- migrazione l'aveva creata: ogni sync e ogni elenco dispositivi falliva con 502
-- "no such column: read_only". Additiva: default 0 = attivo, nessun dato toccato.
ALTER TABLE sync_devices ADD COLUMN read_only INTEGER NOT NULL DEFAULT 0;
