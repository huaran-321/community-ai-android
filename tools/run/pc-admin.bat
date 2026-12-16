@echo off
title PC-ADMIN 5173  (vite dev)
cd /d D:\AAA1\4\pc-admin
rem 2026-12-09：strictPort 下 5173 若被旧进程占用，本窗口启动即失败退出，
rem 浏览器却仍连旧进程（旧进程加载的是旧 vite.config.js），报 plugin-vue 错，
rem 极易误判成代码问题——先做端口预检并明确提示。
netstat -ano | findstr ":5173" | findstr LISTENING >nul
if not errorlevel 1 (
  echo [端口冲突] 5173 已被占用，本窗口不会启动。
  netstat -ano ^| findstr ":5173" ^| findstr LISTENING
  echo   处理：关掉那个旧窗口，或按上面的 PID 执行 taskkill /PID ^<pid^> /T /F
  pause
  exit /b 1
)
npm run dev -- --host 0.0.0.0 --port 5173 --strictPort
pause
