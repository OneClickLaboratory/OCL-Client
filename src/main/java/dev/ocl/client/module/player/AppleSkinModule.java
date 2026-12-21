package dev.ocl.client.module.player;

import dev.ocl.client.util.Compat;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.util.FoodMath;
import dev.ocl.client.util.Hud;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.FoodComponent;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * AppleSkin — информация о еде и лечении:
 * <ul>
 *   <li>панель у прицела с цифрами для еды в руке (работает в любом режиме игры, даже там, где нет полосок);</li>
 *   <li>в подсказке еды — сколько голода, насыщения и здоровья она даст;</li>
 *   <li>над полоской голода — полупрозрачные «призраки» восстановленных drumstick-ов;</li>
 *   <li>второй ряд голода показывает насыщение, а мигающие иконки — будущее насыщение от еды в руке;</li>
 *   <li>над полоской здоровья — мигающие сердца, которые вернёт еда (оценка естественной регенерации).</li>
 *   <li>советчик: порядок еды в инвентаре по пользе, цифры над хотбаром и подсказка «что съесть сейчас».</li>
 * </ul>
 */
public class AppleSkinModule extends Module {
    private final BoolSetting panel = add(new BoolSetting("Панель у прицела (видна и в творчестве)", true));
    private final BoolSetting tooltip = add(new BoolSetting("Подсказка еды (голод, насыщение, лечение)", true));
    private final BoolSetting hungerPreview = add(new BoolSetting("Превью голода над полоской", true));
    private final BoolSetting satPreview = add(new BoolSetting("Подсветка насыщения", true));
    private final BoolSetting healPreview = add(new BoolSetting("Превью лечения (сердца)", true));
    private final BoolSetting flash = add(new BoolSetting("Мигание превью", true));
    private final BoolSetting advisor = add(new BoolSetting("Советчик по еде (порядок, лучшая еда сейчас)", true));

    private static final Identifier FOOD_FULL = Identifier.of("minecraft", "hud/food_full");
    private static final Identifier FOOD_HALF = Identifier.of("minecraft", "hud/food_half");
    private static final Identifier FOOD_EMPTY = Identifier.of("minecraft", "hud/food_empty");
    private static final Identifier FOOD_FULL_H = Identifier.of("minecraft", "hud/food_full_hunger");
    private static final Identifier FOOD_HALF_H = Identifier.of("minecraft", "hud/food_half_hunger");
    private static final Identifier FOOD_EMPTY_H = Identifier.of("minecraft", "hud/food_empty_hunger");
    private static final Identifier HEART_FULL = Identifier.of("minecraft", "hud/heart/full");
    private static final Identifier HEART_HALF = Identifier.of("minecraft", "hud/heart/half");

    public AppleSkinModule() {
        super("AppleSkin", "Сколько голода, насыщения и сердец даст еда: второй ряд насыщения, превью на полосках, подсказки и советчик, что съесть первым", Category.PLAYER);
        setEnabled(true);
        ItemTooltipCallback.EVENT.register((stack, ctx, type, lines) -> {
            if (isEnabled() && tooltip.get()) addTooltip(stack, lines);
        });
    }

    // ------------------------------------------------------------------ расчёты

    private record Preview(int nutrition, float saturation, int newFood, float newSat, FoodMath.Regen regen) {}

    private Preview preview(ItemStack stack) {
        if (stack == null || stack.isEmpty() || mc.player == null) return null;
        FoodComponent food = stack.get(DataComponentTypes.FOOD);
        if (food == null) return null;
        PlayerEntity p = mc.player;
        int curFood = p.getHungerManager().getFoodLevel();
        float curSat = p.getHungerManager().getSaturationLevel();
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
        Preview a = preview(mc.player.getMainHandStack());
        return a != null ? a : preview(mc.player.getOffHandStack());
    }

    // ------------------------------------------------------------------ подсказка

    private void addTooltip(ItemStack stack, java.util.List<Text> lines) {
        FoodComponent food = stack.get(DataComponentTypes.FOOD);
        if (food == null) return;
        lines.add(Text.literal("Голод: +" + food.nutrition()).formatted(Formatting.GOLD));
        lines.add(Text.literal("Насыщение: +" + fmt(food.saturation())).formatted(Formatting.YELLOW));
        Preview pv = preview(stack);
        if (advisor.get()) {
            List<Ranked> r = ranking();
            for (int i = 0; i < r.size(); i++) {
                if (r.get(i).stack == stack || ItemStack.areItemsAndComponentsEqual(r.get(i).stack, stack)) {
                    lines.add(Text.literal("Порядок: #" + (i + 1) + " из " + r.size()).formatted(Formatting.AQUA));
                    break;
                }
            }
        }
        if (pv != null && pv.regen.health() > 0.01f) {
            lines.add(Text.literal("Лечение: ♥ +" + fmt(pv.regen.health() / 2f)
                    + " (~" + Math.round(pv.regen.ticks() / 20f) + " с)").formatted(Formatting.RED));
        }
    }

    private static String fmt(float v) {
        return String.format(Locale.ROOT, v == Math.rint(v) ? "%.0f" : "%.1f", v);
    }

    // ------------------------------------------------------------------ HUD

    @Override
    public void renderHud(DrawContext ctx) {
        if (mc.player == null) return;
        if (advisor.get() && mc.currentScreen == null && mc.interactionManager != null && mc.interactionManager.hasStatusBars()) {
            drawAdvisor(ctx);
        }
        Preview pv = held();
        if (pv != null && panel.get() && mc.currentScreen == null) drawPanel(ctx, pv);
        // второй ряд насыщения и превью есть только там, где есть полоски (выживание / приключение)
        if (mc.interactionManager == null || !mc.interactionManager.hasStatusBars()) return;

        float pulse = flash.get() ? 0.35f + 0.3f * (0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 220.0)) : 0.55f;
        int ghost = ((int) (pulse * 255) << 24) | 0xFFFFFF;

        int w = Hud.sw(), h = Hud.sh();
        boolean mounted = mc.player.getVehicle() instanceof LivingEntity;
        if (!mounted) drawFood(ctx, pv, w, h, ghost, pulse);
        if (pv != null && healPreview.get()) drawHearts(ctx, pv, w, h, ghost);
    }

    /** Плашка под прицелом: сколько голода, насыщения и сердец даст еда в руке. */
    private void drawPanel(DrawContext ctx, Preview pv) {
        String a = "+" + pv.nutrition;
        String b = "+" + fmt(pv.saturation);
        float hearts = pv.regen.health() / 2f;
        String c = hearts > 0.01f ? "+" + fmt(hearts) : null;
        int icon = 9, gap = 3, sep = 9;
        int w = 12 + (icon + gap + mc.textRenderer.getWidth(a)) + sep + (icon + gap + mc.textRenderer.getWidth(b));
        if (c != null) w += sep + icon + gap + mc.textRenderer.getWidth(c);
        int x = Hud.sw() / 2 - w / 2, y = Hud.sh() / 2 + 14;
        ctx.fill(x, y, x + w, y + 15, 0xA0101014);
        int cx = x + 6;
        sprite(ctx, FOOD_FULL, cx, y + 3, 0xFFFFFFFF);
        ctx.drawText(mc.textRenderer, a, cx + icon + gap, y + 4, 0xFFFFAA00, true);
        cx += icon + gap + mc.textRenderer.getWidth(a) + sep;
        sprite(ctx, FOOD_FULL, cx, y + 3, 0xFFFFC82E);
        ctx.drawText(mc.textRenderer, b, cx + icon + gap, y + 4, 0xFFFFE070, true);
        cx += icon + gap + mc.textRenderer.getWidth(b) + sep;
        if (c != null) {
            sprite(ctx, HEART_FULL, cx, y + 3, 0xFFFFFFFF);
            ctx.drawText(mc.textRenderer, c, cx + icon + gap, y + 4, 0xFFFF5555, true);
        }
    }

    private void drawFood(DrawContext ctx, Preview pv, int w, int h, int ghost, float pulse) {
        boolean hunger = mc.player.hasStatusEffect(StatusEffects.HUNGER);
        Identifier full = hunger ? FOOD_FULL_H : FOOD_FULL, half = hunger ? FOOD_HALF_H : FOOD_HALF;
        Identifier empty = hunger ? FOOD_EMPTY_H : FOOD_EMPTY;
        int food = mc.player.getHungerManager().getFoodLevel();
        float sat = mc.player.getHungerManager().getSaturationLevel();
        int top = h - 39, right = w / 2 + 91;
        int satTop = top - 10;
        int satGhost = ((int) ((0.35f + pulse * 0.6f) * 255) << 24) | 0xFFC82E;

        for (int i = 0; i < 10; i++) {
            int x = right - i * 8 - 9;
            int lo = i * 2;
            // второй ряд — насыщение: тёмные пустые слоты и заполненные иконки
            if (satPreview.get()) {
                sprite(ctx, empty, x, satTop, 0xFFFFFFFF);
                int sa = Math.min(clamp2(food - lo), clamp2((int) Math.ceil(sat) - lo));
                if (sa > 0) sprite(ctx, sa == 2 ? full : half, x, satTop, 0xFFFFFFFF);
                if (pv != null) {
                    int sb = Math.min(clamp2(pv.newFood - lo), clamp2((int) Math.ceil(pv.newSat) - lo));
                    if (sb > sa) sprite(ctx, sb == 2 ? full : half, x, satTop, satGhost);
                }
            }
            // будущая сытость (призрак) на основной полоске голода
            if (pv != null && hungerPreview.get()) {
                int a = clamp2(food - lo), b = clamp2(pv.newFood - lo);
                if (b > a) sprite(ctx, b == 2 ? full : half, x, top, ghost);
            }
        }
    }

    private void drawHearts(DrawContext ctx, Preview pv, int w, int h, int ghost) {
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

    // ------------------------------------------------------------------ советчик

    private record Ranked(ItemStack stack, int hotbarSlot, float heal, float points) {}

    private List<Ranked> cache = new ArrayList<>();
    private long cacheAt;

    /** Вся еда в инвентаре, лучшая первой: сначала по лечению, затем по сумме голод + насыщение. */
    private List<Ranked> ranking() {
        long now = System.currentTimeMillis();
        if (now - cacheAt < 250) return cache;
        cacheAt = now;
        List<Ranked> r = new ArrayList<>();
        if (mc.player != null) {
            int cur = mc.player.getHungerManager().getFoodLevel();
            float curSat = mc.player.getHungerManager().getSaturationLevel();
            var inv = mc.player.getInventory();
            for (int i = 0; i < 36; i++) add(r, inv.getStack(i), i < 9 ? i : -1, cur, curSat);
            add(r, mc.player.getOffHandStack(), -1, cur, curSat);
        }
        r.sort((a, b) -> {
            int c = Float.compare(b.heal, a.heal);
            return c != 0 ? c : Float.compare(b.points, a.points);
        });
        cache = r;
        return r;
    }

    private void add(List<Ranked> out, ItemStack st, int slot, int curFood, float curSat) {
        if (st == null || st.isEmpty()) return;
        FoodComponent food = st.get(DataComponentTypes.FOOD);
        if (food == null) return;
        // одинаковую еду в разных стопках считаем один раз
        for (Ranked q : out) if (ItemStack.areItemsAndComponentsEqual(q.stack, st)) {
            if (slot >= 0 && q.hotbarSlot < 0) {
                out.set(out.indexOf(q), new Ranked(st, slot, q.heal, q.points));
            }
            return;
        }
        PlayerEntity p = mc.player;
        int nf = FoodMath.foodAfter(curFood, food.nutrition());
        float ns = FoodMath.satAfter(curSat, food.saturation(), nf);
        float heal = FoodMath.regen(nf, ns, getExhaustion(p), p.getHealth(), p.getMaxHealth(), 20 * 120).health();
        out.add(new Ranked(st, slot, heal, (nf - curFood) + (ns - curSat)));
    }

    /** Цифры пользы над слотами хотбара, рамка у лучшей еды и подпись «Лучше съесть сейчас». */
    private void drawAdvisor(DrawContext ctx) {
        PlayerEntity p = mc.player;
        boolean needs = p.getHungerManager().getFoodLevel() < 20 || p.getHealth() < p.getMaxHealth();
        if (!needs) return;
        List<Ranked> r = ranking();
        if (r.isEmpty() || r.get(0).points <= 0.01f) return;
        int w = Hud.sw(), h = Hud.sh();
        Ranked best = r.get(0);
        for (Ranked q : r) {
            if (q.hotbarSlot < 0 || q.points <= 0.01f) continue;
            int x = w / 2 - 88 + q.hotbarSlot * 20, y = h - 19;
            String n = String.valueOf(Math.round(q.points));
            Compat.push(ctx);
            Compat.translate(ctx, 0f, 0f, 300f);
            ctx.drawText(mc.textRenderer, n, x + 17 - mc.textRenderer.getWidth(n), y - 9, q == best ? 0xFFFFD84A : 0xFFFFFFFF, true);
            Compat.pop(ctx);
            if (q == best) {
                int bx = w / 2 - 91 + q.hotbarSlot * 20;
                int c = 0xFFFFD84A;
                ctx.fill(bx, h - 23, bx + 22, h - 22, c);
                ctx.fill(bx, h - 1, bx + 22, h, c);
                ctx.fill(bx, h - 23, bx + 1, h, c);
                ctx.fill(bx + 21, h - 23, bx + 22, h, c);
            }
        }
        String label = "Лучше съесть сейчас: " + best.stack.getName().getString();
        int tw = mc.textRenderer.getWidth(label);
        int ly = h - 62;
        ctx.fill(w / 2 - tw / 2 - 5, ly - 3, w / 2 + tw / 2 + 5, ly + 11, 0xA0101014);
        ctx.drawText(mc.textRenderer, label, w / 2 - tw / 2, ly, 0xFFFFD84A, true);
    }

    private static int clamp2(int v) { return Math.max(0, Math.min(2, v)); }

    /** Прочитать приватное поле exhaustion через рефлекс (в 1.21.4 нет геттера). */
    private static float getExhaustion(PlayerEntity p) {
        try {
            java.lang.reflect.Field f = p.getHungerManager().getClass().getDeclaredField("exhaustion");
            f.setAccessible(true);
            return f.getFloat(p.getHungerManager());
        } catch (Throwable t) {
            return 0f;
        }
    }

    private static void sprite(DrawContext ctx, Identifier id, int x, int y, int argb) {
        Compat.sprite(ctx, id, x, y, 9, 9, argb);
    }
}
