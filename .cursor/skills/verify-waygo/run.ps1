param([ValidateSet('doctor','login feedback','registration navigation','protected navigation','issue1','issue2','issue3','issue3-entry','issue4','issue5','issue6','issue12','issue13','issue14','issue15','issue16','issue17','issue18','design','all')][string]$Journey = 'all')
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../../..')).Path
$env:WAYGO_VERIFY_OUTPUT = Join-Path $repo "target/waygo-verification/$([guid]::NewGuid())"
Write-Host "Evidence directory: $env:WAYGO_VERIFY_OUTPUT"
$cli = Join-Path $PSScriptRoot 'node_modules/@playwright/test/cli.js'
$config = Join-Path $PSScriptRoot 'playwright.config.mjs'
if (!(Test-Path -LiteralPath $cli)) { throw 'Run npm ci in the verification skill directory first.' }
if ($env:OS -eq 'Windows_NT') {
    $env:TEMP = Join-Path $env:LOCALAPPDATA 'Temp'
    $env:TMP = $env:TEMP
}
$testArgs = @('test', '--config', $config)
if ($Journey -eq 'design' -and $env:WAYGO_UPDATE_SNAPSHOTS -eq '1') { $testArgs += @('--update-snapshots', 'all') }
if ($Journey -in @('issue1','issue2','issue3','issue3-entry','issue4','issue5','issue6','issue12','issue13','issue14','issue15','issue16','issue17','issue18')) {
    $targetVariable = if ($Journey -eq 'issue1') { 'WAYGO_ISSUE1_API' } elseif ($Journey -eq 'issue2') { 'WAYGO_ISSUE2_API' } elseif ($Journey -eq 'issue3' -or $Journey -eq 'issue3-entry') { 'WAYGO_ISSUE3_API' } elseif ($Journey -eq 'issue5') { 'WAYGO_ISSUE5_API' } elseif ($Journey -eq 'issue6') { 'WAYGO_ISSUE6_API' } elseif ($Journey -eq 'issue18') { 'WAYGO_ISSUE18_API' } elseif ($Journey -eq 'issue17') { 'WAYGO_ISSUE17_API' } elseif ($Journey -eq 'issue16') { 'WAYGO_ISSUE16_API' } elseif ($Journey -eq 'issue15') { 'WAYGO_ISSUE15_API' } elseif ($Journey -eq 'issue14') { 'WAYGO_ISSUE14_API' } elseif ($Journey -eq 'issue13') { 'WAYGO_ISSUE13_API' } elseif ($Journey -eq 'issue12') { 'WAYGO_ISSUE12_API' } else { 'WAYGO_ISSUE4_API' }
    $target = [Environment]::GetEnvironmentVariable($targetVariable)
    if (!$target) { $target = if ($Journey -in @('issue5','issue6','issue12','issue13','issue14','issue15','issue16','issue17','issue18')) { 'http://127.0.0.1:18080' } else { 'http://localhost:8080' } }
    $uri = [uri]$target
    if (!$uri.IsAbsoluteUri -or $uri.Scheme -notin @('http', 'https') -or
        $uri.Host -notin @('localhost', '127.0.0.1', '[::1]') -or
        $uri.AbsolutePath -ne '/' -or $uri.UserInfo -or $uri.Query -or $uri.Fragment) {
        throw "$targetVariable must be a local HTTP(S) origin."
    }
    $env:WAYGO_API_TARGET = $uri.GetLeftPart([System.UriPartial]::Authority)
    if ($Journey -eq 'issue3-entry') { $testArgs += @('issue3.spec.mjs', '--grep', 'guest') }
    else { $testArgs += "$Journey.spec.mjs" }
} elseif ($Journey -eq 'design') {
    $testArgs += 'design.spec.mjs'
} else {
    $testArgs += 'journeys.spec.mjs'
    if ($Journey -ne 'all') { $testArgs += @('--grep', $Journey) }
}
& node $cli @testArgs
exit $LASTEXITCODE
