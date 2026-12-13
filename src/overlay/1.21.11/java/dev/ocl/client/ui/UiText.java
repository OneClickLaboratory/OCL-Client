package dev.ocl.client.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.resource.ResourceManager;
import net.minecraft.text.Style;
import net.minecraft.text.StyleSpriteSource;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Текст блока с шрифтом и жирностью. 1.21.11-вариант: с 1.21.9 шрифт задаётся не Identifier,
 * а StyleSpriteSource — для шрифта из пака это StyleSpriteSource.Font(identifier).
 * Базовый src/main (1.21.4) здесь вызывает st.withFont(id) напрямую.
 */
public final class UiText {
    private UiText() {}

    public static boolean plain(String font, boolean bold) { return (font == null || font.isBlank()) && !bold; }

    public static Text make(String s, String font, boolean bold) {
        Style st = Style.EMPTY;
        Identifier id = font == null || font.isBlank() ? null : Identifier.tryParse(font.trim());
        if (id != null) st = st.withFont(new StyleSpriteSource.Font(id));
        if (bold) st = st.withBold(true);
        return Text.literal(s).setStyle(st);
    }

    public static int width(String s, String font, boolean bold) {
        return MinecraftClient.getInstance().textRenderer.getWidth(make(s, font, bold));
    }

    /** Шрифты, которые сейчас есть в ресурспаках (font/*.json), для выбора в редакторе. */
    public static List<String> available() {
        List<String> out = new ArrayList<>();
        try {
            ResourceManager rm = MinecraftClient.getInstance().getResourceManager();
            for (Identifier id : rm.findResources("font", p -> p.getPath().endsWith(".json")).keySet()) {
                String path = id.getPath();
                path = path.substring("font/".length(), path.length() - ".json".length());
                if (path.contains("/")) continue;
                out.add(id.getNamespace() + ":" + path);
            }
        } catch (Throwable ignored) {}
        if (!out.contains("minecraft:default")) out.add(0, "minecraft:default");
        java.util.Collections.sort(out);
        return out;
    }
}
