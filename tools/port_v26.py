#!/usr/bin/env python3
"""
Импорт результата Loom migrateMappings (Yarn -> Mojang) в слой src/families/v26.

Вход:
  build/1.21.11/gen/java        исходники 1.21.11 до миграции (после prepareSources)
  build/v26-migrated/java       те же исходники после migrateMappings
Выход:
  src/families/v26/java/...     файлы, которые трогают Minecraft/Fabric API (после замен versions/26.3.replace)
  versions/26.3.port-report.txt отчёт

Файлы, не зависящие от Minecraft, остаются общими в src/main. Уже существующие файлы слоя v26
(правленные руками) НЕ перезаписываются без --force.
Запуск обычно идёт из:  python build_and_install.py migrate26
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC_BEFORE = ROOT / "build" / "1.21.11" / "gen" / "java"
SRC_AFTER = ROOT / "build" / "v26-migrated" / "java"
FAMILY = ROOT / "src" / "families" / "v26" / "java"
MC = "26.3"
TOUCHES_MC = re.compile(r"\bnet\.(minecraft|fabricmc)\.|\bcom\.mojang\.")


def read(p: Path) -> str:
    return p.read_text(encoding="utf-8")


def load_lines(p: Path):
    if not p.exists():
        return []
    return [l.strip() for l in read(p).splitlines() if l.strip() and not l.strip().startswith("#")]


def load_rules(p: Path):
    rules = []
    for line in load_lines(p):
        i = line.find("=>")
        if i < 0:
            raise SystemExit(f"{p.name}: нет '=>' в строке: {line}")
        rules.append((line[:i].strip(), line[i + 2:].strip()))
    return rules


def main():
    force = "--force" in sys.argv
    for d in (SRC_BEFORE, SRC_AFTER):
        if not d.is_dir():
            raise SystemExit(f"Нет папки {d}. Сначала запусти: python build_and_install.py migrate26")

    excluded = set(load_lines(ROOT / "versions" / f"{MC}.exclude"))
    rules = load_rules(ROOT / "versions" / f"{MC}.replace")

    written, kept, skipped_pure, skipped_excl = [], [], 0, []
    for f in sorted(SRC_AFTER.rglob("*.java")):
        rel = f.relative_to(SRC_AFTER).as_posix()
        if rel in excluded:
            skipped_excl.append(rel)
            continue
        after = read(f)
        before_file = SRC_BEFORE / rel
        before = read(before_file) if before_file.exists() else None
        if before is not None and before == after and not TOUCHES_MC.search(after):
            skipped_pure += 1
            continue
        text = after
        for old, new in rules:
            text = text.replace(old, new)
        target = FAMILY / rel
        if target.exists() and not force:
            if read(target) != text:
                kept.append(rel)
            continue
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(text, encoding="utf-8", newline="\n")
        written.append(rel)

    report = ROOT / "versions" / f"{MC}.port-report.txt"
    lines = [
        f"Импортировано в src/families/v26: {len(written)}",
        f"Оставлено общими (не зависят от Minecraft): {skipped_pure}",
        f"Пропущено по versions/{MC}.exclude: {len(skipped_excl)}",
        f"Не перезаписано (есть ручные правки, используй --force): {len(kept)}",
        "",
        "== импортировано ==", *written,
        "", "== есть ручные правки ==", *kept,
    ]
    report.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print("\n".join(lines[:4]))
    print(f"Отчёт: {report}")
    print("Дальше: python build_and_install.py 26.3  — и пришли ошибки компиляции.")


if __name__ == "__main__":
    main()
