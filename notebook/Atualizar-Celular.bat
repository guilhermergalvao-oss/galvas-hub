@echo off
chcp 65001 >nul
title Galvas Hub - atualizar o app no celular
echo.
echo  ===  Galvas Hub: atualizar o app no celular  ===
echo.
echo  1. Conecte o celular no cabo USB (com a Depuracao USB ligada).
echo  2. Se aparecer "Permitir depuracao USB?" no celular, toque em Permitir.
echo.
cd /d "%~dp0.."

set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not exist "%ADB%" set "ADB=adb"
if not defined JAVA_HOME if exist "C:\Program Files\Android\Android Studio\jbr\bin\java.exe" set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"

echo  Compilando (a primeira vez demora alguns minutos)...
call gradlew.bat assembleDebug -q
if errorlevel 1 (
  echo.
  echo  [X] Deu erro ao compilar. Abra o Claude Code nesta pasta e diga: "compila e corrige os erros".
  pause & exit /b 1
)

echo  Instalando no celular...
"%ADB%" install -r "app\build\outputs\apk\debug\app-debug.apk"
if errorlevel 1 (
  echo.
  echo  [X] Nao achei o celular. Confira o cabo e a Depuracao USB e rode de novo.
  pause & exit /b 1
)
"%ADB%" shell monkey -p com.galvas.hub -c android.intent.category.LAUNCHER 1 >nul 2>&1
rem garante que o ajudante do notebook esta instalado e rodando (abre o Hub sozinho quando o celular conecta)
call "%~dp0Instalar.bat" silencioso
echo.
echo  [OK] Pronto! O Galvas Hub foi atualizado e aberto no celular.
timeout /t 6 >nul
