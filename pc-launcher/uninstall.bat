@echo off
chcp 65001 >nul
setlocal
rem DoopRun v1.1 제거
set "DEST=%LOCALAPPDATA%\DoopRun"
echo [1/2] dooprun:// 주소 등록 해제 중...
reg delete "HKCU\Software\Classes\dooprun" /f >nul 2>&1
echo [2/2] 실행기와 허용 목록 삭제 중...
if exist "%DEST%" rmdir /s /q "%DEST%"
echo 제거 완료 (100%%)
pause
