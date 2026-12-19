param([ValidateSet('start','stop','backend')] [string]$Action='start')
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
if (!(Test-Path .env)) {
    if ($Action -eq 'stop') { throw 'Missing .env' }
    @(
        "WAYGO_DB_PASSWORD=$([guid]::NewGuid().ToString('N'))"
        "WAYGO_DB_ROOT_PASSWORD=$([guid]::NewGuid().ToString('N'))"
        'WAYGO_DB_PORT=3306'
    ) | Set-Content .env -Encoding ascii
}
if ($Action -eq 'stop') {
    docker compose stop mysql
    exit $LASTEXITCODE
}
docker compose up -d --wait mysql
if ($LASTEXITCODE) { exit $LASTEXITCODE }
if ($Action -eq 'backend') {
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
