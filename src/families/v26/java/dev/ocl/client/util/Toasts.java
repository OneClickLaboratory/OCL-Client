package dev.ocl.client.util;

import dev.ocl.client.gui.Theme;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Короткие подсказки над хотбаром ("FOV: 90", "Скриншот скопирован"). */
public final class Toasts {
    private record Toast(String text, long until) {}

    private static final List<Toast> LIST = new ArrayList<>();

    private Toasts() {}

    public static void push(String text) {
        LIST.add(new Toast(text, System.currentTimeMillis() + 2500));
        while (LIST.size() > 4) LIST.remove(0);
    }

    public static void render(GuiGraphicsExtractor ctx) {
        long now = System.currentTimeMillis();
        LIST.removeIf(t -> t.until < now);
        if (LIST.isEmpty()) return;
        Font tr = Minecraft.getInstance().font;
        int cx = Hud.sw() / 2;
        int y = Hud.sh() - 70 - (LIST.size() - 1) * 16;
        for (Toast t : LIST) {
            int w = tr.width(t.text) + 14;
            Render2D.round(ctx, cx - w / 2, y, w, 14, Theme.hudBg());
            ctx.fill(cx - w / 2, y, cx - w / 2 + 2, y + 14, Theme.ACCENT);
            ctx.text(tr, t.text, cx - w / 2 + 8, y + 3, Theme.TEXT, true);
            y += 16;
        }
    }
}
