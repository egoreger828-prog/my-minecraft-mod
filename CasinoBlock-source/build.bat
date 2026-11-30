@echo off
setlocal EnableExtensions
cd /d "%~dp0"
title CasinoBlock - Сборка мода

echo ==================================================
echo              CASINOBLOCK - СБОРКА
echo ==================================================
echo.
echo Папка проекта: %CD%
echo.

rem Проверяем известный путь к JDK 8, который использовался ранее.
if exist "C:\Program Files\Eclipse Adoptium\jdk-8.0.512.9-hotspot\bin\java.exe" (
    set "JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-8.0.512.9-hotspot"
    set "PATH=%JAVA_HOME%\bin;%PATH%"
)

if defined JAVA_HOME (
    echo JAVA_HOME: %JAVA_HOME%
) else (
    echo JAVA_HOME не задан. Проверяю Java из PATH...
)
where java
if errorlevel 1 (
    echo.
    echo ОШИБКА: Java не найдена.
    echo Установи 64-битный JDK 8 и повтори запуск.
    goto :finish
)
echo.
java -version 2>&1
echo.

set "GRADLE=C:\Gradle\gradle-7.3.3\bin\gradle.bat"
if exist "%GRADLE%" (
    echo Найден Gradle: %GRADLE%
    echo.
    call "%GRADLE%" --version
    if errorlevel 1 goto :failed
    echo.
    echo Запускаю сборку. Первая сборка может занять несколько минут...
    echo.
    call "%GRADLE%" --no-daemon --max-workers=1 clean build
    if errorlevel 1 goto :failed
    goto :success
)

where gradle >nul 2>nul
if errorlevel 1 (
    echo ОШИБКА: Gradle не найден.
    echo Ожидаемый путь: C:\Gradle\gradle-7.3.3\bin\gradle.bat
    echo Либо добавь установленный Gradle в PATH.
    goto :finish
)
echo Использую Gradle из PATH:
gradle --version
if errorlevel 1 goto :failed
echo.
echo Запускаю сборку. Первая сборка может занять несколько минут...
echo.
gradle --no-daemon --max-workers=1 clean build
if errorlevel 1 goto :failed
goto :success

:success
echo.
echo ==================================================
echo СБОРКА УСПЕШНА!
echo JAR-файл должен находиться в:
echo %CD%\build\libs\
echo ==================================================
goto :finish

:failed
echo.
echo ==================================================
echo СБОРКА ЗАВЕРШИЛАСЬ С ОШИБКОЙ.
echo Скопируй весь текст из этого окна и отправь мне.
echo ==================================================
goto :finish

:finish
echo.
echo Нажми любую клавишу, чтобы закрыть это окно...
pause >nul
endlocal
