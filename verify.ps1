param(
    [ValidateSet('Engineering', 'Unit', 'Integration', 'Full')]
    [string]$Mode = 'Engineering'
)
$ErrorActionPreference = 'Stop'
$originalPath = $env:Path
$mavenArgs = @('-B', '-pl', 'backend', '-am')
switch ($Mode) {
    'Engineering' { $mavenArgs += @('-Pengineering-checks', 'verify') }
    'Unit' { $mavenArgs += @('-Dtest=*Test,!ArchitectureTest,!JavaConventionTest', 'test') }
    'Integration' { $mavenArgs += @('-Dtest=ArchitectureTest,JavaConventionTest', 'verify') }
    'Full' { $mavenArgs += 'verify' }
}
Push-Location $PSScriptRoot
try {
    # Windows 从富文本复制的路径可能含有方向控制字符，导致 Testcontainers 无法解析。
    $env:Path = $env:Path -replace '\p{Cf}', ''
    & mvn @mavenArgs
    exit $LASTEXITCODE
} finally {
    $env:Path = $originalPath
    Pop-Location
}
