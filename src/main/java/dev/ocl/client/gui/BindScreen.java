package dev.ocl.client.gui;

import dev.ocl.client.bind.Bind;
import dev.ocl.client.bind.BindManager;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** Список биндов: клавиша, тип (команда/предмет), значение, вкл/выкл, удалить. */
public class BindScreen extends Screen {
    private static final int W = 440, H = 260, ROW = 34;

    private record Hit(int x, int y, int w, int h, boolean clip, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final List<Hit> hits = new ArrayList<>();
    private TextFieldWidget field;
    private Bind editing, listening;
    private double scroll;
    private int x0, y0, listTop, listBottom;

    public BindScreen() { super(Text.literal("Бинды")); }

    @Override public boolean shouldPause() { return false; }
    @Override public void removed() { BindManager.save(); }

    @Override
    protected void init() {
        field = new TextFieldWidget(textRenderer, 0, 0, 100, 16, Text.literal("Команда"));
        field.setMaxLength(100);
        field.setChangedListener(t -> { if (editing != null) editing.command = t; });
        field.setEditableColor(0xFFFFFFFF);
    }

    private void button(DrawContext ctx, int x, int y, int w, int h, String t, int mx, int my, boolean accent) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, hov || accent ? Theme.ACCENT : Theme.CARD_HI);
        String s = t.length() > 24 ? t.substring(0, 23) + "…" : t;
        ctx.drawText(textRenderer, s, x + (w - textRenderer.getWidth(s)) / 2, y + (h - 8) / 2, Theme.TEXT, false);
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        x0 = (width - W) / 2;
        y0 = (height - H) / 2;
        hits.clear();

        ctx.fill(0, 0, width, height, 0x80000000);
        Render2D.round(ctx, x0, y0, W, H, Theme.BG);
        ctx.drawText(textRenderer, "Бинды", x0 + 12, y0 + 12, Theme.TEXT, false);
        ctx.drawText(textRenderer, "Клавиша сама вводит команду или берёт предмет из хотбара",
                x0 + 52, y0 + 12, Theme.TEXT_DIM, false);

        int bx = x0 + W - 12 - 110;
        button(ctx, bx, y0 + 8, 110, 18, "+ Добавить бинд", mx, my, false);
        hits.add(new Hit(bx, y0 + 8, 110, 18, false, BindManager::add));

        listTop = y0 + 34;
        listBottom = y0 + H - 10;
        List<Bind> list = BindManager.all();
        scroll = Math.max(0, Math.min(Math.max(0, list.size() * ROW - (listBottom - listTop)), scroll));

        ctx.enableScissor(x0 + 6, listTop, x0 + W - 6, listBottom);
        if (list.isEmpty()) {
            ctx.drawText(textRenderer, "Биндов пока нет. Нажми «+ Добавить бинд».",
                    x0 + 14, listTop + 8, Theme.TEXT_DIM, false);
        }
        int y = listTop - (int) scroll;
        for (Bind b : new ArrayList<>(list)) {
            if (y + ROW < listTop || y > listBottom) { y += ROW; continue; }
            int rx = x0 + 12, rw = W - 24;
            Render2D.round(ctx, rx, y, rw, ROW - 4, Theme.CARD);

            int kx = rx + 6;
            button(ctx, kx, y + 5, 64, 20, listening == b ? "..." : "[" + KeybindSetting.keyName(b.key) + "]", mx, my, listening == b);
            hits.add(new Hit(kx, y + 5, 64, 20, true, () -> { stopEditing(); listening = b; }));

            int tx = kx + 68;
            button(ctx, tx, y + 5, 76, 20, b.type == Bind.Type.COMMAND ? "Команда" : "Предмет", mx, my, false);
            hits.add(new Hit(tx, y + 5, 76, 20, true, () -> {
                stopEditing();
                b.type = b.type == Bind.Type.COMMAND ? Bind.Type.ITEM : Bind.Type.COMMAND;
            }));

            int del = rx + rw - 26;
            int en = del - 6 - 44;
            int cx = tx + 82, cw = en - 6 - cx;

            if (b.type == Bind.Type.COMMAND) {
                String t = editing == b ? field.getText() : b.command;
                if (t.isEmpty()) t = editing == b ? "" : "/команда";
                Render2D.round(ctx, cx, y + 5, cw, 20, editing == b ? Theme.CARD_HI : Theme.BG);
                if (editing == b) {
                    field.setX(cx + 4);
                    field.setY(y + 7);
                    field.setWidth(cw - 8);
                    field.render(ctx, mx, my, delta);
                } else {
                    ctx.drawText(textRenderer, t, cx + 4, y + 11, b.command.isEmpty() ? Theme.TEXT_DIM : Theme.TEXT, false);
                }
                hits.add(new Hit(cx, y + 5, cw, 20, true, () -> startEditing(b)));
            } else {
                Render2D.round(ctx, cx, y + 5, cw, 20, Theme.BG);
                boolean has = BindManager.stack(b).isEmpty();
                if (!has) ctx.drawItem(BindManager.stack(b), cx + 2, y + 7, 16);
                String name = has ? "предмет не задан" : BindManager.stack(b).getName().getString();
                ctx.drawText(textRenderer, textRenderer.trimToWidth(name, cw - 62), cx + 22, y + 11, has ? Theme.TEXT_DIM : Theme.TEXT, false);
                int hb = cx + cw - 54;
                button(ctx, hb, y + 6, 54, 18, "В руке", mx, my, false);
                hits.add(new Hit(hb, y + 6, 54, 18, true, () -> {
                    if (!client.player.getMainHandStack().isEmpty()) {
                        b.item = client.player.getMainHandStack().getRegistryEntry().getKey().map(k -> k.getValue().toString()).orElse("");
                    }
                }));
            }

            button(ctx, en, y + 5, 44, 20, b.enabled ? "Вкл" : "Выкл", mx, my, false);
            hits.add(new Hit(en, y + 5, 44, 20, true, () -> b.enabled = !b.enabled));
            button(ctx, del, y + 5, 20, 20, "X", mx, my, false);
            hits.add(new Hit(del, y + 5, 20, 20, true, () -> { if (editing == b) editing = null; BindManager.remove(b); }));
            y += ROW;
        }
        ctx.disableScissor();
    }

    private void startEditing(Bind b) {
        stopEditing();
        editing = b;
        field.setText(b.command);
        field.setFocused(true);
    }

    private void stopEditing() {
        if (editing != null) editing.command = field.getText();
        editing = null;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (listening != null && button >= 2) {
            listening.key = KeybindSetting.MOUSE_BASE + button;
            listening = null;
            return true;
        }
        listening = null;
        if (editing != null && field.mouseClicked(mx, my, button)) return true;
        stopEditing();
        if (button == 0) {
            for (Hit h : hits) {
                if (!h.in(mx, my)) continue;
                boolean inList = my >= listTop && my < listBottom;
                if (!h.clip() || inList) { h.action().run(); return true; }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        scroll -= vertical * 20;
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (listening != null) {
            if (keyCode == GLFW.GLFW_KEY_BACKSPACE || keyCode == GLFW.GLFW_KEY_DELETE) listening.key = KeybindSetting.NONE;
            else if (keyCode != GLFW.GLFW_KEY_ESCAPE) listening.key = keyCode;
            listening = null;
            return true;
        }
        if (editing != null) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER || keyCode == GLFW.GLFW_KEY_ESCAPE) {
                stopEditing();
                return true;
            }
            return field.keyPressed(keyCode, scanCode, modifiers) || keyCode != GLFW.GLFW_KEY_ESCAPE;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        return editing != null && field.charTyped(chr, modifiers);
    }
}
