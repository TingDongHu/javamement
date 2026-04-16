# 一键运行：Java verify + Python pytest + 前端 Vitest/构建
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

Write-Host "=== backend-java: mvn verify ===" -ForegroundColor Cyan
Push-Location (Join-Path $root "backend-java")
try {
    mvn -B verify
    if ($LASTEXITCODE -ne 0) { throw "Maven verify failed" }
} finally {
    Pop-Location
}

Write-Host "=== algorithm-python: pytest ===" -ForegroundColor Cyan
Push-Location (Join-Path $root "algorithm-python")
try {
    pip install -q -r requirements-dev.txt
    python -m pytest tests -q --tb=short
    if ($LASTEXITCODE -ne 0) { throw "pytest failed" }
} finally {
    Pop-Location
}

Write-Host "=== frontend-vue: npm test + build ===" -ForegroundColor Cyan
Push-Location (Join-Path $root "frontend-vue")
try {
    if (Test-Path "package-lock.json") {
        npm ci
    } else {
        npm install
    }
    npm run test
    if ($LASTEXITCODE -ne 0) { throw "vitest failed" }
    npm run build
    if ($LASTEXITCODE -ne 0) { throw "vite build failed" }
} finally {
    Pop-Location
}

Write-Host "`nALL CHECKS PASSED." -ForegroundColor Green
