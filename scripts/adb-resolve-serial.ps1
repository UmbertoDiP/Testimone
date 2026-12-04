# Genoma ADB serial resolver — un solo posto che sceglie adb e il dispositivo.
#
# Perche' esiste (2026-12-04): con l'USB staccato il seriale USB (`0014515BE000241`) non esiste piu'.
# Il telefono resta raggiungibile in WiFi su `192.168.1.53:5555` e via mDNS (`adb-...`). Questo helper
# risolve:
#   - il binario adb: path esplicito -> $env:ANDROID_HOME -> SDK standard -> PATH
#   - il seriale: esplicito -> $env:TESTIMONE_SERIAL -> unico device -> preferisci TCP IP:port
# Fail-closed se non c'e' nulla (salvo -Optional, per i dry-run che non toccano il dispositivo).
#
# Uso:
#   . "$PSScriptRoot\adb-resolve-serial.ps1"
#   $adb = Resolve-GenomaAdb -Adb $adb
#   $Serial = Resolve-GenomaAdbSerial -Adb $adb -Serial $Serial [-Optional]
function Resolve-GenomaAdb {
  param([string]$Adb = 'adb')
  if ($Adb -and $Adb -ne 'adb' -and (Test-Path $Adb)) { return $Adb }

  $candidates = @()
  if ($env:ANDROID_HOME) { $candidates += (Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe') }
  if ($env:ANDROID_SDK_ROOT) { $candidates += (Join-Path $env:ANDROID_SDK_ROOT 'platform-tools\adb.exe') }
  if ($env:LOCALAPPDATA) { $candidates += (Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe') }
  $candidates += 'C:\Android\platform-tools\adb.exe'
  foreach ($c in $candidates) { if ($c -and (Test-Path $c)) { return $c } }

  $w = (& where.exe adb 2>$null | Select-Object -First 1)
  if ($w -and (Test-Path $w)) { return $w.Trim() }
  return $Adb
}

function Resolve-GenomaAdbSerial {
  param(
    [string]$Adb = 'adb',
    [string]$Serial = $env:TESTIMONE_SERIAL,
    [switch]$Optional
  )
  if ($Serial) { return $Serial }

  $lines = @(& $Adb devices 2>$null | Select-Object -Skip 1 | Where-Object { $_ -match '\s+device$' })
  $serials = @($lines | ForEach-Object { ($_ -split '\s+')[0] } | Where-Object { $_ })

  if ($serials.Count -eq 0) {
    if ($Optional) { return $null }
    throw "Nessun dispositivo ADB connesso. Collega l'USB o esegui scripts\genoma-adb-keepalive.ps1 -Once"
  }
  if ($serials.Count -eq 1) { return $serials[0] }

  # Piu' trasporti per lo stesso telefono (USB + TCP + mDNS): il TCP IP:port e' il piu' stabile.
  $tcp = $serials | Where-Object { $_ -match '^\d{1,3}(\.\d{1,3}){3}:\d+$' } | Select-Object -First 1
  if ($tcp) { return $tcp }
  return $serials[0]
}
