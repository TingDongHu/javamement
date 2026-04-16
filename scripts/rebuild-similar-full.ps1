# Trigger Java admin full rebuild for job_similar_job only (embedding-based global Top-K).
# Requires: backend-java on 8080, PostgreSQL with data, jobs.embedding_vector filled for published jobs.
# Does NOT require algorithm-python for similarity (candidates recommend still needs Python).
#
# Usage:
#   .\scripts\rebuild-similar-full.ps1
# Optional env:
#   JAVA_BASE_URL (default http://127.0.0.1:8080)
#   APP_SECURITY_API_KEY or ADMIN_API_KEY (default dev-seed-key-change-me)
$ErrorActionPreference = "Stop"

function Test-Port {
    param([int]$Port)
    try {
        $c = New-Object System.Net.Sockets.TcpClient
        $c.Connect("127.0.0.1", $Port)
        $c.Close()
        return $true
    } catch { return $false }
}

$base = if ($env:JAVA_BASE_URL) { $env:JAVA_BASE_URL.TrimEnd('/') } else { "http://127.0.0.1:8080" }
$key = $env:APP_SECURITY_API_KEY
if (-not $key) { $key = $env:ADMIN_API_KEY }
if (-not $key) { $key = "dev-seed-key-change-me" }

if (-not (Test-Port 8080)) {
    Write-Host "ERROR: nothing listening on 8080. Start backend-java first (e.g. scripts\start-all-dev.ps1 or mvn spring-boot:run)." -ForegroundColor Red
    exit 1
}

$hdr = @{
    "X-API-Key" = $key
    "Content-Type" = "application/json"
}

Write-Host "POST $base/api/v1/admin/recommendations/rebuild-full?scope=similar" -ForegroundColor Cyan
$start = Invoke-RestMethod -Uri "$base/api/v1/admin/recommendations/rebuild-full?scope=similar" -Method Post -Headers $hdr
$runId = $start.runId
Write-Host ("runId=$runId status=" + $start.status) -ForegroundColor Green

$deadline = (Get-Date).AddMinutes(30)
do {
    Start-Sleep -Seconds 2
    $st = Invoke-RestMethod -Uri "$base/api/v1/admin/recommendations/rebuild-status/$runId" -Method Get -Headers $hdr
    Write-Host ("  " + $st.status + " job_similar_rows=" + $st.jobSimilarRows + " candidate_rec_rows=" + $st.candidateRecRows)
    if ($st.status -eq "DONE" -or $st.status -eq "FAILED") {
        if ($st.status -eq "FAILED") {
            Write-Host ("FAILED: " + $st.message) -ForegroundColor Red
            exit 1
        }
        Write-Host "DONE. job_similar_rows=$($st.jobSimilarRows)" -ForegroundColor Green
        exit 0
    }
} while ((Get-Date) -lt $deadline)

Write-Host "TIMEOUT waiting for rebuild run $runId" -ForegroundColor Red
exit 1
