@echo off
chcp 65001 >nul
del "%APPDATA%\Microsoft\Windows\Start Menu\Programs\Startup\Galvas Hub (notebook).lnk" 2>nul
powershell -NoProfile -Command "Get-CimInstance Win32_Process -Filter \"Name='powershell.exe'\" | Where-Object { $_.CommandLine -like '*GalvasHub-Notebook.ps1*' } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }"
rmdir /S /Q "%APPDATA%\GalvasHub" 2>nul
echo Galvas Hub do notebook removido.
pause
