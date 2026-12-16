@echo off
title OLLAMA 11434  (qwen2.5:7b-instruct)
cd /d D:\AAA1\4\agent-gateway
set "USERPROFILE=D:\AAA1\4\agent-gateway\runtime\home"
set "OLLAMA_MODELS=D:\AAA1\4\agent-gateway\runtime\models"
set "OLLAMA_KEEP_ALIVE=24h"
runtime\ollama\ollama.exe serve
pause