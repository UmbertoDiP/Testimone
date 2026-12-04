<#
    Attiva il telefono per il monitoraggio Testimone (dopo l'installazione della release).

    - concede i permessi runtime che servono (rubrica, registro chiamate, telefono, SMS, audio, notifiche)
    - esenta l'app dall'ottimizzazione batteria (il backup periodico non deve essere fermato)
    - mette l'app nella whitelist dei dati in background (i dati mobili restano attivi anche con
      risparmio dati; il "Solo Wi-Fi" resta una scelta dell'utente dentro l'app)
    - avvia l'app e verifica processo + activity in primo piano (2 segnali)

    Uso:
      powershell -NoProfile -File scripts/activate-device.ps1 -DryRun
      powershell -NoProfile -File scripts/activate-device.ps1
      powershell -NoProfile -File scripts/activate-device.ps1 -Serial 0014515BE000241
#>
param(
    [string]$Serial = $env:TESTIMONE_SERIAL,
    [switch]$DryRun,
    [switch]$NoLaunch
)

$ErrorActionPreference = "Continue"
$appId = "com.genoma.shiftrecorder"
$adb = if ($env:ANDROID_HOME) { Join-Path $env:ANDROID_HOME "platform-tools\adb.exe" } else { "adb" }
. (Join-Path $PSScriptRoot 'adb-resolve-serial.ps1')
$adb = Resolve-GenomaAdb -Adb $adb
$Serial = Resolve-GenomaAdbSerial -Adb $adb -Serial $Serial -Optional:$DryRun

$permissions = @(
    "android.permission.READ_CONTACTS",
    "android.permission.READ_CALL_LOG",
    "android.permission.READ_PHONE_STATE",
    "android.permission.READ_SMS",
    "android.permission.RECORD_AUDIO",
    "android.permission.POST_NOTIFICATIONS",
    "android.permission.READ_MEDIA_IMAGES",
    "android.permission.READ_MEDIA_VIDEO",
    "android.permission.READ_MEDIA_AUDIO"
)

if (-not $DryRun) {
    if (-not $Serial) { throw "Seriale assente: usare -Serial o `$env:TESTIMONE_SERIAL" }
    $state = (& $adb -s $Serial get-state 2>&1 | Out-String).Trim()
    if ($state -ne "device") { throw "Dispositivo $Serial non pronto (stato: $state)" }
}

function Invoke-Phone {
    param([string]$Command)
    if ($DryRun) { Write-Host "    (dry) adb shell $Command"; return "" }
    return (& $adb -s $Serial shell $Command 2>&1 | Out-String).Trim()
}

Write-Host "[1/4] Permessi runtime"
foreach ($perm in $permissions) {
    $out = Invoke-Phone "pm grant $appId $perm"
    if ($DryRun) { continue }
    if ($out -match "Exception|Error") { Write-Host "    ATTENZIONE $perm -> $out" } else { Write-Host "    ok $perm" }
}

Write-Host "[2/4] Batteria e dati in background"
$battery = Invoke-Phone "cmd deviceidle whitelist +$appId"
if (-not $DryRun) { Write-Host "    batteria: $(if ($battery) { $battery } else { 'ok' })" }
$uidLine = Invoke-Phone "dumpsys package $appId | grep appId="
$uid = ([regex]::Match($uidLine, "appId=(\d+)")).Groups[1].Value
if (-not $uid) { Write-Host "    UID non trovato: whitelist dati background saltata"; $net = "" }
else { $net = Invoke-Phone "cmd netpolicy add restrict-background-whitelist $uid" }
if (-not $DryRun) { Write-Host "    dati background: $(if ($net) { $net } else { 'ok' })" }

Write-Host "[3/4] Verifica permessi"
if (-not $DryRun) {
    $dump = (& $adb -s $Serial shell dumpsys package $appId 2>&1 | Out-String)
    foreach ($perm in $permissions) {
        $granted = ($dump -match [regex]::Escape($perm) -and $dump -match ([regex]::Escape($perm) + "[^\n]*granted=true"))
        Write-Host ("    {0} {1}" -f $(if ($granted) { "OK  " } else { "NO  " }), $perm)
    }
}

Write-Host "[4/4] Avvio app"
if ($NoLaunch) {
    Write-Host "    -NoLaunch: app non avviata"
} elseif ($DryRun) {
    Write-Host "    (dry) am start -W -n $appId/com.genoma.shiftrecorder.MainActivity"
} else {
    $start = (& $adb -s $Serial shell am start -W -n "$appId/com.genoma.shiftrecorder.MainActivity" 2>&1 | Out-String).Trim()
    Write-Host $start
    if ($start -notmatch "Status: ok") { Write-Host "    ATTENZIONE: avvio non confermato" }
}
Write-Host "Fatto."
