# Optional live smoke when Java:8080 and Python:5000 are already running.
# Usage: .\scripts\smoke-live.ps1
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

if (-not (Test-Port 8080)) {
    Write-Host "SKIP: nothing listening on 8080 (start backend-java first)." -ForegroundColor Yellow
    exit 0
}
if (-not (Test-Port 5000)) {
    Write-Host "SKIP: nothing listening on 5000 (start algorithm-python first)." -ForegroundColor Yellow
    exit 0
}

Write-Host "GET /api/health" -ForegroundColor Cyan
$r = Invoke-RestMethod -Uri "http://127.0.0.1:8080/api/health" -Method Get
if ($r.status -ne "UP") { throw "Java health unexpected" }

Write-Host "GET /api/py/health" -ForegroundColor Cyan
$r2 = Invoke-RestMethod -Uri "http://127.0.0.1:5000/api/py/health" -Method Get
if ($r2.status -ne "UP") { throw "Python health unexpected" }

Write-Host "POST /api/v1/recommend" -ForegroundColor Cyan
$bodyObj = [ordered]@{ resume = "Java Spring 5 years"; topK = 3 }
$body = $bodyObj | ConvertTo-Json -Compress
$headers = @{ "Content-Type" = "application/json" }
$rec = Invoke-RestMethod -Uri "http://127.0.0.1:8080/api/v1/recommend" -Method Post -Body $body -Headers $headers
if ($null -eq $rec.jobs) { throw "recommend response missing jobs" }

Write-Host ("OK live smoke passed. job count: " + $rec.jobs.Count) -ForegroundColor Green
