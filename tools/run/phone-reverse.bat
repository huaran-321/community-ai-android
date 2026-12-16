@echo off
setlocal
set "ADB=D:\Android\sdk\platform-tools\adb.exe"
echo [1/3] devices
"%ADB%" devices
echo [2/3] forward tcp:8000 and tcp:8100 to this PC
"%ADB%" reverse tcp:8000 tcp:8000
"%ADB%" reverse tcp:8100 tcp:8100
echo [3/3] reverse list
"%ADB%" reverse --list
echo.
echo If the app still shows "cannot connect", tap RETRY at the top-right corner.
pause
