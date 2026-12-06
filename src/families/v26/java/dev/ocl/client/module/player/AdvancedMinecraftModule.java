package dev.ocl.client.module.player;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.util.FoodMath;
import dev.ocl.client.util.Hud;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import java.util.Locale;

/**
 * AdvancedMinecraft — улучшения механик ванильной игры (аналог AppleSkin):
 * <ul>
 *   <li>панель у прицела с цифрами для еды в руке (работает в любом режиме игры, даже там, где нет полосок);</li>
 *   <li>в подсказке еды — сколько голода, насыщения и здоровья она даст;</li>
 *   <li>над полоской голода — полупрозрачные «призраки» восстановленных drumstick-ов;</li>
 *   <li>золотая подсветка насыщения (текущего и будущего);</li>
 *   <li>над полоской здоровья — мигающие сердца, которые вернёт еда (оценка естественной регенерации).</li>
 * </ul>
 */
public class AdvancedMinecraftModule extends Module {
    private final BoolSetting panel = add(new BoolSetting("Панель у прицела (видна и в творчестве)", true));
    private final BoolSetting tooltip = add(new BoolSetting("Подсказка еды (голод, насыщение, лечение)", true));
    private final BoolSetting hungerPreview = add(new BoolSetting("Превью голода над полоской", true));
    private final BoolSetting satPreview = add(new BoolSetting("Подсветка насыщения", true));
    private final BoolSetting healPreview = add(new BoolSetting("Превью лечения (сердца)", true));
    private final BoolSetting flash = add(new BoolSetting("Мигание превью", true));

    private static final Identifier FOOD_FULL = Identifier.fromNamespaceAndPath("minecraft", "hud/food_full");
    private static final Identifier FOOD_HALF = Identifier.fromNamespaceAndPath("minecraft", "hud/food_half");
    private static final Identifier FOOD_FULL_H = Identifier.fromNamespaceAndPath("minecraft", "hud/food_full_hunger");
    private static final Identifier FOOD_HALF_H = Identifier.fromNamespaceAndPath("minecraft", "hud/food_half_hunger");
    private static final Identifier HEART_FULL = Identifier.fromNamespaceAndPath("minecraft", "hud/heart/full");
    private static final Identifier HEART_HALF = Identifier.fromNamespaceAndPath("minecraft", "hud/heart/half");

    private static final int SAT_TINT = 0xB0FFC82E;

    public AdvancedMinecraftModule() {
        super("AdvancedMinecraft", "Улучшения механик: сколько голода, насыщения и сердец даст еда в руке (как AppleSkin)", Category.PLAYER);
        setEnabled(true);
        ItemTooltipCallback.EVENT.register((stack, ctx, type, lines) -> {
            if (isEnabled() && tooltip.get()) addTooltip(stack, lines);
        });
    }

    // ------------------------------------------------------------------ расчёты

    private record Preview(int nutrition, float saturation, int newFood, float newSat, FoodMath.Regen regen) {}

    private Preview preview(ItemStack stack) {
        if (stack == null || stack.isEmpty() || mc.player == null) return null;
        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food == null) return null;
        Player p = mc.player;
        int curFood = p.getFoodData().getFoodLevel();
        float curSat = p.getFoodData().getSaturationLevel();
        int newFood = FoodMath.foodAfter(curFood, food.nutrition());
        float newSat = FoodMath.satAfter(curSat, food.saturation(), newFood);
        float exhaustion = getExhaustion(p);
        FoodMath.Regen regen = FoodMath.regen(newFood, newSat, exhaustion,
                p.getHealth(), p.getMaxHealth(), 20 * 120);
        return new Preview(food.nutrition(), food.saturation(), newFood, newSat, regen);
    }

    /** Еда, которая сейчас в руках (основная рука в приоритете). */
    private Preview held() {
        if (mc.player == null) return null;
        Preview a = preview(mc.player.getMainHandItem());
        return a != null ? a : preview(mc.player.getOffhandItem());
    }

    // ------------------------------------------------------------------ подсказка

    private void addTooltip(ItemStack stack, java.util.List<Component> lines) {
        FoodProperties food = stack.get(DataComponents.FOOD);
        if (food == null) return;
        lines.add(Component.literal("Голод: +" + food.nutrition()).withStyle(ChatFormatting.GOLD));
        lines.add(Component.literal("Насыщение: +" + fmt(food.saturation())).withStyle(ChatFormatting.YELLOW));
        Preview pv = preview(stack);
        if (pv != null && pv.regen.health() > 0.01f) {
            lines.add(Component.literal("Лечение: ♥ +" + fmt(pv.regen.health() / 2f)
                    + " (~" + Math.round(pv.regen.ticks() / 20f) + " с)").withStyle(ChatFormatting.RED));
        }
    }

    private static String fmt(float v) {
        return String.format(Locale.ROOT, v == Math.rint(v) ? "%.0f" : "%.1f", v);
    }

    // ------------------------------------------------------------------ HUD

    @Override
    public void renderHud(GuiGraphicsExtractor ctx) {
        if (mc.player == null) return;
        Preview pv = held();
        if (pv == null) return;
        if (panel.get() && Mc26.screen() == null) drawPanel(ctx, pv);
        // призраки на полосках есть только там, где есть сами полоски (выживание / приключение)
        if (mc.gameMode == null || !mc.gameMode.canHurtPlayer()) return;

        float pulse = flash.get() ? 0.35f + 0.3f * (0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 220.0)) : 0.55f;
        int ghost = ((int) (pulse * 255) << 24) | 0xFFFFFF;

        int w = Hud.sw(), h = Hud.sh();
        boolean mounted = mc.player.getVehicle() instanceof LivingEntity;
        if (!mounted) drawFood(ctx, pv, w, h, ghost, pulse);
        if (healPreview.get()) drawHearts(ctx, pv, w, h, ghost);
    }

    /** Плашка под прицелом: сколько голода, насыщения и сердец даст еда в руке. */
    private void drawPanel(GuiGraphicsExtractor ctx, Preview pv) {
        String a = "+" + pv.nutrition;
        String b = "+" + fmt(pv.saturation);
        float hearts = pv.regen.health() / 2f;
        String c = hearts > 0.01f ? "+" + fmt(hearts) : null;
        int icon = 9, gap = 3, sep = 9;
        int w = 12 + (icon + gap + mc.font.width(a)) + sep + (icon + gap + mc.font.width(b));
        if (c != null) w += sep + icon + gap + mc.font.width(c);
        int x = Hud.sw() / 2 - w / 2, y = Hud.sh() / 2 + 14;
        ctx.fill(x, y, x + w, y + 15, 0xA0101014);
        int cx = x + 6;
        sprite(ctx, FOOD_FULL, cx, y + 3, 0xFFFFFFFF);
        ctx.text(mc.font, a, cx + icon + gap, y + 4, 0xFFFFAA00, true);
        cx += icon + gap + mc.font.width(a) + sep;
        sprite(ctx, FOOD_FULL, cx, y + 3, 0xFFFFC82E);
        ctx.text(mc.font, b, cx + icon + gap, y + 4, 0xFFFFE070, true);
        cx += icon + gap + mc.font.width(b) + sep;
        if (c != null) {
            sprite(ctx, HEART_FULL, cx, y + 3, 0xFFFFFFFF);
            ctx.text(mc.font, c, cx + icon + gap, y + 4, 0xFFFF5555, true);
        }
    }

    private void drawFood(GuiGraphicsExtractor ctx, Preview pv, int w, int h, int ghost, float pulse) {
        boolean hunger = mc.player.hasEffect(MobEffects.HUNGER);
        Identifier full = hunger ? FOOD_FULL_H : FOOD_FULL, half = hunger ? FOOD_HALF_H : FOOD_HALF;
        int food = mc.player.getFoodData().getFoodLevel();
        float sat = mc.player.getFoodData().getSaturationLevel();
        int top = h - 39, right = w / 2 + 91;
        int satGhost = ((int) ((0.35f + pulse * 0.6f) * 255) << 24) | 0xFFC82E;

        for (int i = 0; i < 10; i++) {
            int x = right - i * 8 - 9;
            int lo = i * 2;
            // будущая сытость (призрак)
            if (hungerPreview.get()) {
                int a = clamp2(food - lo), b = clamp2(pv.newFood - lo);
                if (b > a) sprite(ctx, b == 2 ? full : half, x, top, ghost);
            }
            if (satPreview.get()) {
                // текущее насыщение — золотой налёт на заполненных иконках
                int sa = Math.min(clamp2(food - lo), clamp2((int) Math.ceil(sat) - lo));
                if (sa > 0) sprite(ctx, sa == 2 ? full : half, x, top, SAT_TINT);
                // будущее насыщение — мигающий налёт
                int sb = Math.min(clamp2(pv.newFood - lo), clamp2((int) Math.ceil(pv.newSat) - lo));
                if (sb > sa) sprite(ctx, sb == 2 ? full : half, x, top, satGhost);
            }
        }
    }

    private void drawHearts(GuiGraphicsExtractor ctx, Preview pv, int w, int h, int ghost) {
        float gain = pv.regen.health();
        if (gain <= 0.01f) return;
        float health = mc.player.getHealth();
        float max = mc.player.getMaxHealth();
        float absorb = mc.player.getAbsorptionAmount();
        int lines = (int) Math.ceil((max + absorb) / 2.0 / 10.0);
        int lineHeight = Math.max(10 - (lines - 2), 3);
        int left = w / 2 - 91, top = h - 39;
        int hearts = (int) Math.ceil(max / 2.0);
        for (int i = 0; i < hearts; i++) {
            float lo = i * 2f;
            float cur = Math.max(0f, Math.min(2f, health - lo));
            float now = Math.max(0f, Math.min(2f, health + gain - lo));
            if (now <= cur + 0.01f) continue;
            int x = left + (i % 10) * 8;
            int y = top - (i / 10) * lineHeight;
            sprite(ctx, now >= 1.5f ? HEART_FULL : HEART_HALF, x, y, ghost);
        }
    }

    private static int clamp2(int v) { return Math.max(0, Math.min(2, v)); }

    /** Прочитать приватное поле exhaustion через рефлекс (в 1.21.4 нет геттера). */
    private static float getExhaustion(Player p) {
        try {
            java.lang.reflect.Field f = p.getFoodData().getClass().getDeclaredField("exhaustion");
            f.setAccessible(true);
            return f.getFloat(p.getFoodData());
        } catch (Throwable t) {
            return 0f;
        }
    }

    private static void sprite(GuiGraphicsExtractor ctx, Identifier id, int x, int y, int argb) {
        Compat.sprite(ctx, id, x, y, 9, 9, argb);
    }
}
