# 全量重建 candidate_job_recommendation（调用 Python POST /api/py/recommend，使用当前 EMBEDDING_MODEL）。
# 需：Java :8080、algorithm-python :5000 已启动，且与 app.python.base-url / API Key 一致。
#
# Usage:
#   .\scripts\rebuild-candidate-full.ps1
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
    Write-Host "ERROR: nothing listening on 8080. Start backend-java first." -ForegroundColor Red
    exit 1
}
if (-not (Test-Port 5000)) {
    Write-Host "ERROR: nothing listening on 5000. Start algorithm-python (e.g. start-all-dev) — candidate rebuild calls /api/py/recommend." -ForegroundColor Red
    exit 1
}

$hdr = @{
    "X-API-Key" = $key
    "Content-Type" = "application/json"
}

Write-Host "POST $base/api/v1/admin/recommendations/rebuild-full?scope=candidate" -ForegroundColor Cyan
$start = Invoke-RestMethod -Uri "$base/api/v1/admin/recommendations/rebuild-full?scope=candidate" -Method Post -Headers $hdr
$runId = $start.runId
Write-Host ("runId=$runId status=" + $start.status) -ForegroundColor Green

$deadline = (Get-Date).AddMinutes(60)
do {
    Start-Sleep -Seconds 3
    $st = Invoke-RestMethod -Uri "$base/api/v1/admin/recommendations/rebuild-status/$runId" -Method Get -Headers $hdr
    Write-Host ("  " + $st.status + " job_similar_rows=" + $st.jobSimilarRows + " candidate_rec_rows=" + $st.candidateRecRows)
    if ($st.status -eq "DONE" -or $st.status -eq "FAILED") {
        if ($st.status -eq "FAILED") {
            Write-Host ("FAILED: " + $st.message) -ForegroundColor Red
            exit 1
        }
        Write-Host "DONE. candidate_rec_rows=$($st.candidateRecRows)" -ForegroundColor Green
        exit 0
    }
} while ((Get-Date) -lt $deadline)

Write-Host "TIMEOUT waiting for rebuild run $runId" -ForegroundColor Red
exit 1
