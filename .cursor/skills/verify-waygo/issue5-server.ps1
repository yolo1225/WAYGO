param(
    [ValidateRange(1024, 65535)][int]$Port = 18080,
    [ValidateRange(1024, 65535)][int]$ControlPort = 18085
)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../../..')).Path
if (!$env:WAYGO_ISSUE5_CONTROL_TOKEN -or $env:WAYGO_ISSUE5_CONTROL_TOKEN.Length -lt 24) {
    throw 'Set the same WAYGO_ISSUE5_CONTROL_TOKEN (at least 24 characters) in the server and runner terminals.'
}
if ($Port -eq $ControlPort) { throw 'Application and clock control ports must differ.' }
$originalPath = $env:Path
$originalControlPort = $env:WAYGO_ISSUE5_CONTROL_PORT
Push-Location $repo
try {
    $env:Path = $env:Path -replace '\p{Cf}', ''
    $env:WAYGO_ISSUE5_CONTROL_PORT = [string]$ControlPort
    $classpathFile = Join-Path $repo 'backend/target/issue5-test-classpath.txt'
    & mvn -B -pl backend -DskipTests test-compile dependency:build-classpath "-Dmdep.outputFile=$classpathFile" -DincludeScope=test
    if ($LASTEXITCODE) { throw 'Issue 5 test-classpath compilation failed.' }
    $classpath = @(
        'backend/target/test-classes',
        'backend/target/classes',
        (Get-Content -LiteralPath $classpathFile -Raw).Trim()
    ) -join [IO.Path]::PathSeparator
    # A Java argument file avoids Windows command-line limits with the test classpath.
    $javaArgumentsFile = Join-Path $repo 'backend/target/issue5-java-arguments.txt'
    $classpath = $classpath.Replace($repo + '\', '').Replace('\', '/')
    $quotedClasspath = '"' + $classpath.Replace('"', '\"') + '"'
    [IO.File]::WriteAllLines($javaArgumentsFile, @('-cp', $quotedClasspath, 'com.waygo.support.Issue5TestApplication'), [Text.UTF8Encoding]::new($false))
    Write-Host "Issue 5 isolated API http://127.0.0.1:$Port; test clock http://127.0.0.1:$ControlPort"
    Write-Host 'This foreground process owns a disposable Testcontainers MySQL. Stop with Ctrl+C.'
    & java '-Dapi.version=1.44' "@$javaArgumentsFile" `
        "--server.port=$Port" '--server.address=127.0.0.1' `
        "--waygo.public-url=http://127.0.0.1:$(if ($env:WAYGO_VERIFY_PORT) { $env:WAYGO_VERIFY_PORT } else { '41739' })"
    exit $LASTEXITCODE
} finally {
    $env:Path = $originalPath
    $env:WAYGO_ISSUE5_CONTROL_PORT = $originalControlPort
    Pop-Location
}
