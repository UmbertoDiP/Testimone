# Genoma ADB Keepalive — mantiene il telefono raggiungibile via WiFi (mai "spento" per inattivita').
#
# Perche' esiste (2026-12-04): l'owner vuole staccare l'USB e continuare il lavoro sul telefono
# (Testimone: install, logcat, tap, E2E). Il debug wireless si stacca da solo se il router cambia IP,
# se adb perde il trasporto o se il telefono va in risparmio energia. Questo presidio, ogni 5 minuti,
# riapre la connessione TCP (porta 5555), usa l'mDNS come fallback e prova il device con un comando
# reale. Niente finestre (regola 15/46), marker nel FILE di log (regola 16), idempotente.
#
# Uso:
#   powershell -NoProfile -File genoma-adb-keepalive.ps1 -Status   # sola lettura
#   powershell -NoProfile -File genoma-adb-keepalive.ps1 -Once     # ripristina e verifica (exit 0/1)
#   powershell -NoProfile -File genoma-adb-keepalive.ps1 -Verify   # verifica a 2 segnali (device + shell)
param(
  [switch]$Status,
  [switch]$Once,
  [switch]$Verify
)
$ErrorActionPreference = 'SilentlyContinue'
$cfgPath = Join-Path $PSScriptRoot 'adb-keepalive.json'
$cfg = Get-Content $cfgPath -Raw | ConvertFrom-Json
$logPath = [Environment]::ExpandEnvironmentVariables($cfg.log)
$logDir = Split-Path -Parent $logPath
if ($logDir -and -not (Test-Path $logDir)) { New-Item -ItemType Directory -Force -Path $logDir | Out-Null }

function Log([string]$msg) {
  $line = "[{0}] {1}" -f (Get-Date).ToUniversalTime().ToString('yyyy-MM-ddTHH:mm:ssZ'), $msg
  Add-Content -Path $logPath -Value $line -Encoding UTF8
  Write-Output $line
}

$adb = [Environment]::ExpandEnvironmentVariables($cfg.adb)
if (-not (Test-Path $adb)) {
  $cmd = Get-Command adb.exe -ErrorAction SilentlyContinue
  if ($cmd) { $adb = $cmd.Source }
}
if (-not (Test-Path $adb)) { Log 'FAIL: adb.exe non trovato'; exit 2 }

$serial = [string]$cfg.serial

function Get-Devices {
  (& $adb devices 2>$null | Out-String)
}

function Test-Online([string]$s) {
  $out = Get-Devices
  return ($out -match ([regex]::Escape($s) + '\s+device'))
}

function Test-Shell([string]$s) {
  $r = & $adb -s $s shell 'echo ADB_OK' 2>$null | Out-String
  return ($r -match 'ADB_OK')
}

$devices = Get-Devices
if ($Status) {
  Log ('STATUS ' + (($devices -split "`r?`n" | Where-Object { $_ -match '\S' }) -join ' | '))
  if (Test-Online $serial) { Log 'STATUS online=true'; exit 0 }
  Log 'STATUS online=false'
  exit 1
}

# 1) Connessione TCP esplicita (riapre il trasporto se e' caduto).
if (-not (Test-Online $serial)) {
  $ip = ($serial -split ':')[0]
  $port = if ($cfg.connectPort) { [int]$cfg.connectPort } else { 5555 }
  Log ('RECONNECT ' + $ip + ':' + $port)
  & $adb connect ($ip + ':' + $port) 2>$null | Out-Null
  Start-Sleep -Seconds 2
}

# 2) Rete: chiede ad adb di ripulire i trasporti offline e riscoprire mDNS.
if (-not (Test-Online $serial)) {
  Log 'RETRY reconnect offline + mDNS'
  & $adb reconnect offline 2>$null | Out-Null
  & $adb devices 2>$null | Out-Null
  Start-Sleep -Seconds 2
}

# 3) Fallback mDNS: se il trasporto mDNS del telefono e' vivo, lo si usa per la verifica reale.
$active = $serial
if (-not (Test-Online $active)) {
  $mdns = (& $adb mdns services 2>$null | Out-String)
  $m = [regex]::Match($mdns, ([regex]::Escape([string]$cfg.mdnsPrefix) + '\S*'))
  if ($m.Success) {
    $candidate = $m.Value
    if (Test-Online $candidate) { $active = $candidate; Log ('FALLBACK mdns=' + $candidate) }
  }
}

# 4) Verifica a 2 segnali: trasporto device + shell che risponde.
if ((Test-Online $active) -and (Test-Shell $active)) {
  if ($cfg.keepAwakeWhileCharging -eq $true) {
    & $adb -s $active shell 'svc power stayon true' 2>$null | Out-Null
    # Con blocco schermo a scorrimento toglie il lucchetto; con PIN non fa nulla ed e' innocuo.
    & $adb -s $active shell 'wm dismiss-keyguard' 2>$null | Out-Null
  }
  Log ('OK online=true active=' + $active + ' tcp=' + (Test-Online $serial))
  exit 0
}

Log ('FAIL offline serial=' + $serial + ' devices=' + (($devices -split "`r?`n" | Where-Object { $_ -match '\S' }) -join ' | '))
exit 1
