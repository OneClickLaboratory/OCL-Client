package dev.ocl.client.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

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
            MinecraftClient.getInstance().getSoundManager()
                    .play(PositionedSoundInstance.master(SoundEvents.ENTITY_VILLAGER_NO, 1.0f, 1.0f));
        }
    }

    public static void render(DrawContext ctx) {
        long now = System.currentTimeMillis();
        ACTIVE.values().removeIf(e -> e.until < now);
        if (ACTIVE.isEmpty()) return;
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        float s = 1.5f;
        int cx = Hud.sw() / 2;
        int y = Hud.sh() / 2 - 70;
        for (Entry e : ACTIVE.values()) {
            ctx.getMatrices().push();
            ctx.getMatrices().scale(s, s, 1f);
            ctx.drawCenteredTextWithShadow(tr, e.text, (int) (cx / s), (int) (y / s), e.color);
            ctx.getMatrices().pop();
            y += 16;
        }
    }
}
