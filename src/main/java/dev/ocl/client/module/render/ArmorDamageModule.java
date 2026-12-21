package dev.ocl.client.module.render;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Gradient;
import dev.ocl.client.util.WorldProjector;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.Slot;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/** Окраска брони по прочности: зелёный → жёлтый → оранжевый → красный с плавным переходом. */
public class ArmorDamageModule extends Module {
    public static ArmorDamageModule INSTANCE;

    private static final EquipmentSlot[] ARMOR_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final double OVERHEAD_RANGE = 64.0;

    private final BoolSetting bar = add(new BoolSetting("Полоска прочности (инвентарь, хотбар)", true));
    private final BoolSetting allItems = add(new BoolSetting("Полоска для всех предметов, не только брони", false));
    private final BoolSetting slots = add(new BoolSetting("Подсветка слота с бронёй в инвентаре", true));
    private final BoolSetting hud = add(new BoolSetting("Подсветка в HUD брони", true));
    private final NumberSetting alpha = add(new NumberSetting("Яркость подсветки (%)", 45, 10, 100, 5));
    private final BoolSetting skipFull = add(new BoolSetting("Не красить целую броню", false));

    private final BoolSetting worn = add(new BoolSetting("Красить надетую броню (на игроках)", true));
    private final NumberSetting wornPower = add(new NumberSetting("Сила окраски модели (%)", 60, 10, 100, 5));

    private final BoolSetting overhead = add(new BoolSetting("Прочность брони над игроком", false));
    private final BoolSetting onArmor = add(new BoolSetting("Прочность брони на самой броне", false));

    /** Стек брони, которая рисуется прямо сейчас (выставляет миксин). */
    public static ItemStack currentWorn;

    public ArmorDamageModule() {
        super("ArmorDamage", "Цвет брони по прочности: зелёный → жёлтый → оранжевый → красный", Category.RENDER);
        INSTANCE = this;
        setEnabled(true);
    }

    public static boolean isArmor(ItemStack s) {
        if (s.isEmpty() || !s.isDamageable()) return false;
        var eq = s.get(net.minecraft.component.DataComponentTypes.EQUIPPABLE);
        if (eq == null) return false;
        EquipmentSlot slot = eq.slot();
        return slot == EquipmentSlot.HEAD || slot == EquipmentSlot.CHEST || slot == EquipmentSlot.LEGS || slot == EquipmentSlot.FEET;
    }

    private static float fraction(ItemStack s) {
        int max = s.getMaxDamage();
        return max <= 0 ? 1f : (max - s.getDamage()) / (float) max;
    }

    /** RGB для полоски прочности или -1, если стандартный цвет менять не нужно. */
    public static int barColor(ItemStack s) {
        ArmorDamageModule m = INSTANCE;
        if (m == null || !m.isEnabled() || !m.bar.get() || s.isEmpty() || !s.isDamageable()) return -1;
        if (!m.allItems.get() && !isArmor(s)) return -1;
        return Gradient.durability(fraction(s));
    }

    private boolean paints(ItemStack s) {
        return isArmor(s) && !(skipFull.get() && s.getDamage() == 0);
    }

    /** Цветная плашка под иконкой предмета в HUD. */
    public static void drawHudPlate(DrawContext ctx, ItemStack s, int x, int y) {
        ArmorDamageModule m = INSTANCE;
        if (m == null || !m.isEnabled() || !m.hud.get() || !m.paints(s)) return;
        ctx.fill(x - 1, y - 1, x + 17, y + 17, plate(m, s));
    }

    /** Подсветка слота инвентаря (вызывается миксином перед отрисовкой предмета). */
    public static void drawSlotTint(DrawContext ctx, Slot slot) {
        ArmorDamageModule m = INSTANCE;
        if (m == null || !m.isEnabled() || !m.slots.get()) return;
        ItemStack s = slot.getStack();
        if (!m.paints(s)) return;
        ctx.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, plate(m, s));
    }

    /** Число оставшейся прочности поверх иконки брони в слоте инвентаря/контейнера. */
    public static void drawSlotDurability(DrawContext ctx, Slot slot) {
        if (slot == null) return;
        drawItemDurability(ctx, slot.getStack(), slot.x, slot.y);
    }

    /** Число оставшейся прочности поверх иконки брони (слоты, хотбар, HUD брони). */
    public static void drawItemDurability(DrawContext ctx, ItemStack s, int x, int y) {
        ArmorDamageModule m = INSTANCE;
        if (m == null || !m.isEnabled() || !m.onArmor.get() || !isArmor(s)) return;
        int max = s.getMaxDamage();
        if (max <= 0) return;
        String t = String.valueOf(Math.max(0, max - s.getDamage()));
        TextRenderer tr = MinecraftClient.getInstance().textRenderer;
        int w = tr.getWidth(t);
        float sc = Math.min(0.75f, 15f / Math.max(1f, (float) w));
        float tx = x + 8f - w * sc / 2f;
        float ty = y + 16f - 8f * sc - 1f;
        Compat.push(ctx);
        // z = 210: в 1.21.4 текст должен быть ближе иконки предмета (она на z = 150), иначе прячется под ней
        Compat.translate(ctx, tx, ty, 210);
        Compat.scale(ctx, sc, sc, 1);
        ctx.drawText(tr, t, 0, 0, 0xFFFFFFFF, true);
        Compat.pop(ctx);
    }

    private static int plate(ArmorDamageModule m, ItemStack s) {
        int a = (int) (255 * m.alpha.get() / 100.0);
        return (a << 24) | Gradient.durability(fraction(s));
    }

    public static int colorOf(ItemStack s) { return 0xFF000000 | Gradient.durability(fraction(s)); }

    /** Умножает ARGB-цвет слоя брони на цвет прочности (с учётом силы окраски). */
    public static int tintWorn(int argb) {
        ArmorDamageModule m = INSTANCE;
        ItemStack s = currentWorn;
        if (m == null || !m.isEnabled() || !m.worn.get() || s == null || !m.paints(s)) return argb;
        int c = Gradient.durability(fraction(s));
        int white = 0xFFFFFF;
        int t = Gradient.lerp(white, c, (float) (m.wornPower.get() / 100.0));
        int r = ((argb >> 16) & 255) * ((t >> 16) & 255) / 255;
        int g = ((argb >> 8) & 255) * ((t >> 8) & 255) / 255;
        int b = (argb & 255) * (t & 255) / 255;
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    // ---- Прочность брони строкой над игроком (как на референсе) ----

    /**
     * Текст прочности для 3D-отрисовки на надетой броне (или null, если показывать не нужно).
     * Сама отрисовка — в ArmorFeatureRendererMixin, по аналогии с AppleCounter.
     */
    public static String onArmorText(ItemStack s) {
        ArmorDamageModule m = INSTANCE;
        if (m == null || !m.isEnabled() || !m.onArmor.get() || !isArmor(s)) return null;
        int max = s.getMaxDamage();
        if (max <= 0) return null;
        return String.valueOf(Math.max(0, max - s.getDamage()));
    }

    @Override
    public void renderHud(DrawContext ctx) {
        if (!overhead.get() || mc.world == null || mc.player == null || mc.options.hudHidden) return;
        WorldProjector proj = new WorldProjector(mc);
        float td = Compat.tickDelta(mc);
        TextRenderer tr = mc.textRenderer;
        double r2 = OVERHEAD_RANGE * OVERHEAD_RANGE;

        for (AbstractClientPlayerEntity p : mc.world.getPlayers()) {
            if (p.isSpectator() || !p.isAlive()) continue;
            if (p == mc.player && mc.options.getPerspective().isFirstPerson()) continue;
            if (p != mc.player && p.isInvisibleTo(mc.player)) continue;
            if (p.squaredDistanceTo(mc.player) > r2) continue;
            Vec3d pos = p.getLerpedPos(td);
            renderOverheadArmor(ctx, proj, tr, p, pos);
        }
    }

    private void renderOverheadArmor(DrawContext ctx, WorldProjector proj, TextRenderer tr,
                                     AbstractClientPlayerEntity p, Vec3d pos) {
        ItemStack[] stacks = new ItemStack[ARMOR_SLOTS.length];
        int pieces = 0;
        for (int i = 0; i < ARMOR_SLOTS.length; i++) {
            ItemStack s = p.getEquippedStack(ARMOR_SLOTS[i]);
            if (!s.isEmpty()) {
                stacks[i] = s;
                pieces++;
            }
        }
        if (pieces == 0) return;

        float[] sp = proj.project(pos.x, pos.y + p.getHeight() + 0.85, pos.z);
        if (sp == null) return;

        float icon = MathHelper.clamp(60f / Math.max(1f, sp[2]), 6f, 22f);
        float ts = icon * 0.095f;
        float gap = Math.max(1f, icon * 0.10f);
        float spacing = icon * 0.45f;

        float total = 0f;
        for (ItemStack s : stacks) {
            if (s == null) continue;
            total += icon + gap;
            int max = s.getMaxDamage();
            if (max > 0) total += tr.getWidth(String.valueOf(Math.max(0, max - s.getDamage()))) * ts;
        }
        total += spacing * Math.max(0, pieces - 1);

        float x = sp[0] - total / 2f;
        float y = sp[1] - icon / 2f;
        for (ItemStack s : stacks) {
            if (s == null) continue;
            float k = icon / 16f;
            Compat.push(ctx);
            Compat.translate(ctx, x, y, 0);
            Compat.scale(ctx, k, k, 1);
            ctx.drawItem(s, 0, 0);
            Compat.pop(ctx);
            x += icon + gap;

            int max = s.getMaxDamage();
            if (max > 0) {
                String txt = String.valueOf(Math.max(0, max - s.getDamage()));
                float ty = y + (icon - 8f * ts) / 2f;
                Compat.push(ctx);
                // z = 210: текст поверх иконки брони (иконка рисуется на z = 150)
                Compat.translate(ctx, x, ty, 210);
                Compat.scale(ctx, ts, ts, 1);
                ctx.drawText(tr, txt, 0, 0, 0xFFFFFFFF, true);
                Compat.pop(ctx);
                x += tr.getWidth(txt) * ts;
            }
            x += spacing;
        }
    }
}
