# Registra il task "Testimone Keepalive": ogni 5 minuti tiene su Shizuku, turno e ambient.
# Launcher .vbs invisibile (nessuna finestra), come le regole 15/46 del Genoma.
param(
    [switch]$Remove,
    [switch]$Verify
)
$ErrorActionPreference = "Stop"
$repo = "C:\Users\umber\Documents\MyProjects\08-mobile-apps\ShiftRecorder"
$script = Join-Path $repo "scripts\testimone-keepalive.py"
$runDir = Join-Path $env:LOCALAPPDATA "GenomaTestimone"
$vbs = Join-Path $runDir "testimone-keepalive.vbs"
$taskName = "Testimone Keepalive"

if ($Remove) {
    Unregister-ScheduledTask -TaskName $taskName -Confirm:$false -ErrorAction SilentlyContinue
    Write-Host "task rimosso"
    exit 0
}

if ($Verify) {
    $t = Get-ScheduledTask -TaskName $taskName -ErrorAction SilentlyContinue
    if (-not $t) { Write-Host "MANCANTE"; exit 1 }
    $i = Get-ScheduledTaskInfo -TaskName $taskName
    $action = ($t.Actions | Select-Object -First 1)
    Write-Host ("OK task={0} state={1} action={2} {3} last={4} result={5}" -f $t.TaskName, $t.State, $action.Execute, $action.Arguments, $i.LastRunTime, $i.LastTaskResult)
    exit 0
}

New-Item -ItemType Directory -Force -Path $runDir | Out-Null
$python = (Get-Command python).Source
$cmd = '"{0}" "{1}"' -f $python, $script
$vbsBody = @"
Set shell = CreateObject("WScript.Shell")
shell.Run "$cmd", 0, False
"@
Set-Content -Path $vbs -Value $vbsBody -Encoding ASCII

$action = New-ScheduledTaskAction -Execute "wscript.exe" -Argument ('"{0}"' -f $vbs)
$triggerLogon = New-ScheduledTaskTrigger -AtLogOn
$triggerRepeat = New-ScheduledTaskTrigger -Once -At (Get-Date).AddMinutes(1) `
    -RepetitionInterval (New-TimeSpan -Minutes 5) -RepetitionDuration (New-TimeSpan -Days 3650)
$principal = New-ScheduledTaskPrincipal -UserId "$env:USERDOMAIN\$env:USERNAME" -LogonType Interactive -RunLevel Limited
$settings = New-ScheduledTaskSettingsSet -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries `
    -StartWhenAvailable -ExecutionTimeLimit (New-TimeSpan -Minutes 4) -MultipleInstances IgnoreNew

Register-ScheduledTask -TaskName $taskName -Action $action -Trigger @($triggerLogon, $triggerRepeat) `
    -Principal $principal -Settings $settings -Force | Out-Null
Write-Host "task registrato: $taskName -> $vbs"
Start-ScheduledTask -TaskName $taskName
Start-Sleep -Seconds 3
& $PSCommandPath -Verify

