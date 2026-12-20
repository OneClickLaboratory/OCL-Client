package dev.ocl.client.gui;

import dev.ocl.client.module.render.RpToolsModule;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Полноэкранные настройки RP tools (открываются кнопкой из модуля):
 * большая жемчужина Края в полёте и размер каждого предмета на полу по отдельности.
 */
public class RpToolsScreen extends OclScreen {
    private record Hit(int x, int y, int w, int h, Runnable run) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private static final int ROW_H = 28;

    private final Screen parent;
    private final List<Hit> hits = new ArrayList<>();
    private final Map<String, int[]> itemSliders = new HashMap<>();

    private int leftX, leftW, rightX, rightW, contentY, bottomY;
    private int pearlX, pearlY, pearlW;
    private int shieldX, shieldY, shieldW;
    private int itemListX, itemListY, itemListW, itemListH;
    private int itemScroll;
    private String dragKind = "";
    private String status = "";
    private long statusUntil;

    public RpToolsScreen(Screen parent) {
        super(Text.literal("RP tools"));
        this.parent = parent;
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    protected void init() {
        itemScroll = 0;
    }

    @Override
    public void close() {
        RpToolsModule.save();
        if (client != null) client.setScreen(parent);
    }

    private void say(String msg) {
        status = msg == null ? "" : msg;
        statusUntil = System.currentTimeMillis() + 6000L;
    }

    // ---------------------------------------------------------------- отрисовка

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        ctx.fill(0, 0, width, height, 0xF0101014);
        hits.clear();
        itemSliders.clear();

        int pad = Math.max(12, Math.min(22, width / 35));
        leftX = pad;
        leftW = Math.max(175, Math.min(300, (width - pad * 3) / 3));
        rightX = leftX + leftW + 14;
        rightW = Math.max(120, width - rightX - pad);
        contentY = 46;
        bottomY = height - 26;

        ctx.drawText(textRenderer, "RP tools", leftX, 13, Theme.TEXT, true);
        ctx.drawText(textRenderer, "Жемчужина в полёте и размер предметов на полу",
                leftX, 26, Theme.TEXT_DIM, false);
        button(ctx, width - pad - 78, 10, 78, 18, "Готово", mx, my, false, this::close);

        drawPearl(ctx, mx, my);
        drawGround(ctx, mx, my);

        if (!status.isEmpty() && System.currentTimeMillis() < statusUntil) {
            ctx.drawText(textRenderer, textRenderer.trimToWidth(status, width - pad * 2),
                    leftX, height - 14, Theme.ACCENT, false);
        } else {
            ctx.drawText(textRenderer, "Изменения сохраняются автоматически",
                    leftX, height - 14, Theme.TEXT_DIM, false);
        }
    }

    private void drawPearl(DrawContext ctx, int mx, int my) {
        int x = leftX, w = leftW;
        int y = contentY;
        ctx.drawText(textRenderer, "Большая жемчужина в воздухе", x, y, Theme.TEXT, true);
        y += 14;

        boolean on = RpToolsModule.bigPearl();
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + 20;
        Render2D.round(ctx, x, y, w, 20, hov ? Theme.CARD_HI : Theme.CARD);
        sw(ctx, x + 7, y + 5, on);
        ctx.drawText(textRenderer, "Увеличивать жемчужину Края в полёте", x + 32, y + 6,
                on ? Theme.TEXT : Theme.TEXT_DIM, false);
        String st = on ? "вкл" : "выкл";
        ctx.drawText(textRenderer, st, x + w - 8 - textRenderer.getWidth(st), y + 6,
                on ? Theme.ACCENT : Theme.TEXT_DIM, false);
        hits.add(new Hit(x, y, w, 20, () -> {
            RpToolsModule.setBigPearl(!RpToolsModule.bigPearl());
        }));
        y += 28;

        boolean onlyEnemies = RpToolsModule.pearlOnlyEnemies();
        boolean hov2 = mx >= x && mx < x + w && my >= y && my < y + 20;
        Render2D.round(ctx, x, y, w, 20, hov2 ? Theme.CARD_HI : Theme.CARD);
        sw(ctx, x + 7, y + 5, onlyEnemies);
        ctx.drawText(textRenderer, "Только чужие жемчуга (свой не менять)", x + 32, y + 6,
                onlyEnemies ? Theme.TEXT : Theme.TEXT_DIM, false);
        String st2 = onlyEnemies ? "Вкл" : "Выкл";
        ctx.drawText(textRenderer, st2, x + w - 8 - textRenderer.getWidth(st2), y + 6,
                onlyEnemies ? Theme.ACCENT : Theme.TEXT_DIM, false);
        hits.add(new Hit(x, y, w, 20, () -> {
            RpToolsModule.setPearlOnlyEnemies(!RpToolsModule.pearlOnlyEnemies());
        }));
        y += 28;

        int pct = RpToolsModule.pearlPercent();
        slider(ctx, x, y, w, "Размер жемчужины", pct + "%",
                (pct - RpToolsModule.PEARL_MIN_PERCENT) / (float) (RpToolsModule.MAX_PERCENT - RpToolsModule.PEARL_MIN_PERCENT),
                on);
        pearlX = x;
        pearlY = y + 12;
        pearlW = w;
        y += 24;

        int tr = RpToolsModule.shieldTransparency();
        slider(ctx, x, y, w, "Прозрачность щита в руке", tr + "%", tr / 100.0, true);
        shieldX = x;
        shieldY = y + 12;
        shieldW = w;
    }

    private void drawGround(DrawContext ctx, int mx, int my) {
        int x = rightX, w = rightW;
        int y = contentY;
        ctx.drawText(textRenderer, "Размер предметов на полу", x, y, Theme.TEXT, true);
        int addW = 132;
        button(ctx, x + w - addW, y - 3, addW, 18, "+ Добавить предмет", mx, my, true, this::openPicker);
        y += 14;
        ctx.drawText(textRenderer, textRenderer.trimToWidth("100% — ванильный размер. У каждого предмета свой размер.", w),
                x, y, Theme.TEXT_DIM, false);
        y += 14;

        itemListX = x;
        itemListY = y;
        itemListW = w;
        itemListH = Math.max(ROW_H + 2, bottomY - y - 2);
        Render2D.round(ctx, x, y, w, itemListH, 0x80000000);

        List<Map.Entry<String, Integer>> items = new ArrayList<>(RpToolsModule.groundItems().entrySet());
        if (items.isEmpty()) {
            ctx.drawText(textRenderer, "Пока пусто — нажми «+ Добавить предмет».", x + 8, y + 9, Theme.TEXT_DIM, false);
            return;
        }

        int totalH = items.size() * (ROW_H + 4);
        int maxScroll = Math.max(0, totalH - (itemListH - 4));
        itemScroll = Math.max(0, Math.min(maxScroll, itemScroll));

        ctx.enableScissor(x + 1, y + 1, x + w - 1, y + itemListH - 1);
        int ry = y + 2 - itemScroll;
        for (Map.Entry<String, Integer> e : items) {
            if (ry + ROW_H >= y && ry <= y + itemListH) {
                drawGroundRow(ctx, e.getKey(), e.getValue(), x, ry, w, mx, my, y, y + itemListH);
            }
            ry += ROW_H + 4;
        }
        ctx.disableScissor();
    }

    private void drawGroundRow(DrawContext ctx, String id, int pct, int x, int y, int w,
                               int mx, int my, int clipTop, int clipBottom) {
        boolean in = my >= Math.max(y, clipTop) && my < Math.min(y + ROW_H, clipBottom);
        boolean hov = in && mx >= x && mx < x + w;
        Render2D.round(ctx, x, y, w, ROW_H, hov ? Theme.CARD_HI : Theme.CARD);

        Item item = Registries.ITEM.get(Identifier.of(id));
        ItemStack stack = item == null ? ItemStack.EMPTY : new ItemStack(item);
        if (!stack.isEmpty()) {
            ctx.drawItem(stack, x + 4, y + 6);
            ctx.drawText(textRenderer, textRenderer.trimToWidth(stack.getName().getString(), Math.max(50, Math.min(145, w / 3))),
                    x + 24, y + 4, Theme.TEXT, false);
        } else {
            ctx.drawText(textRenderer, id, x + 8, y + 4, Theme.TEXT_DIM, false);
        }
        ctx.drawText(textRenderer, id, x + 24, y + 15, 0xFF6E6E78, false);

        int removeW = 18;
        int resetW = 44;
        int pctW = 36;
        int removeX = x + w - removeW - 4;
        int resetX = removeX - 4 - resetW;
        int pctX = resetX - 6 - pctW;
        int nameMax = Math.max(46, Math.min(145, w / 3));
        int sx = x + 24 + nameMax + 4;
        int sw = Math.max(36, pctX - 4 - sx);
        int sy = y + 11;
        double frac = (pct - RpToolsModule.MIN_PERCENT) / (float) (RpToolsModule.MAX_PERCENT - RpToolsModule.MIN_PERCENT);
        ctx.fill(sx, sy + 1, sx + sw, sy + 4, Theme.OFF);
        int f = (int) (sw * Math.max(0, Math.min(1, frac)));
        ctx.fill(sx, sy + 1, sx + f, sy + 4, Theme.ACCENT);
        ctx.fill(sx + f - 1, sy - 2, sx + f + 1, sy + 7, Theme.TEXT);
        itemSliders.put(id, new int[]{sx, sy, sw});

        String ps = pct + "%";
        ctx.drawText(textRenderer, ps, pctX + pctW - textRenderer.getWidth(ps), y + 9, Theme.TEXT, false);

        smallButton(ctx, resetX, y + 7, resetW, 14, "Сброс", mx, my, in, () -> {
            RpToolsModule.resetGroundItem(id);
            say("Размер сброшен на 100%: " + id);
        });
        smallButton(ctx, removeX, y + 7, removeW, 14, "×", mx, my, in, () -> {
            RpToolsModule.removeGroundItem(id);
            say("Предмет убран: " + id);
        });
    }

    private void openPicker() {
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.setScreen(new SlotItemPicker(this, "RP tools: выбери предмет", stack -> {
            if (stack == null || stack.isEmpty()) return;
            Identifier id = Registries.ITEM.getId(stack.getItem());
            if (id == null) return;
            if (RpToolsModule.addGroundItem(id.toString())) {
                say("Предмет добавлен: " + id + " (150%)");
            } else {
                say("Этот предмет уже есть в списке");
            }
        }));
    }

    // ---------------------------------------------------------------- элементы

    private void slider(DrawContext ctx, int x, int y, int w, String label, String value, double frac, boolean active) {
        ctx.drawText(textRenderer, label, x, y, active ? Theme.TEXT_DIM : 0xFF5A5A64, false);
        ctx.drawText(textRenderer, value, x + w - textRenderer.getWidth(value), y,
                active ? Theme.TEXT : Theme.TEXT_DIM, false);
        int ty = y + 12;
        ctx.fill(x, ty + 1, x + w, ty + 4, Theme.OFF);
        int f = (int) (w * Math.max(0, Math.min(1, frac)));
        ctx.fill(x, ty + 1, x + f, ty + 4, active ? Theme.ACCENT : Theme.TEXT_DIM);
        ctx.fill(x + f - 1, ty - 2, x + f + 1, ty + 7, Theme.TEXT);
    }

    private void button(DrawContext ctx, int x, int y, int w, int h, String label, int mx, int my, boolean accent, Runnable r) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        int bg = accent ? (hov ? 0xFF6AA0FF : Theme.ACCENT) : (hov ? Theme.CARD_HI : Theme.CARD);
        Render2D.round(ctx, x, y, w, h, bg);
        ctx.drawText(textRenderer, label, x + (w - textRenderer.getWidth(label)) / 2, y + (h - 8) / 2, Theme.TEXT, false);
        hits.add(new Hit(x, y, w, h, r));
    }

    private void smallButton(DrawContext ctx, int x, int y, int w, int h, String label,
                             int mx, int my, boolean listHover, Runnable r) {
        boolean hov = listHover && mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, hov ? Theme.CARD_HI : 0xFF2A2A33);
        ctx.drawText(textRenderer, label, x + (w - textRenderer.getWidth(label)) / 2, y + 3, Theme.TEXT, false);
        if (listHover) hits.add(new Hit(x, y, w, h, r));
    }

    private static void sw(DrawContext ctx, int x, int y, boolean on) {
        Render2D.round(ctx, x, y, 18, 9, on ? Theme.ACCENT : Theme.OFF);
        int kx = on ? x + 10 : x + 1;
        ctx.fill(kx, y + 1, kx + 7, y + 8, Theme.TEXT);
    }

    private static float clamp01(double v) {
        return (float) Math.max(0.0, Math.min(1.0, v));
    }

    // ---------------------------------------------------------------- ввод

    private boolean onSlider(double mx, double my) {
        if (mx >= pearlX - 2 && mx <= pearlX + pearlW + 2 && my >= pearlY - 4 && my <= pearlY + 9) {
            dragKind = "pearl";
            dragTo(mx);
            return true;
        }
        if (mx >= shieldX - 2 && mx <= shieldX + shieldW + 2 && my >= shieldY - 4 && my <= shieldY + 9) {
            dragKind = "shield";
            dragTo(mx);
            return true;
        }
        for (Map.Entry<String, int[]> en : itemSliders.entrySet()) {
            int[] r = en.getValue();
            if (mx >= r[0] - 2 && mx <= r[0] + r[2] + 2 && my >= r[1] - 4 && my <= r[1] + 9) {
                dragKind = en.getKey();
                dragTo(mx);
                return true;
            }
        }
        return false;
    }

    private void dragTo(double mx) {
        if (dragKind.isEmpty()) return;
        if (dragKind.equals("pearl")) {
            double f = clamp01((mx - pearlX) / Math.max(1, pearlW));
            int pct = (int) Math.round(RpToolsModule.PEARL_MIN_PERCENT + f * (RpToolsModule.MAX_PERCENT - RpToolsModule.PEARL_MIN_PERCENT));
            RpToolsModule.setPearlPercent(pct);
        } else if (dragKind.equals("shield")) {
            double f = clamp01((mx - shieldX) / Math.max(1, shieldW));
            RpToolsModule.setShieldTransparency((int) Math.round(f * RpToolsModule.MAX_SHIELD_TRANSPARENCY));
        } else {
            int[] r = itemSliders.get(dragKind);
            if (r == null) return;
            double f = clamp01((mx - r[0]) / Math.max(1, r[2]));
            int pct = (int) Math.round(RpToolsModule.MIN_PERCENT + f * (RpToolsModule.MAX_PERCENT - RpToolsModule.MIN_PERCENT));
            RpToolsModule.setGroundPercent(dragKind, pct);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            if (onSlider(mx, my)) return true;
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit h = hits.get(i);
                if (h.in(mx, my)) {
                    h.run().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (!dragKind.isEmpty()) {
            dragTo(mx);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (!dragKind.isEmpty()) {
            dragKind = "";
            RpToolsModule.save();
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (mx >= itemListX && mx < itemListX + itemListW && my >= itemListY && my < itemListY + itemListH) {
            itemScroll = Math.max(0, itemScroll - (int) Math.round(vertical * (ROW_H + 4) * 2));
            return true;
        }
        return super.mouseScrolled(mx, my, horizontal, vertical);
    }
}
