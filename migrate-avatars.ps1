param(
    [string]$Jar = (Join-Path $PSScriptRoot 'backend/target/waygo-backend-0.1.0-SNAPSHOT.jar'),
    [ValidateSet('upload', 'restore')][string]$Direction = 'upload',
    [string[]]$Source = @(),
    [string]$Destination = (Join-Path $PSScriptRoot '.data/avatars'),
    [string]$Report = (Join-Path $PSScriptRoot ('target/avatar-migration-' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff') + '.tsv')),
    [switch]$Execute,
    [switch]$UploadsPaused
)
$ErrorActionPreference = 'Stop'
if (-not (Test-Path -LiteralPath $Jar -PathType Leaf)) { throw "Backend JAR not found: $Jar" }
$migrationArgs = @(
    '-Dloader.main=com.waygo.storage.migration.AvatarMigration',
    '-cp', $Jar, 'org.springframework.boot.loader.launch.PropertiesLauncher',
    '--direction', $Direction, '--destination', $Destination, '--report', $Report
)
foreach ($sourcePath in $Source) { $migrationArgs += @('--source', $sourcePath) }
if ($Execute) { $migrationArgs += '--execute' }
if ($UploadsPaused) { $migrationArgs += '--uploads-paused' }
& java @migrationArgs
exit $LASTEXITCODE
