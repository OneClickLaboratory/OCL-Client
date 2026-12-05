#!/bin/sh
# Собирает мод для всех версий из каталога versions/ ; готовые jar лежат в dist/
set -e
for f in versions/*.properties; do
    mc=$(basename "$f" .properties)
    echo "===== Сборка для $mc ====="
    ./gradlew build -Pmc="$mc"
done
echo "Готово: jar-файлы в папке dist"
