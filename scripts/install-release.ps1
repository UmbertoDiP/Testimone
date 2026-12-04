<#
    Installazione pulita dell'APK ufficiale (release GitHub), come utente nuovo.

    - verifica sha256 dell'APK contro SHA256SUMS.txt della release
    - disinstalla la build precedente (release e debug)
    - installa l'APK ufficiale e verifica versionName/versionCode
    - avvia l'app e controlla processo + activity in primo piano (2 segnali)

    Uso:
      powershell -NoProfile -File scripts/install-release.ps1 -DryRun
      powershell -NoProfile -File scripts/install-release.ps1
      powershell -NoProfile -File scripts/install-release.ps1 -Version 0.11.0 -Serial 0014515BE000241
#>
param(
    [string]$Version = "0.11.0",
    [string]$Serial = $env:TESTIMONE_SERIAL,
    [string]$Apk = "",
    [string]$Sums = "",
    [switch]$DryRun,
    [switch]$NoLaunch,
    [switch]$KeepData
)

$ErrorActionPreference = "Continue"
$root = Split-Path -Parent $PSScriptRoot
$adb = if ($env:ANDROID_HOME) { Join-Path $env:ANDROID_HOME "platform-tools\adb.exe" } else { "adb" }
. (Join-Path $PSScriptRoot 'adb-resolve-serial.ps1')
$adb = Resolve-GenomaAdb -Adb $adb
$Serial = Resolve-GenomaAdbSerial -Adb $adb -Serial $Serial -Optional:$DryRun
$appId = "com.genoma.shiftrecorder"
$debugId = "com.genoma.shiftrecorder.debug"
$releaseDir = Join-Path $root "dist\release-v$Version"
if (-not $Apk) { $Apk = Join-Path $releaseDir "ShiftRecorder-$Version.apk" }
if (-not $Sums) { $Sums = Join-Path $releaseDir "SHA256SUMS.txt" }

function Invoke-Adb {
    param([string]$Command)
    return (& $adb -s $Serial shell $Command 2>&1 | Out-String).Trim()
}

Write-Host "[1/5] APK e hash"
if (-not (Test-Path $Apk)) { throw "APK assente: $Apk (scaricare la release v$Version)" }
if (-not (Test-Path $Sums)) { throw "SHA256SUMS assente: $Sums" }
$expected = (Select-String -Path $Sums -Pattern "([0-9a-f]{64})" | Select-Object -First 1).Matches.Groups[1].Value
$actual = (Get-FileHash -Algorithm SHA256 -Path $Apk).Hash.ToLowerInvariant()
if ($expected -ne $actual) { throw "sha256 NON coincide: atteso $expected, reale $actual" }
Write-Host "    sha256 OK: $actual"

Write-Host "[2/5] Dispositivo"
if ($DryRun) {
    Write-Host "    (dry) $adb -s $Serial get-state"
} else {
    if (-not $Serial) { throw "Seriale assente: usare -Serial o `$env:TESTIMONE_SERIAL" }
    $state = (& $adb -s $Serial get-state 2>&1 | Out-String).Trim()
    if ($state -ne "device") { throw "Dispositivo $Serial non pronto (stato: $state)" }
    Write-Host "    device $Serial pronto"
}

Write-Host "[3/5] Disinstallazione build precedente"
if ($KeepData) {
    Write-Host "    -KeepData: aggiornamento in place, dati e permessi conservati"
} else {
    foreach ($id in @($appId, $debugId)) {
        if ($DryRun) {
            Write-Host "    (dry) $adb -s $Serial uninstall $id"
        } else {
            & $adb -s $Serial uninstall $id 2>&1 | Out-Host
        }
    }
}

Write-Host "[4/5] Installazione APK ufficiale"
if ($DryRun) {
    Write-Host "    (dry) $adb -s $Serial install -r `"$Apk`""
} else {
    & $adb -s $Serial install -r $Apk | Out-Host
    if ($LASTEXITCODE -ne 0) { throw "Installazione fallita (exit $LASTEXITCODE)" }
}

Write-Host "[5/5] Verifica versione e avvio"
if ($DryRun) {
    Write-Host "    (dry) dumpsys package $appId | versionName/versionCode"
    Write-Host "    (dry) am start -W -n $appId/com.genoma.shiftrecorder.MainActivity"
    Write-Host "DRY: nessuna modifica al dispositivo"
    exit 0
}

$package = Invoke-Adb "dumpsys package $appId | grep -E 'versionName|versionCode'"
$versionName = ([regex]::Match($package, "versionName=(\S+)")).Groups[1].Value
$versionCode = ([regex]::Match($package, "versionCode=(\d+)")).Groups[1].Value
if ($versionName -ne $Version) { throw "versionName installato '$versionName' diverso da '$Version'" }
Write-Host "    installato: versionName=$versionName versionCode=$versionCode"

$pidValue = (Invoke-Adb "pidof $appId").Trim()
if ($NoLaunch) {
    if ($pidValue) { Write-Host "    processo gia' attivo: $pidValue" } else { Write-Host "    avvio saltato (-NoLaunch)" }
    exit 0
}

$launch = (& $adb -s $Serial shell am start -W -n "$appId/com.genoma.shiftrecorder.MainActivity" 2>&1 | Out-String).Trim()
Start-Sleep -Seconds 3
$pidValue = (Invoke-Adb "pidof $appId").Trim()
$top = (Invoke-Adb "dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -1").Trim()
if (-not $pidValue) { throw "App non in esecuzione dopo l'avvio: $launch" }
if ($top -notlike "*$appId*") { throw "Activity del prodotto non in primo piano: $top" }
Write-Host "    processo=$pidValue"
Write-Host "    in primo piano: $top"
Write-Host "OK: v$Version installata pulita e avviata"
