# ==============================================================================
# Routevya — Secure, Idempotent Local MySQL 8.4 Setup Script (Windows PowerShell)
# ==============================================================================
# Security guarantees:
# - Does NOT use MYSQL_PWD (deprecated/insecure per MySQL documentation).
# - Does NOT pass passwords via command-line arguments.
# - Uses a temporary MySQL option file (--defaults-extra-file) protected by a
#   restrictive Windows ACL (current user FullControl only, inheritance removed),
#   zero-overwritten and deleted inside a finally block.
# - Never prints generated or entered passwords.
# - Separates runtime DML user (routevya_app) from Flyway DDL user
#   (routevya_migrator), both matched to TCP host 127.0.0.1.
# - Safe to rerun: never resets existing passwords unless -RotatePasswords is
#   explicitly specified and confirmed.
# ==============================================================================

[CmdletBinding()]
param(
  [string]$DatabaseName = 'bus_booking_db',
  [string]$DbHost = '127.0.0.1',
  [int]$DbPort = 3306,
  [string]$AppUser = 'routevya_app',
  [string]$MigratorUser = 'routevya_migrator',
  [switch]$RotatePasswords
)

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

function ConvertFrom-SecureToPlain([Security.SecureString]$SecureValue) {
  $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($SecureValue)
  try {
    return [Runtime.InteropServices.Marshal]::PtrToStringAuto($bstr)
  } finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
  }
}

function New-RandomPassword([int]$Length = 28) {
  $chars = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789'
  $bytes = New-Object byte[] $Length
  $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
  try {
    $rng.GetBytes($bytes)
  } finally {
    $rng.Dispose()
  }
  return -join ($bytes | ForEach-Object { $chars[$_ % $chars.Length] })
}

function Escape-MySqlOptionValue([string]$Value) {
  # Wrap in double quotes and escape backslashes/quotes per MySQL option-file syntax.
  return '"' + ($Value -replace '\\', '\\\\' -replace '"', '\"') + '"'
}

function New-TempMySqlOptionFile {
  param(
    [string]$User,
    [string]$Password,
    [string]$HostName,
    [int]$Port
  )

  $fileName = "routevya-mysql-$([guid]::NewGuid().ToString('N')).cnf"
  $path = Join-Path $env:TEMP $fileName

  # Create empty file first and restrict ACL BEFORE writing secret contents.
  New-Item -ItemType File -Path $path -Force | Out-Null
  $acl = New-Object System.Security.AccessControl.FileSecurity
  $acl.SetAccessRuleProtection($true, $false) # disable inheritance, drop inherited rules
  $currentSid = [Security.Principal.WindowsIdentity]::GetCurrent().User
  $rule = New-Object System.Security.AccessControl.FileSystemAccessRule(
    $currentSid,
    [System.Security.AccessControl.FileSystemRights]::FullControl,
    [System.Security.AccessControl.AccessControlType]::Allow
  )
  $acl.AddAccessRule($rule)
  Set-Acl -Path $path -AclObject $acl

  $lines = @(
    '[client]',
    "user=$(Escape-MySqlOptionValue $User)",
    "password=$(Escape-MySqlOptionValue $Password)",
    "host=$HostName",
    "port=$Port",
    'protocol=TCP'
  )
  $utf8NoBom = New-Object System.Text.UTF8Encoding($false)
  [System.IO.File]::WriteAllLines($path, $lines, $utf8NoBom)
  return $path
}

function Remove-TempOptionFile([string]$Path) {
  if ($Path -and (Test-Path $Path)) {
    try {
      $len = (Get-Item $Path).Length
      if ($len -gt 0) {
        $zeros = New-Object byte[] $len
        [System.IO.File]::WriteAllBytes($Path, $zeros)
      }
    } finally {
      Remove-Item -Path $Path -Force -ErrorAction SilentlyContinue
    }
  }
}

function Invoke-MySqlWithOptionFile {
  param(
    [string]$OptionFile,
    [string]$Sql,
    [string]$Database = '',
    [switch]$SilentTuples
  )

  # --defaults-extra-file MUST be the first option passed to mysql.exe
  $argsList = @("--defaults-extra-file=$OptionFile")
  if ($Database) {
    $argsList += "--database=$Database"
  }
  if ($SilentTuples) {
    $argsList += @('-N', '-B')
  }

  $output = $Sql | & $mysqlExe @argsList
  if ($LASTEXITCODE -ne 0) {
    throw "MySQL command failed (exit code $LASTEXITCODE). Check credentials and server availability."
  }
  return $output
}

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

function Get-EnvValue([string[]]$Content, [string]$Key) {
  $pattern = "^$([regex]::Escape($Key))=(.*)$"
  foreach ($line in $Content) {
    if ($line -match $pattern) {
      return $Matches[1]
    }
  }
  return $null
}

$secureRoot = Read-Host -Prompt 'Enter local MySQL root password (hidden input)' -AsSecureString
$rootPwd = ConvertFrom-SecureToPlain $secureRoot
$adminOpt = $null

if (-not (Test-Path $envPath)) {
  Copy-Item $envExamplePath $envPath
}
$envLines = Get-Content $envPath

$dbUrl = "jdbc:mysql://${DbHost}:${DbPort}/${DatabaseName}?useSSL=false&allowPublicKeyRetrieval=true&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&preserveInstants=false"
$appPwdToWrite = $null
$migratorPwdToWrite = $null
$doRotate = $false

try {
  $adminOpt = New-TempMySqlOptionFile -User 'root' -Password $rootPwd -HostName $DbHost -Port $DbPort
  $rootPwd = $null

  # 1. Inspect existing database and users without mutating anything.
  $dbExistsRaw = Invoke-MySqlWithOptionFile -OptionFile $adminOpt -SilentTuples `
    -Sql "SELECT COUNT(*) FROM INFORMATION_SCHEMA.SCHEMATA WHERE SCHEMA_NAME = '$DatabaseName';"
  $dbExists = ([int]($dbExistsRaw | Select-Object -First 1)) -gt 0

  $appExistsRaw = Invoke-MySqlWithOptionFile -OptionFile $adminOpt -SilentTuples `
    -Sql "SELECT COUNT(*) FROM mysql.user WHERE user = '$AppUser' AND host = '$DbHost';"
  $appExists = ([int]($appExistsRaw | Select-Object -First 1)) -gt 0

  $migratorExistsRaw = Invoke-MySqlWithOptionFile -OptionFile $adminOpt -SilentTuples `
    -Sql "SELECT COUNT(*) FROM mysql.user WHERE user = '$MigratorUser' AND host = '$DbHost';"
  $migratorExists = ([int]($migratorExistsRaw | Select-Object -First 1)) -gt 0

  Write-Output "Status check: database=$dbExists, $AppUser=$appExists, $MigratorUser=$migratorExists (host=$DbHost)"

  if ($RotatePasswords) {
    $confirm = Read-Host -Prompt "Type YES to rotate passwords for existing accounts ($AppUser / $MigratorUser)"
    if ($confirm -ceq 'YES') {
      $doRotate = $true
    } else {
      Write-Output 'Password rotation cancelled. Existing passwords will be preserved.'
    }
  }

  # 2. Ensure database exists (never drop or recreate).
  if (-not $dbExists) {
    Invoke-MySqlWithOptionFile -OptionFile $adminOpt -Sql @"
CREATE DATABASE ${DatabaseName}
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;
"@
    Write-Output "Created database '${DatabaseName}' (utf8mb4)."
  } else {
    Write-Output "Database '${DatabaseName}' already exists (preserved)."
  }

  # 3. Create or preserve runtime DML account (routevya_app).
  if (-not $appExists) {
    $appPwdToWrite = New-RandomPassword
    Invoke-MySqlWithOptionFile -OptionFile $adminOpt -Sql `
      "CREATE USER '${AppUser}'@'${DbHost}' IDENTIFIED BY '${appPwdToWrite}';"
    Write-Output "Created user '${AppUser}'@'${DbHost}'."
  } elseif ($doRotate) {
    $appPwdToWrite = New-RandomPassword
    Invoke-MySqlWithOptionFile -OptionFile $adminOpt -Sql `
      "ALTER USER '${AppUser}'@'${DbHost}' IDENTIFIED BY '${appPwdToWrite}';"
    Write-Output "Rotated password for '${AppUser}'@'${DbHost}'."
  } else {
    Write-Output "User '${AppUser}'@'${DbHost}' already exists (password preserved)."
  }

  # Enforce least-privilege DML-only grants on routevya_app (revoke any legacy DDL grants safely).
  $existingAppPrivs = Invoke-MySqlWithOptionFile -OptionFile $adminOpt -SilentTuples -Sql `
    "SELECT PRIVILEGE_TYPE FROM INFORMATION_SCHEMA.SCHEMA_PRIVILEGES WHERE GRANTEE = '''${AppUser}''@''${DbHost}''' AND TABLE_SCHEMA = '${DatabaseName}';"
  $ddlToRevoke = @('CREATE', 'ALTER', 'INDEX', 'DROP', 'REFERENCES', 'TRIGGER') |
    Where-Object { $existingAppPrivs -contains $_ }
  if ($ddlToRevoke.Count -gt 0) {
    $revokeList = $ddlToRevoke -join ', '
    Invoke-MySqlWithOptionFile -OptionFile $adminOpt -Sql `
      "REVOKE ${revokeList} ON ${DatabaseName}.* FROM '${AppUser}'@'${DbHost}';"
    Write-Output "Revoked legacy DDL privileges ($revokeList) from '${AppUser}'@'${DbHost}'."
  }
  Invoke-MySqlWithOptionFile -OptionFile $adminOpt -Sql `
    "GRANT SELECT, INSERT, UPDATE, DELETE ON ${DatabaseName}.* TO '${AppUser}'@'${DbHost}';"

  # 4. Create or preserve Flyway migration account (routevya_migrator).
  if (-not $migratorExists) {
    $migratorPwdToWrite = New-RandomPassword
    Invoke-MySqlWithOptionFile -OptionFile $adminOpt -Sql `
      "CREATE USER '${MigratorUser}'@'${DbHost}' IDENTIFIED BY '${migratorPwdToWrite}';"
    Write-Output "Created user '${MigratorUser}'@'${DbHost}'."
  } elseif ($doRotate) {
    $migratorPwdToWrite = New-RandomPassword
    Invoke-MySqlWithOptionFile -OptionFile $adminOpt -Sql `
      "ALTER USER '${MigratorUser}'@'${DbHost}' IDENTIFIED BY '${migratorPwdToWrite}';"
    Write-Output "Rotated password for '${MigratorUser}'@'${DbHost}'."
  } else {
    Write-Output "User '${MigratorUser}'@'${DbHost}' already exists (password preserved)."
  }

  # Flyway DDL grants scoped to bus_booking_db.* (no DROP, no TRIGGER, no global privileges).
  Invoke-MySqlWithOptionFile -OptionFile $adminOpt -Sql `
    "GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES ON ${DatabaseName}.* TO '${MigratorUser}'@'${DbHost}';"
  Invoke-MySqlWithOptionFile -OptionFile $adminOpt -Sql 'FLUSH PRIVILEGES;'
} finally {
  $rootPwd = $null
  Remove-TempOptionFile $adminOpt
}

# 5. Persist only newly created / rotated credentials into .env (preserving unrelated lines).
$envLines = Set-EnvLine $envLines 'DB_URL' $dbUrl
$envLines = Set-EnvLine $envLines 'DB_USERNAME' $AppUser
$envLines = Set-EnvLine $envLines 'DB_MIGRATION_USERNAME' $MigratorUser
if ($appPwdToWrite) {
  $envLines = Set-EnvLine $envLines 'DB_PASSWORD' $appPwdToWrite
}
if ($migratorPwdToWrite) {
  $envLines = Set-EnvLine $envLines 'DB_MIGRATION_PASSWORD' $migratorPwdToWrite
}
$utf8NoBom = New-Object System.Text.UTF8Encoding($false)
[System.IO.File]::WriteAllLines($envPath, [string[]]$envLines, $utf8NoBom)

# 6. Verify authentication for BOTH accounts using the same 127.0.0.1 TCP path Spring Boot uses.
$verifyAppPwd = if ($appPwdToWrite) { $appPwdToWrite } else { Get-EnvValue $envLines 'DB_PASSWORD' }
$verifyMigratorPwd = if ($migratorPwdToWrite) { $migratorPwdToWrite } else { Get-EnvValue $envLines 'DB_MIGRATION_PASSWORD' }

foreach ($acct in @(
  @{ Name = $AppUser; Password = $verifyAppPwd; EnvKey = 'DB_PASSWORD' },
  @{ Name = $MigratorUser; Password = $verifyMigratorPwd; EnvKey = 'DB_MIGRATION_PASSWORD' }
)) {
  if (-not $acct.Password -or $acct.Password -match '^<.*>$') {
    Write-Output "Skipping auth verification for '$($acct.Name)': set $($acct.EnvKey) in .env or rerun with -RotatePasswords."
    continue
  }
  $optFile = $null
  try {
    $optFile = New-TempMySqlOptionFile -User $acct.Name -Password $acct.Password -HostName $DbHost -Port $DbPort
    $check = Invoke-MySqlWithOptionFile -OptionFile $optFile -Database $DatabaseName -SilentTuples `
      -Sql 'SELECT DATABASE(), CURRENT_USER();'
    Write-Output "Verified auth: $check"
  } finally {
    Remove-TempOptionFile $optFile
  }
}

$appPwdToWrite = $null
$migratorPwdToWrite = $null
$verifyAppPwd = $null
$verifyMigratorPwd = $null

Write-Output ''
Write-Output 'Local MySQL setup complete (no passwords printed, MYSQL_PWD not used).'
Write-Output 'Next step:'
Write-Output '  Set-Location .\backend'
Write-Output '  .\mvnw.cmd spring-boot:run'
Write-Output 'Then verify: http://localhost:8080/api/v1/health'
