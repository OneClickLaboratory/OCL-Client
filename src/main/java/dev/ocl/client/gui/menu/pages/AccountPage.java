package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.cloud.OclCloud;
import dev.ocl.client.cosmetics.Cosmetics;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.menu.MenuBackground;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.ui.UiManager;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Аккаунт OCL: вход через сайт, подписка, косметика, привязка Minecraft и синхронизация. */
public final class AccountPage extends MenuModel.Page {
    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private record Btn(String label, int style, Runnable action) {}

    private static final Identifier LOGO = Identifier.of("oclclient", "textures/gui/icons/logo.png");
    private static final int BTN_SECONDARY = 0, BTN_ACCENT = 1, BTN_DANGER = 2;
    private static final int OK = 0xFF7CE38B, WARN = 0xFFFFB86B, ERR = 0xFFFF8A8A, BLUE = 0xFF7DB4FF;
    private static final int CARD_BORDER = 0x223A3A55;
    private static final int DIVIDER = 0x1FFFFFFF;

    private final List<Hit> hits = new ArrayList<>();
    private String note = "";
    private String flash = "";
    private long flashUntil;

    private void startRefresh() {
        note = "Обновляем профиль…";
        flash = "";
        flashUntil = 0L;
        OclCloud.refreshMeAsync(true, ok -> {
            note = "";
            if (ok) {
                flash = "Профиль обновлён";
                flashUntil = System.currentTimeMillis() + 3000L;
            }
        });
    }

    private String statusText() {
        if (!note.isEmpty()) return note;
        if (!flash.isEmpty()) {
            if (System.currentTimeMillis() < flashUntil) return flash;
            flash = "";
        }
        return OclCloud.status();
    }

    // ------------------------------------------------------------------ помощники

    private static String fmtDate(String iso) {
        if (iso == null || iso.length() < 10) return "—";
        String d = iso.substring(0, 10);
        if (d.length() == 10 && d.charAt(4) == '-' && d.charAt(7) == '-') {
            return d.substring(8, 10) + "." + d.substring(5, 7) + "." + d.substring(0, 4);
        }
        return d;
    }

    private static int daysLeft(String iso) {
        if (iso == null || iso.isEmpty()) return -1;
        try {
            long ms = Instant.parse(iso).toEpochMilli() - System.currentTimeMillis();
            if (ms <= 0) return 0;
            return (int) Math.ceil(ms / 86_400_000.0);
        } catch (Throwable t) {
            return -1;
        }
    }

    private static String shortUuid(String uuid) {
        if (uuid == null || uuid.isEmpty()) return "—";
        return uuid.length() <= 8 ? uuid : uuid.substring(0, 8) + "…";
    }

    private static void card(DrawContext ctx, int x, int y, int w, int h) {
        Render2D.round(ctx, x, y, w, h, MenuBackground.panel(Theme.CARD));
        Render2D.outline(ctx, x, y, w, h, CARD_BORDER);
    }

    private static void drawItemIcon(DrawContext ctx, Cosmetics.Item it, int x, int y, int bw, int bh) {
        if (it == null) return;
        int iw = it.iconW() > 0 ? it.iconW() : 64;
        int ih = it.iconH() > 0 ? it.iconH() : 64;
        float s = Math.min((bw - 2f) / iw, (bh - 2f) / ih);
        if (s <= 0) return;
        int dw = Math.round(iw * s), dh = Math.round(ih * s);
        Compat.push(ctx);
        Compat.translate(ctx, x + (bw - dw) / 2f, y + (bh - dh) / 2f, 0f);
        Compat.scale(ctx, s, s, 1f);
        Compat.tex(ctx, it.icon(), 0, 0, 0f, 0f, iw, ih, iw, ih);
        Compat.pop(ctx);
    }

    private void button(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h, String label,
                        int mx, int my, int style, boolean leftAlign, Runnable action) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        int bg, fg, border;
        if (style == BTN_ACCENT) {
            bg = hov ? 0xFF5C9BFF : Theme.ACCENT;
            fg = 0xFFFFFFFF;
            border = 0;
        } else if (style == BTN_DANGER) {
            bg = hov ? 0xFF432028 : 0xFF26262E;
            fg = 0xFFFF9AA2;
            border = hov ? 0xFF8B3B48 : 0xFF3F2A30;
        } else {
            bg = hov ? 0xFF34343E : 0xFF23232B;
            fg = Theme.TEXT;
            border = hov ? Theme.ACCENT : 0xFF353541;
        }
        Render2D.round(ctx, x, y, w, h, bg);
        if (border != 0) Render2D.outline(ctx, x, y, w, h, border);
        int maxW = Math.max(8, w - 10);
        String shown = tr.trimToWidth(label, maxW);
        int tx = leftAlign ? x + 10 : x + (w - tr.getWidth(shown)) / 2;
        ctx.drawText(tr, shown, tx, y + (h - 8) / 2, fg, false);
        hits.add(new Hit(x, y, w, h, action));
    }

    private static void rightText(DrawContext ctx, TextRenderer tr, String text, int xRight, int y, int maxW, int color) {
        if (maxW <= 0) return;
        String shown = tr.trimToWidth(text, maxW);
        ctx.drawText(tr, shown, xRight - tr.getWidth(shown), y, color, false);
    }

    // ------------------------------------------------------------------ шапка

    private int renderHeader(PageContext c, int x, int y, int w, boolean guest) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        MinecraftClient mc = MinecraftClient.getInstance();

        Compat.texScaled(ctx, LOGO, x, y + 1, 24, 24, 64, 64);
        int tx = x + 24 + 9;

        boolean premium = !guest && OclCloud.premiumActive();
        String rt, rs;
        int rc;
        if (guest) {
            rt = "Гость";
            rs = "";
            rc = Theme.TEXT_DIM;
        } else if (premium) {
            String tier = OclCloud.premiumTierLabel();
            rt = tier.isEmpty() ? "Premium" : "Premium · " + tier;
            int dl = daysLeft(OclCloud.premiumUntil());
            rs = "до " + fmtDate(OclCloud.premiumUntil()) + (dl > 0 ? " · " + dl + " дн." : "");
            rc = OK;
        } else {
            rt = "Free";
            rs = "подписка не активна";
            rc = Theme.TEXT_DIM;
        }
        int rw = Math.max(tr.getWidth(rt), rs.isEmpty() ? 0 : tr.getWidth(rs));
        int rx = x + w - rw;
        ctx.drawText(tr, rt, rx, y + 1, rc, false);
        if (!rs.isEmpty()) ctx.drawText(tr, rs, rx, y + 14, Theme.TEXT_DIM, false);

        int maxLeft = Math.max(30, w - (tx - x) - rw - 12);
        String name = guest ? "Вход в OCL-аккаунт" : OclCloud.username();
        if (name == null || name.isEmpty()) name = guest ? "Вход в OCL" : "Без имени";
        String role = "";
        if (!guest && OclCloud.isAdmin()) role = " · админ";
        int roleW = role.isEmpty() ? 0 : tr.getWidth(role);
        String shownName = tr.trimToWidth(name, Math.max(16, maxLeft - roleW));
        ctx.drawText(tr, shownName, tx, y + 1, Theme.TEXT, true);
        if (!role.isEmpty() && tr.getWidth(shownName) + roleW <= maxLeft + 2) {
            ctx.drawText(tr, role, tx + tr.getWidth(shownName), y + 1, WARN, false);
        }

        String sub;
        if (guest) {
            String nick = mc != null && mc.getSession() != null ? mc.getSession().getUsername() : "—";
            sub = "Игрок: " + nick;
        } else {
            String tg = OclCloud.telegramUsername();
            sub = tg == null || tg.isEmpty() ? "Telegram не привязан" : "@" + tg;
        }
        ctx.drawText(tr, tr.trimToWidth(sub, maxLeft), tx, y + 14, Theme.TEXT_DIM, false);

        ctx.fill(x, y + 31, x + w, y + 32, DIVIDER);
        return 36;
    }

    // ------------------------------------------------------------------ надетое

    private void equippedCell(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h,
                              String slot, Cosmetics.Item it, boolean large) {
        int iw = large ? 26 : 22;
        if (it != null) {
            drawItemIcon(ctx, it, x, y, iw, h);
        } else {
            int cx = x + iw / 2, cy = y + h / 2;
            ctx.fill(cx - 4, cy, cx + 4, cy + 1, 0xFF555560);
        }
        int tx = x + iw + 8;
        int top = y + Math.max(2, (h - 18) / 2);
        ctx.drawText(tr, slot, tx, top, Theme.TEXT_DIM, false);
        String title = it == null ? "не надето" : it.title();
        ctx.drawText(tr, tr.trimToWidth(title, Math.max(12, w - iw - 10)), tx, top + 11,
                it == null ? 0xFF6E6E7A : Theme.TEXT, false);
    }

    // ------------------------------------------------------------------ статус

    private int statusKind(String s) {
        if (s == null) return 0;
        String l = s.toLowerCase(Locale.ROOT);
        if (l.contains("ошибк") || l.contains("не подходит") || l.contains("не куплен") || l.contains("доступна")
                || l.contains("истек") || l.contains("нет связи") || l.contains("не удалось") || l.contains("сессия")
                || l.contains("требуется") || l.contains("неверн") || l.contains("не найден") || l.contains("отмен")) {
            return 2;
        }
        if (l.contains("синхронизирована") || l.contains("обновлён") || l.contains("выполнен") || l.contains("привязан")) {
            return 1;
        }
        return 0;
    }

    private void statusLine(DrawContext ctx, TextRenderer tr, int x, int y, int w,
                            String status, int mx, int my) {
        if (status == null || status.isEmpty()) return;
        int kind = statusKind(status);
        int color = kind == 2 ? 0xFFFF9AA2 : (kind == 1 ? 0xFF8CE3A3 : 0xFFB9D4FF);
        int dot = kind == 2 ? ERR : (kind == 1 ? OK : BLUE);
        ctx.fill(x, y + 2, x + 5, y + 7, dot);
        int maxW = Math.max(20, w - 11);
        String shown = tr.trimToWidth(status, maxW);
        ctx.drawText(tr, shown, x + 11, y, color, false);
        if (tr.getWidth(status) > maxW) {
            MinecraftClient mc = MinecraftClient.getInstance();
            int sw = mc == null ? 0 : mc.getWindow().getScaledWidth();
            Render2D.tooltip(ctx, tr, status, mx, my, sw);
        }
    }

    // ------------------------------------------------------------------ широкий режим

    private void infoWide(PageContext c, int x, int y, int w, int h) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        card(ctx, x, y, w, h);
        int px = x + 14, tw = w - 28, right = x + w - 14;

        // подписка
        int cy = y + 12;
        ctx.drawText(tr, "Подписка", px, cy, Theme.TEXT_DIM, false);
        boolean premium = OclCloud.premiumActive();
        String tier = OclCloud.premiumTierLabel();
        String val = premium ? (tier.isEmpty() ? "Premium" : "Premium · " + tier) : "Free";
        ctx.drawText(tr, val, px, cy + 13, premium ? OK : Theme.TEXT, true);
        String extra;
        if (premium) {
            int dl = daysLeft(OclCloud.premiumUntil());
            extra = "до " + fmtDate(OclCloud.premiumUntil()) + (dl > 0 ? " · " + dl + " дн." : "");
        } else {
            extra = "подписка не активна";
        }
        rightText(ctx, tr, extra, right, cy + 13, Math.max(20, tw - tr.getWidth(val) - 16), Theme.TEXT_DIM);
        ctx.fill(px, cy + 30, right, cy + 31, DIVIDER);

        // Minecraft
        cy += 42;
        ctx.drawText(tr, "Minecraft", px, cy, Theme.TEXT_DIM, false);
        String mcName = OclCloud.mcUsername();
        String mcUuid = OclCloud.mcUuid();
        boolean linked = mcName != null && !mcName.isEmpty();
        String uuidLine = linked ? "UUID " + mcUuid : "не привязан";
        String uuidShown = tr.trimToWidth(uuidLine, Math.max(20, tw - 90));
        ctx.drawText(tr, uuidShown, right - tr.getWidth(uuidShown), cy + 13, Theme.TEXT_DIM, false);
        String mcVal = linked ? mcName : "Не привязан";
        ctx.drawText(tr, tr.trimToWidth(mcVal, Math.max(20, tw - tr.getWidth(uuidShown) - 16)),
                px, cy + 13, linked ? Theme.TEXT : 0xFF8A8A94, true);
        ctx.fill(px, cy + 30, right, cy + 31, DIVIDER);

        // надето
        cy += 42;
        ctx.drawText(tr, "Надето на скине", px, cy, Theme.TEXT_DIM, false);
        int iy = cy + 14;
        int gap = 12;
        int cw = (tw - gap) / 2;
        int ih = Math.max(24, Math.min(38, y + h - 12 - iy));
        equippedCell(ctx, tr, px, iy, cw, ih, "Плащ", Cosmetics.cape(), true);
        equippedCell(ctx, tr, px + cw + gap, iy, cw, ih, "Щит", Cosmetics.shield(), true);
    }

    private void actionsWide(PageContext c, int x, int y, int w, int h, int mx, int my) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        MinecraftClient mc = MinecraftClient.getInstance();
        card(ctx, x, y, w, h);
        int px = x + 12, tw = w - 24;

        ctx.drawText(tr, "Аккаунт", px, y + 12, Theme.TEXT_DIM, false);
        rightText(ctx, tr, "Куплено косметики: " + OclCloud.ownedCount(), x + w - 12, y + 12,
                Math.max(20, tw - 55), Theme.TEXT_DIM);

        List<Btn> btns = List.of(
                new Btn("Обновить профиль", BTN_SECONDARY, this::startRefresh),
                new Btn("Магазин косметики", BTN_ACCENT, () -> OclCloud.openUrl(OclCloud.storeUrl())),
                new Btn("Личный кабинет на сайте", BTN_SECONDARY,
                        () -> OclCloud.openUrl(OclCloud.apiBaseUrl() + "/dashboard.html")),
                new Btn("Выйти из аккаунта", BTN_DANGER, () -> {
                    note = "";
                    flash = "";
                    OclCloud.logout();
                    if (mc != null) mc.setScreen(UiManager.openClientGui());
                }));
        int by = y + 30, bh = 23, gap = 6;
        for (Btn b : btns) {
            button(ctx, tr, px, by, tw, bh, b.label, mx, my, b.style, true, b.action);
            by += bh + gap;
        }

        String status = statusText();
        statusLine(ctx, tr, px, Math.min(y + h - 20, by + 2), tw, status, mx, my);
    }

    // ------------------------------------------------------------------ узкий режим

    private void infoNarrow(PageContext c, int x, int y, int w, int h) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        card(ctx, x, y, w, h);
        int px = x + 12, tw = w - 24, right = x + w - 12;

        boolean premium = OclCloud.premiumActive();
        int cy = y + 9;
        ctx.drawText(tr, "Подписка", px, cy, Theme.TEXT_DIM, false);
        String extra;
        if (premium) {
            int dl = daysLeft(OclCloud.premiumUntil());
            extra = "до " + fmtDate(OclCloud.premiumUntil()) + (dl > 0 ? " · " + dl + " дн." : "");
        } else {
            extra = "не активна";
        }
        rightText(ctx, tr, extra, right, cy, Math.max(20, tw - 60), Theme.TEXT_DIM);
        String tier = OclCloud.premiumTierLabel();
        String val = premium ? (tier.isEmpty() ? "Premium" : "Premium · " + tier) : "Free";
        ctx.drawText(tr, val, px, cy + 12, premium ? OK : Theme.TEXT, true);
        ctx.fill(px, cy + 26, right, cy + 27, DIVIDER);

        cy += 34;
        ctx.drawText(tr, "Minecraft", px, cy, Theme.TEXT_DIM, false);
        String mcName = OclCloud.mcUsername();
        String mcUuid = OclCloud.mcUuid();
        boolean linked = mcName != null && !mcName.isEmpty();
        rightText(ctx, tr, linked ? "UUID " + shortUuid(mcUuid) : "не привязан", right, cy,
                Math.max(20, tw - 70), Theme.TEXT_DIM);
        ctx.drawText(tr, tr.trimToWidth(linked ? mcName : "Не привязан", Math.max(20, tw - 8)),
                px, cy + 12, linked ? Theme.TEXT : 0xFF8A8A94, true);
        ctx.fill(px, cy + 26, right, cy + 27, DIVIDER);

        cy += 34;
        ctx.drawText(tr, "Надето на скине", px, cy, Theme.TEXT_DIM, false);
        rightText(ctx, tr, "куплено: " + OclCloud.ownedCount(), right, cy, Math.max(20, tw - 100), Theme.TEXT_DIM);
        int iy = cy + 14;
        int gap = 10;
        int cw = (tw - gap) / 2;
        int ih = Math.max(20, y + h - 8 - iy);
        equippedCell(ctx, tr, px, iy, cw, ih, "Плащ", Cosmetics.cape(), false);
        equippedCell(ctx, tr, px + cw + gap, iy, cw, ih, "Щит", Cosmetics.shield(), false);
    }

    // ------------------------------------------------------------------ гость

    private void renderGuest(PageContext c, int mx, int my, int x, int y, int w, int h) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        int yCur = y + renderHeader(c, x, y, w, true) + 8;
        int avail = y + h - yCur;
        int cardH = Math.max(70, Math.min(avail - 18, 160));
        card(ctx, x, yCur, w, cardH);
        int px = x + 12, tw = w - 24;
        ctx.drawText(tr, "Вход через сайт OCL", px, yCur + 10, Theme.TEXT, true);
        ctx.drawText(tr, tr.trimToWidth("Нажмите кнопку — откроется страница connect.html.", tw),
                px, yCur + 26, Theme.TEXT_DIM, false);
        ctx.drawText(tr, tr.trimToWidth("Войдите в OCL-ID и подтвердите подключение.", tw),
                px, yCur + 38, Theme.TEXT_DIM, false);

        OclCloud.AuthFlow flow = OclCloud.authFlow();
        boolean activeFlow = flow != null && flow.site;
        int by = yCur + 56;
        if (activeFlow) {
            String code = flow.userCode == null ? "" : flow.userCode;
            Render2D.round(ctx, px, by, tw, 26, 0xFF141419);
            Render2D.outline(ctx, px, by, tw, 26, 0xFF2C2C36);
            ctx.drawText(tr, code, px + (tw - tr.getWidth(code)) / 2, by + 9, Theme.TEXT, true);
            by += 32;
            long left = Math.max(0, (flow.expiresAt - System.currentTimeMillis()) / 1000L);
            ctx.drawText(tr, "Ожидаем подтверждение… (" + left + " с)", px, by, OK, false);
            by += 15;
            int curX = px, bh = 20;
            List<Btn> btns = List.of(
                    new Btn("Открыть сайт", BTN_ACCENT, OclCloud::openAuthUrl),
                    new Btn("Новый код", BTN_SECONDARY, () -> {
                        note = "";
                        OclCloud.cancelSiteAuth();
                        OclCloud.startSiteAuth();
                    }),
                    new Btn("Отменить", BTN_SECONDARY, () -> {
                        note = "";
                        OclCloud.cancelSiteAuth();
                    }));
            for (Btn b : btns) {
                int bw = Math.max(44, tr.getWidth(b.label) + 18);
                if (curX > px && curX + bw > x + w - 12) {
                    curX = px;
                    by += bh + 5;
                }
                button(ctx, tr, curX, by, bw, bh, b.label, mx, my, b.style, false, b.action);
                curX += bw + 6;
            }
        } else {
            int curX = px, bh = 22;
            List<Btn> btns = List.of(
                    new Btn(OclCloud.busy() ? "Создаём код…" : "Войти через сайт", BTN_ACCENT, () -> {
                        note = "";
                        OclCloud.startSiteAuth();
                    }),
                    new Btn("Магазин косметики", BTN_SECONDARY,
                            () -> OclCloud.openUrl(OclCloud.storeUrl())));
            for (Btn b : btns) {
                int bw = Math.max(48, tr.getWidth(b.label) + 20);
                if (curX > px && curX + bw > x + w - 12) {
                    curX = px;
                    by += bh + 5;
                }
                button(ctx, tr, curX, by, bw, bh, b.label, mx, my, b.style, false, b.action);
                curX += bw + 6;
            }
        }
        String status = !note.isEmpty() ? note : OclCloud.status();
        statusLine(ctx, tr, x + 2, yCur + cardH + 6, w - 4, status, mx, my);
    }

    // ------------------------------------------------------------------ страница

    @Override
    public void render(PageContext c, int mx, int my) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        MinecraftClient mc = MinecraftClient.getInstance();
        hits.clear();

        int x = c.x(), y = c.y(), w = c.w(), h = c.h();
        if (!OclCloud.loggedIn()) {
            renderGuest(c, mx, my, x, y, w, h);
            return;
        }

        boolean wide = w >= 500;
        int yCur = y + renderHeader(c, x, y, w, false);
        if (wide) {
            yCur += 8;
            int gapX = 10;
            int leftW = (int) Math.floor((w - gapX) * 0.60);
            int rightW = w - gapX - leftW;
            int cardH = 166;
            infoWide(c, x, yCur, leftW, cardH);
            actionsWide(c, x + leftW + gapX, yCur, rightW, cardH, mx, my);
        } else {
            yCur += 6;
            int infoH = 132;
            infoNarrow(c, x, yCur, w, infoH);
            yCur += infoH + 6;

            String refreshLabel = "Обновить";
            String cabinetLabel = "Кабинет";
            String logoutLabel = "Выйти";
            List<Btn> btns = List.of(
                    new Btn(refreshLabel, BTN_SECONDARY, this::startRefresh),
                    new Btn("Магазин косметики", BTN_ACCENT, () -> OclCloud.openUrl(OclCloud.storeUrl())),
                    new Btn(cabinetLabel, BTN_SECONDARY,
                            () -> OclCloud.openUrl(OclCloud.apiBaseUrl() + "/dashboard.html")),
                    new Btn(logoutLabel, BTN_DANGER, () -> {
                        note = "";
                        flash = "";
                        OclCloud.logout();
                        if (mc != null) mc.setScreen(UiManager.openClientGui());
                    }));
            int curX = x, curY = yCur, bh = 22, gap = 6;
            for (Btn b : btns) {
                int bw = Math.max(42, tr.getWidth(b.label) + 18);
                if (curX > x && curX + bw > x + w) {
                    curX = x;
                    curY += bh + 5;
                }
                button(ctx, tr, curX, curY, bw, bh, b.label, mx, my, b.style, false, b.action);
                curX += bw + gap;
            }
            String status = statusText();
            statusLine(ctx, tr, x + 1, curY + bh + 6, w - 2, status, mx, my);
        }
    }

    @Override
    public boolean mouseClicked(PageContext c, double mx, double my, int button) {
        if (button != 0) return false;
        for (Hit hit : hits) {
            if (hit.in(mx, my)) {
                hit.action().run();
                return true;
            }
        }
        return false;
    }

    @Override
    public void blur() {
        note = "";
        flash = "";
    }
}
