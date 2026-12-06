#!/usr/bin/env python3
"""
Механические правки слоя src/families/v26/java после миграции Yarn -> Mojang.
Правила выведены из ошибок компиляции 26.3 и перенаправляют «сломанные» вызовы на Mc26 (одно место
для правки API 26.3). Скрипт идемпотентен: повторный запуск ничего не портит.

Запуск: python build_and_install.py fix26
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
FAMILY = ROOT / "src" / "families" / "v26" / "java"
SKIP = {"Mc26.java", "GLFW.java", "WorldRenderContext.java", "MultiBufferSource.java"}

RX = re.compile
# (имя, regex, замена, фильтр по имени файла (regex) или None, фильтр по содержимому файла или None)
RULES = [
    # --- GLFW / ввод ---
    ("glfw-import", RX(r"import org\.lwjgl\.glfw\.GLFW;"), "import dev.ocl.client.util.GLFW;", None, None),
    ("scancode", RX(r"\b\w+\.scancode\(\)"), "0", None, None),
    ("char-modifiers", RX(r"\boclChar\.modifiers\(\)"), "0", None, None),
    ("char-modifiers-ocl", RX(r"(\(char\)\s*input\.codepoint\(\)),\s*input\.modifiers\(\)"), r"\1, 0", r"OclScreen\.java$", None),
    ("char-ctor", RX(r"new CharacterEvent\((\w+),\s*\w+\)"), r"new CharacterEvent((int) \1)", None, None),

    # --- типы, которых нет в 26.3 ---
    ("worldctx-import", RX(r"net\.fabricmc\.fabric\.api\.client\.rendering\.v1\.world\.WorldRenderContext"), "dev.ocl.client.util.WorldRenderContext", None, None),
    ("mbs-import", RX(r"net\.minecraft\.client\.renderer\.MultiBufferSource"), "dev.ocl.client.util.MultiBufferSource", None, None),

    # --- экраны ---
    ("screen-field", RX(r"(?<![\w.])(?:m\.)?(?:mc|minecraft|client)\.screen\b(?!\()|Minecraft\.getInstance\(\)\.screen\b(?!\()"), "Mc26.screen()", None, None),
    ("set-screen", RX(r"(?<![\w.])(?:mc|minecraft|client)\.setScreen\(|Minecraft\.getInstance\(\)\.setScreen\("), "Mc26.setScreen(", None, None),
    ("screen-render-call", RX(r"(Mc26\.screen\(\))\.render\(ctx"), r"\1.extractRenderState(ctx", None, None),
    ("super-render", RX(r"\bsuper\.render\(ctx,"), "super.extractRenderState(ctx,", None, None),
    ("render-override", RX(r"(public\s+void\s+)render(\(\s*GuiGraphicsExtractor\s+\w+\s*,\s*int\s+\w+\s*,\s*int\s+\w+\s*,\s*float\s+\w+\s*\))"), r"\1extractRenderState\2", None, RX(r"extends\s+[\w.]*Screen\b")),
    ("bg-override", RX(r"(public\s+void\s+)renderBackground(\(\s*GuiGraphicsExtractor\b)"), r"\1extractBackground\2", None, RX(r"extends\s+[\w.]*Screen\b")),
    ("bg-call", RX(r"(?<![\w.])renderBackground\((ctx,)"), r"extractBackground(\1", None, RX(r"extends\s+[\w.]*Screen\b")),
    # EditBox.render -> extractRenderState (имена переменных взяты из ошибок компиляции)
    ("editbox-asset", RX(r"\b(search|nameField)\.render\(ctx,"), r"\1.extractRenderState(ctx,", r"AssetEditorScreen\.java$", None),
    ("editbox-maker", RX(r"\bf\.render\(ctx,"), "f.extractRenderState(ctx,", r"MakerScreen\.java$", None),
    ("editbox-waypoint", RX(r"\bfield\.render\(ctx,"), "field.extractRenderState(ctx,", r"WaypointScreen\.java$", None),
    ("screen-events", RX(r"ScreenEvents\.beforeRender\("), "ScreenEvents.beforeExtract(", None, None),
    ("screen-events2", RX(r"ScreenEvents\.afterRender\("), "ScreenEvents.afterExtract(", None, None),

    # --- GuiGraphicsExtractor ---
    ("ctx-renderItem", RX(r"\bctx\.renderItem\("), "ctx.item(", None, None),

    # --- матрицы: PoseStack.mulPose теперь принимает Matrix4fc ---
    ("mulpose", RX(r"(\.mulPose\()(?!new org\.joml\.Matrix4f\(\))(.+)(\);\s*)$", re.M), r"\1new org.joml.Matrix4f().rotation(\2)\3", None, None),

    # --- сообщения ---
    ("overlay-msg", RX(r"\b[\w.]+\.displayClientMessage\((.*),\s*true\)"), r"Mc26.overlay(\1)", None, None),
    ("chat-msg1", RX(r"\b[\w.]+\.displayClientMessage\((.*),\s*false\)"), r"Mc26.chat(\1)", None, None),
    ("chat-msg2", RX(r"\bmc\.gui\.getChat\(\)\.addMessage\("), "Mc26.chat(", None, None),

    # --- ОС / перевод / предметы ---
    ("os-open-uri", RX(r"Util\.getPlatform\(\)\.openUri\("), "Mc26.openUri(", None, None),
    ("os-open-file", RX(r"Util\.getPlatform\(\)\.openFile\("), "Mc26.openFile(", None, None),
    ("i18n-exists", RX(r"\bI18n\.exists\("), "Mc26.i18nExists(", None, None),
    ("item-name", RX(r"((?:\w+\.)*\w+(?:\([^()]*\))?)\.getName\(\)"), r"Mc26.itemName(\1)", r"(LightPage|BuilderPalettePage|ChestDb)\.java$", None),
    ("blockpos-center", RX(r"\b(\w+)\.getCenter\(\)"), r"Vec3.atCenterOf(\1)", r"OptimizationModule\.java$", None),

    # --- HUD ---
    ("hud-register", RX(r"HudRenderCallback\.EVENT\.register\("), "Mc26.hud(", None, None),
    ("hud-import", RX(r"^import net\.fabricmc\.fabric\.api\.client\.rendering\.v1\.HudRenderCallback;\s*\n", re.M), "", None, None),
    ("feature-renderer-cb", RX(r"^[ \t]*LivingEntityFeatureRendererRegistrationCallback\.EVENT\.register\(.*?\}\);[ \t]*\n", re.S | re.M), "", None, None),
    ("feature-renderer-import", RX(r"^import net\.fabricmc\.fabric\.api\.client\.rendering\.v1\.LivingEntityFeatureRendererRegistrationCallback;\s*\n", re.M), "", None, None),

    # --- 3D-рендер (3D-оверлеи на 26.3 отключены, см. versions/26.3.unsupported): вызовы становятся no-op ---
    ("font-drawInBatch", RX(r"\btr\.drawInBatch\("), "Mc26.drawInBatch(tr, ", None, None),
    ("block-renderer", RX(r"\bmc\.getBlockRenderer\(\)\.renderSingleBlock\("), "Mc26.noop(", None, None),
    ("camera-pos", RX(r"Compat\.cameraPos\(mc\.gameRenderer\.getMainCamera\(\)\)"), "Mc26.cameraPos()", None, None),
    ("camera-null", RX(r"Minecraft\.getInstance\(\)\.gameRenderer\.getMainCamera\(\)"), "null", None, None),

    # --- поля/методы, изменившиеся в 26.x ---
    ("hidegui", RX(r"\bmc\.options\.hideGui\b(?!\()"), "Mc26.hideGui()", None, None),
    ("swinging", RX(r"\bp\.swinging\b"), "Mc26.swinging(p)", None, None),
    ("redstone-wire", RX(r"\bRedStoneWireBlock\b"), "RedstoneWireBlock", None, None),
    ("instant", RX(r"\bisInstantenous\(\)"), "isInstantaneous()", None, None),
    ("entity-in-inv", RX(r"\brenderEntityInInventoryFollowsMouse\("), "extractEntityInInventoryFollowsMouse(", None, None),
    ("iskeydown", RX(r"InputConstants\.isKeyDown\(Minecraft\.getInstance\(\)\.getWindow\(\),\s*(\w+)\)"), r"InputConstants.isKeyDown(\1)", None, None),
    ("pack-open", RX(r"(vanillaPack\s*=\s*prof\.open\(\));"), "vanillaPack = prof.open().findFirst().orElse(null);", r"AssetLib\.java$", None),
]


# вставки кода: (файл, маркер «уже вставлено», regex, замена)
EXTRA = [
    # 26.x: у VertexConsumer появился abstract setUv3(float,float)
    (r"GlowConsumer\.java$", "setUv3", RX(r"(public final class GlowConsumer implements VertexConsumer \{)"),
     r"\1\n    public VertexConsumer setUv3(float u, float v) { return this; }"),
]


def fix_shim_imports():
    """Импорт RenderType в заглушке MultiBufferSource берём у остальных файлов слоя (там его уже поправила миграция)."""
    shim = FAMILY / "dev" / "ocl" / "client" / "util" / "MultiBufferSource.java"
    if not shim.exists():
        return
    imp = None
    for f in FAMILY.rglob("*.java"):
        if f.name in SKIP:
            continue
        m = re.search(r"^import ([\w.]+\.RenderType);", f.read_text(encoding="utf-8"), re.M)
        if m:
            imp = m.group(1)
            break
    if imp:
        s = shim.read_text(encoding="utf-8")
        s2 = re.sub(r"^import [\w.]+\.RenderType;", f"import {imp};", s, flags=re.M)
        if s2 != s:
            shim.write_text(s2, encoding="utf-8", newline="\n")
            print(f"  shim RenderType -> {imp}")


def main():
    if not FAMILY.is_dir():
        raise SystemExit(f"Нет {FAMILY}. Сначала: python build_and_install.py migrate26")
    counts = {r[0]: 0 for r in RULES}
    changed_files = 0
    for f in sorted(FAMILY.rglob("*.java")):
        if f.name in SKIP:
            continue
        text = original = f.read_text(encoding="utf-8")
        for name, rx, repl, fname, content in RULES:
            if fname and not re.search(fname, f.name):
                continue
            if content and not content.search(text):
                continue
            text, n = rx.subn(repl, text)
            counts[name] += n
        for fname, absent, rx, repl in EXTRA:
            if re.search(fname, f.name) and absent not in text:
                text, n = rx.subn(repl, text)
                counts["extra:" + absent] = counts.get("extra:" + absent, 0) + n
        if "Mc26." in text and "import dev.ocl.client.util.Mc26;" not in text \
                and not re.search(r"^package dev\.ocl\.client\.util;", text, re.M):
            text = re.sub(r"^(package [\w.]+;[ \t]*\n)", r"\1\nimport dev.ocl.client.util.Mc26;\n", text, count=1, flags=re.M)
        if text != original:
            f.write_text(text, encoding="utf-8", newline="\n")
            changed_files += 1
    fix_shim_imports()
    print(f"Изменено файлов: {changed_files}")
    for name, n in counts.items():
        if n:
            print(f"  {name}: {n}")
    print("Дальше: python build_and_install.py dump26   (сигнатуры API)  и  python build_and_install.py 26.3")


if __name__ == "__main__":
    sys.exit(main())
