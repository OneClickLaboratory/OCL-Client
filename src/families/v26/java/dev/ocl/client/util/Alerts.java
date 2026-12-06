package dev.ocl.client.util;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.sounds.SoundEvents;

/** Крупные предупреждения в центре экрана. Каждый ключ повторяется не чаще, чем раз в cooldown. */
public final class Alerts {
    private record Entry(String text, int color, long until) {}

    private static final Map<String, Long> LAST = new HashMap<>();
    private static final Map<String, Entry> ACTIVE = new LinkedHashMap<>();

    private Alerts() {}

    public static void raise(String key, String text, int color, boolean sound, long cooldownMs) {
        long now = System.currentTimeMillis();
        Long last = LAST.get(key);
        if (last != null && now - last < cooldownMs) return;
        LAST.put(key, now);
        ACTIVE.put(key, new Entry(text, color, now + 3000));
        if (sound) {
            Minecraft.getInstance().getSoundManager()
                    .play(Compat.uiSound(SoundEvents.VILLAGER_NO, 1.0f, 1.0f));
        }
    }

    public static void render(GuiGraphicsExtractor ctx) {
        long now = System.currentTimeMillis();
        ACTIVE.values().removeIf(e -> e.until < now);
        if (ACTIVE.isEmpty()) return;
        Font tr = Minecraft.getInstance().font;
        float s = 1.5f;
        int cx = Hud.sw() / 2;
        int y = Hud.sh() / 2 - 70;
        for (Entry e : ACTIVE.values()) {
            Compat.push(ctx);
            Compat.scale(ctx, s, s, 1f);
            ctx.centeredText(tr, e.text, (int) (cx / s), (int) (y / s), e.color);
            Compat.pop(ctx);
            y += 16;
        }
    }
}
