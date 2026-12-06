package dev.ocl.client.gui;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.config.ConfigManager;
import dev.ocl.client.module.render.HitBoxModule;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Render2D;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Окно настроек HitBox: слева предпросмотр (силуэт игрока с рамкой выбранного цвета), справа — что показывать,
 * цвет каждой роли (полоса оттенков), непрозрачность и дистанция. Всё применяется сразу.
 */
public class HitBoxScreen extends OclScreen {
    private record Hit(int x, int y, int w, int h, Runnable run) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    /** Строка справа: название, необязательный выключатель и цвет. */
    private record Role(String name, BoolSetting toggle, ColorSetting color) {}

    private static final int PW = 470, PH = 296;
    private static final int DRAG_NONE = 0, DRAG_HUE = 1, DRAG_OPACITY = 2, DRAG_RANGE = 3;

    private final Screen parent;
    private final List<Hit> hits = new ArrayList<>();
    private List<Role> roles = List.of();
    private int role;
    private int drag;
    private int bx, by;
    private int hueX, hueY, hueW, opX, opY, opW, rgX, rgY, rgW;

    public HitBoxScreen(Screen parent) {
        super(Component.literal("HitBox"));
        this.parent = parent;
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        HitBoxModule m = module();
        if (m == null) return;
        roles = List.of(
                new Role("Игроки", m.players, m.cPlayer),
                new Role("Враждебные мобы", m.hostile, m.cHostile),
                new Role("Мирные мобы", m.passive, m.cPassive),
                new Role("Прочее (стойки, снаряды)", m.other, m.cOther),
                new Role("Когда навёл прицел", null, m.cHover),
                new Role("Когда ударил (урон)", null, m.cHit));
    }

    private static HitBoxModule module() {
        return dev.ocl.client.module.ModuleManager.get(HitBoxModule.class);
    }

    @Override
    public void removed() { ConfigManager.save(); }

    @Override
    public void onClose() { if (minecraft != null) Mc26.setScreen(parent); }

    private static boolean in(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    // ============================================================ отрисовка

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        HitBoxModule m = module();
        ctx.fill(0, 0, width, height, 0x90000000);
        if (m == null || roles.isEmpty()) return;
        hits.clear();
        bx = (width - PW) / 2;
        by = Math.max(4, (height - PH) / 2);
        Render2D.round(ctx, bx, by, PW, PH, Theme.BG);
        ctx.text(font, "HitBox — хитбоксы существ", bx + 12, by + 10, Theme.TEXT, false);

        // выключатель функции
        boolean on = m.isEnabled();
        int tx = bx + PW - 96;
        Render2D.round(ctx, tx, by + 6, 84, 16, on ? Theme.ACCENT : Theme.OFF);
        String ts = on ? "Включено" : "Выключено";
        ctx.text(font, ts, tx + 42 - font.width(ts) / 2, by + 10, Theme.TEXT, false);
        hits.add(new Hit(tx, by + 6, 84, 16, m::toggle));

        drawPreview(ctx, m);
        drawToggles(ctx, m, mx, my);
        drawRoles(ctx, mx, my);
        drawColorBar(ctx, mx, my);
        drawSliders(ctx, m, mx, my);

        int byB = by + PH - 28;
        button(ctx, bx + 12, byB, 130, 18, "Сбросить цвета", mx, my, m::resetColors);
        button(ctx, bx + PW - 12 - 90, byB, 90, 18, "Готово", mx, my, this::onClose);
    }

    // ---------- предпросмотр: силуэт игрока и рамка

    private void drawPreview(GuiGraphicsExtractor ctx, HitBoxModule m) {
        int px = bx + 12, py = by + 34, pw = 186, ph = 120;
        Render2D.round(ctx, px, py, pw, ph, 0x40000000);
        Role r = roles.get(role);
        int rgb = r.color().get();
        int a = Math.round((float) m.opacity.get() * 255f);
        int argb = (a << 24) | rgb;

        float blk = 50f;
        float cxm = px + pw / 2f;
        float floorY = py + ph - 16;
        // пол
        ctx.fill(px + 6, (int) floorY, px + pw - 6, (int) floorY + 1, 0x30FFFFFF);

        // силуэт: единица = 1/16 блока * 0.9375
        float u = blk * 0.9375f / 16f;
        part(ctx, cxm, floorY, u, -4, 0, 0, 12, 0xFF2F3A78);   // левая нога
        part(ctx, cxm, floorY, u, 0, 0, 4, 12, 0xFF3A4690);    // правая нога
        part(ctx, cxm, floorY, u, -4, 12, 4, 24, 0xFF2B9AA8);  // торс
        part(ctx, cxm, floorY, u, -8, 12, -4, 24, 0xFFC09070); // левая рука
        part(ctx, cxm, floorY, u, 4, 12, 8, 24, 0xFFC09070);   // правая рука
        part(ctx, cxm, floorY, u, -4, 24, 4, 32, 0xFFC9A07C);  // голова
        // глаза
        part(ctx, cxm, floorY, u, -3, 27, -1, 28.5f, 0xFF3A2A20);
        part(ctx, cxm, floorY, u, 1, 27, 3, 28.5f, 0xFF3A2A20);

        // рамка хитбокса: 0.6 × 1.8 блока (+ запас прицела)
        float grow = m.margin.get() ? 0.1f : 0f;
        float hw = (0.3f + grow) * blk, hh = (1.8f + grow * 2) * blk;
        int x1 = Math.round(cxm - hw), x2 = Math.round(cxm + hw);
        int y2 = Math.round(floorY + grow * blk), y1 = Math.round(y2 - hh);
        frame(ctx, x1, y1, x2, y2, argb);

        // линия взгляда на высоте глаз (1.62 блока)
        if (m.eyeLine.get()) {
            int ey = Math.round(floorY - 1.62f * blk);
            ctx.fill(Math.round(cxm), ey, Math.round(cxm + 1.3f * blk), ey + 1, 0xFFFF2020);
        }

        ctx.text(font, r.name(), px + 6, py + 6, Theme.TEXT, false);
        ctx.text(font, "Предпросмотр", px + 6, py + 17, 0xFF6E6E78, false);
    }

    private static void part(GuiGraphicsExtractor ctx, float cx, float floorY, float u, float x1, float y1, float x2, float y2, int color) {
        ctx.fill(Math.round(cx + x1 * u), Math.round(floorY - y2 * u), Math.round(cx + x2 * u), Math.round(floorY - y1 * u), color);
    }

    private static void frame(GuiGraphicsExtractor ctx, int x1, int y1, int x2, int y2, int argb) {
        ctx.fill(x1, y1, x2, y1 + 2, argb);
        ctx.fill(x1, y2 - 2, x2, y2, argb);
        ctx.fill(x1, y1, x1 + 2, y2, argb);
        ctx.fill(x2 - 2, y1, x2, y2, argb);
    }

    // ---------- левый столбец: дополнительные выключатели

    private void drawToggles(GuiGraphicsExtractor ctx, HitBoxModule m, int mx, int my) {
        int x = bx + 12, y = by + 162, w = 186;
        toggle(ctx, x, y, w, "Предметы и опыт", m.items, mx, my); y += 20;
        toggle(ctx, x, y, w, "Я (в 3-м лице)", m.self, mx, my); y += 20;
        toggle(ctx, x, y, w, "Учитывать запас прицела", m.margin, mx, my); y += 20;
        toggle(ctx, x, y, w, "Линия взгляда", m.eyeLine, mx, my);
    }

    private void toggle(GuiGraphicsExtractor ctx, int x, int y, int w, String label, BoolSetting s, int mx, int my) {
        boolean hov = in(mx, my, x, y, w, 17);
        Render2D.round(ctx, x, y, w, 17, hov ? Theme.CARD_HI : Theme.CARD);
        sw(ctx, x + 6, y + 4, s.get());
        ctx.text(font, label, x + 30, y + 5, s.get() ? Theme.TEXT : Theme.TEXT_DIM, false);
        hits.add(new Hit(x, y, w, 17, s::toggle));
    }

    private static void sw(GuiGraphicsExtractor ctx, int x, int y, boolean on) {
        Render2D.round(ctx, x, y, 18, 9, on ? Theme.ACCENT : Theme.OFF);
        int kx = on ? x + 10 : x + 1;
        ctx.fill(kx, y + 1, kx + 7, y + 8, Theme.TEXT);
    }

    // ---------- правый столбец: роли с выключателем и цветом

    private void drawRoles(GuiGraphicsExtractor ctx, int mx, int my) {
        int rx = bx + 212, rw = PW - 212 - 12;
        ctx.text(font, "Что показывать и каким цветом", rx, by + 34, Theme.TEXT_DIM, false);
        for (int i = 0; i < roles.size(); i++) {
            Role r = roles.get(i);
            int ry = by + 48 + i * 22;
            boolean s = i == role, hov = in(mx, my, rx, ry, rw, 20);
            Render2D.round(ctx, rx, ry, rw, 20, s || hov ? Theme.CARD_HI : Theme.CARD);
            if (s) ctx.fill(rx, ry + 3, rx + 2, ry + 17, Theme.ACCENT);
            int nameX = rx + 10;
            if (r.toggle() != null) {
                sw(ctx, rx + 8, ry + 5, r.toggle().get());
                nameX = rx + 32;
                BoolSetting t = r.toggle();
                hits.add(new Hit(rx, ry, 30, 20, t::toggle));
            }
            boolean enabled = r.toggle() == null || r.toggle().get();
            ctx.text(font, r.name(), nameX, ry + 6, enabled ? (s ? Theme.TEXT : 0xFFB4B4BE) : 0xFF5A5A64, false);
            int sx = rx + rw - 30, sy = ry + 4;
            Render2D.round(ctx, sx - 1, sy - 1, 26, 14, s ? Theme.TEXT : 0xFF3A3A44);
            ctx.fill(sx, sy, sx + 24, sy + 12, 0xFF000000 | r.color().get());
            int idx = i;
            hits.add(new Hit(rx + (r.toggle() != null ? 30 : 0), ry, rw - (r.toggle() != null ? 30 : 0), 20, () -> role = idx));
        }
    }

    // ---------- полоса цвета выбранной роли

    private void drawColorBar(GuiGraphicsExtractor ctx, int mx, int my) {
        Role r = roles.get(role);
        int rx = bx + 212, rw = PW - 212 - 12;
        int ly = by + 186;
        ctx.text(font, "Цвет: " + r.name(), rx, ly, Theme.TEXT_DIM, false);
        String hex = String.format("#%06X", r.color().get());
        ctx.text(font, hex, rx + rw - font.width(hex), ly, Theme.TEXT, false);
        hueX = rx; hueY = ly + 12; hueW = rw;
        for (int i = 0; i < hueW; i += 2) {
            int w = Math.min(2, hueW - i);
            ctx.fill(hueX + i, hueY, hueX + i + w, hueY + 12, 0xFF000000 | ColorSetting.barColor(i / (float) hueW));
        }
        // маркер на ближайшем к текущему цвету месте полосы
        int cur = r.color().get();
        int best = 0;
        long bd = Long.MAX_VALUE;
        for (int i = 0; i < hueW; i++) {
            int c = ColorSetting.barColor(i / (float) hueW);
            long dr = ((c >> 16) & 255) - ((cur >> 16) & 255), dg = ((c >> 8) & 255) - ((cur >> 8) & 255), db = (c & 255) - (cur & 255);
            long d = dr * dr + dg * dg + db * db;
            if (d < bd) { bd = d; best = i; }
        }
        ctx.fill(hueX + best - 1, hueY - 2, hueX + best + 1, hueY + 14, Theme.TEXT);
    }

    // ---------- слайдеры

    private void drawSliders(GuiGraphicsExtractor ctx, HitBoxModule m, int mx, int my) {
        int rx = bx + 212, rw = PW - 212 - 12;
        int half = (rw - 10) / 2;
        int ly = by + 222;
        opX = rx; opY = ly + 12; opW = half;
        rgX = rx + half + 10; rgY = ly + 12; rgW = half;
        slider(ctx, "Непрозрачность", Math.round(m.opacity.get() * 100) + "%", opX, opY, opW,
                (m.opacity.get() - m.opacity.min) / (m.opacity.max - m.opacity.min));
        slider(ctx, "Дистанция", m.range.getInt() + " бл.", rgX, rgY, rgW,
                (m.range.get() - m.range.min) / (m.range.max - m.range.min));
    }

    private void slider(GuiGraphicsExtractor ctx, String label, String value, int x, int y, int w, double frac) {
        ctx.text(font, label, x, y - 12, Theme.TEXT_DIM, false);
        ctx.text(font, value, x + w - font.width(value), y - 12, Theme.TEXT, false);
        ctx.fill(x, y + 2, x + w, y + 5, Theme.OFF);
        int f = (int) (w * Math.max(0, Math.min(1, frac)));
        ctx.fill(x, y + 2, x + f, y + 5, Theme.ACCENT);
        ctx.fill(x + f - 1, y, x + f + 1, y + 7, Theme.TEXT);
    }

    private void button(GuiGraphicsExtractor ctx, int x, int y, int w, int h, String t, int mx, int my, Runnable run) {
        boolean hov = in(mx, my, x, y, w, h);
        Render2D.round(ctx, x, y, w, h, hov ? Theme.ACCENT : Theme.CARD_HI);
        ctx.text(font, t, x + (w - font.width(t)) / 2, y + 5, Theme.TEXT, false);
        hits.add(new Hit(x, y, w, h, run));
    }

    // ============================================================ ввод

    private void applyDrag(double mx) {
        HitBoxModule m = module();
        if (m == null) return;
        if (drag == DRAG_HUE) {
            roles.get(role).color().setFromBar((float) ((mx - hueX) / hueW));
        } else if (drag == DRAG_OPACITY) {
            NumberSetting s = m.opacity;
            s.set(s.min + Math.max(0, Math.min(1, (mx - opX) / opW)) * (s.max - s.min));
        } else if (drag == DRAG_RANGE) {
            NumberSetting s = m.range;
            s.set(s.min + Math.max(0, Math.min(1, (mx - rgX) / rgW)) * (s.max - s.min));
        }
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent oclClick, boolean oclDbl) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        if (button == 0) {
            if (roles.isEmpty()) return super.mouseClicked(oclClick, oclDbl);
            if (mx >= hueX && mx < hueX + hueW && my >= hueY - 2 && my < hueY + 14) drag = DRAG_HUE;
            else if (mx >= opX - 2 && mx < opX + opW + 2 && my >= opY - 3 && my < opY + 9) drag = DRAG_OPACITY;
            else if (mx >= rgX - 2 && mx < rgX + rgW + 2 && my >= rgY - 3 && my < rgY + 9) drag = DRAG_RANGE;
            if (drag != DRAG_NONE) {
                applyDrag(mx);
                return true;
            }
            for (Hit h : hits) {
                if (h.in(mx, my)) {
                    h.run().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(oclClick, oclDbl);
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent oclClick, double oclDx, double oclDy) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button(); double dx = oclDx; double dy = oclDy;
        if (drag != DRAG_NONE) {
            applyDrag(mx);
            return true;
        }
        return super.mouseDragged(oclClick, oclDx, oclDy);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent oclClick) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        if (drag != DRAG_NONE) {
            drag = DRAG_NONE;
            ConfigManager.save();
            return true;
        }
        return super.mouseReleased(oclClick);
    }
}
