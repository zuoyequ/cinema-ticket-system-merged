param([switch]$SkipBuild, [switch]$StopCompose, [switch]$SeedDemoMovies)
$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$previousLocation = Get-Location
$composeStopped = $false
function Assert-Exit([string]$Operation) {
    if ($LASTEXITCODE -ne 0) { throw "$Operation failed (exit $LASTEXITCODE)" }
}
function Wait-Healthy([string]$Url) {
    for ($attempt = 0; $attempt -lt 30; $attempt++) {
        try {
            $health = Invoke-RestMethod -Uri $Url -TimeoutSec 5
            if ($health.status -eq 'UP') { return }
        } catch {}
        Start-Sleep -Seconds 2
    }
    throw "Health check failed: $Url"
}
try {
    Set-Location -LiteralPath $projectRoot
    $runtime = Join-Path $projectRoot '.runtime'
    New-Item -ItemType Directory -Force -Path $runtime | Out-Null
    & kubectl --context docker-desktop get nodes
    Assert-Exit 'Kubernetes availability check'
    if (-not $SkipBuild) {
        & docker compose build backend
        Assert-Exit 'Backend build'
    }
    if ($StopCompose) {
        & docker compose --profile search stop
        Assert-Exit 'Stopping Compose containers'
        $composeStopped = $true
    }
    & (Join-Path $PSScriptRoot 'deploy-kubernetes.ps1') -SkipBuild
    foreach ($deployment in @('mysql','redis','memcached','zookeeper','nacos','elasticsearch','prometheus','grafana','backend')) {
        & kubectl --context docker-desktop -n cinema rollout status "deployment/$deployment" --timeout=300s
        Assert-Exit "Deployment $deployment"
    }
    & kubectl --context docker-desktop -n cinema rollout status statefulset/kafka --timeout=300s
    Assert-Exit 'Kafka readiness'
    Wait-Healthy 'http://127.0.0.1:30080/actuator/health'
    if ($SeedDemoMovies) {
        # Each environment has its own database. Keep a local backup before adding repeatable demo rows.
        $backupFile = Join-Path $runtime ('kubernetes-db-before-demo-' + (Get-Date -Format 'yyyyMMddHHmmss') + '.sql')
        $dump = & kubectl --context docker-desktop -n cinema exec deployment/mysql -- env MYSQL_PWD=123456 mysqldump -uroot --no-tablespaces --skip-lock-tables --set-gtid-purged=OFF cinema
        Assert-Exit 'Database backup'
        [System.IO.File]::WriteAllLines($backupFile, [string[]]$dump, [System.Text.UTF8Encoding]::new($false))
        $seed = "START TRANSACTION;`n" + (Get-Content -LiteralPath 'backend/src/main/resources/db/demo-hot-movies.sql' -Raw -Encoding UTF8) + "`nCOMMIT;"
        $oldOutputEncoding = $OutputEncoding
        try {
            $OutputEncoding = [System.Text.UTF8Encoding]::new($false)
            $seed | & kubectl --context docker-desktop -n cinema exec -i deployment/mysql -- env MYSQL_PWD=123456 mysql --default-character-set=utf8mb4 -uroot cinema
            Assert-Exit 'Importing demo movies'
        } finally { $OutputEncoding = $oldOutputEncoding }
        & kubectl --context docker-desktop -n cinema exec deployment/redis -- redis-cli DEL cinema:movie:list
        Assert-Exit 'Invalidating movie cache'
    }
    Invoke-RestMethod -Method Post -Uri 'http://127.0.0.1:30080/api/search/movies/sync' -TimeoutSec 60 | Out-Host
    Wait-Healthy 'http://127.0.0.1:30080/actuator/health'
    & kubectl --context docker-desktop -n cinema get pods,services,pvc
    Write-Host 'Ready: open frontend in WeChat DevTools and compile. Backend: http://127.0.0.1:30080'
    Write-Host 'Nacos: http://127.0.0.1:30088/nacos/ ; Prometheus: http://127.0.0.1:30090 ; Grafana: http://127.0.0.1:30300'
} catch {
    if ($composeStopped) {
        Write-Warning 'Kubernetes startup failed; restoring the original Compose environment with its preserved data volumes.'
        & docker compose --profile search up -d --no-build
    }
    throw
} finally {
    Set-Location -LiteralPath $previousLocation
}
