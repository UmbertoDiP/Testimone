<#
    Genera il keystore di release di Shift Recorder e stampa i 4 secret da caricare su GitHub.
    Il keystore e i segreti NON vanno nel repository: restano nel vault Genoma.

    Uso:
      powershell -NoProfile -File scripts/create-release-keystore.ps1
      powershell -NoProfile -File scripts/create-release-keystore.ps1 -KeystorePath "$env:USERPROFILE\testimone-release.jks"
#>
param(
    [string]$KeystorePath = "$env:USERPROFILE\testimone-release.jks",
    [string]$Alias = "shiftrecorder",
    [string]$Dname = "CN=Shift Recorder, OU=Mobile, O=Shift Recorder, L=Milano, C=IT"
)

$ErrorActionPreference = "Stop"
$keytool = "C:\Program Files\Java\jdk-17\bin\keytool.exe"
if (-not (Test-Path $keytool)) { throw "keytool non trovato in $keytool" }

$vaultDir = Split-Path -Parent $KeystorePath
New-Item -ItemType Directory -Force -Path $vaultDir | Out-Null

if (Test-Path $KeystorePath) {
    Write-Host "Keystore gia' presente: $KeystorePath (nessuna sovrascrittura)"
} else {
    # Password casuale robusta, generata qui e mostrata una sola volta.
    $bytes = New-Object byte[] 24
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    $password = [Convert]::ToBase64String($bytes).Replace("/", "a").Replace("+", "b").Replace("=", "")

    & $keytool -genkeypair -v `
        -keystore $KeystorePath `
        -alias $Alias `
        -keyalg RSA -keysize 4096 -validity 10000 `
        -storepass $password -keypass $password `
        -dname $Dname | Out-Host

    $password | Set-Content -Path "$KeystorePath.password.txt" -Encoding ASCII -NoNewline
    Write-Host "Keystore creato."
}

$secretFile = "$KeystorePath.password.txt"
if (-not (Test-Path $secretFile)) { throw "File password mancante: $secretFile" }
$storePassword = (Get-Content $secretFile -Raw).Trim()
$base64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($KeystorePath))

Write-Host ""
Write-Host "Secret da caricare su GitHub (valori nei file, MAI in chat):"
Write-Host "  KEYSTORE_BASE64    -> $KeystorePath.base64.txt"
Write-Host "  KEYSTORE_PASSWORD  -> $secretFile"
Write-Host "  KEY_ALIAS          = $Alias"
Write-Host "  KEY_PASSWORD       -> $secretFile"
Write-Host ""
Write-Host "Comandi gh (se il repo esiste gia'):"
Write-Host "  gh secret set KEYSTORE_BASE64 --body `"`$(Get-Content '$KeystorePath.base64.txt' -Raw)`""
Write-Host "  gh secret set KEYSTORE_PASSWORD --body `"`$(Get-Content '$secretFile' -Raw)`""
Write-Host "  gh secret set KEY_ALIAS --body `"$Alias`""
Write-Host "  gh secret set KEY_PASSWORD --body `"`$(Get-Content '$secretFile' -Raw)`""
