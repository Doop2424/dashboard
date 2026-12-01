@echo off
setlocal
rem DoopRun v1.1 uninstaller
set "DEST=%LOCALAPPDATA%\DoopRun"
echo  [1/2] Removing dooprun:// link
reg delete "HKCU\Software\Classes\dooprun" /f >nul 2>&1
echo  [2/2] Removing launcher and allow list
if exist "%DEST%" rmdir /s /q "%DEST%"
echo  Done - 100%%
pause
