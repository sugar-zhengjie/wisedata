# 在 deploy 目录执行: .\redis\run-redis.ps1
$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot | Out-Null
Set-Location ..

docker pull redis:7.4
docker rm -f redis-63793 2>$null | Out-Null

docker run -d `
  --name redis-63793 `
  -p 63793:6379 `
  -v "${PWD}/redis/conf:/etc/redis" `
  -v "${PWD}/redis/data:/data" `
  --restart=always `
  --privileged=true `
  redis:7.4 `
  redis-server /etc/redis/redis.conf

Write-Host "Redis: 127.0.0.1:63793  (test: docker exec -it redis-63793 redis-cli ping)"