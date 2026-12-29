@echo off
chcp 65001 >nul
cd /d "%~dp0"
set GV=8.10.2
if not exist "gradle-%GV%\bin\gradle.bat" (
  echo Скачиваю Gradle...
  powershell -NoProfile -Command "Invoke-WebRequest https://services.gradle.org/distributions/gradle-%GV%-bin.zip -OutFile gradle.zip; Expand-Archive gradle.zip -DestinationPath . -Force"
)
call "gradle-%GV%\bin\gradle.bat" build
if errorlevel 1 (
  echo ОШИБКА СБОРКИ. Скопируйте текст выше и пришлите его в чат.
) else (
  echo ГОТОВО. Мод лежит в папке build\libs
  explorer build\libs
)
pause
