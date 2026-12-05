Сюда кладутся файлы, которые для 1.21.11 должны отличаться от src/main.
java/...      — файл с тем же путём, что в src/main/java, подменяет его (например dev/ocl/client/module/render/HitBoxModule.java)
resources/... — то же для ресурсов (например oclclient.extra.mixins.json, если набор миксинов другой)
Новые файлы (которых нет в src/main) просто добавляются в сборку.
