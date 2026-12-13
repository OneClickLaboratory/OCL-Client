package dev.ocl.client.gui;

import dev.ocl.client.module.player.DropAmountModule;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * Окно «Сколько выбросить?». Показывает, сколько таких предметов во всём инвентаре, пресеты
 * (всё / половина / стак / полстака) и кнопки + и − (удержание — повтор, Shift — по 10).
 * Можно и набрать число цифрами, Enter — выбросить, Esc — отмена.
 */
public class DropAmountScreen extends OclScreen {
    private static final int W = 248, H = 176;

    private final ItemStack ref;
    private final int total, stackMax;
    private int amount;
    private boolean fresh = true;          // первая набранная цифра заменяет число
    private int holdBtn = -1;              // 0 — «−», 1 — «+»
    private long holdSince;
    private int holdTicks;

    private int px, py;

    public DropAmountScreen(ItemStack ref, int total, int stackMax) {
        super(Text.literal("Сколько выбросить?"));
        this.ref = ref;
        this.total = Math.max(0, total);
        this.stackMax = Math.max(1, stackMax);
        this.amount = Math.min(this.total, Math.max(1, ref.getCount()));
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void init() {
        px = (width - W) / 2;
        py = (height - H) / 2;
    }

    // ------------------------------------------------------------------ пресеты и значения

    private record Preset(String label, int value) {}

    private Preset[] presets() {
        return new Preset[]{
                new Preset("Всё", total),
                new Preset("Половину", Math.max(1, total / 2)),
                new Preset("Стак", Math.min(stackMax, total)),
                new Preset("Полстака", Math.max(1, Math.min(stackMax / 2, total))),
        };
    }

    private void set(int v) {
        amount = Math.max(total == 0 ? 0 : 1, Math.min(total, v));
        fresh = true;
    }

    private void step(int dir, boolean big) { set(amount + dir * (big ? 10 : 1)); }

    private void confirm() {
        if (client == null) return;
        DropAmountModule m = DropAmountModule.INSTANCE;
        client.setScreen(null);
        if (m != null && amount > 0) m.drop(ref, amount);
    }

    // ------------------------------------------------------------------ раскладка

    private int[] minusBox()  { return new int[]{px + 14, py + 64, 34, 26}; }
    private int[] plusBox()   { return new int[]{px + W - 14 - 34, py + 64, 34, 26}; }
    private int[] presetBox(int i) { return new int[]{px + 12 + i * 57, py + 102, 53, 22}; }
    private int[] okBox()     { return new int[]{px + 12, py + 138, 156, 26}; }
    private int[] cancelBox() { return new int[]{px + 12 + 156 + 6, py + 138, W - 24 - 156 - 6, 26}; }

    private static boolean in(int[] b, double mx, double my) {
        return mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3];
    }

    // ------------------------------------------------------------------ ввод

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);
        if (in(minusBox(), mx, my)) { step(-1, Compat.shiftDown()); startHold(0); return true; }
        if (in(plusBox(), mx, my))  { step(1, Compat.shiftDown());  startHold(1); return true; }
        Preset[] ps = presets();
        for (int i = 0; i < ps.length; i++) {
            if (in(presetBox(i), mx, my)) { set(ps[i].value); return true; }
        }
        if (in(okBox(), mx, my)) { confirm(); return true; }
        if (in(cancelBox(), mx, my)) { close(); return true; }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        holdBtn = -1;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (vertical != 0) step(vertical > 0 ? 1 : -1, Compat.shiftDown());
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { confirm(); return true; }
        if (key == GLFW.GLFW_KEY_BACKSPACE) { amount /= 10; fresh = false; if (amount < 0) amount = 0; return true; }
        if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_RIGHT) { step(1, Compat.shiftDown()); return true; }
        if (key == GLFW.GLFW_KEY_DOWN || key == GLFW.GLFW_KEY_LEFT) { step(-1, Compat.shiftDown()); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char c, int mods) {
        if (c >= '0' && c <= '9') {
            long v = fresh ? (c - '0') : (long) amount * 10 + (c - '0');
            amount = (int) Math.min(total, v);
            fresh = false;
            return true;
        }
        return super.charTyped(c, mods);
    }

    private void startHold(int btn) {
        holdBtn = btn;
        holdSince = System.currentTimeMillis();
        holdTicks = 0;
    }

    @Override
    public void tick() {
        if (holdBtn < 0) return;
        long held = System.currentTimeMillis() - holdSince;
        if (held < 350) return;                          // пауза перед повтором
        holdTicks++;
        int every = held > 1500 ? 1 : 2;
        if (holdTicks % every != 0) return;
        int dir = holdBtn == 1 ? 1 : -1;
        int mul = held > 2500 ? 10 : held > 1200 ? 3 : 1; // чем дольше держишь, тем быстрее
        set(amount + dir * mul);
    }

    @Override
    public void close() { if (client != null) client.setScreen(null); }

    // ------------------------------------------------------------------ отрисовка

    private void button(DrawContext ctx, int[] b, String label, boolean hot, boolean accent, int mx, int my) {
        boolean hov = in(b, mx, my);
        int bg = accent ? (hov ? 0xFF6AA3FF : Theme.ACCENT) : (hov ? Theme.CARD_HI : Theme.CARD);
        if (hot && !accent) bg = 0xFF2E4A78;
        Render2D.round(ctx, b[0], b[1], b[2], b[3], bg);
        int tw = textRenderer.getWidth(label);
        ctx.drawText(textRenderer, label, b[0] + (b[2] - tw) / 2, b[1] + (b[3] - 8) / 2, Theme.TEXT, true);
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        ctx.fill(0, 0, width, height, 0x80000000);
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        renderBackground(ctx, mx, my, delta);
        Render2D.round(ctx, px - 1, py - 1, W + 2, H + 2, Theme.ACCENT);
        Render2D.round(ctx, px, py, W, H, Theme.bg() | 0xFF000000);

        ctx.drawCenteredTextWithShadow(textRenderer, "Сколько выбросить?", px + W / 2, py + 8, Theme.TEXT);

        // предмет и сколько всего
        ctx.drawItem(ref, px + 14, py + 24);
        String name = textRenderer.trimToWidth(ref.getName().getString(), W - 60);
        ctx.drawText(textRenderer, name, px + 38, py + 24, Theme.TEXT, true);
        ctx.drawText(textRenderer, "У тебя всего: " + total + "  (весь инвентарь)", px + 38, py + 36, Theme.TEXT_DIM, false);
        ctx.drawText(textRenderer, "Стак: " + stackMax, px + 38, py + 47, Theme.TEXT_DIM, false);

        // − число +
        button(ctx, minusBox(), "−", false, false, mx, my);
        button(ctx, plusBox(), "+", false, false, mx, my);
        int[] m = minusBox(), p = plusBox();
        int cx = (m[0] + m[2] + p[0]) / 2;
        Compat.push(ctx);
        Compat.translate(ctx, cx, py + 66, 0);
        Compat.scale(ctx, 2.0, 2.0, 1.0);
        String num = String.valueOf(amount);
        ctx.drawText(textRenderer, num, -textRenderer.getWidth(num) / 2, 0, Theme.TEXT, true);
        Compat.pop(ctx);

        // пресеты
        Preset[] ps = presets();
        for (int i = 0; i < ps.length; i++) {
            button(ctx, presetBox(i), ps[i].label, amount == ps[i].value, false, mx, my);
        }
        ctx.drawCenteredTextWithShadow(textRenderer, "Shift — по 10 · колесо мыши · цифры", px + W / 2, py + 127, Theme.TEXT_DIM);

        // действия
        button(ctx, okBox(), amount > 0 ? "Выбросить " + amount : "Нечего выбрасывать", false, true, mx, my);
        button(ctx, cancelBox(), "Отмена", false, false, mx, my);
    }
}
