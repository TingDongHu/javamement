# UTF-8 BOM: required for Windows PowerShell 5.1 to parse this file correctly when run from cmd.
<#
.SYNOPSIS
  Local dev: optionally Postgres, then algorithm (5000), Java (8080), frontend (5173) in new windows.

.DESCRIPTION
  Before starting, stops processes listening on ports 5000 / 8080 / 5173 to avoid "address already in use".
  Uses repo root; each service runs in its own PowerShell window.

.PARAMETER WithPostgres
  Runs: docker compose up -d postgres

.PARAMETER AlgorithmPython
  Full path to python.exe（最高优先级，覆盖 algorithm-python/.env 中的 CONDA_ENV_NAME / ALGORITHM_PYTHON）。

.EXAMPLE
  .\scripts\start-all-dev.ps1
  .\scripts\start-all-dev.ps1 -WithPostgres
#>
[CmdletBinding()]
param(
    [switch] $WithPostgres,
    [string] $AlgorithmPython = ""
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
. (Join-Path $PSScriptRoot "algorithm-python-resolve.ps1")

function Stop-ListenersOnPorts {
    param(
        [Parameter(Mandatory = $true)]
        [int[]] $Ports
    )
    $oldEa = $ErrorActionPreference
    $ErrorActionPreference = "SilentlyContinue"
    try {
        foreach ($port in ($Ports | Sort-Object -Unique)) {
            $seen = @{}
            $conns = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue
            foreach ($c in $conns) {
                $procId = [int]$c.OwningProcess
                if ($procId -le 0) { continue }
                if ($seen.ContainsKey($procId)) { continue }
                $seen[$procId] = $true
                $p = Get-Process -Id $procId -ErrorAction SilentlyContinue
                if (-not $p) { continue }
                Write-Host ("Stopping PID {0} ({1}) on port {2}" -f $procId, $p.ProcessName, $port) -ForegroundColor DarkYellow
                Stop-Process -Id $procId -Force -ErrorAction SilentlyContinue
            }
        }
    }
    finally {
        $ErrorActionPreference = $oldEa
    }
}

function Start-DevService {
    param(
        [string] $Title,
        [string] $CommandLine
    )
    # Escape single quotes in window title for the nested script
    $escapedTitle = $Title.Replace("'", "''")
    $full = "& { `$Host.UI.RawUI.WindowTitle = '$escapedTitle'; $CommandLine }"
    Start-Process -FilePath "powershell.exe" -ArgumentList @("-NoExit", "-NoProfile", "-Command", $full) | Out-Null
}

Write-Host "Repo root: $root" -ForegroundColor Cyan
Write-Host "Freeing ports 5000 / 8080 / 5173 if in use..." -ForegroundColor Cyan
Stop-ListenersOnPorts -Ports @(5000, 8080, 5173)
Start-Sleep -Milliseconds 400

if ($WithPostgres) {
    Write-Host "Starting PostgreSQL (docker compose)..." -ForegroundColor Cyan
    Push-Location $root
    try {
        docker compose up -d postgres
        if ($LASTEXITCODE -ne 0) { throw "docker compose failed" }
    }
    finally {
        Pop-Location
    }
}

$py = Resolve-AlgorithmPython -RepoRoot $root -Explicit $AlgorithmPython
Write-Host "Algorithm Python: $py" -ForegroundColor Green

$algoRoot = Join-Path $root "algorithm-python"
$javaRoot = Join-Path $root "backend-java"
$feRoot = Join-Path $root "frontend-vue"

$algoCmd = "Set-Location -LiteralPath '$algoRoot'; & '$py' app.py"
$javaCmd = "Set-Location -LiteralPath '$javaRoot'; mvn spring-boot:run -DskipTests"
$feCmd = "Set-Location -LiteralPath '$feRoot'; npm run dev"

Start-DevService -Title "algorithm-python :5000" -CommandLine $algoCmd
Start-Sleep -Milliseconds 800
Start-DevService -Title "backend-java :8080" -CommandLine $javaCmd
Start-Sleep -Milliseconds 800
Start-DevService -Title "frontend-vue :5173" -CommandLine $feCmd

Write-Host ""
Write-Host "Started 3 windows: algorithm :5000, Java :8080, frontend :5173." -ForegroundColor Yellow
Write-Host "Frontend: http://localhost:5173/" -ForegroundColor Yellow
Write-Host "Health: GET http://127.0.0.1:5000/api/py/health   GET http://localhost:8080/actuator/health" -ForegroundColor DarkGray
