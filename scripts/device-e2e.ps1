<#
    Harness di collaudo su dispositivo fisico per Shift Recorder.

    - installa l'APK debug
    - concede i permessi runtime
    - abilita Accessibilita' e NotificationListener (idempotente, conserva i servizi esistenti)
    - esegue i test strumentati (connectedDebugAndroidTest)
    - salva logcat e un riepilogo in docs/audit

    Uso:
      powershell -NoProfile -File scripts/device-e2e.ps1
      powershell -NoProfile -File scripts/device-e2e.ps1 -SkipBuild
      powershell -NoProfile -File scripts/device-e2e.ps1 -Clear
#>
param(
    # Il seriale del dispositivo si passa da riga di comando o da $env:TESTIMONE_SERIAL.
    [string]$Serial = $env:TESTIMONE_SERIAL,
    [string]$AppId = "com.genoma.shiftrecorder.debug",
    [switch]$SkipBuild,
    [switch]$Clear
)

# adb scrive avvisi su stderr: non devono diventare errori fatali.
$ErrorActionPreference = "Continue"

$root = Split-Path -Parent $PSScriptRoot
$adb = if ($env:ANDROID_HOME) { Join-Path $env:ANDROID_HOME "platform-tools\adb.exe" } else { "adb" }
. (Join-Path $PSScriptRoot 'adb-resolve-serial.ps1')
$adb = Resolve-GenomaAdb -Adb $adb
$Serial = Resolve-GenomaAdbSerial -Adb $adb -Serial $Serial
$audit = Join-Path $root "docs\audit"
New-Item -ItemType Directory -Force -Path $audit | Out-Null
$stamp = Get-Date -Format "yyyyMMdd-HHmmss"

function Invoke-Adb {
    param([string]$Command)
    return (& $adb -s $Serial shell $Command 2>&1 | Out-String).Trim()
}

Write-Host "[1/6] Device"
$state = (& $adb -s $Serial get-state 2>&1 | Out-String).Trim()
if ($state -ne "device") {
    throw "Dispositivo $Serial non pronto (stato: $state)."
}

Push-Location $root

if (-not $SkipBuild) {
    Write-Host "[2/6] Build debug"
    $env:JAVA_HOME = "C:\Program Files\Java\jdk-17"
    & .\gradlew :app:assembleDebug --console=plain | Out-Host
    if ($LASTEXITCODE -ne 0) { Pop-Location; throw "Build fallita" }
} else {
    Write-Host "[2/6] Build saltata"
}

Write-Host "[3/6] Installazione"
& $adb -s $Serial install -r "app\build\outputs\apk\debug\app-debug.apk" | Out-Host
if ($LASTEXITCODE -ne 0) { Pop-Location; throw "Installazione fallita" }

Write-Host "[4/6] Permessi runtime"
$permissions = @(
    "android.permission.RECORD_AUDIO",
    "android.permission.READ_PHONE_STATE",
    "android.permission.READ_CALL_LOG",
    "android.permission.READ_CONTACTS",
    "android.permission.POST_NOTIFICATIONS"
)
foreach ($permission in $permissions) {
    Invoke-Adb "pm grant $AppId $permission" | Out-Null
}

Write-Host "[5/6] Accessibilita' e notifiche"
$accessibilityComponent = "$AppId/com.genoma.shiftrecorder.service.shift.ShiftAccessibilityService"
$current = Invoke-Adb "settings get secure enabled_accessibility_services"
if ([string]::IsNullOrWhiteSpace($current) -or $current -eq "null") {
    $merged = $accessibilityComponent
} elseif ($current -notlike "*$accessibilityComponent*") {
    $merged = "$current`:$accessibilityComponent"
} else {
    $merged = $current
}
Invoke-Adb "settings put secure enabled_accessibility_services '$merged'" | Out-Null
Invoke-Adb "settings put secure accessibility_enabled 1" | Out-Null

$listenerComponent = "$AppId/com.genoma.shiftrecorder.service.shift.WhatsAppNotificationListener"
Invoke-Adb "cmd notification allow_listener '$listenerComponent'" | Out-Null

$enabled = Invoke-Adb "settings get secure enabled_accessibility_services"
if ($enabled -notlike "*$accessibilityComponent*") {
    Pop-Location
    throw "Accessibilita' non abilitata (letto: $enabled)"
}

if ($Clear) {
    Write-Host "[5b] Pulizia dati app"
    Invoke-Adb "pm clear $AppId" | Out-Null
    foreach ($permission in $permissions) {
        Invoke-Adb "pm grant $AppId $permission" | Out-Null
    }
    Invoke-Adb "settings put secure enabled_accessibility_services '$merged'" | Out-Null
    Invoke-Adb "settings put secure accessibility_enabled 1" | Out-Null
}

Write-Host "[5c] Primo avvio senza permessi (nessun crash, UI disegnata)"
foreach ($permission in $permissions) {
    Invoke-Adb "pm revoke $AppId $permission" | Out-Null
}
Invoke-Adb "am force-stop $AppId" | Out-Null
& $adb -s $Serial logcat -c | Out-Null
$launch = Invoke-Adb "am start -W -n $AppId/com.genoma.shiftrecorder.MainActivity"
Start-Sleep -Seconds 3
& $adb -s $Serial shell uiautomator dump /sdcard/window-noperm.xml | Out-Null
$ui = Invoke-Adb "cat /sdcard/window-noperm.xml"
$crashLog = Join-Path $audit "logcat-noperm-$stamp.txt"
& $adb -s $Serial logcat -d -s AndroidRuntime:E > $crashLog 2>&1
$crash = Get-Content -Path $crashLog -Raw
if ($crash -match "FATAL EXCEPTION") {
    Pop-Location
    throw "Crash al primo avvio senza permessi: $crashLog"
}
if ($ui -notmatch "Salva PIN|Sblocca|Testimone|Avvia turno|Il registro|Vai al turno") {
    Pop-Location
    throw "UI non disegnata al primo avvio senza permessi (dump: $launch)"
}
Invoke-Adb "am force-stop $AppId" | Out-Null
foreach ($permission in $permissions) {
    Invoke-Adb "pm grant $AppId $permission" | Out-Null
}
Write-Host "    nessun crash, UI visibile, permessi ripristinati"

Write-Host "[6/6] Test strumentati"
& $adb -s $Serial logcat -c | Out-Null
$gradleLog = Join-Path $audit "gradle-e2e-$stamp.txt"
$gradleOut = & .\gradlew connectedDebugAndroidTest --console=plain 2>&1
# UTF-8 esplicito: Tee-Object di Windows PowerShell scrive UTF-16 e il log diventa
# illeggibile per grep/editor.
$gradleOut | Out-File -FilePath $gradleLog -Encoding utf8
$gradleOut | Out-Host
$exit = $LASTEXITCODE
Pop-Location

# Presidio: una classe con metodi non-void (es. `fun x() = runBlocking { ... }`) viene
# rifiutata dal runner e con l'orchestrator NON esegue nulla, in silenzio: il harness
# risulterebbe verde senza aver collaudato quella classe. Qui il conto dei test
# dichiarati nei sorgenti deve coincidere con quelli avviati.
$declared = (Get-ChildItem -Path (Join-Path $root "app\src\androidTest") -Recurse -Filter *.kt |
    Select-String -Pattern "^\s*@Test\b").Count
$started = [regex]::Matches(($gradleOut -join "`n"), "Starting (\d+) tests") |
    ForEach-Object { [int]$_.Groups[1].Value } |
    Measure-Object -Maximum
if (-not $started -or $started.Maximum -lt $declared) {
    throw "Test avviati $($started.Maximum) ma dichiarati ${declared}: una classe di test e' stata esclusa ($gradleLog)"
}
Write-Host "    test avviati: $($started.Maximum) / dichiarati: $declared"

$logcat = Join-Path $audit "logcat-$stamp.txt"
& $adb -s $Serial logcat -d > $logcat 2>&1

$summary = Join-Path $audit "device-e2e-$stamp.txt"
@(
    "data: $(Get-Date -Format o)",
    "serial: $Serial",
    "app: $AppId",
    "test_exit: $exit",
    "logcat: $logcat"
) | Set-Content -Path $summary -Encoding UTF8

Write-Host "Report: $summary"
if ($exit -ne 0) { throw "Test strumentati falliti (exit $exit)" }
Write-Host "OK: E2E verde sul dispositivo"
