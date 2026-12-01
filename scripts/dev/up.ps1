#requires -Version 5.1
$ErrorActionPreference = 'Stop'

$Root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$Infra = Join-Path $Root 'infra'
$EnvFile = Join-Path $Infra '.env'
$ComposeArgs = @(
    'compose',
    '--env-file', $EnvFile,
    '-f', (Join-Path $Infra 'compose.yaml'),
    '-f', (Join-Path $Infra 'compose.dev.yaml')
)

if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
    throw '找不到 docker 命令，请先启动 Docker Desktop 并确认已加入 PATH。'
}

if (-not (Test-Path $EnvFile)) {
    Copy-Item (Join-Path $Infra '.env.example') $EnvFile
    Write-Host '已生成 infra/.env（示例值）。请先修改密码，然后重新运行本脚本。' -ForegroundColor Yellow
    exit 1
}

Write-Host '=== 镜像复用检查 ==='
$images = [ordered]@{
    'mysql:8.0'                 = 'MySQL（已有容器，不清数据）'
    'redis:7.4-alpine'          = 'Redis'
    'pgvector/pgvector:pg16'    = 'pgvector（开发卷，独立于生产 pg17）'
    'minio/minio:latest'        = 'MinIO（自带 mc/curl，不再源码构建）'
    'node:24-alpine'            = 'mcp-echarts 构建基础镜像'
}
foreach ($image in $images.Keys) {
    & docker image inspect $image *> $null
    if ($LASTEXITCODE -ne 0) {
        Write-Host "  缺少 $image，Compose 将拉取" -ForegroundColor Yellow
    } else {
        Write-Host "  复用 $image  ($($images[$image]))"
    }
}

Write-Host '=== 启动依赖容器 ==='
$previousPreference = $ErrorActionPreference
$ErrorActionPreference = 'Continue'   # docker compose 会把进度写到 stderr，避免被 Stop 当成异常
& docker @ComposeArgs up -d mysql redis pgvector minio minio-init mcp-echarts 2>&1 | ForEach-Object { Write-Host $_ }
$composeExit = $LASTEXITCODE
$ErrorActionPreference = $previousPreference
if ($composeExit -ne 0) {
    throw "docker compose up 失败，退出码 $composeExit"
}

function Wait-ServiceHealthy {
    param(
        [Parameter(Mandatory = $true)][string]$Service,
        [int]$TimeoutSeconds = 180
    )
    $id = (& docker @ComposeArgs ps -q $Service).Trim()
    if (-not $id) { throw "找不到 $Service 容器" }

    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    $status = 'unknown'
    while ((Get-Date) -lt $deadline) {
        $status = (& docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' $id).Trim()
        if ($status -eq 'healthy' -or $status -eq 'running') {
            Write-Host "  [ok] $Service ($status)"
            return
        }
        Start-Sleep -Seconds 2
    }
    throw "$Service 在 ${TimeoutSeconds}s 内未就绪（最后状态：$status）"
}

Write-Host '=== 等待健康检查 ==='
Wait-ServiceHealthy -Service 'mysql'
Wait-ServiceHealthy -Service 'redis'
Wait-ServiceHealthy -Service 'pgvector'
Wait-ServiceHealthy -Service 'minio'
Wait-ServiceHealthy -Service 'mcp-echarts'

$initId = (& docker @ComposeArgs ps -aq minio-init).Trim()
if ($initId) {
    $initExit = (& docker inspect --format '{{.State.ExitCode}}' $initId).Trim()
    if ($initExit -ne '0') {
        Write-Host 'minio-init 未成功，最近日志：' -ForegroundColor Red
        & docker logs --tail 30 $initId
        throw "minio-init 退出码 $initExit"
    }
    Write-Host '  [ok] minio-init（两个 bucket 已就绪）'
}

Write-Host ''
Write-Host '依赖已就绪：'
Write-Host '  MySQL     127.0.0.1:3306   (data_agent / olist_*)'
Write-Host '  Redis     127.0.0.1:6379'
Write-Host '  PgVector  127.0.0.1:5433   (vector_store)'
Write-Host '  MinIO     http://127.0.0.1:19000  (console http://127.0.0.1:19001)'
Write-Host '  Charts    http://127.0.0.1:3033/mcp'
Write-Host ''
Write-Host '下一步：IDE 运行 cn.cgy.data.agent.DataAgentApplication，或执行 scripts/dev/run-app.ps1。'
Write-Host '页面：http://127.0.0.1:8889'
