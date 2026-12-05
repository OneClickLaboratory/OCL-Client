package dev.ocl.client.gui;

import dev.ocl.client.util.Compat;

import dev.ocl.client.module.misc.EnchantHelperModule;
import dev.ocl.client.module.misc.EnchantHelperModule.Target;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.text.Text;

import java.util.List;

/**
 * Меню Enchant helper. Вверху — что зачаровываем (рука, левая рука, 4 слота брони), ниже — зачарования,
 * подходящие этому предмету. ЛКМ — уровень +1 (после максимума — снять), ПКМ — −1, Shift+ЛКМ — сразу максимум.
 * Внизу — пресеты для выбранного предмета и для всей надетой брони.
 */
public class EnchantHelperScreen extends OclScreen {
    private static final String[] ROMAN = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
    private static final Target[] TARGETS = Target.values();
    private static final int TAB_W = 56, TAB_H = 34, CHIP_H = 20, CHIP_STEP = 22;

    private final Screen parent;
    private Target target = Target.HAND;
    private double scroll;
    private int px, py, pw, ph, chipsY, chipsH;

    public EnchantHelperScreen(Screen parent) {
        super(Text.literal("Enchant helper"));
        this.parent = parent;
    }

    private EnchantHelperModule mod() { return EnchantHelperModule.INSTANCE; }

    @Override
    protected void init() {
        pw = Math.min(width - 10, 392);
        ph = Math.min(height - 10, 310);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        chipsY = py + 28 + TAB_H + 22;
        chipsH = ph - (chipsY - py) - 58;

        int bw = (pw - 24) / 3;
        int by1 = py + ph - 52, by2 = py + ph - 28;
        addDrawableChild(ButtonWidget.builder(Text.literal("Макс"), b -> applyPreset("max"))
                .dimensions(px + 8, by1, bw, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Базовый"), b -> applyPreset("basic"))
                .dimensions(px + 12 + bw, by1, bw, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Очистить"), b -> applyPreset("clear"))
                .dimensions(px + 16 + bw * 2, by1, bw, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Вся броня: макс"), b -> armor("max"))
                .dimensions(px + 8, by2, bw, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Вся броня: базовый"), b -> armor("basic"))
                .dimensions(px + 12 + bw, by2, bw, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Вся броня: снять"), b -> armor("clear"))
                .dimensions(px + 16 + bw * 2, by2, bw, 20).build());
    }

    @Override
    public boolean shouldPause() { return false; }

    private void applyPreset(String preset) {
        ItemStack s = EnchantHelperModule.stackOf(target);
        if (s.isEmpty()) { Toasts.push("Enchant helper: выбери предмет"); return; }
        mod().commit(target, mod().withPreset(s, preset));
    }

    private void armor(String preset) {
        if (!mod().isDirect()) { Toasts.push("Броню можно зачаровать в креативе (или возьми вещь в руку)"); return; }
        int n = 0;
        for (Target t : new Target[]{Target.HEAD, Target.CHEST, Target.LEGS, Target.FEET}) {
            ItemStack s = EnchantHelperModule.stackOf(t);
            if (s.isEmpty()) continue;
            mod().commit(t, mod().withPreset(s, preset));
            n++;
        }
        if (n == 0) Toasts.push("Enchant helper: на тебе нет брони");
    }

    // --------------------------------------------------------------- геометрия

    private int tabX(int i) { return px + 8 + i * (TAB_W + 2); }
    private int tabY() { return py + 28; }

    private int chipW() { return (pw - 24) / 2; }
    private int chipX(int i) { return px + 8 + (i % 2) * (chipW() + 8); }
    private int chipYPos(int i) { return chipsY + (i / 2) * CHIP_STEP - (int) scroll; }

    private int chipAt(double mx, double my, int count) {
        if (my < chipsY || my >= chipsY + chipsH) return -1;
        for (int i = 0; i < count; i++) {
            int x = chipX(i), y = chipYPos(i);
            if (mx >= x && mx < x + chipW() && my >= y && my < y + CHIP_H) return i;
        }
        return -1;
    }

    private static String roman(int lvl) { return lvl >= 0 && lvl < ROMAN.length ? ROMAN[lvl] : String.valueOf(lvl); }

    // --------------------------------------------------------------- отрисовка

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        super.render(ctx, mx, my, delta);
        Render2D.round(ctx, px, py, pw, ph, Theme.bg());
        ctx.drawText(textRenderer, getTitle(), px + 8, py + 8, Theme.TEXT, true);
        String how = mod().isDirect() ? "режим: напрямую (креатив)" : "режим: команда /enchant";
        ctx.drawText(textRenderer, how, px + pw - 8 - textRenderer.getWidth(how), py + 8, Theme.TEXT_DIM, false);

        for (int i = 0; i < TARGETS.length; i++) {
            Target t = TARGETS[i];
            ItemStack s = EnchantHelperModule.stackOf(t);
            int x = tabX(i), y = tabY();
            boolean sel = t == target;
            boolean in = mx >= x && mx < x + TAB_W && my >= y && my < y + TAB_H;
            Render2D.round(ctx, x, y, TAB_W, TAB_H, sel ? 0xFF2F5FBF : in ? Theme.CARD_HI : Theme.CARD);
            if (!s.isEmpty()) ctx.drawItem(s, x + (TAB_W - 16) / 2, y + 2);
            else ctx.drawText(textRenderer, "—", x + TAB_W / 2 - 2, y + 7, Theme.TEXT_DIM, false);
            String lbl = textRenderer.trimToWidth(t.title, TAB_W - 2);
            ctx.drawText(textRenderer, lbl, x + (TAB_W - textRenderer.getWidth(lbl)) / 2, y + TAB_H - 11,
                    s.isEmpty() ? Theme.TEXT_DIM : Theme.TEXT, false);
        }

        ItemStack stack = EnchantHelperModule.stackOf(target);
        int infoY = tabY() + TAB_H + 8;
        if (stack.isEmpty()) {
            ctx.drawText(textRenderer, target.title + ": пусто", px + 8, infoY, Theme.TEXT_DIM, false);
            return;
        }
        ctx.drawText(textRenderer, stack.getName().getString(), px + 8, infoY, Theme.TEXT, false);

        List<RegistryEntry<Enchantment>> list = EnchantHelperModule.applicable(stack);
        if (list.isEmpty()) {
            ctx.drawText(textRenderer, "Этому предмету нечего зачаровывать", px + 8, chipsY + 4, Theme.TEXT_DIM, false);
            return;
        }
        int rows = (list.size() + 1) / 2;
        double max = Math.max(0, rows * CHIP_STEP - chipsH);
        scroll = Math.max(0, Math.min(max, scroll));

        int hover = chipAt(mx, my, list.size());
        ctx.enableScissor(px, chipsY, px + pw, chipsY + chipsH);
        for (int i = 0; i < list.size(); i++) {
            int y = chipYPos(i);
            if (y + CHIP_H < chipsY || y > chipsY + chipsH) continue;
            int x = chipX(i);
            RegistryEntry<Enchantment> e = list.get(i);
            int lvl = EnchantHelperModule.levelOf(stack, e);
            Render2D.round(ctx, x, y, chipW(), CHIP_H, lvl > 0 ? 0xFF2F5FBF : i == hover ? Theme.CARD_HI : Theme.CARD);
            String name = textRenderer.trimToWidth(e.value().description().getString(), chipW() - 44);
            ctx.drawText(textRenderer, name, x + 6, y + 6, lvl > 0 ? Theme.TEXT : Theme.TEXT_DIM, false);
            String r = lvl > 0 ? roman(lvl) : "—";
            ctx.drawText(textRenderer, r, x + chipW() - 6 - textRenderer.getWidth(r), y + 6, lvl > 0 ? Theme.TEXT : Theme.OFF, false);
        }
        ctx.disableScissor();
        ctx.drawText(textRenderer, "ЛКМ +1 · ПКМ −1 · Shift+ЛКМ максимум", px + 8, chipsY + chipsH + 4, Theme.TEXT_DIM, false);
    }

    // --------------------------------------------------------------- ввод

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;

        for (int i = 0; i < TARGETS.length; i++) {
            int x = tabX(i), y = tabY();
            if (mx >= x && mx < x + TAB_W && my >= y && my < y + TAB_H) {
                target = TARGETS[i];
                scroll = 0;
                return true;
            }
        }

        ItemStack stack = EnchantHelperModule.stackOf(target);
        if (stack.isEmpty()) return false;
        List<RegistryEntry<Enchantment>> list = EnchantHelperModule.applicable(stack);
        int i = chipAt(mx, my, list.size());
        if (i < 0) return false;

        RegistryEntry<Enchantment> e = list.get(i);
        int cur = EnchantHelperModule.levelOf(stack, e);
        int max = mod().maxLevel(e);
        int next;
        if (button == 0) {
            boolean shift = Compat.shiftDown();
            next = shift ? (cur == max ? 0 : max) : (cur >= max ? 0 : cur + 1);
        } else if (button == 1) {
            next = cur <= 0 ? max : cur - 1;
        } else {
            return false;
        }
        mod().commit(target, EnchantHelperModule.withLevel(stack, e, next));
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        scroll -= vertical * CHIP_STEP;
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (mod() != null && keyCode == mod().key.get()) {
            close();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void close() {
        if (client != null) client.setScreen(parent);
    }
}
