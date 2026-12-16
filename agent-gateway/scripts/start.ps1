# 一键启动：Ollama（若未运行）+ 预热 + 网关
# 注意：本机首次装载 qwen2.5:7b-instruct（4.7 GB）约 90 秒，预热步骤会等它完成，勿中途关闭窗口。
# 用法：powershell -ExecutionPolicy Bypass -File scripts\start.ps1
#   可选：-Backend http://10.19.233.195:8000   -Port 8100   -Model qwen2.5:7b-instruct
param(
  [string]$Backend = "",
  [int]$Port = 8100,
  [string]$Model = "qwen2.5:7b-instruct"
)
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$ollamaExe = Join-Path $root "runtime\ollama\ollama.exe"

# 便携包的默认 HOME 在 C:\Users\<name>\.ollama，这台机器上不可写，必须钉到仓库内
if (-not $env:USERPROFILE -or $env:USERPROFILE -notlike "$root*") {
  $env:USERPROFILE = Join-Path $root "runtime\home"
}
if (-not $env:OLLAMA_MODELS) {
  $env:OLLAMA_MODELS = Join-Path $root "runtime\models"
}
if (-not $env:OLLAMA_KEEP_ALIVE) {
  $env:OLLAMA_KEEP_ALIVE = "8h"   # 模型常驻显存，避免答辩途中被换出后重新装载
}

function Test-Ollama {
  try { return (Invoke-WebRequest -Uri "http://127.0.0.1:11434/api/tags" -TimeoutSec 2 -UseBasicParsing).StatusCode -eq 200 }
  catch { return $false }
}

if (Test-Path $ollamaExe) {
  if (-not (Get-Process ollama -ErrorAction SilentlyContinue)) {
    Write-Host "启动 Ollama ..."
    Start-Process -FilePath $ollamaExe -ArgumentList "serve" -WindowStyle Hidden
  }
  $ready = $false
  for ($i = 0; $i -lt 40; $i++) {
    if (Test-Ollama) { $ready = $true; break }
    Start-Sleep -Milliseconds 1000
  }
  if (-not $ready) { throw "Ollama 40 秒内未就绪，请检查 $env:USERPROFILE 与 $env:OLLAMA_MODELS" }

  $tags = (Invoke-WebRequest -Uri "http://127.0.0.1:11434/api/tags" -TimeoutSec 5 -UseBasicParsing).Content | ConvertFrom-Json
  if ($tags.models.name -notcontains $Model) {
    Write-Warning "未找到模型 $Model，先执行：ollama pull $Model"
  } else {
    # 预热：模型装载进显存约 20-40 秒，不做这一步首次咨询会撞上 App 的 30 秒读超时
    Write-Host "预热 $Model ..."
    $body = @{ model = $Model; prompt = "你好"; stream = $false; keep_alive = "8h"; options = @{ num_ctx = 4096; num_predict = 1 } } | ConvertTo-Json -Depth 5
    $sw = [Diagnostics.Stopwatch]::StartNew()
    try {
      Invoke-WebRequest -Uri "http://127.0.0.1:11434/api/generate" -Method Post -ContentType "application/json" -Body $body -TimeoutSec 180 -UseBasicParsing | Out-Null
      Write-Host ("预热完成 " + [int]$sw.Elapsed.TotalMilliseconds + "ms")
    } catch {
      Write-Warning "预热失败：$($_.Exception.Message)（咨询将降级为检索摘录）"
    }
  }
} else {
  Write-Warning "未找到 $ollamaExe，请先解压 Ollama 便携包到 runtime\ollama"
}

$env:PORT = "$Port"
if ($Backend) { $env:BACKEND = $Backend }
Write-Host "启动 agent-gateway :$Port -> $(if ($Backend) { $Backend } else { '默认后端' })"
Write-Host "手机侧：adb reverse tcp:$Port tcp:$Port  然后把 App 服务器地址设为 http://127.0.0.1:$Port/"
node (Join-Path $root "src\gateway.mjs")
