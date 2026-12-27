param([ValidateSet('start','stop','backend','start-issue1','backend-issue1')] [string]$Action='start')
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot

function Initialize-LocalSettings {
    if (!(Test-Path .env)) {
        if ($Action -eq 'stop') { throw 'Missing .env' }
        @(
            "WAYGO_DB_PASSWORD=$([guid]::NewGuid().ToString('N'))"
            "WAYGO_DB_ROOT_PASSWORD=$([guid]::NewGuid().ToString('N'))"
            'WAYGO_DB_PORT=3306'
        ) | Set-Content .env -Encoding ascii
    }
    $settings = Get-Content -Raw .env | ConvertFrom-StringData
    if (!$settings.ContainsKey('WAYGO_TOKEN_ENCRYPTION_KEY')) {
        $tokenKeyBytes = [byte[]]::new(32)
        [System.Security.Cryptography.RandomNumberGenerator]::Fill($tokenKeyBytes)
        "WAYGO_TOKEN_ENCRYPTION_KEY=$([Convert]::ToBase64String($tokenKeyBytes))" | Add-Content .env -Encoding ascii
    }
    if (!$settings.ContainsKey('WAYGO_CONTACT_ENCRYPTION_KEY')) {
        $contactKeyBytes = [byte[]]::new(32)
        [System.Security.Cryptography.RandomNumberGenerator]::Fill($contactKeyBytes)
        "WAYGO_CONTACT_ENCRYPTION_KEY=$([Convert]::ToBase64String($contactKeyBytes))" | Add-Content .env -Encoding ascii
    }
    foreach ($setting in @{
        WAYGO_PUBLIC_URL = 'http://localhost:5173'
        WAYGO_COOKIE_SECURE = 'false'
    }.GetEnumerator()) {
        if (!$settings.ContainsKey($setting.Key)) { "$($setting.Key)=$($setting.Value)" | Add-Content .env -Encoding ascii }
    }
}

if ($Action -eq 'stop') {
    if (!(Test-Path .env)) { throw 'Missing .env' }
    docker compose --profile issue1 stop mysql mailpit
    docker compose -p waygo-issue1 --profile issue1 stop mysql mailpit
    exit $LASTEXITCODE
}

Initialize-LocalSettings
$amapSettings = Get-Content -Raw .env | ConvertFrom-StringData
foreach ($amapName in @('WAYGO_AMAP_ENABLED','WAYGO_AMAP_FORM_USE_ALLOWED','WAYGO_AMAP_WEB_KEY','WAYGO_AMAP_SECURITY_CODE')) {
    if ($amapSettings.ContainsKey($amapName)) {
        [Environment]::SetEnvironmentVariable($amapName, $amapSettings[$amapName])
    }
}
if ($Action -eq 'start-issue1') {
    $env:WAYGO_DB_PORT = '3307'
    docker compose -p waygo-issue1 up -d --wait mysql
    exit $LASTEXITCODE
}

if ($Action -eq 'backend-issue1') {
    $env:WAYGO_STORAGE_PROVIDER = 'local'
    $env:WAYGO_AVATAR_UPLOAD_ENABLED = 'true'
    & $PSCommandPath start-issue1
    if ($LASTEXITCODE) { exit $LASTEXITCODE }
    $localSettings = Get-Content -Raw .env | ConvertFrom-StringData
    $env:WAYGO_TOKEN_ENCRYPTION_KEY = $localSettings.WAYGO_TOKEN_ENCRYPTION_KEY
    $env:WAYGO_CONTACT_ENCRYPTION_KEY = $localSettings.WAYGO_CONTACT_ENCRYPTION_KEY
    $env:WAYGO_DB_PORT = '3307'
    $config = docker compose -p waygo-issue1 --profile issue1 config --format json | ConvertFrom-Json
    $mysql = $config.services.mysql
    $env:WAYGO_PUBLIC_URL = 'http://localhost:5173'
    $env:WAYGO_COOKIE_SECURE = 'false'
    # 当前阶段不接 SMTP，邮件服务不作为本地就绪条件。
    $env:MANAGEMENT_HEALTH_MAIL_ENABLED = 'false'
    $env:WAYGO_DB_PASSWORD = $mysql.environment.MYSQL_PASSWORD
    $env:WAYGO_DB_USERNAME = $mysql.environment.MYSQL_USER
    $env:WAYGO_DB_URL = "jdbc:mysql://127.0.0.1:3307/$($mysql.environment.MYSQL_DATABASE)?serverTimezone=UTC"
    mvn -pl backend spring-boot:run
    exit $LASTEXITCODE
}

docker compose up -d --wait mysql
if ($LASTEXITCODE) { exit $LASTEXITCODE }
if ($Action -eq 'backend') {
    $env:MANAGEMENT_HEALTH_MAIL_ENABLED = 'false'
    $localSettings = Get-Content -Raw .env | ConvertFrom-StringData
    foreach ($name in @('WAYGO_TOKEN_ENCRYPTION_KEY','WAYGO_CONTACT_ENCRYPTION_KEY','WAYGO_PUBLIC_URL','WAYGO_COOKIE_SECURE')) {
        Set-Item -Path "Env:$name" -Value $localSettings[$name]
    }
    $config = docker compose config --format json | ConvertFrom-Json
    if ($LASTEXITCODE) { throw 'Cannot read Compose settings' }
    $mysql = $config.services.mysql
    $env:WAYGO_DB_PASSWORD=$mysql.environment.MYSQL_PASSWORD
    $env:WAYGO_DB_USERNAME=$mysql.environment.MYSQL_USER
    $env:WAYGO_DB_URL="jdbc:mysql://127.0.0.1:$($mysql.ports[0].published)/$($mysql.environment.MYSQL_DATABASE)?serverTimezone=UTC"
    Remove-Variable config,mysql
    mvn -pl backend spring-boot:run
    exit $LASTEXITCODE
}
