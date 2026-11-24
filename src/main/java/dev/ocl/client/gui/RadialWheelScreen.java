package dev.ocl.client.gui;

import dev.ocl.client.bind.Bind;
import dev.ocl.client.bind.BindManager;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Колесо биндов: секторы вокруг курсора.
 * Режим «Зажатие» — держишь клавишу, наводишь, отпускаешь. Режим «Нажатие» — открыл клавишей, выбрал кликом.
 */
public class RadialWheelScreen extends Screen {
    private static final int DEAD = 14;

    private final List<Bind> binds;
    private final boolean hold;
    private final BooleanSupplier held;
    private final int wheelKey;
    private int hovered = -1;
    private double cx, cy, radius;

    public RadialWheelScreen(boolean hold, BooleanSupplier held, int wheelKey) {
        super(Text.literal("Колесо биндов"));
        this.binds = BindManager.all();
        this.hold = hold;
        this.held = held;
        this.wheelKey = wheelKey;
    }

    @Override public boolean shouldPause() { return false; }

    private double step() { return 2 * Math.PI / Math.max(1, binds.size()); }

    /** Сектор под курсором или -1. */
    private int sector(double dx, double dy) {
        double d = Math.hypot(dx, dy);
        if (d < DEAD || d > radius + 14 || binds.isEmpty()) return -1;
        double a = Math.atan2(-dy, dx) + Math.PI / 2; // 0 — вверх, по часовой
        a = ((a % (2 * Math.PI)) + 2 * Math.PI) % (2 * Math.PI);
        return (int) (a / step()) % binds.size();
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        cx = width / 2.0;
        cy = height / 2.0;
        radius = Math.max(56, Math.min(width, height) * 0.26);
        hovered = sector(mx - cx, my - cy);

        ctx.fill(0, 0, width, height, 0x50000000);
        int r = (int) radius;
        for (int dy = -r; dy <= r; dy++) {
            int half = (int) Math.sqrt((double) r * r - (double) dy * dy);
            ctx.fill((int) cx - half, (int) cy + dy, (int) cx + half + 1, (int) cy + dy + 1, 0xC0141418);
        }
        if (hovered >= 0) highlight(ctx, hovered);

        double st = step();
        for (int i = 0; i < binds.size(); i++) {
            double mid = -Math.PI / 2 + i * st;
            double ix = cx + Math.cos(mid) * radius * 0.62, iy = cy + Math.sin(mid) * radius * 0.62;
            int dim = hovered >= 0 && hovered != i ? 0x60FFFFFF : 0xFFFFFFFF;
            Bind b = binds.get(i);
            ctx.getMatrices().push();
            ctx.getMatrices().translate((float) ix, (float) iy, 0);
            if (b.type == Bind.Type.ITEM) {
                if (!BindManager.stack(b).isEmpty()) ctx.drawItem(BindManager.stack(b), -8, -8, 16);
            } else {
                ctx.drawText(textRenderer, "/", -2, -4, dim, false);
            }
            ctx.getMatrices().pop();

            String name = textRenderer.trimToWidth(b.name, 110);
            int lx = (int) (cx + Math.cos(mid) * (radius + 10)), ly = (int) (cy + Math.sin(mid) * (radius + 10)) - 4;
            if (Math.cos(mid) > 0.2) { /* слева от точки */ } else if (Math.cos(mid) < -0.2) lx -= textRenderer.getWidth(name);
            else lx -= textRenderer.getWidth(name) / 2;
            ctx.drawText(textRenderer, name, lx, ly, hovered == i ? Theme.ACCENT : dim, false);
        }

        String tip;
        if (binds.isEmpty()) tip = "Биндов нет";
        else if (hovered >= 0) tip = detail(binds.get(hovered));
        else tip = hold ? "Наведи и отпусти клавишу" : "Кликни по сектору";
        ctx.drawText(textRenderer, tip, (int) cx - textRenderer.getWidth(tip) / 2, (int) cy - 4, Theme.TEXT, true);
    }

    private String detail(Bind b) {
        if (b.type == Bind.Type.COMMAND) return b.command.isEmpty() ? b.name : "/" + b.command;
        return BindManager.stack(b).isEmpty() ? b.name : BindManager.stack(b).getName().getString();
    }

    /** Заливка одного сектора построчно (в GUI нет примитивов для дуг). */
    private void highlight(DrawContext ctx, int i) {
        double st = step();
        double mid = -Math.PI / 2 + i * st;
        int r = (int) radius;
        for (int dy = -r; dy <= r; dy++) {
            double half = Math.sqrt((double) r * r - (double) dy * dy);
            int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
            for (double dx = -half; dx <= half; dx += 1.5) {
                if (Math.hypot(dx, dy) < DEAD) continue;
                double a = Math.atan2(-dy, dx) + Math.PI / 2 + 2 * Math.PI * 4;
                a = ((a % (2 * Math.PI)) + 2 * Math.PI) % (2 * Math.PI);
                double s0 = ((mid + Math.PI / 2 - st / 2) % (2 * Math.PI) + 2 * Math.PI) % (2 * Math.PI);
                if (a >= s0 && a < s0 + st) {
                    int px = (int) Math.round(cx + dx);
                    min = Math.min(min, px);
                    max = Math.max(max, px);
                }
            }
            if (min <= max) ctx.fill(min, (int) cy + dy, max + 1, (int) cy + dy + 1, 0x904C8DFF);
        }
    }

    @Override
    public void tick() {
        if (hold && !held.getAsBoolean()) {
            pick(hovered);
            close();
        }
    }

    private void pick(int i) {
        if (i >= 0 && i < binds.size() && binds.get(i).enabled) BindManager.execute(binds.get(i));
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            pick(sector(mx - cx, my - cy));
            close();
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == wheelKey && !hold) { close(); return true; }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
