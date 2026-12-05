@echo off
rem Собирает мод для всех версий из каталога versions\ ; готовые jar лежат в dist\
for %%f in (versions\*.properties) do (
    echo ===== Сборка для %%~nf =====
    call gradlew.bat build -Pmc=%%~nf || exit /b 1
)
echo Готово: jar-файлы в папке dist
