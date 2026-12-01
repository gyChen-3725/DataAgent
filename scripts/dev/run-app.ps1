#requires -Version 5.1
$ErrorActionPreference = 'Stop'

$Root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$Jar = Join-Path $Root 'app\target\DataAgent-1.0.1.jar'

if (-not (Test-Path $Jar)) {
    throw "未找到 $Jar。请先在项目根目录执行：mvn -DskipTests package"
}

$env:SPRING_PROFILES_ACTIVE = 'dev'
Write-Host "启动 DataAgent（profile=dev）：$Jar"
Write-Host '页面：http://127.0.0.1:8889'
& java -jar $Jar
