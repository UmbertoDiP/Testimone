# Toglie (o rimette) il blocco schermo del telefono, cosi' non serve piu' l'impronta
# ogni volta che lo si collega al PC.
#
# Il PIN non viene mai salvato ne' scritto nel log: lo chiede una volta, lo passa ad adb
# e lo dimentica. Serve perche' Android accetta di disattivare il lucchetto solo da chi
# conosce la credenziale.
#
# Uso:
#   powershell -NoProfile -File scripts/togli-blocco-schermo.ps1
#   powershell -NoProfile -File scripts/togli-blocco-schermo.ps1 -Ripristina
param(
  [switch]$Ripristina
)
$ErrorActionPreference = 'Continue'
$adb = if ($env:ANDROID_HOME) { Join-Path $env:ANDROID_HOME 'platform-tools\adb.exe' } else { 'adb' }
. (Join-Path $PSScriptRoot 'adb-resolve-serial.ps1')
$adb = Resolve-GenomaAdb -Adb $adb
$serial = Resolve-GenomaAdbSerial -Adb $adb -Optional
if (-not $serial) { Write-Output 'FAIL: nessun telefono collegato (ADB)'; exit 1 }

function Stato {
  $value = (& $adb -s $serial shell locksettings get-disabled 2>&1 | Out-String).Trim()
  return ($value -match 'true')
}

if ($Ripristina) {
  & $adb -s $serial shell locksettings set-disabled false 2>&1 | Out-Null
  if (Stato) { Write-Output 'FAIL: lucchetto ancora disattivato'; exit 1 }
  Write-Output 'OK: blocco schermo riattivato'
  exit 0
}

if (Stato) {
  Write-Output 'Gia a posto: il blocco schermo e disattivato, il telefono non chiede l impronta.'
  exit 0
}

$secure = Read-Host -AsSecureString 'PIN del telefono'
$bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
try {
  $pin = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
  & $adb -s $serial shell "locksettings set-disabled true --old $pin" 2>&1 | Out-Null
} finally {
  [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
  $pin = $null
}

if (Stato) {
  Write-Output 'OK: blocco schermo disattivato. Il telefono non chiede piu l impronta.'
} else {
  Write-Output 'FAIL: PIN rifiutato o non impostato. Nessuna modifica.'
  exit 1
}
