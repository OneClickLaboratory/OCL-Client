package dev.ocl.client.gui.menu;

import dev.ocl.client.util.Compat;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.util.Render2D;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * Иконки категорий: assets/oclclient/textures/gui/icons/&lt;имя&gt;.png.
 * Если файла нет — рисуется нейтральный квадрат, так что иконки можно подложить позже.
 */
public final class Icons {
    private static final Map<String, Boolean> PRESENT = new HashMap<>();

    private Icons() {}

    public static Identifier id(String name) {
        return Identifier.fromNamespaceAndPath("oclclient", "textures/gui/icons/" + name + ".png");
    }

    public static boolean has(String name) {
        return PRESENT.computeIfAbsent(name, n -> {
            try {
                return Minecraft.getInstance().getResourceManager().getResource(id(n)).isPresent();
            } catch (Throwable t) {
                return false;
            }
        });
    }

    /** Рисует иконку в квадрат size×size; color — множитель цвета (ARGB), 0xFFFFFFFF = как есть. */
    public static void draw(GuiGraphicsExtractor ctx, String name, int x, int y, int size, int color) {
        if (has(name)) {
            Compat.tex(ctx, id(name), x, y, 0f, 0f, size, size, size, size, color);
        } else {
            Render2D.round(ctx, x, y, size, size, Theme.CARD_HI);
        }
    }

    public static void reset() { PRESENT.clear(); }
}
