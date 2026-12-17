package dev.ocl.client.module.pvp;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.CombatTracker;
import dev.ocl.client.util.Hud;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.MathHelper;

import java.util.Locale;

/** Здоровье, броня и предмет в руке цели (под прицелом или последней, кого ударил). */
public class TargetHud extends HudModule {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};

    private final BoolSetting onlyPlayers = add(new BoolSetting("Только игроки", true));
    private final BoolSetting lookTarget = add(new BoolSetting("Цель под прицелом", true));
    private final NumberSetting hold = add(new NumberSetting("Держать после удара (с)", 4, 1, 15, 1));
    private final BoolSetting showGear = add(new BoolSetting("Броня и предметы", true));

    private float shownHp = -1;
    private LivingEntity lastShown;

    public TargetHud() { super("Target HUD", "Здоровье, броня и предметы цели", Category.PVP); }

    private LivingEntity pick() {
        LivingEntity t = null;
        if (lookTarget.get() && mc.targetedEntity instanceof LivingEntity le && le != mc.player) t = le;
        if (t == null && CombatTracker.target != null
                && System.currentTimeMillis() - CombatTracker.targetTime < hold.get() * 1000) t = CombatTracker.target;
        if (t == null || t.isRemoved() || !t.isAlive()) return null;
        if (onlyPlayers.get() && !(t instanceof PlayerEntity)) return null;
        return t;
    }

    @Override
    public int[] hudBounds() {
        return new int[]{Hud.sw() / 2 + 20, Hud.sh() / 2 + 10, 132, showGear.get() ? 56 : 38};
    }

    @Override
    public void render(DrawContext ctx) {
        if (HudStyleRuntime.editorPreview()) {
            renderPreview(ctx);
            return;
        }
        if (mc.player == null) return;
        LivingEntity t = pick();
        if (t == null) { shownHp = -1; lastShown = null; return; }
        if (t != lastShown) { shownHp = -1; lastShown = t; }

        int[] b = hudBounds();
        int x = b[0], y = b[1], w = b[2], h = b[3];
        Hud.panel(ctx, x, y, w, h);

        String dist = String.format(Locale.ROOT, "%.1f м", mc.player.distanceTo(t));
        ctx.drawText(mc.textRenderer, t.getName().getString(), x + 8, y + 5, Theme.TEXT, true);
        ctx.drawText(mc.textRenderer, dist, x + w - 6 - mc.textRenderer.getWidth(dist), y + 5, Theme.TEXT_DIM, true);

        float hp = t.getHealth(), max = Math.max(1f, t.getMaxHealth()), abs = t.getAbsorptionAmount();
        if (shownHp < 0) shownHp = hp;
        shownHp += (hp - shownHp) * 0.15f;
        float ratio = MathHelper.clamp(shownHp / max, 0f, 1f);

        int bx = x + 8, by = y + 17, bw = w - 16;
        ctx.fill(bx, by, bx + bw, by + 6, 0xFF2A2A30);
        ctx.fill(bx, by, bx + (int) (bw * ratio), by + 6, Hud.ratioColor(ratio));
        if (abs > 0) ctx.fill(bx, by + 6, bx + Math.min(bw, (int) (bw * abs / max)), by + 7, 0xFFFFD83A);

        String hpText = String.format(Locale.ROOT, "%.1f", hp) + (abs > 0 ? " +" + (int) abs : "") + " / " + (int) max;
        ctx.drawText(mc.textRenderer, hpText, bx, y + 26, Theme.TEXT, true);

        float mine = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        boolean ahead = mine >= hp + abs;
        String arrow = ahead ? "\u25B2" : "\u25BC";
        ctx.drawText(mc.textRenderer, arrow, x + w - 14, y + 26, ahead ? 0xFF55FF55 : 0xFFFF5555, true);

        if (showGear.get()) {
            for (int i = 0; i < SLOTS.length; i++) {
                ItemStack s = t.getEquippedStack(SLOTS[i]);
                if (!s.isEmpty()) ctx.drawItem(s, x + 6 + i * 20, y + 37);
            }
        }
    }

    private void renderPreview(DrawContext ctx) {
        int[] b = hudBounds();
        int x = b[0], y = b[1], w = b[2], h = b[3];
        Hud.panel(ctx, x, y, w, h);
        ctx.drawText(mc.textRenderer, "Игрок", x + 8, y + 5, Theme.TEXT, true);
        String dist = "3.2 м";
        ctx.drawText(mc.textRenderer, dist, x + w - 6 - mc.textRenderer.getWidth(dist), y + 5, Theme.TEXT_DIM, true);
        int bx = x + 8, by = y + 17, bw = w - 16;
        ctx.fill(bx, by, bx + bw, by + 6, 0xFF2A2A30);
        ctx.fill(bx, by, bx + (int) (bw * 0.7f), by + 6, Hud.ratioColor(0.7f));
        ctx.drawText(mc.textRenderer, "14.0 / 20", bx, y + 26, Theme.TEXT, true);
        ctx.drawText(mc.textRenderer, "\u25B2", x + w - 14, y + 26, 0xFF55FF55, true);
        if (showGear.get()) {
            ItemStack[] gear = {new ItemStack(Items.DIAMOND_HELMET), new ItemStack(Items.DIAMOND_CHESTPLATE),
                    new ItemStack(Items.DIAMOND_LEGGINGS), new ItemStack(Items.DIAMOND_BOOTS),
                    new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.SHIELD)};
            for (int i = 0; i < SLOTS.length; i++) ctx.drawItem(gear[i], x + 6 + i * 20, y + 37);
        }
    }
}
