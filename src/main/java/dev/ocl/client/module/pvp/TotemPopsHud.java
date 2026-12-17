package dev.ocl.client.module.pvp;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.util.ChatUtil;
import dev.ocl.client.util.CombatTracker;
import dev.ocl.client.util.Hud;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Счётчик потерянных тотемов у игроков рядом (по пакету статуса сущности, сервер-мод не нужен). */
public class TotemPopsHud extends HudModule {
    public static TotemPopsHud INSTANCE;

    private final BoolSetting chat = add(new BoolSetting("Сообщение в чат", true));
    private final BoolSetting self = add(new BoolSetting("Показывать мои тотемы", true));

    public TotemPopsHud() {
        super("Счётчик тотемов", "Сколько тотемов потеряли игроки", Category.PVP);
        INSTANCE = this;
        CombatTracker.popListener = (name, count, isSelf) -> {
            if (!isEnabled() || !chat.get()) return;
            if (isSelf && !self.get()) return;
            ChatUtil.info("\u00A7e" + (isSelf ? "Ты" : name) + "\u00A7r потерял тотем \u00A77(" + count + ")");
        };
    }

    private List<String> lines() {
        List<String> r = new ArrayList<>();
        if (HudStyleRuntime.editorPreview()) {
            r.add("Игрок  \u2620 2");
            r.add("Я  \u2620 1");
            return r;
        }
        if (mc.player == null) return r;
        for (Map.Entry<UUID, Integer> e : CombatTracker.POPS.entrySet()) {
            boolean me = e.getKey().equals(mc.player.getUuid());
            if (me && !self.get()) continue;
            String n = me ? "Я" : CombatTracker.NAMES.getOrDefault(e.getKey(), "?");
            r.add(n + "  \u2620 " + e.getValue());
        }
        if (r.size() > 6) r = r.subList(r.size() - 6, r.size());
        return r;
    }

    @Override
    public int[] hudBounds() {
        int w = 90;
        List<String> l = lines();
        for (String s : l) w = Math.max(w, mc.textRenderer.getWidth(s) + 12);
        return new int[]{Hud.right(w), 126, w, Math.max(16, 6 + l.size() * 11)};
    }

    @Override
    public void render(DrawContext ctx) {
        List<String> l = lines();
        if (l.isEmpty()) return;
        int[] b = hudBounds();
        Hud.panel(ctx, b[0], b[1], b[2], b[3]);
        int y = b[1] + 4;
        for (String s : l) {
            ctx.drawText(mc.textRenderer, s, b[0] + 7, y, Theme.TEXT, true);
            y += 11;
        }
    }
}
