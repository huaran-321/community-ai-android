@echo off
title GATEWAY 8100  (agent-gateway -> backend 8000)
cd /d D:\AAA1\4\agent-gateway
set "BACKEND=http://127.0.0.1:8000"
set "GW_LOG_HEADERS=1"
rem 演示机：模型常驻内存，避免 30 分钟空闲后被换出、下一次咨询要重装 60 秒
set "LLM_KEEP_ALIVE=24h"
node src\gateway.mjs
pause