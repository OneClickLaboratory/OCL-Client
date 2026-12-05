
import os
import shutil
import subprocess
import sys
from pathlib import Path
from datetime import datetime


def resolve_project_root():
    script_dir = Path(__file__).resolve().parent

    if (script_dir / "gradlew.bat").exists():
        return script_dir

    fallback = (
        Path.home()
        / "OneDrive"
        / "Документы"
        / "GitHub"
        / "OCL-Client"
    )

    if (fallback / "gradlew.bat").exists():
        return fallback

    return Path.cwd().resolve()


def find_gradle(root):
    # Сначала используем Gradle Wrapper проекта
    for name in ("gradlew.bat", "gradlew"):
        path = root / name
        if path.exists():
            if name == "gradlew.bat":
                return ["cmd.exe", "/c", str(path)]
            return [str(path)]

    # Если Wrapper отсутствует — ищем установленный Gradle
    gradle = shutil.which("gradle")
    if gradle:
        return [gradle]

    return None


def build_mod(root):
    gradle_cmd = find_gradle(root)

    if not gradle_cmd:
        print("[ОШИБКА] Gradle и gradlew.bat не найдены.")
        return None

    print("\n[1/3] Запускаю сборку...")
    print("clean build -Pmc=1.21.11 --no-daemon\n")

    command = gradle_cmd + [
        "clean",
        "build",
        "-Pmc=1.21.11",
        "--no-daemon"
    ]

    try:
        proc = subprocess.run(
            command,
            cwd=root,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            encoding="utf-8",
            errors="replace"
        )
    except Exception as error:
        print(f"[ОШИБКА] Не удалось запустить Gradle: {error}")
        return None

    if proc.returncode != 0:
        log = root / "clean_build_error.log"
        log.write_text(proc.stdout, encoding="utf-8")

        print("[ОШИБКА] Gradle завершился с ошибкой.")
        print("\n".join(proc.stdout.splitlines()[-45:]))
        print(f"\nПолный лог: {log}")
        return None

    print("[OK] BUILD SUCCESSFUL")
    return True


def find_jar(root):
    libs = root / "build" / "libs"

    if not libs.exists():
        print("[ОШИБКА] Папка build/libs не найдена.")
        return None

    jars = [
        jar for jar in libs.glob("*.jar")
        if "-sources.jar" not in jar.name
        and "-dev.jar" not in jar.name
    ]

    if not jars:
        print("[ОШИБКА] Готовый JAR не найден.")
        return None

    return max(jars, key=lambda p: p.stat().st_mtime)


def install_mod(jar):
    mods_dir = (
        Path(os.environ.get("APPDATA", str(Path.home())))
        / "PrismLauncher"
        / "instances"
        / "1.21.11"
        / "minecraft"
        / "mods"
    )

    try:
        mods_dir.mkdir(parents=True, exist_ok=True)

        destination = mods_dir / jar.name
        shutil.copy2(jar, destination)

        timestamp = datetime.fromtimestamp(
            destination.stat().st_mtime
        ).strftime("%d.%m.%Y %H:%M:%S")

        print("\n[3/3] Мод установлен!")
        print(f"Файл: {destination}")
        print(f"Время: {timestamp}")

        return True

    except Exception as error:
        print(f"[ОШИБКА] Не удалось установить мод: {error}")
        return False


def main():
    root = resolve_project_root()

    print("=" * 50)
    print("       OCL CLIENT BUILD & INSTALL")
    print("=" * 50)
    print(f"Проект: {root}")

    if not (root / "build.gradle").exists() and not (
        root / "build.gradle.kts"
    ).exists():
        print("[ОШИБКА] Не найден build.gradle или build.gradle.kts.")
        return 1

    if not build_mod(root):
        return 1

    print("\n[2/3] Ищу собранный мод...")
    jar = find_jar(root)

    if jar is None:
        return 1

    print(f"[OK] Найден: {jar.name}")

    if not install_mod(jar):
        return 1

    print("\nГОТОВО! Можно запускать Minecraft.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
