# ==============================================================================
# Routevya — Secure Local MySQL 8.4 Setup Script (Windows PowerShell)
# ==============================================================================
# 1. Prompts for your local MySQL `root` password via masked input (never echoed).
# 2. Creates `bus_booking_db` (utf8mb4) if missing.
# 3. Creates dedicated least-privilege user `routevya_app`@`localhost`.
# 4. Generates a fresh random password for `routevya_app` and writes it directly
#    to the Git-ignored `.env` file without printing any password.
# 5. Verifies `routevya_app` can authenticate to `bus_booking_db`.
# ==============================================================================

$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent $PSScriptRoot
$envPath = Join-Path $repoRoot '.env'
$envExamplePath = Join-Path $repoRoot '.env.example'

$mysqlExe = Get-Command mysql -ErrorAction SilentlyContinue | Select-Object -ExpandProperty Source -First 1
if (-not $mysqlExe) {
  $candidate = 'C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe'
  if (Test-Path $candidate) {
    $mysqlExe = $candidate
  } else {
    throw 'mysql.exe was not found. Ensure MySQL 8.4 Client/Server is installed and in PATH.'
  }
}

$service = Get-Service -Name 'MySQL84' -ErrorAction SilentlyContinue
if ($service -and $service.Status -ne 'Running') {
  throw "MySQL84 service is currently '$($service.Status)'. Start it before running this script."
}

$secureRoot = Read-Host -Prompt 'Enter local MySQL root password (input hidden)' -AsSecureString
$bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secureRoot)
try {
  $rootPwd = [Runtime.InteropServices.Marshal]::PtrToStringAuto($bstr)
} finally {
  [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
}

# Generate a cryptographically strong random alphanumeric password (24 chars)
$chars = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789'
$bytes = New-Object byte[] 24
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$appPwd = -join ($bytes | ForEach-Object { $chars[$_ % $chars.Length] })

$sql = @"
CREATE DATABASE IF NOT EXISTS bus_booking_db
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

CREATE USER IF NOT EXISTS 'routevya_app'@'localhost' IDENTIFIED BY '$appPwd';
ALTER USER 'routevya_app'@'localhost' IDENTIFIED BY '$appPwd';

GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, DROP, REFERENCES, TRIGGER
  ON bus_booking_db.* TO 'routevya_app'@'localhost';

FLUSH PRIVILEGES;
"@

Write-Output 'Configuring bus_booking_db and routevya_app...'
$env:MYSQL_PWD = $rootPwd
try {
  $sql | & $mysqlExe --user=root --protocol=TCP --host=127.0.0.1 --port=3306
  if ($LASTEXITCODE -ne 0) {
    throw 'MySQL administrative setup failed. Verify the root password and that MySQL 8.4 is listening on port 3306.'
  }
} finally {
  Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
  $rootPwd = $null
}

Write-Output 'Verifying routevya_app authentication...'
$env:MYSQL_PWD = $appPwd
try {
  'SELECT DATABASE(), CURRENT_USER();' | & $mysqlExe --user=routevya_app --protocol=TCP --host=127.0.0.1 --port=3306 --database=bus_booking_db -N
  if ($LASTEXITCODE -ne 0) {
    throw 'Verification failed: routevya_app could not connect to bus_booking_db.'
  }
} finally {
  Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
}

if (-not (Test-Path $envPath)) {
  Copy-Item $envExamplePath $envPath
}

$lines = Get-Content $envPath
$dbUrl = 'jdbc:mysql://localhost:3306/bus_booking_db?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Kolkata'

function Set-EnvLine([string[]]$Content, [string]$Key, [string]$Value) {
  $pattern = "^$([regex]::Escape($Key))="
  $found = $false
  $updated = foreach ($line in $Content) {
    if ($line -match $pattern) {
      $found = $true
      "$Key=$Value"
    } else {
      $line
    }
  }
  if (-not $found) {
    $updated += "$Key=$Value"
  }
  return ,$updated
}

$lines = Set-EnvLine $lines 'DB_URL' $dbUrl
$lines = Set-EnvLine $lines 'DB_USERNAME' 'routevya_app'
$lines = Set-EnvLine $lines 'DB_PASSWORD' $appPwd
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllLines($envPath, [string[]]$lines, $utf8NoBom)
$appPwd = $null

Write-Output 'Success! Local .env updated for routevya_app (no passwords printed).'
Write-Output 'Next step: run `cd backend; .\mvnw.cmd spring-boot:run` to verify Flyway + /api/v1/health.'
