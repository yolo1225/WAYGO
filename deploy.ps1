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
$releaseDir = Join-Path $env:USERPROFILE ("waygo-release-" + [guid]::NewGuid().ToString("N"))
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
        "mkdir -p '$RemoteDir/app' '$RemoteDir/frontend' '$RemoteDir/backups' && rm -rf '$RemoteDir/frontend.new' && mkdir -p '$RemoteDir/frontend.new'"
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

    $remoteScriptPath = Join-Path $releaseDir "deploy-remote.sh"
    Invoke-Checked "scp" @(
        "-i", $SshKey,
        (Join-Path $projectRoot "deploy\compose.amap.yaml"),
        "${remote}:${RemoteDir}/compose.amap.generated.yaml"
    )
    $remoteScript = @'
#!/usr/bin/env bash
set -euo pipefail
trap 'rm -f "$0"' EXIT
remote_dir='__REMOTE_DIR__'
test -f "$remote_dir/.env"
test -f "$remote_dir/compose.yaml"
cd "$remote_dir"
compose_args=(--env-file .env -f compose.yaml)
compose_args+=(-f compose.amap.generated.yaml)
if [ -f compose.oss.yaml ]; then
  compose_args+=(-f compose.oss.yaml)
fi
docker compose "${compose_args[@]}" config >/dev/null
docker compose "${compose_args[@]}" build backend
rm -rf "$remote_dir/frontend"
mv "$remote_dir/frontend.new" "$remote_dir/frontend"
docker compose "${compose_args[@]}" up -d backend
docker compose "${compose_args[@]}" ps
docker compose "${compose_args[@]}" logs --tail=80 backend
nginx -t
systemctl reload nginx
health_response=''
attempt=0
while [ "$attempt" -lt 30 ]; do
  health_response=$(curl --fail --silent http://127.0.0.1:8080/actuator/health/liveness 2>/dev/null || true)
  if [ -n "$health_response" ]; then
    printf '%s\n' "$health_response"
    exit 0
  fi
  attempt=$((attempt + 1))
  sleep 2
done
echo "Backend health check did not become ready." >&2
docker compose "${compose_args[@]}" ps >&2
docker compose "${compose_args[@]}" logs --tail=150 backend >&2
exit 1
'@
    $remoteScript.Replace("__REMOTE_DIR__", $RemoteDir) | Set-Content -LiteralPath $remoteScriptPath -Encoding ascii

    Invoke-Checked "scp" @(
        "-i", $SshKey,
        $remoteScriptPath,
        "${remote}:${RemoteDir}/deploy-remote.sh"
    )
    Invoke-Checked "ssh" @("-i", $SshKey, $remote, "bash '$RemoteDir/deploy-remote.sh'")
    Write-Host "WAYGO 发布完成。"
}
finally {
    Pop-Location
}
