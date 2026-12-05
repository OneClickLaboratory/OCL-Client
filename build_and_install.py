
import os
import sys
import re
import json
import shutil
import zipfile
import urllib.request
import subprocess
from pathlib import Path

MC_VERSION = "1.21.11"
GRADLE_VERSION = "9.2.1"

ROOT = Path(__file__).resolve().parent
TOOLS = ROOT / ".tools"
JDK_DIR = TOOLS / "jdk21"
GRADLE_DIR = TOOLS / f"gradle-{GRADLE_VERSION}"
DIST_DIR = ROOT / "dist"


def log(message):
    print(f"\n[OCL] {message}")


def download(url, destination):
    destination.parent.mkdir(parents=True, exist_ok=True)
    if destination.exists() and destination.stat().st_size > 1000000:
        return

    log(f"Загрузка: {url}")
    request = urllib.request.Request(
        url, headers={"User-Agent": "OCL-Client-Builder"}
    )
    with urllib.request.urlopen(request, timeout=60) as response:
        with open(destination, "wb") as file:
            shutil.copyfileobj(response, file)


def extract_zip(archive, destination):
    log(f"Распаковка: {archive.name}")
    destination.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(archive) as z:
        z.extractall(destination)


def install_jdk():
    java_exe = next(JDK_DIR.rglob("java.exe"), None) if JDK_DIR.exists() else None
    if java_exe:
        return java_exe.parent.parent

    log("Получение JDK 21...")
    api = (
        "https://api.adoptium.net/v3/assets/latest/21/hotspot"
        "?architecture=x64&image_type=jdk&os=windows&vendor=eclipse"
    )
    request = urllib.request.Request(
        api, headers={"User-Agent": "OCL-Client-Builder"}
    )
    with urllib.request.urlopen(request, timeout=60) as response:
        assets = json.loads(response.read().decode("utf-8"))

    if not assets:
        raise RuntimeError("Не удалось найти JDK 21.")

    url = assets[0]["binary"]["package"]["link"]
    archive = TOOLS / "jdk21.zip"
    download(url, archive)
    extract_zip(archive, JDK_DIR)
    archive.unlink(missing_ok=True)

    java_exe = next(JDK_DIR.rglob("java.exe"), None)
    if not java_exe:
        raise RuntimeError("В архиве JDK не найден java.exe.")

    return java_exe.parent.parent


def install_gradle():
    gradle_bat = GRADLE_DIR / "bin" / "gradle.bat"
    if gradle_bat.exists():
        return gradle_bat

    log(f"Загрузка Gradle {GRADLE_VERSION}...")
    archive = TOOLS / f"gradle-{GRADLE_VERSION}-bin.zip"
    url = (
        f"https://services.gradle.org/distributions/"
        f"gradle-{GRADLE_VERSION}-bin.zip"
    )
    download(url, archive)
    extract_zip(archive, TOOLS)
    archive.unlink(missing_ok=True)

    if not gradle_bat.exists():
        raise RuntimeError("Не удалось подготовить Gradle.")

    return gradle_bat



def configure_java(java_home):
    properties = ROOT / "gradle.properties"
    if not properties.exists():
        raise RuntimeError("Не найден gradle.properties.")

    # Переносим JDK в путь без кириллицы
    safe_java = Path(r"C:\OCLTools\jdk21")
    safe_java.parent.mkdir(parents=True, exist_ok=True)

    if java_home.resolve() != safe_java.resolve():
        shutil.copytree(java_home, safe_java, dirs_exist_ok=True)

    java_exe = safe_java / "bin" / "java.exe"
    if not java_exe.exists():
        raise RuntimeError(f"Java не найдена: {java_exe}")

    text = properties.read_text(encoding="utf-8")
    backup = properties.with_suffix(".properties.backup")

    if not backup.exists():
        shutil.copy2(properties, backup)

    # В пути нет кириллицы и экранирования двоеточия
    line = "org.gradle.java.home=C:/OCLTools/jdk21"

    if re.search(r"(?m)^\s*org\.gradle\.java\.home\s*=", text):
        text = re.sub(
            r"(?m)^\s*org\.gradle\.java\.home\s*=.*$",
            lambda _: line,
            text
        )
    else:
        text += "\n" + line + "\n"

    properties.write_text(text, encoding="utf-8")



def find_prism_instances():
    roots = [
        Path(os.environ.get("APPDATA", "")) / "PrismLauncher" / "instances",
        Path(os.environ.get("LOCALAPPDATA", "")) / "PrismLauncher" / "instances",
    ]

    found = []
    for root in roots:
        if root.is_dir():
            for instance in root.iterdir():
                minecraft = instance / "minecraft"
                if minecraft.is_dir():
                    found.append(minecraft)

    # Убираем дубликаты
    return list(dict.fromkeys(found))


def choose_mods_folder():
    instances = find_prism_instances()

    if not instances:
        print(
            "\nНе удалось автоматически найти экземпляры Prism Launcher."
        )
        raw = input("Введи полный путь к папке minecraft\\mods: ").strip()
        return Path(raw.strip('"')).expanduser()

    print("\nНайдены экземпляры Prism Launcher:")
    for index, path in enumerate(instances, 1):
        print(f"{index}. {path.parent.name} — {path}")

    while True:
        choice = input(
            "\nВыбери номер нужного экземпляра: "
        ).strip()
        if choice.isdigit() and 1 <= int(choice) <= len(instances):
            return instances[int(choice) - 1] / "mods"
        print("Неверный номер.")


def build(java_home, gradle_bat):
    log(f"Сборка Minecraft {MC_VERSION}...")
    env = os.environ.copy()
    env["JAVA_HOME"] = str(java_home)
    env["PATH"] = str(java_home / "bin") + os.pathsep + env.get("PATH", "")

    command = [
        str(gradle_bat),
        "clean",
        "build",
        f"-Pmc={MC_VERSION}",
        "--no-daemon",
    ]

    result = subprocess.run(command, cwd=ROOT, env=env)
    if result.returncode != 0:
        raise RuntimeError(
            "Сборка завершилась с ошибкой. "
            "Подробности находятся выше в выводе Gradle."
        )


def find_jar():
    if not DIST_DIR.exists():
        raise RuntimeError("Папка dist не найдена.")

    jars = [
        p for p in DIST_DIR.glob("*.jar")
        if "sources" not in p.name.lower()
        and "dev" not in p.name.lower()
    ]

    if not jars:
        raise RuntimeError("В dist не найден готовый JAR-файл.")

    return max(jars, key=lambda p: p.stat().st_mtime)


def main():
    if not (ROOT / "build.gradle").exists():
        raise RuntimeError("Скрипт должен лежать в корне OCL-Client.")

    if not (ROOT / f"versions/{MC_VERSION}.properties").exists():
        raise RuntimeError(f"Не найден профиль версии {MC_VERSION}.")

    TOOLS.mkdir(exist_ok=True)

    java_home = install_jdk()
    java_exe = java_home / "bin" / "java.exe"

    log("Проверка Java 21...")
    subprocess.run([str(java_exe), "-version"], check=True)

    configure_java(java_home)
    gradle_bat = install_gradle()

    build(java_home, gradle_bat)

    jar = find_jar()
    log(f"Готовый мод: {jar}")

    mods = choose_mods_folder()
    mods.mkdir(parents=True, exist_ok=True)

    destination = mods / jar.name
    shutil.copy2(jar, destination)

    log("Установка завершена!")
    print(f"\nJAR: {destination}")
    print("\nТеперь запусти нужный экземпляр Minecraft в Prism Launcher.")


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        print(f"\n[ОШИБКА] {error}")
        input("\nНажми Enter для выхода...")
        sys.exit(1)

    input("\nНажми Enter для выхода...")
