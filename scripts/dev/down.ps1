#requires -Version 5.1
param(
    [switch]$All
)

$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$Infra = Join-Path $Root 'infra'
$ComposeArgs = @(
    'compose',
    '--env-file', (Join-Path $Infra '.env'),
    '-f', (Join-Path $Infra 'compose.yaml'),
    '-f', (Join-Path $Infra 'compose.dev.yaml')
)

$services = @('redis', 'pgvector', 'minio', 'mcp-echarts')
if ($All) {
    $services += 'mysql'
}

$previousPreference = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
& docker @ComposeArgs stop @services 2>&1 | ForEach-Object { Write-Host $_ }
$composeExit = $LASTEXITCODE
$ErrorActionPreference = $previousPreference
if ($composeExit -ne 0) {
    throw "docker compose stop 失败，退出码 $composeExit"
}

if ($All) {
    Write-Host '已停止全部开发依赖（含 MySQL；数据卷保留）。'
} else {
    Write-Host '已停止 Redis / PgVector / MinIO / mcp-echarts；MySQL 保持运行。'
    Write-Host '如需连 MySQL 一起停：scripts/dev/down.ps1 -All'
}
