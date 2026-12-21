[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [string]$Server,

    [string]$SshUser = "root",

    [Parameter(Mandatory = $true)]
    [string]$SshKey,

    [string]$RemoteDir = "/opt/waygo",

    [switch]$SkipBackendBuild,

    [switch]$SkipFrontendBuild
)

$ErrorActionPreference = "Stop"
$projectRoot = $PSScriptRoot
$releaseDir = Join-Path $env:TEMP "waygo-release"
$jarPath = Join-Path $projectRoot "backend\target\waygo-backend-0.1.0-SNAPSHOT.jar"
$frontendDist = Join-Path $projectRoot "frontend\dist"
$remote = "${SshUser}@${Server}"

function Invoke-Checked {
    param(
        [string]$Command,
        [string[]]$Arguments
    )

    & $Command @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "命令执行失败（退出码 $LASTEXITCODE）: $Command $($Arguments -join ' ')"
    }
}

if (-not (Test-Path -LiteralPath $SshKey -PathType Leaf)) {
    throw "找不到 SSH 私钥: $SshKey"
}
if ($RemoteDir -notmatch '^/[A-Za-z0-9._/-]+$' -or $RemoteDir -eq '/') {
    throw "RemoteDir 必须是服务器上的绝对目录路径，且不能包含引号或 shell 特殊字符。"
}
if ($Server -match '[\s''"`$;&|<>]') {
    throw "Server 只能填写主机名或 IP 地址。"
}

Push-Location $projectRoot
try {
    if (-not $SkipFrontendBuild) {
        Invoke-Checked "npm" @("ci", "--prefix", "frontend")
        Invoke-Checked "npm" @("run", "build", "--prefix", "frontend")
    }

    if (-not $SkipBackendBuild) {
        $maven = if (Test-Path -LiteralPath ".\mvnw.cmd") { ".\mvnw.cmd" } else { "mvn" }
        Invoke-Checked $maven @("-B", "-pl", "backend", "-am", "clean", "package", "-DskipTests")
    }

    if (-not (Test-Path -LiteralPath $jarPath -PathType Leaf)) {
        throw "找不到后端 JAR: $jarPath"
    }
    if (-not (Test-Path -LiteralPath $frontendDist -PathType Container)) {
        throw "找不到前端构建目录: $frontendDist"
    }

    Remove-Item -LiteralPath $releaseDir -Recurse -Force -ErrorAction SilentlyContinue
    New-Item -ItemType Directory -Path (Join-Path $releaseDir "frontend") -Force | Out-Null
    Copy-Item -LiteralPath $jarPath -Destination (Join-Path $releaseDir "app.jar")
    Copy-Item -Path (Join-Path $frontendDist "*") -Destination (Join-Path $releaseDir "frontend") -Recurse -Force

    Invoke-Checked "ssh" @(
        "-i", $SshKey,
        $remote,
        "mkdir -p '$RemoteDir/app' '$RemoteDir/frontend' '$RemoteDir/frontend.new' '$RemoteDir/data/avatars' '$RemoteDir/backups'"
    )

    Invoke-Checked "scp" @(
        "-i", $SshKey,
        (Join-Path $releaseDir "app.jar"),
        "${remote}:${RemoteDir}/app.jar"
    )
    Invoke-Checked "scp" @(
        "-i", $SshKey,
        "-r",
        (Join-Path $releaseDir "frontend\*"),
        "${remote}:${RemoteDir}/frontend.new"
    )

    $remoteCommand = @"
set -e
rm -rf '$RemoteDir/frontend'
mv '$RemoteDir/frontend.new' '$RemoteDir/frontend'
cd '$RemoteDir'
docker compose --env-file .env -f compose.yaml up -d --build backend
docker compose -f compose.yaml ps
docker compose -f compose.yaml logs --tail=80 backend
nginx -t
systemctl reload nginx
curl --fail --silent --show-error http://127.0.0.1:8080/actuator/health
echo
"@

    Invoke-Checked "ssh" @("-i", $SshKey, $remote, $remoteCommand)
    Write-Host "WAYGO 发布完成。"
}
finally {
    Pop-Location
}
