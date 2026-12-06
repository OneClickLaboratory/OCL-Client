package dev.ocl.client.module.pvp;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Alerts;
import dev.ocl.client.util.Gradient;
import dev.ocl.client.util.Hud;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Состояние щита: готов / поднят / блок / отключён топором (с таймером) и прочность. */
public class ShieldStatusHud extends HudModule {
    private final BoolSetting durability = add(new BoolSetting("Прочность щита", true));
    private final BoolSetting alwaysShow = add(new BoolSetting("Показывать без щита в руках", false));
    private final BoolSetting target = add(new BoolSetting("Показывать блок у цели", true));
    private final BoolSetting alert = add(new BoolSetting("Оповещение при отключении щита", true));
    private final BoolSetting sound = add(new BoolSetting("Звук оповещения", true));

    private final BoolSetting tint = add(new BoolSetting("Красить щит в руке", true));
    private final ColorSetting okColor = add(new ColorSetting("Цвет: щит готов", 0x3DDC3D));
    private final ColorSetting brokenColor = add(new ColorSetting("Цвет: щит сбит", 0xE02020));
    private final NumberSetting tintPower = add(new NumberSetting("Сила окраски (%)", 80, 10, 100, 5));

    public static ShieldStatusHud INSTANCE;
    /** true, пока рисуется щит в руке от первого лица (выставляет HeldItemRendererMixin). */
    public static boolean heldShield;

    private boolean wasDisabled;

    public ShieldStatusHud() {
        super("Щит", "Состояние щита: блок, откат после топора, прочность; щит в руке красится зелёным/красным", Category.PVP);
        INSTANCE = this;
    }

    public static void heldBegin(ItemStack item) { heldShield = item.is(Items.SHIELD); }
    public static void heldEnd() { heldShield = false; }

    /** ARGB-цвет окраски щита в руке или -1, если красить не нужно. */
    public static int heldTint() {
        ShieldStatusHud m = INSTANCE;
        var mc = net.minecraft.client.Minecraft.getInstance();
        if (m == null || !m.isEnabled() || !m.tint.get() || mc.player == null) return -1;
        boolean broken = mc.player.getCooldowns().getCooldownPercent(new ItemStack(Items.SHIELD), 0f) > 0.001f;
        int c = broken ? m.brokenColor.get() : m.okColor.get();
        int t = Gradient.lerp(0xFFFFFF, c, (float) (m.tintPower.get() / 100.0));
        return 0xFF000000 | t;
    }

    @Override
    public int[] hudBounds() { return new int[]{Hud.sw() / 2 - 55, Hud.sh() / 2 + 70, 110, 26}; }

    private ItemStack findShield() {
        if (mc.player.getOffhandItem().is(Items.SHIELD)) return mc.player.getOffhandItem();
        if (mc.player.getMainHandItem().is(Items.SHIELD)) return mc.player.getMainHandItem();
        return ItemStack.EMPTY;
    }

    @Override
    public void render(GuiGraphicsExtractor ctx) {
        if (mc.player == null) return;
        ItemStack shield = findShield();
        boolean has = !shield.isEmpty();
        ItemStack icon = has ? shield : new ItemStack(Items.SHIELD);

        float cd = mc.player.getCooldowns().getCooldownPercent(icon, 0f);
        boolean disabled = cd > 0.001f;
        if (disabled && !wasDisabled && alert.get() && has) {
            Alerts.raise("shield_off", "Щит отключён!", 0xFFFF5555, sound.get(), 5000);
        }
        wasDisabled = disabled;

        int[] b = hudBounds();
        String text;
        int col;
        if (!has) {
            if (!alwaysShow.get()) { renderTarget(ctx, b); return; }
            text = "Нет щита";
            col = 0xFF8A8A94;
        } else if (disabled) {
            text = String.format(Locale.ROOT, "Отключён %.1fс", cd * 5f);
            col = 0xFFFF5555;
        } else if (mc.player.isBlocking()) {
            text = "Блок";
            col = 0xFF55FF55;
        } else if (mc.player.isUsingItem() && mc.player.getUseItem().is(Items.SHIELD)) {
            text = "Поднимается";
            col = 0xFFFFC04C;
        } else {
            text = "Готов";
            col = Theme.TEXT;
        }

        Hud.panel(ctx, b[0], b[1], b[2], b[3]);
        ctx.item(icon, b[0] + 6, b[1] + 5);
        ctx.text(mc.font, text, b[0] + 28, b[1] + 4, col, true);
        if (has && durability.get() && shield.isDamageableItem() && shield.getMaxDamage() > 0) {
            float f = (shield.getMaxDamage() - shield.getDamageValue()) / (float) shield.getMaxDamage();
            int bx = b[0] + 28, by = b[1] + 16, bw = b[2] - 36;
            ctx.fill(bx, by, bx + bw, by + 3, 0xFF2A2A30);
            ctx.fill(bx, by, bx + Math.max(1, (int) (bw * f)), by + 3, 0xFF000000 | Gradient.durability(f));
        }
        renderTarget(ctx, b);
    }

    private void renderTarget(GuiGraphicsExtractor ctx, int[] b) {
        if (!target.get()) return;
        if (mc.crosshairPickEntity instanceof LivingEntity le && le != mc.player && le.isBlocking()) {
            String t = "Цель блокирует щитом";
            ctx.text(mc.font, t, b[0] + (b[2] - mc.font.width(t)) / 2, b[1] + b[3] + 3, 0xFFFFAA33, true);
        }
    }
}
