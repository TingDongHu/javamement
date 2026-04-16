# Shared: resolve which python.exe to use for algorithm-python (conda / .env / .venv).
# Dot-source:  . "$PSScriptRoot\algorithm-python-resolve.ps1"
# Usage:       $py = Resolve-AlgorithmPython -RepoRoot $root [-Explicit 'C:\...\python.exe']

function Read-DotEnvKey {
    param(
        [Parameter(Mandatory = $true)]
        [string]$Path,
        [Parameter(Mandatory = $true)]
        [string]$Key
    )
    if (-not (Test-Path -LiteralPath $Path)) {
        return $null
    }
    $raw = Get-Content -LiteralPath $Path -Encoding UTF8 -ErrorAction SilentlyContinue
    if (-not $raw) {
        return $null
    }
    foreach ($line in $raw) {
        $t = $line.Trim()
        if ($t.Length -eq 0 -or $t.StartsWith("#")) {
            continue
        }
        $eq = $t.IndexOf("=")
        if ($eq -lt 1) {
            continue
        }
        $k = $t.Substring(0, $eq).Trim()
        if ($k -ne $Key) {
            continue
        }
        $v = $t.Substring($eq + 1).Trim()
        if ($v.Length -ge 2 -and $v.StartsWith('"') -and $v.EndsWith('"')) {
            $v = $v.Substring(1, $v.Length - 2)
        }
        return $v
    }
    return $null
}

function Resolve-CondaEnvNameToPython {
    param([string]$Name)
    if (-not $Name) {
        return $null
    }
    $candidates = @(
        (Join-Path $env:USERPROFILE ".conda\envs\$Name\python.exe"),
        (Join-Path $env:USERPROFILE "anaconda3\envs\$Name\python.exe"),
        (Join-Path $env:USERPROFILE "miniconda3\envs\$Name\python.exe"),
        (Join-Path $env:ProgramData "anaconda3\envs\$Name\python.exe"),
        (Join-Path $env:ProgramData "miniconda3\envs\$Name\python.exe")
    )
    foreach ($p in $candidates) {
        if ($p -and (Test-Path -LiteralPath $p)) {
            return (Resolve-Path -LiteralPath $p).Path
        }
    }
    return $null
}

function Resolve-JobRecLitePython {
    return (Resolve-CondaEnvNameToPython -Name "job-rec-lite")
}

function Resolve-AlgorithmPython {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory = $true)]
        [string]$RepoRoot,
        [string]$Explicit = "",
        [switch]$SkipVenvFallback
    )

    if ($Explicit -and (Test-Path -LiteralPath $Explicit)) {
        return (Resolve-Path -LiteralPath $Explicit).Path
    }

    $envFile = Join-Path $RepoRoot "algorithm-python\.env"

    if ($env:ALGORITHM_PYTHON -and (Test-Path -LiteralPath $env:ALGORITHM_PYTHON)) {
        return (Resolve-Path -LiteralPath $env:ALGORITHM_PYTHON).Path
    }
    if ($env:CONDA_ENV_NAME) {
        $p = Resolve-CondaEnvNameToPython -Name $env:CONDA_ENV_NAME
        if ($p) {
            return $p
        }
    }

    $fileAlgo = Read-DotEnvKey -Path $envFile -Key "ALGORITHM_PYTHON"
    if ($fileAlgo -and (Test-Path -LiteralPath $fileAlgo)) {
        return (Resolve-Path -LiteralPath $fileAlgo).Path
    }

    $fileConda = Read-DotEnvKey -Path $envFile -Key "CONDA_ENV_NAME"
    if ($fileConda) {
        $p = Resolve-CondaEnvNameToPython -Name $fileConda
        if ($p) {
            return $p
        }
    }

    $jobRec = Resolve-JobRecLitePython
    if ($jobRec) {
        return $jobRec
    }

    if (-not $SkipVenvFallback) {
        $venvPy = Join-Path $RepoRoot "algorithm-python\.venv\Scripts\python.exe"
        if (Test-Path -LiteralPath $venvPy) {
            return (Resolve-Path -LiteralPath $venvPy).Path
        }
    }

    $cmd = Get-Command python -ErrorAction SilentlyContinue
    if ($cmd) {
        return $cmd.Source
    }

    throw "Python not found for algorithm-python. Set CONDA_ENV_NAME or ALGORITHM_PYTHON in algorithm-python/.env, or create .venv, or use -AlgorithmPython."
}
