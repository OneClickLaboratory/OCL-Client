# OCL-Client: мультиверсионная архитектура

## Слои и где они лежат

| Слой | Путь | Что внутри |
|---|---|---|
| Common | `src/main/java` (+ `dev/ocl/universal/api`) | модули, настройки, конфиги, GUI, скрипты, уведомления |
| Version adapter | `src/families/<v1_16 \| v1_21 \| v26>/` | `Compat`, `WorldCompat`, `OclScreen`, миксины и feature-рендереры семейства |
| Точечные подмены | `src/overlay/<mc>/` | файлы, отличающиеся только на одной версии (сейчас 1.21.11) |
| Профили версий | `versions/<mc>.properties` | mappings, Loader, Fabric API, Java, семейство |
| Правки при сборке | `versions/<mc>.replace`, `.exclude` | замены текста и исключённые файлы (`transform=true`) |
| Несовместимости | `versions/<mc>.unsupported` | `id \| причина` -> `FeatureRegistry` в рантайме |

Порядок наложения: `src/main` -> `.exclude/.replace` -> `families/<family>` -> `overlay/<mc>`.
Миксины других семейств в сборку не попадают: список миксинов — это `oclclient*.mixins.json`
из слоя семейства/версии, а ненужные классы исключаются.

## Сборка

    gradlew build -Pmc=1.21.4
    gradlew build -Pmc=1.21.11
    gradlew build -Pmc=1.16.5      # остановится: verified=false (адаптер v1_16 не готов)
    gradlew build -Pmc=26.3        # остановится: verified=false (адаптер v26 не готов)
    python build_and_install.py 1.21.4

Вся логика слоёв, `.replace`/`.exclude`, шаблонов метаданных и проверки `verified` живёт в самом
`build.gradle` (отдельного скрипта нет). Новые ключи профиля: `family`, `verified`, `java_release`,
`mixin_compat`, `mappings_type`, `loader_dep`, `java_dep`.

### Версионные миксины (пример: HeldItemRendererMixin)
Базовый файл в `src/main` — под 1.21.4 (`VertexConsumerProvider`). Для 1.21.11 тот же путь лежит в
`src/overlay/1.21.11/java/...` (`OrderedRenderCommandQueue`) и подменяет базовый. Имя класса одно,
значит mixin-конфиг общий. Так же поступай с любым миксином, чья сигнатура отличается.

## Правила для общего кода

1. Общий код не вызывает версионно-зависимое Minecraft API напрямую — только через `Compat`,
   `WorldCompat`, `OclScreen`. Сигнатуры этих трёх классов обязаны совпадать во всех слоях.
2. Нужна новая версионная операция -> добавь метод в базовый `Compat`, затем реализуй в каждом
   семействе/overlay.
3. Функция не работает на версии -> строка в `versions/<mc>.unsupported` и проверка
   `FeatureRegistry.isSupported("id")` / `logUnsupportedOnce("id")` в модуле. Тихо отключать нельзя:
   причина попадает в лог при старте.

## Порт на 26.3 (имена Mojang)

26.x собирается **отдельным проектом `build26/`**: другой плагин (`net.fabricmc.fabric-loom`, без remap),
JDK 25, нет `mappings` и `modImplementation`. Ваши сборки 1.21.x этим не затронуты.

Порядок:

1. `python build_and_install.py migrate26` — Loom `migrateMappings` переводит собранные исходники 1.21.11
   (общий код + overlay) с Yarn на Mojang, затем `tools/port_v26.py` кладёт файлы, зависящие от Minecraft/Fabric API,
   в `src/families/v26/java` и применяет `versions/26.3.replace` (переименования Fabric API 26.1).
   Файлы без зависимости от Minecraft остаются общими в `src/main`. Руками правленные файлы слоя не затираются (`--force` — затереть).
2. `python build_and_install.py 26.3` — сборка. Если часть файлов не перенесена, `prepareSources26` назовёт их.
3. Ошибки чиним итерациями. Рабочий цикл (оба шага без ручных правок):
   * `python build_and_install.py fix26` — `tools/fix_v26.py`: идемпотентные правки слоя v26 (вызовы «сломанных»
     API перенаправляются на `Mc26`, GLFW-константы — на локальную подмену `GLFW`, типы без аналога — на заглушки);
   * `python build_and_install.py dump26` — выгрузка сигнатур Minecraft/Fabric API в `api-dump-26.3.txt`
     (по нему уточняются строки `FIXME(26.3)` в `src/families/v26/java/dev/ocl/client/util/Mc26.java`);
   * `python build_and_install.py 26.3` — сборка; лог сохраняется в `build/last-build.log`.
   Ожидаемые крупные места: Ожидаемые крупные места: `Compat`/`WorldCompat`/`OclScreen` (GUI в 26.x
   переведён на «extract»-рендер), HUD (`HudRenderCallback` -> `HudElementRegistry`), 3D-оверлеи, миксины рендера.

Что не переносится на 26.3 сейчас: `versions/26.3.exclude` + `.unsupported` (то же, что на 1.21.11).
Версии для 26.3 (Fabric API 0.169.0+26.3, Loader 0.19.5, Java 25, Loom 1.19.3, Gradle 9.8.2) взяты из поиска;
Loom и Gradle сверь с https://fabricmc.net/develop/, если Gradle ругнётся на несовместимость.

## Что ещё НЕ сделано (честно)

* Адаптер `v1_16` пуст (1.16.5 — отдельный порт: нет `DrawContext`, render-state классов; минимум Java 16).
* Слой `v26` генерируется миграцией и потом правится по ошибкам компиляции — готовой сборки 26.3 пока нет.
* Базовая реализация (`src/main`) — 1.21.4; переезд в `families/v1_21` — механический, но только после стабильных сборок.
* Из 323 файлов 252 импортируют `net.minecraft.*` напрямую (99 — модули): разделение Common/Adapter идёт постепенно.
