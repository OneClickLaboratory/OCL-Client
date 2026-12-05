#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
OCL Client: узкий фикс HeldItemRendererMixin для Minecraft 1.21.11.

Использование:
  python fix_ocl_12111.py
  python fix_ocl_12111.py "C:\\путь\\к\\папке_проекта"
  python fix_ocl_12111.py "C:\\путь\\к\\src(3).zip"

Скрипт меняет только параметр vertexConsumers у ocl$begin:
  Object vertexConsumers -> VertexConsumerProvider vertexConsumers

Перед изменением создаёт резервную копию. Повторный запуск безопасен.
"""

from __future__ import annotations

import argparse
import os
import re
import shutil
import sys
import tempfile
import zipfile
from datetime import datetime
from pathlib import Path

RELATIVE_SOURCE = Path(
    "src/main/java/dev/ocl/client/mixin/HeldItemRendererMixin.java"
)
ZIP_SUFFIX = ".zip"


def timestamp() -> str:
    return datetime.now().strftime("%Y%m%d-%H%M%S")


def patch_text(text: str) -> tuple[str, str]:
    # Ограничиваем замену конкретным методом, чтобы не менять другие Object.
    pattern = re.compile(
        r"(?P<head>\bprivate\s+void\s+ocl\$begin\s*\([^)]*?)"
        r"\bObject\s+vertexConsumers\b"
        r"(?P<tail>\s*,\s*int\s+light\s*,\s*CallbackInfo\s+ci\s*\))",
        re.DOTALL,
    )

    if "VertexConsumerProvider vertexConsumers" in text and not pattern.search(text):
        return text, "already-fixed"

    matches = list(pattern.finditer(text))
    if len(matches) != 1:
        if not matches:
            raise RuntimeError(
                "Не найден ожидаемый параметр 'Object vertexConsumers' "
                "в методе ocl$begin. Файл отличается от ожидаемого; "
                "автоматическая замена отменена."
            )
        raise RuntimeError(
            f"Найдено неоднозначных совпадений: {len(matches)}. "
            "Автоматическая замена отменена."
        )

    if "import net.minecraft.client.render.VertexConsumerProvider;" not in text:
        raise RuntimeError(
            "В файле нет импорта VertexConsumerProvider. "
            "Не могу безопасно применить фикс автоматически."
        )

    updated = pattern.sub(
        lambda m: m.group("head")
        + "VertexConsumerProvider vertexConsumers"
        + m.group("tail"),
        text,
        count=1,
    )
    return updated, "patched"


def patch_directory(project: Path) -> int:
    candidates = [
        project / RELATIVE_SOURCE,
        project / Path("main/java/dev/ocl/client/mixin/HeldItemRendererMixin.java"),
    ]
    source = next((p for p in candidates if p.is_file()), None)

    if source is None:
        raise FileNotFoundError(
            "Не найден файл:\n"
            f"  {project / RELATIVE_SOURCE}\n"
            "Передайте папку корня проекта (внутри должна быть папка src) "
            "или саму папку src."
        )

    original = source.read_text(encoding="utf-8")
    updated, status = patch_text(original)

    if status == "already-fixed":
        print(f"[OK] Уже исправлено: {source}")
        return 0

    backup = source.with_name(source.name + f".bak-{timestamp()}")
    shutil.copy2(source, backup)
    source.write_text(updated, encoding="utf-8", newline="")
    print(f"[OK] Исправлен файл: {source}")
    print(f"[BACKUP] Резервная копия: {backup}")
    return 1


def patch_zip(archive: Path) -> int:
    with zipfile.ZipFile(archive, "r") as zin:
        names = zin.namelist()
        matches = [n for n in names if n.replace("\\", "/").endswith(str(RELATIVE_SOURCE).replace("\\", "/"))]
        if len(matches) != 1:
            raise RuntimeError(
                f"В архиве ожидался один {RELATIVE_SOURCE}, найдено: {len(matches)}."
            )
        target = matches[0]
        info_by_name = {item.filename: item for item in zin.infolist()}
        contents = {item.filename: zin.read(item.filename) for item in zin.infolist()}

    try:
        original = contents[target].decode("utf-8")
    except UnicodeDecodeError as exc:
        raise RuntimeError("Исходник в архиве не является UTF-8.") from exc

    updated, status = patch_text(original)
    if status == "already-fixed":
        print(f"[OK] Уже исправлено в архиве: {target}")
        return 0

    backup = archive.with_name(archive.name + f".bak-{timestamp()}")
    shutil.copy2(archive, backup)

    fd, temp_name = tempfile.mkstemp(
        prefix=archive.stem + "-patched-",
        suffix=ZIP_SUFFIX,
        dir=str(archive.parent),
    )
    os.close(fd)
    temp_path = Path(temp_name)

    try:
        with zipfile.ZipFile(temp_path, "w") as zout:
            for name in names:
                info = info_by_name[name]
                data = updated.encode("utf-8") if name == target else contents[name]
                zout.writestr(info, data)
        # Проверяем целостность нового архива до замены оригинала.
        with zipfile.ZipFile(temp_path, "r") as check:
            bad = check.testzip()
            if bad:
                raise RuntimeError(f"Проверка ZIP не пройдена: повреждён {bad}")
        shutil.move(str(temp_path), str(archive))
    finally:
        if temp_path.exists():
            temp_path.unlink()

    print(f"[OK] Исправлен архив: {archive}")
    print(f"[OK] Изменён файл внутри архива: {target}")
    print(f"[BACKUP] Резервная копия: {backup}")
    return 1


def main() -> int:
    parser = argparse.ArgumentParser(
        description="Исправление сигнатуры HeldItemRendererMixin для OCL Client."
    )
    parser.add_argument(
        "target",
        nargs="?",
        default=".",
        help="папка проекта/src или ZIP-архив с исходниками (по умолчанию: текущая папка)",
    )
    args = parser.parse_args()
    target = Path(args.target).expanduser().resolve()

    try:
        if target.is_file() and target.suffix.lower() == ZIP_SUFFIX:
            changed = patch_zip(target)
        elif target.is_dir():
            changed = patch_directory(target)
        else:
            raise FileNotFoundError(f"Путь не найден или не поддерживается: {target}")

        if changed:
            print("\nГотово. Теперь соберите мод обычной командой Gradle вашего проекта.")
        else:
            print("\nИзменения не требуются.")
        return 0

    except Exception as exc:
        print(f"\n[ОШИБКА] {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())
