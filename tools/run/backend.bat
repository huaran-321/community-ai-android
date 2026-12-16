@echo off
title BACKEND 8000  (community-backend / uvicorn)
cd /d D:\AAA1\4\backend
set "DATABASE_URL=postgresql+psycopg://postgres:postgres@127.0.0.1:15432/community"
set "REDIS_URL=redis://127.0.0.1:16379/0"
echo [backend] %DATABASE_URL%
python -m uvicorn app.main:app --host 0.0.0.0 --port 8000
pause