package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.maker.MakerScreen;
import dev.ocl.client.gui.maker.PixelDraw;
import dev.ocl.client.gui.menu.MenuBackground;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.gui.menu.SmoothScroll;
import dev.ocl.client.maker.CrosshairDef;
import dev.ocl.client.maker.CrosshairEngine;
import dev.ocl.client.maker.CursorDef;
import dev.ocl.client.maker.CursorEngine;
import dev.ocl.client.maker.MakerPack;
import dev.ocl.client.maker.MakerStore;
import dev.ocl.client.maker.PixelImage;
import dev.ocl.client.maker.SkinManager;
import dev.ocl.client.maker.SkinTemplate;
import dev.ocl.client.module.render.CrosshairModule;
import dev.ocl.client.module.render.CustomCursorModule;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Меню «Maker»: страницы-списки проектов (скины, прицелы, текстуры ресурспаков).
 * Сам редактор открывается на весь экран ({@link MakerScreen}).
 */
public final class MakerPages {
    private MakerPages() {}

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private abstract static class Hub extends MenuModel.Page {
        private static final int ROW = 34;

        private final List<Hit> hits = new ArrayList<>();
        private List<String> names = List.of();
        private long refreshAt;
        private final SmoothScroll scroll = new SmoothScroll();
        private String confirmDelete;
        private int listTop, listBottom, contentH;
        protected final Map<String, Object> cache = new HashMap<>();

        abstract MakerScreen.Mode mode();
        abstract String heading();
        abstract String hint();
        abstract List<String> loadNames();
        abstract void delete(String name);
        abstract void thumb(DrawContext ctx, String name, int x, int y);
        /** Что показывать как «активное»: имя или "". */
        String activeName() { return ""; }
        /** null — у проектов нет кнопки «Применить». */
        String applyLabel() { return null; }
        void apply(String name) {}
        /** Дополнительные кнопки и пояснения над списком; возвращает новую y. */
        int extra(PageContext c, int y, int mx, int my) { return y; }

        protected void hitBtn(int x, int y, int w, int h, Runnable r) { hits.add(new Hit(x, y, w, h, r)); }

        protected boolean button(PageContext c, int x, int y, int w, int h, String label, int mx, int my, boolean accent, Runnable r) {
            DrawContext ctx = c.ctx();
            TextRenderer tr = c.tr();
            boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
            int bg = accent ? (hov ? 0xFF6AA0FF : Theme.ACCENT) : hov ? Theme.CARD_HI : Theme.CARD;
            ctx.fill(x, y, x + w, y + h, bg);
            String t = tr.getWidth(label) <= w - 4 ? label : tr.trimToWidth(label, w - 10) + "…";
            ctx.drawText(tr, t, x + (w - tr.getWidth(t)) / 2, y + (h - 8) / 2 + 1, Theme.TEXT, false);
            hits.add(new Hit(x, y, w, h, r));
            return hov;
        }

        void open(String name) {
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.setScreen(new MakerScreen(mc.currentScreen, mode(), name));
        }

        @Override
        public void render(PageContext c, int mx, int my) {
            DrawContext ctx = c.ctx();
            TextRenderer tr = c.tr();
            hits.clear();
            long now = System.currentTimeMillis();
            if (now >= refreshAt) {
                names = loadNames();
                cache.clear();
                refreshAt = now + 1500;
            }
            int x = c.x(), y = c.y(), w = c.w();
            ctx.drawText(tr, heading(), x + 2, y + 2, Theme.TEXT, true);
            ctx.drawText(tr, tr.trimToWidth(hint(), w - 150), x + 2, y + 14, Theme.TEXT_DIM, false);
            button(c, x + w - 62, y, 62, 14, "+ Новый", mx, my, true, () -> open(null));
            button(c, x + w - 62 - 4 - 46, y, 46, 14, "Папка", mx, my, false, this::folder);
            y += 28;
            y = extra(c, y, mx, my);

            listTop = y;
            listBottom = c.y() + c.h();
            if (names.isEmpty()) {
                ctx.drawText(tr, "Пока пусто — нажми «+ Новый».", x + 2, y + 6, Theme.TEXT_DIM, false);
                contentH = 0;
                return;
            }
            int total = names.size() * (ROW + 4);
            int offset = (int) scroll.update(Math.max(0, total - (listBottom - listTop)));
            contentH = total;
            ctx.enableScissor(x, listTop, x + w, listBottom);
            int ry = listTop - offset;
            String active = activeName();
            for (String n : names) {
                if (ry + ROW > listTop && ry < listBottom) drawRow(c, n, x, ry, w, mx, my, n.equals(active));
                ry += ROW + 4;
            }
            ctx.disableScissor();
        }

        private void drawRow(PageContext c, String n, int x, int y, int w, int mx, int my, boolean active) {
            DrawContext ctx = c.ctx();
            TextRenderer tr = c.tr();
            boolean inList = my >= listTop && my < listBottom;
            boolean hov = inList && mx >= x && mx < x + w && my >= y && my < y + ROW;
            Render2D.round(ctx, x, y, w, ROW, MenuBackground.panel(hov ? Theme.CARD_HI : Theme.CARD));
            if (active) ctx.fill(x, y + 4, x + 2, y + ROW - 4, Theme.ACCENT);
            Render2D.round(ctx, x + 5, y + 2, 30, 30, 0x40000000);
            thumb(ctx, n, x + 5, y + 2);
            ctx.drawText(tr, tr.trimToWidth(n, w - 220), x + 42, y + 7, Theme.TEXT, false);
            ctx.drawText(tr, active ? "активен" : "", x + 42, y + 19, Theme.ACCENT, false);

            int bx = x + w - 6;
            int my2 = inList ? my : -9999;
            bx -= 22;
            boolean armed = n.equals(confirmDelete);
            clipHit(ctx, tr, bx, y + 10, 22, 14, armed ? "?" : "×", mx, my2, false, () -> {
                if (armed) { delete(n); confirmDelete = null; refreshAt = 0; }
                else confirmDelete = n;
            }, armed ? 0xFFB03030 : 0);
            String al = applyLabel();
            if (al != null) {
                bx -= 4 + 84;
                clipHit(ctx, tr, bx, y + 10, 84, 14, active ? "Снять" : al, mx, my2, active, () -> {
                    if (active) offApply(n); else apply(n);
                }, 0);
            }
            bx -= 4 + 56;
            clipHit(ctx, tr, bx, y + 10, 56, 14, "Править", mx, my2, false, () -> open(n), 0);
        }

        void offApply(String name) {}

        private void clipHit(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h, String label, int mx, int my, boolean accent, Runnable r, int forceBg) {
            boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
            int bg = forceBg != 0 ? forceBg : accent ? (hov ? 0xFF6AA0FF : Theme.ACCENT) : hov ? 0xFF33333D : 0xFF2A2A33;
            ctx.fill(x, y, x + w, y + h, bg);
            ctx.drawText(tr, label, x + (w - tr.getWidth(label)) / 2, y + (h - 8) / 2 + 1, Theme.TEXT, false);
            if (y >= listTop - 2 && y + h <= listBottom + 2) hits.add(new Hit(x, y, w, h, r));
        }

        void folder() {
            try {
                Util.getOperatingSystem().open(MakerStore.dir(kind()).toUri());
            } catch (Throwable ignored) {}
        }

        abstract String kind();

        @Override
        public boolean mouseClicked(PageContext c, double mx, double my, int button) {
            if (button != 0) return false;
            for (int i = hits.size() - 1; i >= 0; i--) {
                Hit h = hits.get(i);
                if (h.in(mx, my)) {
                    h.action().run();
                    return true;
                }
            }
            confirmDelete = null;
            return false;
        }

        @Override
        public boolean scrolled(double amount) {
            scroll.scrollBy(-amount * 24);
            return true;
        }

        @Override
        public void blur() { confirmDelete = null; }

        static List<String> clean(List<String> in) {
            List<String> r = new ArrayList<>();
            for (String s : in) if (!s.endsWith("_export")) r.add(s);
            return r;
        }
    }

    // ------------------------------------------------------------------ скины

    public static final class Skins extends Hub {
        @Override MakerScreen.Mode mode() { return MakerScreen.Mode.SKIN; }
        @Override String kind() { return MakerStore.SKINS; }
        @Override String heading() { return "Скины"; }
        @Override String hint() { return "Рисуй скин 64×32/64×64, смотри на себе и надевай. Другие игроки его не видят."; }
        @Override List<String> loadNames() { return clean(MakerStore.names(MakerStore.SKINS, ".png")); }

        @Override
        void delete(String n) {
            if (n.equals(SkinManager.activeName())) SkinManager.disable();
            MakerStore.delete(MakerStore.SKINS, MakerStore.safe(n) + ".png");
            MakerStore.delete(MakerStore.SKINS, MakerStore.safe(n) + ".skin.json");
        }

        @Override String activeName() { return SkinManager.activeName(); }
        @Override String applyLabel() { return "Надеть"; }

        @Override
        void apply(String n) {
            if (SkinManager.apply(n)) Toasts.push("Скин надет: " + n);
        }

        @Override void offApply(String n) { SkinManager.disable(); Toasts.push("Скин снят"); }

        @Override
        void thumb(DrawContext ctx, String n, int x, int y) {
            Object o = cache.computeIfAbsent(n, k -> {
                try {
                    byte[] b = MakerStore.read(MakerStore.SKINS, MakerStore.safe(k) + ".png");
                    return b == null ? new int[0] : SkinTemplate.toSkin(PixelImage.fromPng(b), false).px;
                } catch (Exception e) {
                    return new int[0];
                }
            });
            int[] px = (int[]) o;
            if (px.length != 64 * 64) return;
            PixelDraw.region(ctx, px, 64, 8, 8, 8, 8, x + 3, y + 3, 3);
            PixelDraw.region(ctx, px, 64, 40, 8, 8, 8, x + 3, y + 3, 3);
        }
    }

    // ------------------------------------------------------------------ прицелы

    public static final class Crosshairs extends Hub {
        @Override MakerScreen.Mode mode() { return MakerScreen.Mode.CROSSHAIR; }
        @Override String kind() { return MakerStore.CROSSHAIRS; }
        @Override String heading() { return "Прицелы"; }
        @Override String hint() { return "Прицел из частей с правилами: что красить, прятать и раздвигать. Вывод — ванильный, с инверсией."; }
        @Override List<String> loadNames() { return clean(MakerStore.names(MakerStore.CROSSHAIRS, ".json")); }

        @Override
        void delete(String n) {
            if (n.equals(CrosshairEngine.activeName())) CrosshairEngine.setActive("");
            MakerStore.delete(MakerStore.CROSSHAIRS, MakerStore.safe(n) + ".json");
        }

        @Override String activeName() { return CrosshairEngine.activeName(); }
        @Override String applyLabel() { return "Применить"; }

        @Override
        void apply(String n) {
            CrosshairEngine.setActive(n);
            CrosshairModule.useMaker();
            Toasts.push("Прицел включён: " + n);
        }

        @Override void offApply(String n) { CrosshairEngine.setActive(""); Toasts.push("Прицел Maker снят"); }

        @Override
        void thumb(DrawContext ctx, String n, int x, int y) {
            Object o = cache.computeIfAbsent(n, k -> {
                CrosshairDef d = MakerStore.loadJson(MakerStore.CROSSHAIRS, MakerStore.safe(k) + ".json", CrosshairDef.class);
                return d == null ? new int[0] : d.normalize().px;
            });
            int[] px = (int[]) o;
            int s = (int) Math.round(Math.sqrt(px.length));
            if (s <= 0 || s * s != px.length) return;
            int cell = Math.max(1, 28 / s);
            int off = (30 - s * cell) / 2;
            ctx.fill(x + 1, y + 1, x + 29, y + 29, 0xFF3A3A44);
            ctx.fill(x + 2, y + 2, x + 28, y + 28, 0xFF202028);
            PixelDraw.region(ctx, px, s, 0, 0, s, s, x + off, y + off, cell);
        }

        @Override
        int extra(PageContext c, int y, int mx, int my) {
            DrawContext ctx = c.ctx();
            int x = c.x();
            String a = CrosshairEngine.activeName();
            ctx.drawText(c.tr(), "Активный: " + (a.isEmpty() ? "нет (работает обычный прицел)" : a), x + 2, y + 3, Theme.TEXT_DIM, false);
            y += 16;
            return y;
        }
    }

    // ------------------------------------------------------------------ курсоры

    public static final class Cursors extends Hub {
        @Override MakerScreen.Mode mode() { return MakerScreen.Mode.CURSOR; }
        @Override String kind() { return MakerStore.CURSORS; }
        @Override String heading() { return "Курсоры"; }
        @Override String hint() { return "Свой курсор мыши: картинка и точка клика. Работает в меню, инвентаре и в игре."; }
        @Override List<String> loadNames() { return clean(MakerStore.names(MakerStore.CURSORS, ".json")); }

        @Override
        void delete(String n) {
            if (n.equals(CursorEngine.activeName())) CursorEngine.setActive("");
            MakerStore.delete(MakerStore.CURSORS, MakerStore.safe(n) + ".json");
        }

        @Override String activeName() { return CursorEngine.activeName(); }
        @Override String applyLabel() { return "Применить"; }

        @Override
        void apply(String n) {
            CursorEngine.setActive(n);
            CustomCursorModule.useMaker();
            Toasts.push("Курсор включён: " + n);
        }

        @Override void offApply(String n) { CursorEngine.setActive(""); Toasts.push("Курсор Maker снят, системный"); }

        @Override
        void thumb(DrawContext ctx, String n, int x, int y) {
            Object o = cache.computeIfAbsent(n, k -> {
                CursorDef d = MakerStore.loadJson(MakerStore.CURSORS, MakerStore.safe(k) + ".json", CursorDef.class);
                return d == null ? new CursorDef().normalize() : d.normalize();
            });
            CursorDef d = (CursorDef) o;
            int s = Math.max(1, d.size);
            int cell = Math.max(1, 28 / s);
            int off = (30 - s * cell) / 2;
            ctx.fill(x + 1, y + 1, x + 29, y + 29, 0xFF3A3A44);
            ctx.fill(x + 2, y + 2, x + 28, y + 28, 0xFF202028);
            PixelDraw.region(ctx, d.px, s, 0, 0, s, s, x + off, y + off, cell);
            int hx = x + off + d.hotX * cell + cell / 2, hy = y + off + d.hotY * cell + cell / 2;
            ctx.fill(hx - 3, hy, hx + 4, hy + 1, 0xFF000000);
            ctx.fill(hx, hy - 3, hx + 1, hy + 4, 0xFF000000);
            ctx.fill(hx - 3, hy, hx + 4, hy + 1, 0xFFFFC840);
            ctx.fill(hx, hy - 3, hx + 1, hy + 4, 0xFFFFC840);
        }

        @Override
        int extra(PageContext c, int y, int mx, int my) {
            DrawContext ctx = c.ctx();
            int x = c.x();
            String a = CursorEngine.activeName();
            ctx.drawText(c.tr(), "Активный: " + (a.isEmpty() ? "нет (системный курсор)" : a), x + 2, y + 3, Theme.TEXT_DIM, false);
            y += 16;
            return y;
        }
    }

    // ------------------------------------------------------------------ ресурспаки

    private static final class PackProjects extends Hub {
        @Override MakerScreen.Mode mode() { return MakerScreen.Mode.TEXTURE; }
        @Override String kind() { return MakerStore.TEXTURES; }
        @Override String heading() { return "Ресурспаки"; }
        @Override String hint() { return "Текстуры и анимации. Готовое пишется в пак «" + MakerPack.NAME + "» и появляется в Asset Editor."; }
        @Override List<String> loadNames() { return MakerStore.names(MakerStore.TEXTURES, ".json"); }

        @Override
        void delete(String n) { MakerStore.delete(MakerStore.TEXTURES, MakerStore.safe(n) + ".json"); }

        @Override
        void thumb(DrawContext ctx, String n, int x, int y) {
            Object o = cache.computeIfAbsent(n, k -> {
                MakerStore.TexProject tp = MakerStore.loadJson(MakerStore.TEXTURES, MakerStore.safe(k) + ".json", MakerStore.TexProject.class);
                if (tp == null || tp.frames == null || tp.frames.isEmpty()) return new int[0];
                int[] f = tp.frames.get(0);
                int[] out = new int[f.length + 2];
                System.arraycopy(f, 0, out, 0, f.length);
                out[f.length] = tp.w;
                out[f.length + 1] = tp.h;
                return out;
            });
            int[] d = (int[]) o;
            if (d.length < 3) return;
            int w = d[d.length - 2], h = d[d.length - 1];
            PixelDraw.thumb(ctx, d, w, h, x + 1, y + 1, 28);
        }

        @Override
        int extra(PageContext c, int y, int mx, int my) {
            int x = c.x();
            boolean on = MakerPack.isEnabled();
            c.ctx().drawText(c.tr(), "Пак «" + MakerPack.NAME + "»: " + (on ? "включён" : "выключен"), x + 2, y + 3, Theme.TEXT_DIM, false);
            button(c, x + c.w() - 100, y, 100, 14, on ? "Перезагрузить" : "Включить пак", mx, my, !on, () -> MakerPack.enable());
            y += 20;
            return y;
        }
    }

    // ------------------------------------------------------------------ ресурспаки: вкладки «Текстуры» и «Перенос под версию»

    /** Категория «Ресурспаки»: сверху две вкладки, под ними либо проекты текстур, либо перенос пака под версию. */
    public static final class Packs extends MenuModel.Page {
        private static final String[] TABS = {"Текстуры", "Перенос под версию"};
        private static final int BAR = 24;

        private final PackProjects projects = new PackProjects();
        private final PackMigratePage migrate = new PackMigratePage();
        private final List<Hit> hits = new ArrayList<>();
        private int tab;

        private MenuModel.Page active() { return tab == 1 ? migrate : projects; }

        private PageContext sub(PageContext c) {
            return new PageContext(c.ctx(), c.tr(), c.x(), c.y() + BAR, c.w(), c.h() - BAR);
        }

        private void setTab(int t) {
            if (t == tab) return;
            active().blur();
            tab = t;
        }

        @Override
        public void render(PageContext c, int mx, int my) {
            DrawContext ctx = c.ctx();
            TextRenderer tr = c.tr();
            hits.clear();
            int x = c.x();
            for (int i = 0; i < TABS.length; i++) {
                final int idx = i;
                int w = tr.getWidth(TABS[i]) + 20;
                boolean on = i == tab;
                boolean hov = mx >= x && mx < x + w && my >= c.y() && my < c.y() + 18;
                ctx.fill(x, c.y(), x + w, c.y() + 18, on ? Theme.CARD_HI : hov ? Theme.CARD_HI : Theme.CARD);
                if (on) ctx.fill(x, c.y() + 16, x + w, c.y() + 18, Theme.ACCENT);
                ctx.drawText(tr, TABS[i], x + 10, c.y() + 5, on ? Theme.TEXT : Theme.TEXT_DIM, false);
                hits.add(new Hit(x, c.y(), w, 18, () -> setTab(idx)));
                x += w + 4;
            }
            active().render(sub(c), mx, my);
        }

        @Override
        public boolean mouseClicked(PageContext c, double mx, double my, int button) {
            if (button == 0 && my >= c.y() && my < c.y() + BAR) {
                for (Hit h : hits) {
                    if (h.in(mx, my)) { h.action().run(); return true; }
                }
                return false;
            }
            return active().mouseClicked(sub(c), mx, my, button);
        }

        @Override public boolean keyPressed(int key, int scan, int mods) { return active().keyPressed(key, scan, mods); }
        @Override public boolean charTyped(char chr, int mods) { return active().charTyped(chr, mods); }
        @Override public boolean scrolled(double amount) { return active().scrolled(amount); }
        @Override public boolean mouseDragged(double mx) { return active().mouseDragged(mx); }
        @Override public void mouseReleased() { active().mouseReleased(); }

        @Override
        public void filesDropped(List<java.nio.file.Path> paths) {
            // перетащили пак в окно — это всегда про перенос
            setTab(1);
            migrate.filesDropped(paths);
        }

        @Override
        public void blur() {
            projects.blur();
            migrate.blur();
        }
    }
}
