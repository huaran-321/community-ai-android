# 离线演示：Mock 业务(8000) + 网关(8101) + 本地模型
# 用法：powershell -ExecutionPolicy Bypass -File scripts\start-offline.ps1
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$env:USERPROFILE = Join-Path $root "runtime\home"
$env:OLLAMA_MODELS = Join-Path $root "runtime\models"

Write-Host "[1/3] Ollama serve 127.0.0.1:11434"
Start-Process -FilePath (Join-Path $root "runtime\ollama\ollama.exe") -ArgumentList "serve" -WindowStyle Hidden

Write-Host "[2/3] Mock backend :8000"
Start-Process -FilePath "node" -ArgumentList (Join-Path $root "..\tools\mock-server\server.mjs"), "8000" -WindowStyle Hidden

Start-Sleep -Seconds 3
Write-Host "[3/3] Gateway :8101 -> 127.0.0.1:8000"
$env:BACKEND = "http://127.0.0.1:8000"
$env:PORT = "8101"
Push-Location $root
node src\gateway.mjs
Pop-Location
