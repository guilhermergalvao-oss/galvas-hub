@echo off
chcp 65001 >nul
echo.
echo  ===  Galvas Hub no notebook  ===
echo.
set DEST=%APPDATA%\GalvasHub
mkdir "%DEST%" 2>nul
copy /Y "%~dp0GalvasHub-Notebook.ps1" "%DEST%\GalvasHub-Notebook.ps1" >nul

rem Atalho na pasta Inicializar: o ajudante liga sozinho junto com o Windows
set STARTUP=%APPDATA%\Microsoft\Windows\Start Menu\Programs\Startup
powershell -NoProfile -Command "$s=(New-Object -ComObject WScript.Shell).CreateShortcut('%STARTUP%\Galvas Hub (notebook).lnk');$s.TargetPath='powershell.exe';$s.Arguments='-NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File \"%DEST%\GalvasHub-Notebook.ps1\"';$s.WindowStyle=7;$s.Save()"

rem Liga agora mesmo (fecha uma versao antiga que esteja rodando)
powershell -NoProfile -Command "Get-CimInstance Win32_Process -Filter \"Name='powershell.exe'\" | Where-Object { $_.CommandLine -like '*GalvasHub-Notebook.ps1*' -and $_.ProcessId -ne $PID } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }"
start "" powershell.exe -NoProfile -WindowStyle Hidden -ExecutionPolicy Bypass -File "%DEST%\GalvasHub-Notebook.ps1"

if /I "%~1"=="silencioso" exit /b 0
echo  Pronto! O ajudante esta rodando e vai ligar sozinho com o Windows.
echo  Se o Windows perguntar sobre o Firewall, clique em "Permitir acesso"
echo  (isso deixa o Hub abrir pelo Wi-Fi).
echo.
pause
