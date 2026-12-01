# DoopRun v1.1 — 대시보드 「유틸리티」 위젯의 PC 프로그램 실행기
# 작성: Hong Doo-Pyo
# 주소 형식: dooprun://run/?p=<URL 인코딩된 경로>[&a=<URL 인코딩된 실행 옵션>]
# 처음 보는 명령(경로+옵션)은 허용 여부를 묻고, 허용한 명령만 allow.txt 에 기록해 다음부터 바로 실행한다.
param([string]$Url)

Add-Type -AssemblyName System.Windows.Forms
$Dir   = Join-Path $env:LOCALAPPDATA 'DoopRun'
$Allow = Join-Path $Dir 'allow.txt'
$Log   = Join-Path $Dir 'dooprun.log'

function Write-Log([string]$m){
  try { Add-Content -Path $Log -Value ("{0}  {1}" -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $m) -Encoding UTF8 } catch {}
}
function Show-Box([string]$text, [string]$buttons, [string]$icon){
  $owner = New-Object System.Windows.Forms.Form
  $owner.TopMost = $true
  $r = [System.Windows.Forms.MessageBox]::Show($owner, $text, 'DoopRun — 대시보드 PC 실행',
         [System.Windows.Forms.MessageBoxButtons]::$buttons, [System.Windows.Forms.MessageBoxIcon]::$icon)
  $owner.Dispose()
  return $r
}

if (-not (Test-Path $Dir)) { New-Item -ItemType Directory -Path $Dir | Out-Null }

# 1) 주소에서 경로 꺼내기
if ($Url -notmatch '[?&]p=([^&]*)') { Write-Log "주소 형식 오류: $Url"; exit 1 }
$Path = [uri]::UnescapeDataString($Matches[1]).Trim().Trim('"').TrimEnd('/')
$ArgStr = ''
if ($Url -match '[?&]a=([^&]*)') { $ArgStr = [uri]::UnescapeDataString($Matches[1]).Trim().TrimEnd('/') }

if (-not [System.IO.Path]::IsPathRooted($Path) -or -not (Test-Path -LiteralPath $Path)) {
  Write-Log "경로 없음: $Path"
  Show-Box ("실행할 파일을 찾을 수 없습니다.`n`n$Path`n`n대시보드에 등록한 경로를 확인해 주세요.") 'OK' 'Error' | Out-Null
  exit 1
}
$Path = (Resolve-Path -LiteralPath $Path).ProviderPath
# 허용 목록 기준: 옵션이 있으면 "경로" 옵션 전체, 없으면 경로만
$Key = if ($ArgStr) { '"' + $Path + '" ' + $ArgStr } else { $Path }

# 작업 폴더: 옵션 안에 실제 있는 파일(예: 실행할 스크립트)이 있으면 그 폴더, 없으면 실행파일 폴더
$WorkDir = Split-Path -Parent $Path
if ($ArgStr) {
  foreach ($m in [regex]::Matches($ArgStr, '"([^"]+)"|(\S+)')) {
    $tok = if ($m.Groups[1].Success) { $m.Groups[1].Value } else { $m.Groups[2].Value }
    if ([System.IO.Path]::IsPathRooted($tok) -and (Test-Path -LiteralPath $tok -PathType Leaf)) { $WorkDir = Split-Path -Parent $tok; break }
  }
}

# 2) 허용 목록 확인 (대소문자 무시)
$allowed = @()
if (Test-Path $Allow) { $allowed = @(Get-Content -LiteralPath $Allow -Encoding UTF8 | ForEach-Object { $_.Trim() } | Where-Object { $_ }) }
if ($allowed -notcontains $Key) {
  $ans = Show-Box ("대시보드에서 아래 프로그램을 실행하려고 합니다.`n`n$Key`n`n허용할까요? 허용하면 다음부터는 묻지 않습니다.") 'YesNo' 'Question'
  if ($ans -ne [System.Windows.Forms.DialogResult]::Yes) { Write-Log "거부: $Key"; exit 0 }
  Add-Content -LiteralPath $Allow -Value $Key -Encoding UTF8
  Write-Log "허용 추가: $Key"
}

# 3) 실행
try {
  if (Test-Path -LiteralPath $Path -PathType Container) {
    Start-Process -FilePath 'explorer.exe' -ArgumentList ('"{0}"' -f $Path)
  } else {
    if ($ArgStr) { Start-Process -FilePath $Path -ArgumentList $ArgStr -WorkingDirectory $WorkDir }
    else         { Start-Process -FilePath $Path -WorkingDirectory $WorkDir }
  }
  Write-Log "실행: $Key"
} catch {
  Write-Log "실행 실패: $Key — $($_.Exception.Message)"
  Show-Box ("실행에 실패했습니다.`n`n$Key`n`n$($_.Exception.Message)") 'OK' 'Error' | Out-Null
}
