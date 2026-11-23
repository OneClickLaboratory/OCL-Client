# OCL-Client

Fabric-мод (клиентский) — визуальный клиент-помощник для Minecraft.
Этап 1: каркас — система модулей, настройки, конфиг, главное меню, базовый HUD.

## Сборка
Нужны JDK 21 и Gradle (или IntelliJ IDEA — откроет проект и сам всё настроит).

    gradle wrapper --gradle-version 8.12   # один раз, создаст gradlew
    ./gradlew build                        # jar будет в build/libs/
    ./gradlew runClient                    # запуск Minecraft для теста

Установка: положить jar из build/libs (без -sources) в папку mods вместе с Fabric API.

## Управление
- Right Shift — открыть меню (меняется в настройках управления)
- ЛКМ по модулю — включить/выключить, ПКМ — раскрыть настройки
- Колесо мыши — прокрутка, внизу слева — поиск
- Конфиг сохраняется в config/oclclient.json

## Структура
- module/ — Module, HudModule, ModuleManager, модули в hud/
- setting/ — Bool/Number/Mode настройки
- gui/ — ClickGuiScreen и Theme (цвета меню)
- config/ — сохранение и загрузка

## Версии
Сейчас целевая версия 1.21.4 (Yarn). Для 1.21.4–1.21.11 на следующем этапе
подключим Stonecutter: одна кодовая база, отдельный jar на каждую версию.
