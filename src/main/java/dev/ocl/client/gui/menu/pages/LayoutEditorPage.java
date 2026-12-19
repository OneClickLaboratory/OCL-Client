package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.menu.MenuBackground;
import dev.ocl.client.gui.menu.MenuLayout;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.MenuModel.Cat;
import dev.ocl.client.gui.menu.MenuModel.Group;
import dev.ocl.client.gui.menu.MenuModel.Tab;
import dev.ocl.client.gui.menu.MenuVisibility;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.gui.menu.SmoothScroll;
import dev.ocl.client.module.Module;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Структура меню: дерево категорий → групп → вкладок → подвкладок → функций; галочкой можно вырезать любой пункт. */
public final class LayoutEditorPage extends MenuModel.Page {
    private static final int ROW = 18;

    private record Row(int depth, String label, String key, String expandKey, boolean locked) {}
    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final Set<String> expanded = new HashSet<>();
    private final List<Hit> hits = new ArrayList<>();
    private final SmoothScroll scroll = new SmoothScroll();
    private int ax, ay, aw, ah;

    private List<Row> rows() {
        List<Row> r = new ArrayList<>();
        for (Cat c : MenuLayout.menus().get(0).cats) {
            if (c.kind != MenuModel.Kind.TREE) {
                r.add(new Row(0, c.title, MenuVisibility.catKey(c), null, MenuVisibility.locked(c)));
                continue;
            }
            String ck = MenuVisibility.catKey(c);
            r.add(new Row(0, c.title, ck, ck, MenuVisibility.locked(c)));
            if (!expanded.contains(ck)) continue;
            for (Module m : c.direct) r.add(new Row(1, m.name, MenuVisibility.funcKey(m), null, false));
            for (Group g : c.groups) {
                boolean flat = g.title.isEmpty();
                int d = 1;
                if (!flat) {
                    String gk = MenuVisibility.groupKey(c, g);
                    r.add(new Row(1, g.title, gk, gk, false));
                    if (!expanded.contains(gk)) continue;
                    d = 2;
                }
                for (Tab t : g.tabs) {
                    String tk = MenuVisibility.tabKey(c, g, t);
                    boolean hasKids = !t.modules.isEmpty() || !t.subs.isEmpty();
                    r.add(new Row(d, t.title, tk, hasKids ? tk : null, false));
                    if (!expanded.contains(tk)) continue;
                    for (Module m : t.modules) r.add(new Row(d + 1, m.name, MenuVisibility.funcKey(m), null, false));
                    for (Tab s : t.subs) {
                        String sk = MenuVisibility.subKey(c, g, t, s);
                        r.add(new Row(d + 1, s.title, sk, s.modules.isEmpty() ? null : sk, false));
                        if (!expanded.contains(sk)) continue;
                        for (Module m : s.modules) r.add(new Row(d + 2, m.name, MenuVisibility.funcKey(m), null, false));
                    }
                }
            }
        }
        return r;
    }

    @Override
    public void render(PageContext c, int mx, int my) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        hits.clear();
        ax = c.x(); ay = c.y(); aw = c.w(); ah = c.h();
        int x = c.x(), y = c.y();

        ctx.drawText(tr, "Галочка справа — пункт показан в меню. Вырезанная функция продолжает работать.", x + 2, y, 0xFF6E6E78, false);
        y += 14;
        int bw = 120;
        boolean hov = mx >= x && mx < x + bw && my >= y && my < y + 16;
        Render2D.round(ctx, x, y, bw, 16, hov ? Theme.ACCENT : MenuBackground.panel(Theme.CARD_HI));
        ctx.drawText(tr, "Показать всё", x + (bw - tr.getWidth("Показать всё")) / 2, y + 4, Theme.TEXT, false);
        hits.add(new Hit(x, y, bw, 16, MenuVisibility::showAll));
        String cnt = "Скрыто пунктов: " + MenuVisibility.hiddenCount();
        ctx.drawText(tr, cnt, x + bw + 10, y + 4, Theme.TEXT_DIM, false);
        y += 22;

        List<Row> rows = rows();
        int top = y, view = c.y() + c.h() - y;
        double max = Math.max(0, rows.size() * (ROW + 2) - view);
        int offset = (int) scroll.update(max);
        ctx.enableScissor(x, top, x + c.w(), top + view);
        int ry = top - offset;
        for (Row r : rows) {
            if (ry + ROW > top && ry < top + view) {
                boolean hidden = MenuVisibility.isHidden(r.key);
                int indent = r.depth * 12;
                int visTop = Math.max(ry, top), visBot = Math.min(ry + ROW, top + view);
                boolean rh = mx >= x && mx < x + c.w() && my >= visTop && my < visBot;
                Render2D.round(ctx, x, ry, c.w(), ROW, MenuBackground.panel(rh ? Theme.CARD_HI : Theme.CARD));
                if (r.expandKey != null) {
                    ctx.drawText(tr, expanded.contains(r.expandKey) ? "▾" : "▸", x + 6 + indent, ry + 5, Theme.TEXT_DIM, false);
                }
                int col = hidden ? 0xFF55555E : (r.depth == 0 ? Theme.TEXT : 0xFFB4B4BE);
                ctx.drawText(tr, tr.trimToWidth(r.label, c.w() - 50 - indent), x + 18 + indent, ry + 5, col, false);
                // галочка
                int bx = x + c.w() - 22, by = ry + 4;
                if (r.locked) {
                    ctx.drawText(tr, "•", bx + 4, ry + 5, Theme.TEXT_DIM, false);
                } else {
                    Render2D.round(ctx, bx, by, 12, 10, hidden ? Theme.OFF : Theme.ACCENT);
                    if (!hidden) ctx.drawText(tr, "✓", bx + 3, by + 1, Theme.TEXT, false);
                    if (visBot > visTop) hits.add(new Hit(x + c.w() - 28, visTop, 28, visBot - visTop, () -> MenuVisibility.toggle(r.key)));
                }
                if (r.expandKey != null && visBot > visTop) {
                    hits.add(new Hit(x, visTop, c.w() - 28, visBot - visTop, () -> { if (!expanded.remove(r.expandKey)) expanded.add(r.expandKey); }));
                } else if (!r.locked && visBot > visTop) {
                    hits.add(new Hit(x, visTop, c.w() - 28, visBot - visTop, () -> MenuVisibility.toggle(r.key)));
                }
            }
            ry += ROW + 2;
        }
        ctx.disableScissor();
    }

    @Override
    public boolean mouseClicked(PageContext c, double mx, double my, int button) {
        if (button != 0) return false;
        for (Hit h : hits) if (h.in(mx, my)) { h.action().run(); return true; }
        return false;
    }

    @Override
    public boolean scrolled(double amount) {
        scroll.scrollBy(-amount * 20);
        return true;
    }
}
