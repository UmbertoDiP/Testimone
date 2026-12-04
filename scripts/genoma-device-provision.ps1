# Genoma Device Provision — Testimone: permessi forzati, listener WhatsApp, accessibilita', batteria.
#
# Perche' esiste (2026-12-04): dopo la release l'owner vuole l'app al 100% in dev, senza passare a mano
# dai dialoghi di sistema. Questo presidio li previene/concede via ADB (regola 54: mai far cliccare
# l'utente su un trust/permission prompt). Non tocca dati e non invia nulla.
#
# Uso:
#   powershell -NoProfile -File scripts/genoma-device-provision.ps1 -Status
#   powershell -NoProfile -File scripts/genoma-device-provision.ps1 -Apply
#   powershell -NoProfile -File scripts/genoma-device-provision.ps1 -Verify
#   powershell -NoProfile -File scripts/genoma-device-provision.ps1 -Apply -Package com.genoma.shiftrecorder
#
# Nota: i permessi non dichiarati nel manifest vengono ignorati da `pm grant` (log, non errore fatale).
param(
  [string]$Package = 'com.genoma.shiftrecorder.debug',
  [switch]$Status,
  [switch]$Apply,
  [switch]$Verify,
  [switch]$Launch
)
$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent $PSScriptRoot
$adb = if ($env:ANDROID_HOME) { Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe' } else { 'adb' }
. (Join-Path $PSScriptRoot 'adb-resolve-serial.ps1')
$adb = Resolve-GenomaAdb -Adb $adb
$Serial = Resolve-GenomaAdbSerial -Adb $adb -Optional
$logPath = Join-Path ([Environment]::GetFolderPath('LocalApplicationData')) 'Temp\opencode\device-provision.log'
New-Item -ItemType Directory -Force -Path (Split-Path $logPath) | Out-Null

function Log([string]$msg) {
  $line = '[{0}] {1}' -f (Get-Date).ToUniversalTime().ToString('yyyy-MM-ddTHH:mm:ssZ'), $msg
  Add-Content -Path $logPath -Value $line -Encoding UTF8
  Write-Output $line
}
function A([string[]]$argsList) { return (& $adb -s $Serial @argsList 2>&1 | Out-String).Trim() }

if (-not $Serial) { Log 'FAIL: nessun dispositivo ADB (WiFi o USB)'; exit 1 }
$listenerComponent = "$Package/com.genoma.shiftrecorder.service.shift.WhatsAppNotificationListener"
$a11yComponent = "$Package/com.genoma.shiftrecorder.service.shift.ShiftAccessibilityService"

$permissions = @(
  'android.permission.RECORD_AUDIO',
  'android.permission.READ_PHONE_STATE',
  'android.permission.READ_CALL_LOG',
  'android.permission.READ_CONTACTS',
  'android.permission.READ_SMS',
  'android.permission.POST_NOTIFICATIONS',
  'android.permission.READ_MEDIA_AUDIO',
  'android.permission.READ_MEDIA_VIDEO',
  'android.permission.READ_MEDIA_IMAGES',
  'android.permission.ACCESS_FINE_LOCATION'
)

function Get-Granted {
  $out = A @('shell', "dumpsys package $Package")
  $granted = @()
  foreach ($p in $permissions) {
    if ($out -match ('(?s)' + [regex]::Escape($p) + '.*?granted=true')) { $granted += $p }
  }
  return $granted
}
function Get-ListenerOn { return ((A @('shell', 'settings get secure enabled_notification_listeners')) -match [regex]::Escape($listenerComponent)) }
function Get-A11yOn { return ((A @('shell', 'settings get secure enabled_accessibility_services')) -match [regex]::Escape($a11yComponent)) }
function Get-BatteryWhitelisted { return ((A @('shell', 'dumpsys deviceidle whitelist')) -match [regex]::Escape($Package)) }

if ($Status -or $Verify) {
  $granted = Get-Granted
  Log ("STATUS package=$Package granted=$($granted.Count)/$($permissions.Count) listener=$([bool](Get-ListenerOn)) a11y=$([bool](Get-A11yOn)) battery=$([bool](Get-BatteryWhitelisted))")
  if ($Verify) {
    $missing = $permissions | Where-Object { $_ -notin $granted }
    if ($missing.Count -gt 0) { Log ('FAIL permessi mancanti: ' + ($missing -join ',')); exit 1 }
    if (-not (Get-ListenerOn)) { Log 'FAIL listener WhatsApp non attivo'; exit 1 }
    if (-not (Get-A11yOn)) { Log 'FAIL accessibilita non attiva'; exit 1 }
    if (-not (Get-BatteryWhitelisted)) { Log 'FAIL package non esente da battery optimization'; exit 1 }
    Log 'OK provisioning completo (permessi + listener + a11y + batteria)'
    exit 0
  }
  exit 0
}

if ($Apply) {
  Log ("APPLY package=$Package serial=$Serial")
  foreach ($p in $permissions) {
    $r = A @('shell', "pm grant $Package $p")
    if ($r -match 'Exception|Error') { Log ("  skip $p (" + ($r -split "`n")[0] + ')') }
  }
  # Listener notifiche: accesso speciale, non runtime permission.
  A @('shell', "cmd notification allow_listener $listenerComponent") | Out-Null
  # Accessibilita': accoda senza sovrascrivere i servizi gia' attivi.
  $cur = A @('shell', 'settings get secure enabled_accessibility_services')
  $cur = $cur -replace '^null$', ''
  if ($cur -notmatch [regex]::Escape($a11yComponent)) {
    $next = if ([string]::IsNullOrWhiteSpace($cur)) { $a11yComponent } else { $cur.Trim() + ':' + $a11yComponent }
    A @('shell', 'settings put secure enabled_accessibility_services ' + $next) | Out-Null
    A @('shell', 'settings put secure accessibility_enabled 1') | Out-Null
  }
  # Batteria: mai Doze sulla registrazione.
  A @('shell', "cmd deviceidle whitelist +$Package") | Out-Null
  if ($Launch) {
    A @('shell', "monkey -p $Package -c android.intent.category.LAUNCHER 1") | Out-Null
  }
  $granted = Get-Granted
  Log ("OK apply: granted=$($granted.Count)/$($permissions.Count) listener=$([bool](Get-ListenerOn)) a11y=$([bool](Get-A11yOn)) battery=$([bool](Get-BatteryWhitelisted))")
  exit 0
}

Log 'uso: -Status | -Apply [-Launch] | -Verify [-Package ...]'
exit 2
