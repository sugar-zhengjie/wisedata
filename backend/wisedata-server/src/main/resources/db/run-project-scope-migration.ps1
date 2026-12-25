# 在项目 db 目录执行： .\run-project-scope-migration.ps1
# 说明：对已存在的 wise_data 执行 v1.0 全量增量（含项目隔离）；新库请用 mysql-wise_data-bootstrap.sql

param(
    [string]$Mysql = 'C:\env\mysql-8.0.18-winx64\bin\mysql.exe',
    [string]$User = 'root',
    [string]$Password = 'root',
    [string]$Database = 'wise_data'
)

$dir = Split-Path -Parent $MyInvocation.MyCommand.Path
$sql = Join-Path $dir 'schema-migrations-v1.0.sql'

if (-not (Test-Path $Mysql)) {
    Write-Error "找不到 mysql：$Mysql"
    exit 1
}
if (-not (Test-Path $sql)) {
    Write-Error "找不到 $sql"
    exit 1
}

$cli = "-u$User", "-p$Password", "-D$Database", "-e", "source $($sql -replace '\\','/')"
& $Mysql @cli
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
Write-Host "v1.0 增量迁移已执行：$Database"