#requires -Version 5.1
$Root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$Infra = Join-Path $Root 'infra'
$EnvFile = Join-Path $Infra '.env'
$ComposeArgs = @(
    'compose',
    '--env-file', $EnvFile,
    '-f', (Join-Path $Infra 'compose.yaml'),
    '-f', (Join-Path $Infra 'compose.dev.yaml')
)

$envMap = @{}
if (Test-Path $EnvFile) {
    Get-Content $EnvFile | ForEach-Object {
        if ($_ -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)$') {
            $envMap[$matches[1]] = $matches[2].Trim()
        }
    }
}
$redisPwd = if ($envMap['REDIS_PASSWORD']) { $envMap['REDIS_PASSWORD'] } else { 'redis-local' }
$pgUser = if ($envMap['POSTGRES_USER']) { $envMap['POSTGRES_USER'] } else { 'data_agent' }
$pgDb = if ($envMap['POSTGRES_DB']) { $envMap['POSTGRES_DB'] } else { 'vector_store' }
$minioUser = if ($envMap['MINIO_ROOT_USER']) { $envMap['MINIO_ROOT_USER'] } else { 'dataagentadmin' }
$minioPass = if ($envMap['MINIO_ROOT_PASSWORD']) { $envMap['MINIO_ROOT_PASSWORD'] } else { 'minio-local' }

Write-Host '=== 容器状态 ==='
& docker @ComposeArgs ps mysql redis pgvector minio mcp-echarts

Write-Host ''
Write-Host '=== 连通性 ==='
try {
    $pong = (& docker exec dataagent-redis-1 redis-cli -a $redisPwd ping 2>$null | Select-Object -Last 1)
    if (-not $pong) { throw 'redis 容器未运行' }
    Write-Host "  Redis:    $($pong.Trim())"
} catch { Write-Host "  Redis:    DOWN" -ForegroundColor Red }

try {
    $ver = (& docker exec dataagent-pgvector-1 psql -U $pgUser -d $pgDb -tAc "SELECT extversion FROM pg_extension WHERE extname='vector';" 2>$null)
    if (-not $ver) { throw 'pgvector 容器未运行' }
    Write-Host "  PgVector: $($ver.Trim())"
} catch { Write-Host "  PgVector: DOWN" -ForegroundColor Red }

try {
    & docker exec dataagent-minio-1 mc alias set local http://127.0.0.1:19000 $minioUser $minioPass *> $null
    $buckets = @(& docker exec dataagent-minio-1 mc ls local 2>$null)
    if ($buckets.Count -eq 0) { throw 'minio 容器未运行' }
    Write-Host "  MinIO:    $($buckets -join ' | ')"
} catch { Write-Host "  MinIO:    DOWN" -ForegroundColor Red }

try {
    $health = Invoke-RestMethod 'http://127.0.0.1:3033/health' -TimeoutSec 5
    Write-Host "  Charts:   $($health.status)"
} catch { Write-Host "  Charts:   DOWN" -ForegroundColor Red }

try {
    $page = Invoke-WebRequest 'http://127.0.0.1:8889/' -UseBasicParsing -TimeoutSec 5
    Write-Host "  App:      HTTP $($page.StatusCode) http://127.0.0.1:8889"
} catch { Write-Host "  App:      未启动（IDE 或 scripts/dev/run-app.ps1）" }
