@echo off
chcp 65001 >nul
setlocal
rem DoopRun v1.0 설치 — 대시보드 유틸리티 위젯에서 PC 프로그램을 실행하게 연결 (관리자 권한 불필요)
set "DEST=%LOCALAPPDATA%\DoopRun"
set "PS=%SystemRoot%\System32\WindowsPowerShell\v1.0\powershell.exe"

echo [1/3] 실행기 복사 중... (%DEST%)
if not exist "%DEST%" mkdir "%DEST%"
copy /y "%~dp0dooprun.ps1" "%DEST%\dooprun.ps1" >nul
if errorlevel 1 (
  echo 복사 실패: 압축을 푼 폴더에서 install.bat 을 실행했는지 확인하세요.
  pause
  exit /b 1
)
"%PS%" -NoProfile -Command "Unblock-File -LiteralPath '%DEST%\dooprun.ps1'" >nul 2>&1

echo [2/3] dooprun:// 주소 등록 중...
reg add "HKCU\Software\Classes\dooprun" /ve /d "URL:DoopRun Protocol" /f >nul
reg add "HKCU\Software\Classes\dooprun" /v "URL Protocol" /d "" /f >nul
reg add "HKCU\Software\Classes\dooprun\shell\open\command" /ve /d "\"%PS%\" -NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -File \"%DEST%\dooprun.ps1\" \"%%1\"" /f >nul
if errorlevel 1 (
  echo 주소 등록 실패
  pause
  exit /b 1
)

echo [3/3] 완료 (100%%)
echo.
echo 이제 대시보드 유틸리티 위젯의 PC 프로그램 버튼을 누르면 실행됩니다.
echo  - 처음 한 번 크롬이 "DoopRun 열기"를 묻습니다. "항상 허용"을 체크하면 편합니다.
echo  - 프로그램마다 처음 실행할 때 허용 여부를 한 번 묻습니다.
echo  - 허용 목록: %DEST%\allow.txt  (메모장으로 지우면 허용 취소)
echo.
pause
