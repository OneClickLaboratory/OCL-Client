
import os
import sys
import re
import json
import shutil
import zipfile
import urllib.request
import subprocess
from pathlib import Path

# версия игры: python build_and_install.py 1.21.4   (по умолчанию 1.21.11)
# режим миграции для 26.x:  python build_and_install.py migrate26
ARG = sys.argv[1] if len(sys.argv) > 1 else "1.21.11"
MIGRATE26 = ARG == "migrate26"
FIX26 = ARG == "fix26"      # применить tools/fix_v26.py к src/families/v26 (без Gradle)
DUMP26 = ARG == "dump26"    # выгрузить сигнатуры API Minecraft 26.3 в api-dump-26.3.txt
MC_VERSION = "1.21.11" if MIGRATE26 else ("26.3" if (FIX26 or DUMP26) else ARG)

ROOT = Path(__file__).resolve().parent


def read_profile(mc):
    profile = {}
    path = ROOT / "versions" / f"{mc}.properties"
    if path.exists():
        for line in path.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if line and not line.startswith("#") and "=" in line:
                k, v = line.split("=", 1)
                profile[k.strip()] = v.strip()
    return profile


PROFILE = read_profile(MC_VERSION)
# JDK и Gradle берутся из профиля (26.x: JDK 25 и другой Gradle); для 1.21.x остаются 21 и 9.2.1
JDK_MAJOR = int(PROFILE.get("jdk", "21"))
GRADLE_VERSION = PROFILE.get("gradle_version", "9.2.1")
# 26.x собирается отдельным проектом (другой плагин Loom), остальное — корнем репозитория
PROJECT_DIR = ROOT / PROFILE["project_dir"] if "project_dir" in PROFILE else ROOT
TOOLS = ROOT / ".tools"
JDK_DIR = TOOLS / f"jdk{JDK_MAJOR}"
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

    log(f"Получение JDK {JDK_MAJOR}...")
    api = (
        f"https://api.adoptium.net/v3/assets/latest/{JDK_MAJOR}/hotspot"
        "?architecture=x64&image_type=jdk&os=windows&vendor=eclipse"
    )
    request = urllib.request.Request(
        api, headers={"User-Agent": "OCL-Client-Builder"}
    )
    with urllib.request.urlopen(request, timeout=60) as response:
        assets = json.loads(response.read().decode("utf-8"))

    if not assets:
        raise RuntimeError(f"Не удалось найти JDK {JDK_MAJOR}.")

    url = assets[0]["binary"]["package"]["link"]
    archive = TOOLS / f"jdk{JDK_MAJOR}.zip"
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
    properties = PROJECT_DIR / "gradle.properties"
    if not properties.exists():
        raise RuntimeError("Не найден gradle.properties.")

    # Переносим JDK в путь без кириллицы
    safe_java = Path(rf"C:\OCLTools\jdk{JDK_MAJOR}")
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
    line = f"org.gradle.java.home=C:/OCLTools/jdk{JDK_MAJOR}"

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

    if DUMP26:
        command = [str(gradle_bat), "dumpApi26", f"-Pmc={MC_VERSION}", "--no-daemon"]

    # вывод Gradle дублируется в build/last-build.log (его удобно присылать целиком)
    (ROOT / "build").mkdir(exist_ok=True)
    log_path = ROOT / "build" / "last-build.log"
    with open(log_path, "w", encoding="utf-8") as logf:
        proc = subprocess.Popen(command, cwd=PROJECT_DIR, env=env, stdout=subprocess.PIPE,
                                stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace")
        for line in proc.stdout:
            logf.write(line)
            sys.stdout.write(line)
        proc.wait()
    print(f"\n[OCL] Полный лог: {log_path}")
    result = proc
    if result.returncode != 0:
        raise RuntimeError(
            "Сборка завершилась с ошибкой. "
            "Подробности находятся выше в выводе Gradle."
        )


def migrate26(java_home, gradle_bat):
    """Yarn -> Mojang: прогон Loom migrateMappings по собранным исходникам 1.21.11, затем импорт в src/families/v26."""
    log("Миграция исходников 1.21.11 на имена Mojang (Loom migrateMappings)...")
    env = os.environ.copy()
    env["JAVA_HOME"] = str(java_home)
    env["PATH"] = str(java_home / "bin") + os.pathsep + env.get("PATH", "")
    shutil.rmtree(ROOT / "build" / "v26-migrated", ignore_errors=True)
    command = [
        str(gradle_bat), "-Pmc=1.21.11", "prepareSources", "migrateMappings",
        "--input", "build/1.21.11/gen/java",
        "--output", "build/v26-migrated/java",
        "--mappings", "net.minecraft:mappings:1.21.11",
        "--no-daemon",
    ]
    if subprocess.run(command, cwd=ROOT, env=env).returncode != 0:
        raise RuntimeError("migrateMappings завершился с ошибкой — пришли вывод Gradle.")
    log("Импорт мигрированных файлов в src/families/v26...")
    if subprocess.run([sys.executable, str(ROOT / "tools" / "port_v26.py")], cwd=ROOT).returncode != 0:
        raise RuntimeError("tools/port_v26.py завершился с ошибкой.")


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
    if not (PROJECT_DIR / "build.gradle").exists():
        raise RuntimeError(f"Не найден {PROJECT_DIR / 'build.gradle'}.")

    if not (ROOT / f"versions/{MC_VERSION}.properties").exists():
        raise RuntimeError(f"Не найден профиль версии {MC_VERSION}.")

    if FIX26:
        sys.exit(subprocess.run([sys.executable, str(ROOT / "tools" / "fix_v26.py")], cwd=ROOT).returncode)

    TOOLS.mkdir(exist_ok=True)

    java_home = install_jdk()
    java_exe = java_home / "bin" / "java.exe"

    log(f"Проверка Java {JDK_MAJOR}...")
    subprocess.run([str(java_exe), "-version"], check=True)

    configure_java(java_home)
    gradle_bat = install_gradle()

    if MIGRATE26:
        migrate26(java_home, gradle_bat)
        print("\nГотово. Теперь: python build_and_install.py 26.3")
        return

    build(java_home, gradle_bat)

    if DUMP26:
        print("\nГотово: пришли файл api-dump-26.3.txt из корня проекта.")
        return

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
