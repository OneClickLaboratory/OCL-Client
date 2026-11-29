package dev.ocl.client.maker;

import dev.ocl.client.module.render.CrosshairModule;
import dev.ocl.client.util.DataStore;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;

import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Движок прицела Maker. Прицел состоит из частей; правила говорят, при каком условии
 * (триггере) что делать с какими частями. Два триггера привязаны к функциям модуля «Прицел»:
 * «Цвет модуля» (его настройка «Цвет») и «Красный на цели» (его настройка «Красный на цели»).
 * Рисуется тем же слоем, что и ванильный прицел, поэтому инверсия цвета на фоне сохраняется.
 */
public final class CrosshairEngine {
    public record Trigger(String id, String title) {}

    public static final List<Trigger> TRIGGERS = List.of(
            new Trigger("module_color", "Цвет модуля «Прицел»"),
            new Trigger("module_target", "«Красный на цели» (модуль)"),
            new Trigger("player", "Наведён на игрока"),
            new Trigger("mob", "Наведён на моба"),
            new Trigger("entity", "Наведён на любую сущность"),
            new Trigger("block", "Наведён на блок"),
            new Trigger("hit", "Цель получает урон"),
            new Trigger("lowhp", "Мало здоровья"),
            new Trigger("sprint", "Бег"),
            new Trigger("sneak", "Приседание"),
            new Trigger("air", "В воздухе"),
            new Trigger("cooldown", "Атака не заряжена"),
            new Trigger("using", "Использует предмет"));

    public static final String[] ACTIONS = {"tint", "hide", "show", "shift", "alpha"};

    public static String triggerTitle(String id) {
        for (Trigger t : TRIGGERS) if (t.id().equals(id)) return t.title();
        return id;
    }

    public static String actionTitle(String a) {
        return switch (a) {
            case "tint" -> "Покрасить";
            case "hide" -> "Спрятать";
            case "show" -> "Показать";
            case "shift" -> "Раздвинуть";
            case "alpha" -> "Прозрачность";
            default -> a;
        };
    }

    private CrosshairEngine() {}

    // ---------------------------------------------------------------- условия

    private static boolean test(String id, Set<String> forced) {
        if (id.equals("module_color")) return true;
        if (forced != null) return forced.contains(id);   // превью в редакторе: только то, что включил пользователь
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return false;
        HitResult hr = mc.crosshairTarget;
        switch (id) {
            case "module_target":
                return CrosshairModule.targetEnabled() && mc.targetedEntity != null;
            case "player":
                return hr instanceof EntityHitResult e && e.getEntity() instanceof PlayerEntity;
            case "mob":
                return hr instanceof EntityHitResult e && e.getEntity() instanceof LivingEntity && !(e.getEntity() instanceof PlayerEntity);
            case "entity":
                return hr != null && hr.getType() == HitResult.Type.ENTITY;
            case "block":
                return hr != null && hr.getType() == HitResult.Type.BLOCK;
            case "hit":
                return hr instanceof EntityHitResult e && e.getEntity() instanceof LivingEntity l && l.hurtTime > 0;
            case "lowhp":
                return mc.player.getHealth() <= mc.player.getMaxHealth() * 0.35f;
            case "sprint":
                return mc.player.isSprinting();
            case "sneak":
                return mc.player.isSneaking();
            case "air":
                return !mc.player.isOnGround();
            case "cooldown":
                return mc.player.getAttackCooldownProgress(0f) < 0.95f;
            case "using":
                return mc.player.isUsingItem();
            default:
                return false;
        }
    }

    // ---------------------------------------------------------------- отрисовка

    /** Прицел, готовый к рисованию: по текстуре на каждую часть. */
    public static final class Built {
        private static int counter;
        private final int uid = counter++;
        public final CrosshairDef def;
        private Identifier[] ids;
        private int[] dirX, dirY;
        private boolean dirty = true;

        public Built(CrosshairDef def) { this.def = def; }

        /** Пиксели или части изменились — перестроить текстуры перед следующим кадром. */
        public void invalidate() { dirty = true; }

        public void release() {
            if (ids != null) for (Identifier id : ids) if (id != null) MakerTex.release(id);
            ids = null;
        }

        private void build() {
            release();
            int n = def.partNames.size(), size = def.size;
            ids = new Identifier[n + 1];
            dirX = new int[n + 1];
            dirY = new int[n + 1];
            double c = (size - 1) / 2.0;
            for (int p = 0; p <= n; p++) {
                PixelImage img = new PixelImage(size, size);
                int cnt = 0;
                double sx = 0, sy = 0;
                for (int i = 0; i < size * size; i++) {
                    int pt = def.part[i];
                    int pp = pt < 0 || pt >= n ? n : pt;
                    if (pp != p || (def.px[i] >>> 24) == 0) continue;
                    img.px[i] = def.px[i];
                    cnt++;
                    sx += (i % size) - c;
                    sy += (i / size) - c;
                }
                if (cnt == 0) continue;
                ids[p] = Identifier.of("oclclient", "maker/ch" + uid + "_" + p);
                MakerTex.upload(ids[p], img);
                double cx = sx / cnt, cy = sy / cnt;
                if (Math.abs(cx) < 1.5 && Math.abs(cy) < 1.5) continue;
                if (Math.abs(cx) >= Math.abs(cy)) dirX[p] = cx < 0 ? -1 : 1;
                else dirY[p] = cy < 0 ? -1 : 1;
            }
            dirty = false;
        }

        /**
         * Рисует прицел с левым верхним углом (x0, y0).
         * forced == null — боевой режим (условия берутся из игры); иначе превью: сработали только перечисленные триггеры.
         */
        public void render(DrawContext ctx, int x0, int y0, Set<String> forced) {
            if (dirty || ids == null) build();
            int n = def.partNames.size(), size = def.size;
            int[] tint = new int[n + 1];
            float[] alpha = new float[n + 1];
            boolean[] hidden = new boolean[n + 1], hasShow = new boolean[n + 1], shown = new boolean[n + 1];
            int[] off = new int[n + 1];
            for (int i = 0; i <= n; i++) { tint[i] = 0xFFFFFF; alpha[i] = 1f; }

            for (CrosshairDef.Rule r : def.rules) {
                if (!r.action.equals("show")) continue;
                for (int p = 0; p < n; p++) if (((r.mask >> p) & 1) != 0) hasShow[p] = true;
            }
            for (CrosshairDef.Rule r : def.rules) {
                if (r.mask == 0 || !test(r.trigger, forced)) continue;
                for (int p = 0; p < n; p++) {
                    if (((r.mask >> p) & 1) == 0) continue;
                    switch (r.action) {
                        case "tint" -> {
                            int col = r.trigger.equals("module_color") ? CrosshairModule.baseColor()
                                    : r.trigger.equals("module_target") ? CrosshairModule.targetColor() : r.color;
                            tint[p] = col & 0xFFFFFF;
                        }
                        case "hide" -> hidden[p] = true;
                        case "show" -> shown[p] = true;
                        case "shift" -> off[p] += r.amount;
                        case "alpha" -> alpha[p] = Math.max(0f, Math.min(1f, r.amount / 100f));
                        default -> { }
                    }
                }
            }

            Function<Identifier, RenderLayer> layer = def.invert ? RenderLayer::getCrosshair : RenderLayer::getGuiTextured;
            for (int p = 0; p <= n; p++) {
                if (ids == null || ids[p] == null) continue;
                if (p < n && (hidden[p] || (hasShow[p] && !shown[p]))) continue;
                int a = Math.round(alpha[p] * 255f);
                if (a <= 0) continue;
                int argb = (a << 24) | (tint[p] & 0xFFFFFF);
                ctx.drawTexture(layer, ids[p], x0 + dirX[p] * off[p], y0 + dirY[p] * off[p], 0f, 0f, size, size, size, size, argb);
            }
        }
    }

    // ---------------------------------------------------------------- активный прицел

    private static final class State {
        String name = "";
    }

    private static State state;
    private static Built activeBuilt;
    private static boolean loaded;

    private static State st() {
        if (state == null) {
            state = DataStore.load("maker_crosshair.json", State.class, new State());
            if (state.name == null) state.name = "";
        }
        return state;
    }

    public static String activeName() { return st().name; }

    public static void setActive(String name) {
        st().name = name == null ? "" : name;
        DataStore.save("maker_crosshair.json", st());
        reload();
    }

    /** Перечитать активный прицел с диска (после сохранения проекта). */
    public static void reload() {
        if (activeBuilt != null) activeBuilt.release();
        activeBuilt = null;
        loaded = true;
        String n = st().name;
        if (n.isEmpty()) return;
        CrosshairDef d = MakerStore.loadJson(MakerStore.CROSSHAIRS, MakerStore.safe(n) + ".json", CrosshairDef.class);
        if (d != null) activeBuilt = new Built(d.normalize());
    }

    public static Built active() {
        if (!loaded) reload();
        return activeBuilt;
    }

    /** Рисует активный прицел по центру экрана. false — прицела нет (модуль нарисует стандартный). */
    public static boolean drawActive(DrawContext ctx, int sw, int sh) {
        Built b = active();
        if (b == null) return false;
        b.render(ctx, (sw - b.def.size) / 2, (sh - b.def.size) / 2, null);
        return true;
    }
}
