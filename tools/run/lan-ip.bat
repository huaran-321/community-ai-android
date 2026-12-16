@echo off
setlocal
echo === This PC IPv4 addresses ===
ipconfig | findstr /c:"IPv4"
echo.
echo Phone on the same Wi-Fi / hotspot:  http://PC-IP:8100/   (8000 = backend if gateway is down)
echo Example: http://10.19.233.34:8100/
pause
