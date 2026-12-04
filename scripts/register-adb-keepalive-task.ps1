# Genoma ADB Keepalive — registrazione presidio (AtLogOn + ogni 5 minuti, invisibile).
#
# Perche' esiste (2026-12-04): l'owner stacca l'USB e lascia il telefono in WiFi. Il keepalive deve
# girare da solo, invisibile, e riaprire il trasporto ADB quando cade. Prima via = Task Scheduler
# (`schtasks`, la preferita). Se il Task Scheduler nega l'accesso (utente non elevato), il presidio
# passa dal loop `.vbs` in `HKCU\SOFTWARE\Microsoft\Windows\CurrentVersion\Run`, avviato subito via
# WMI (regole 15/46: nessuna finestra, nessun furto di focus; marker nel FILE di log, regola 16).
#
# Uso:
#   powershell -NoProfile -File scripts/register-adb-keepalive-task.ps1 -Register
#   powershell -NoProfile -File scripts/register-adb-keepalive-task.ps1 -Verify
#   powershell -NoProfile -File scripts/register-adb-keepalive-task.ps1 -Remove
param(
  [switch]$Register,
  [switch]$Verify,
  [switch]$Remove
)
$ErrorActionPreference = 'Stop'
$TaskName = 'Genoma ADB Keepalive'
$RunKey = 'HKCU:\SOFTWARE\Microsoft\Windows\CurrentVersion\Run'
$RunValue = 'GenomaADBKeepalive'
$repo = Split-Path -Parent $PSScriptRoot
$vbs = Join-Path $PSScriptRoot 'adb-keepalive-run.vbs'
$loop = Join-Path $PSScriptRoot 'adb-keepalive-loop.vbs'
$keepalive = Join-Path $PSScriptRoot 'genoma-adb-keepalive.ps1'
$cfg = Join-Path $PSScriptRoot 'adb-keepalive.json'
$logPath = [Environment]::ExpandEnvironmentVariables((Get-Content $cfg -Raw | ConvertFrom-Json).log)

function Ok([string]$msg) { Write-Output "OK $msg"; exit 0 }
function Ko([string]$msg) { Write-Output "FAIL $msg"; exit 1 }

foreach ($f in @($vbs, $loop, $keepalive, $cfg)) {
  if (-not (Test-Path $f)) { Ko "file mancante: $f" }
}

function TaskInstalled { return ((schtasks /Query /TN $TaskName 2>$null) -and $LASTEXITCODE -eq 0) }
function RunInstalled { return ((Get-ItemProperty -Path $RunKey -Name $RunValue -ErrorAction SilentlyContinue) -ne $null) }
function LoopAlive {
  $n = @(Get-CimInstance Win32_Process -Filter "Name='wscript.exe'" -ErrorAction SilentlyContinue |
    Where-Object { $_.CommandLine -like '*adb-keepalive-loop.vbs*' }).Count
  return ($n -gt 0)
}

if ($Remove) {
  if (TaskInstalled) { schtasks /Delete /TN $TaskName /F 2>&1 | Out-Null }
  if (RunInstalled) { Remove-ItemProperty -Path $RunKey -Name $RunValue -Force -ErrorAction SilentlyContinue }
  Get-CimInstance Win32_Process -Filter "Name='wscript.exe'" -ErrorAction SilentlyContinue |
    Where-Object { $_.CommandLine -like '*adb-keepalive-loop.vbs*' } |
    ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
  Ok 'presidio rimosso (task e Run key)'
}

if ($Register) {
  $via = @()
  if (-not (TaskInstalled)) {
    schtasks /Create /TN $TaskName /TR ('wscript.exe "' + $vbs + '"') /SC MINUTE /MO 5 /F /RL LIMITED 2>&1 | Out-Null
    if ($LASTEXITCODE -eq 0 -and (TaskInstalled)) { $via += 'task-2min' }
  } else { $via += 'task-2min' }

  # Fallback (o complemento): loop invisibile al logon, utile se il task e' negato o se si vuole
  # comunque ripartire senza privilegi dopo un riavvio.
  if (-not (RunInstalled)) {
    Set-ItemProperty -Path $RunKey -Name $RunValue -Value ('wscript.exe "' + $loop + '"') -Type String
    $via += 'run-loop'
  } else { $via += 'run-loop' }

  if (-not (LoopAlive)) {
    Invoke-CimMethod -ClassName Win32_Process -MethodName Create -Arguments @{
      CommandLine = 'wscript.exe "' + $loop + '"'
    } | Out-Null
    Start-Sleep -Seconds 1
    if (LoopAlive) { $via += 'loop-started' }
  } else { $via += 'loop-active' }

  # Prima esecuzione reale (riceve lo stato del telefono subito).
  powershell -NoProfile -ExecutionPolicy Bypass -File $keepalive -Once 2>&1 | Out-Null
  if ($LASTEXITCODE -ne 0) { Ko ('keepalive non verde — presidio registrato ma telefono offline') }
  Ok ('presidio attivo: ' + ($via -join ', '))
}

if ($Verify) {
  $ok = $true
  $notes = @()
  if (TaskInstalled) { $notes += 'task-2min' } else { $notes += 'task-assente(fallback-run)' }
  if (RunInstalled) { $notes += 'run-loop' } else { $notes += 'run-assente'; $ok = $false }
  if (LoopAlive) { $notes += 'loop-vivo' } else { $notes += 'loop-morto'; $ok = $false }

  $run = powershell -NoProfile -ExecutionPolicy Bypass -File $keepalive -Once 2>&1 | Out-String
  if ($LASTEXITCODE -ne 0) { $notes += 'telefono-offline'; $ok = $false } else { $notes += 'telefono-online' }
  if (Test-Path $logPath) {
    $fresh = (Get-Item $logPath).LastWriteTime
    $notes += ('log-fresco=' + [bool]($fresh -gt (Get-Date).AddMinutes(-10)))
  }

  if ($ok) { Ok ('verifica verde: ' + ($notes -join ', ')) } else { Ko ('verifica rossa: ' + ($notes -join ', ')) }
}

Write-Output 'uso: -Register | -Verify | -Remove'
exit 2
