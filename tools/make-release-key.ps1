# Membuat kunci rilis AA Bridge + nilai-nilai untuk secret GitHub.
#
# Jalankan dari root project (folder yang berisi gradlew):
#     powershell -ExecutionPolicy Bypass -File tools\make-release-key.ps1
#
# Yang dihasilkan:
#   tools\release\aabridge-release.jks   keystore (JANGAN di-commit, JANGAN dihapus)
#   keystore.properties                  dipakai build lokal (sudah di-gitignore)
#   tools\release\secrets.txt            nilai untuk 4 secret GitHub (JANGAN di-commit)
#
# PENTING: kunci ini menjadi identitas permanen aplikasi. Simpan file .jks dan passwordnya.
# Kalau hilang, semua pengguna harus uninstall dulu sebelum bisa memasang versi berikutnya.

param(
    [string]$Alias = "aabridge",
    [string]$Dn = "CN=AA Bridge, OU=Mobile, O=AA Bridge, L=Cairo, ST=Cairo, C=EG",
    [int]$ValidityDays = 10000
)

$ErrorActionPreference = "Stop"

# keytool ikut JDK; JAVA_HOME didahulukan, lalu lokasi Adoptium yang ada di mesin ini.
$keytool = $null
foreach ($candidate in @(
    (Join-Path $env:JAVA_HOME "bin\keytool.exe"),
    "C:\Program Files\Eclipse Adoptium\jdk-25.0.3.9-hotspot\bin\keytool.exe",
    "C:\Program Files\Java\jdk-17\bin\keytool.exe"
)) {
    if ($candidate -and (Test-Path $candidate)) { $keytool = $candidate; break }
}
if (-not $keytool) { throw "keytool tidak ditemukan. Set JAVA_HOME ke JDK 17+ lalu jalankan ulang." }

$outDir = Join-Path $PSScriptRoot "release"
New-Item -ItemType Directory -Force -Path $outDir | Out-Null
$store = Join-Path $outDir "aabridge-release.jks"

if (Test-Path $store) {
    throw "Sudah ada $store. Menghapus/menimpanya berarti kehilangan identitas rilis. Pindahkan dulu kalau memang ingin membuat yang baru."
}

# Password acak 32 karakter: tidak perlu diketik manusia, jadi tidak ada alasan memakai yang lemah.
function New-Password {
    $alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"
    $bytes = New-Object byte[] 32
    [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
    -join ($bytes | ForEach-Object { $alphabet[$_ % $alphabet.Length] })
}

$storePass = New-Password
$keyPass = $storePass   # PKCS12 tidak mendukung password kunci berbeda dari password store

Write-Host "Membuat keystore di $store ..."
# keytool menulis progres ke stderr, dan dengan $ErrorActionPreference = "Stop" itu terlihat
# seperti kegagalan. Tangkap outputnya, lalu putuskan dari exit code -- bukan dari teks di stderr.
$keytoolArgs = @(
    "-genkeypair", "-v",
    "-keystore", $store,
    "-storetype", "PKCS12",
    "-alias", $Alias,
    "-keyalg", "RSA", "-keysize", "4096", "-validity", $ValidityDays,
    "-storepass", $storePass, "-keypass", $keyPass,
    "-dname", $Dn
)
$previous = $ErrorActionPreference
$ErrorActionPreference = "Continue"
$genOut = & $keytool @keytoolArgs 2>&1
$genCode = $LASTEXITCODE
$ErrorActionPreference = $previous

if ($genCode -ne 0 -or -not (Test-Path $store)) {
    $genOut | ForEach-Object { Write-Host "  keytool: $_" }
    throw "keytool gagal membuat keystore (exit $genCode)."
}

$b64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($store))

# Blok untuk 4 secret GitHub Actions.
$secrets = @"
AABRIDGE_KEYSTORE_BASE64
------------------------------------------------------------
$b64
------------------------------------------------------------

AABRIDGE_KEYSTORE_PASSWORD
------------------------------------------------------------
$storePass
------------------------------------------------------------

AABRIDGE_KEY_ALIAS
------------------------------------------------------------
$Alias
------------------------------------------------------------

AABRIDGE_KEY_PASSWORD
------------------------------------------------------------
$keyPass
------------------------------------------------------------
"@

$secretsPath = Join-Path $outDir "secrets.txt"
Set-Content -Path $secretsPath -Value $secrets -Encoding ascii

# Build lokal membaca file ini (sudah masuk .gitignore).
$props = @"
storeFile=$store
storePassword=$storePass
keyAlias=$Alias
keyPassword=$keyPass
"@
Set-Content -Path (Join-Path (Get-Location) "keystore.properties") -Value $props -Encoding ascii

# Sidik jari: inilah yang harus dibandingkan dengan APK rilis lama sebelum dipakai.
Write-Host ""
Write-Host "Sidik jari sertifikat (bandingkan dengan APK rilis 1.3.0):"
$ErrorActionPreference = "Continue"
& $keytool -list -v -keystore $store -storepass $storePass -alias $Alias 2>&1 |
    Select-String -Pattern "SHA256:|Alias name:|Valid from:"
$ErrorActionPreference = "Stop"

Write-Host ""
Write-Host "Selesai."
Write-Host "  Keystore      : $store"
Write-Host "  Secret GitHub : $secretsPath"
Write-Host "  Build lokal   : keystore.properties"
Write-Host ""
Write-Host "JANGAN commit file .jks, secrets.txt, atau keystore.properties."
Write-Host "Simpan salinan .jks di tempat aman: tanpa file itu, rilis berikutnya tidak bisa menimpa versi ini."
