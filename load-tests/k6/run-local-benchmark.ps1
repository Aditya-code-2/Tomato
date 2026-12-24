param(
    [string]$BaseUrl = "http://localhost:8080",
    [string]$WebhookSecret = "whsec_aiopen_r2_test",
    [int]$TotalOrders = 300
)

$ErrorActionPreference = "Stop"

if (-not (Get-Command k6 -ErrorAction SilentlyContinue)) {
    Write-Host "k6 is not installed. Install with: winget install k6 --source winget" -ForegroundColor Yellow
    Write-Host "Then re-run: .\load-tests\k6\run-local-benchmark.ps1" -ForegroundColor Cyan
    exit 1
}

New-Item -ItemType Directory -Force -Path "load-tests/results" | Out-Null

Write-Host "[1/3] Running HTTP smoke test..." -ForegroundColor Green
k6 run -e BASE_URL=$BaseUrl -e PROFILE=smoke --summary-export=load-tests/results/01-smoke.json load-tests/k6/01-http-smoke-and-read.js

Write-Host "[2/3] Running 100-rider GPS ping stream (60s)..." -ForegroundColor Green
k6 run -e BASE_URL=$BaseUrl -e RIDERS=100 -e DURATION=60s --summary-export=load-tests/results/02-gps.json load-tests/k6/02-rider-gps-pings.js

Write-Host "[3/3] Running 300-order dispatch burst..." -ForegroundColor Green
k6 run -e BASE_URL=$BaseUrl -e WEBHOOK_SECRET=$WebhookSecret -e TOTAL_ORDERS=$TotalOrders --summary-export=load-tests/results/03-dispatch-burst.json load-tests/k6/03-dispatch-burst-300-in-2m.js

Write-Host "Done! JSON summaries saved under load-tests/results/" -ForegroundColor Cyan
