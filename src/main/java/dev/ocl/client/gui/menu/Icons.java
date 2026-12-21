package dev.ocl.client.gui.menu;

import dev.ocl.client.util.Compat;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.Map;

/**
 * Иконки категорий: assets/oclclient/textures/gui/icons/&lt;имя&gt;.png.
 * Если файла нет — рисуется нейтральный квадрат, так что иконки можно подложить позже.
 */
public final class Icons {
    private static final Map<String, Boolean> PRESENT = new HashMap<>();

    private Icons() {}

    public static Identifier id(String name) {
        return Identifier.of("oclclient", "textures/gui/icons/" + name + ".png");
    }

    public static boolean has(String name) {
        return PRESENT.computeIfAbsent(name, n -> {
            try {
                return MinecraftClient.getInstance().getResourceManager().getResource(id(n)).isPresent();
            } catch (Throwable t) {
                return false;
            }
        });
    }

    /** Имя текстуры с учётом выбранного набора иконок. */
    private static String resolve(String name) {
        if (MenuOptions.googleIcons()) {
            String google = "gm_" + name;
            if (has(google)) return google;
        }
        return name;
    }

    /** Иконка категории: для набора Google у каждой категории своя иконка по её id, без повторов. */
    public static void drawCategory(DrawContext ctx, String catId, String oclIcon, int x, int y, int size, int color) {
        String used = oclIcon;
        if (MenuOptions.googleIcons()) {
            String google = "gm_cat_" + catId;
            if (has(google)) used = google;
        }
        drawResolved(ctx, used, x, y, size, color);
    }

    /** Рисует иконку в квадрат size×size; color — множитель цвета (ARGB), 0xFFFFFFFF = как есть. */
    public static void draw(DrawContext ctx, String name, int x, int y, int size, int color) {
        drawResolved(ctx, resolve(name), x, y, size, color);
    }

    /** Принудительно рисует Google Material-иконку (gm_&lt;name&gt;), не глядя на переключатель набора. */
    public static void drawGoogle(DrawContext ctx, String name, int x, int y, int size, int color) {
        String google = name.startsWith("gm_") ? name : "gm_" + name;
        if (has(google)) {
            drawResolved(ctx, google, x, y, size, color);
        } else {
            drawResolved(ctx, resolve(name), x, y, size, color);
        }
    }

    private static void drawResolved(DrawContext ctx, String used, int x, int y, int size, int color) {
        if (has(used)) {
            Compat.tex(ctx, id(used), x, y, 0f, 0f, size, size, size, size, color);
        } else {
            Render2D.round(ctx, x, y, size, size, Theme.CARD_HI);
        }
    }

    public static void reset() { PRESENT.clear(); }
}
