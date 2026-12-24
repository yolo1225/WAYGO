param(
    [ValidateSet('all','frontend','backend')][string]$Scope = 'all'
)
$ErrorActionPreference = 'Stop'
$failures = [Collections.Generic.List[string]]::new()
function Invoke-WaygoCheck([string]$Name, [scriptblock]$Command) {
    Write-Host "== $Name =="
    try {
        & $Command
        if ($LASTEXITCODE -ne 0) { throw "exit $LASTEXITCODE" }
        Write-Host "PASS $Name"
    } catch {
        Write-Warning "FAIL $Name ($_)"
        $failures.Add($Name)
    }
}
Push-Location $PSScriptRoot
try {
    if ($Scope -in 'all','frontend') {
        Invoke-WaygoCheck 'frontend lint' { npm run lint --prefix frontend }
        Invoke-WaygoCheck 'frontend build' { npm run build --prefix frontend }
    }
    if ($Scope -in 'all','backend') {
        Invoke-WaygoCheck 'backend engineering checks' { & ./verify.ps1 -Mode Engineering }
    }
} finally {
    Pop-Location
}
if ($failures.Count) {
    Write-Warning "Failed checks: $($failures -join ', ')"
    exit 1
}
exit 0
