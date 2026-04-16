# 为数据库中所有职位（含草稿等非 PUBLISHED）写入 jobs.embedding_vector。
# 使用的 Python 与 start-all-dev 一致：algorithm-python/.env 中 CONDA_ENV_NAME 或 ALGORITHM_PYTHON，其次 job-rec-lite，再 .venv。
#
# Usage (repo root):
#   .\scripts\backfill-all-job-embeddings.ps1
# 可选环境变量（覆盖 .env）：ALGORITHM_PYTHON、CONDA_ENV_NAME
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
. (Join-Path $root "scripts\algorithm-python-resolve.ps1")

$algoRoot = Join-Path $root "algorithm-python"
$py = Resolve-AlgorithmPython -RepoRoot $root

Write-Host "Using: $py" -ForegroundColor Cyan
Write-Host "Running backfill_job_embeddings.py --all-status (no row limit)" -ForegroundColor Cyan
Set-Location -LiteralPath $algoRoot
& $py -c "import torch; print('torch OK', torch.__version__)"
if ($LASTEXITCODE -ne 0) {
    Write-Host ""
    Write-Host "PyTorch failed to load. Fix the conda env used in algorithm-python/.env (CONDA_ENV_NAME) or set ALGORITHM_PYTHON." -ForegroundColor Yellow
    exit 1
}

& $py "scripts\backfill_job_embeddings.py" --all-status
exit $LASTEXITCODE
