package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.cloud.OclCloud;
import dev.ocl.client.cosmetics.Cosmetics;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.menu.MenuBackground;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;

/** Аккаунт OCL: вход через Telegram-бота, подписка, привязка Minecraft и синхронизация косметики. */
public final class AccountPage extends MenuModel.Page {
    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final List<Hit> hits = new ArrayList<>();
    private String note = "";

    private void button(PageContext c, int x, int y, int w, int h, String label, int mx, int my, boolean accent, Runnable action) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        int bg = accent ? (hov ? 0xFF5C9BFF : Theme.ACCENT) : (hov ? Theme.ACCENT : Theme.CARD_HI);
        Render2D.round(ctx, x, y, w, h, bg);
        ctx.drawText(tr, label, x + (w - tr.getWidth(label)) / 2, y + (h - 8) / 2, Theme.TEXT, false);
        hits.add(new Hit(x, y, w, h, action));
    }

    private static String fmtDate(String iso) {
        if (iso == null || iso.length() < 10) return "—";
        return iso.substring(0, 10);
    }

    @Override
    public void render(PageContext c, int mx, int my) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        MinecraftClient mc = MinecraftClient.getInstance();
        hits.clear();

        int x = c.x(), y = c.y(), w = c.w(), h = c.h();
        String nick = mc.getSession() == null ? "—" : mc.getSession().getUsername();

        // ---------- шапка ----------
        Render2D.round(ctx, x, y, w, 54, MenuBackground.panel(Theme.CARD));
        ctx.fill(x, y, x + 2, y + 54, Theme.ACCENT);
        ctx.drawText(tr, "OCL АККАУНТ", x + 12, y + 8, Theme.TEXT_DIM, false);
        if (OclCloud.loggedIn()) {
            String title = OclCloud.username();
            ctx.drawText(tr, tr.trimToWidth(title, w - 150), x + 12, y + 21, Theme.TEXT, true);
            String tg = OclCloud.telegramUsername();
            String sub = tg == null || tg.isEmpty() ? "Telegram" : "@" + tg;
            if (OclCloud.isAdmin()) sub += " • админ";
            ctx.drawText(tr, tr.trimToWidth(sub, w - 150), x + 12, y + 36, Theme.TEXT_DIM, false);
            String badge = OclCloud.premiumActive()
                    ? (OclCloud.premiumTierLabel().isEmpty() ? "PREMIUM" : "PREMIUM " + OclCloud.premiumTierLabel())
                    : "FREE";
            int bw = tr.getWidth(badge) + 12;
            int bx = x + w - bw - 10, by = y + 12;
            Render2D.round(ctx, bx, by, bw, 14, OclCloud.premiumActive() ? 0xFF2D6A4F : Theme.OFF);
            ctx.drawText(tr, badge, bx + 6, by + 3, Theme.TEXT, false);
        } else {
            ctx.drawText(tr, "Вы не вошли", x + 12, y + 21, Theme.TEXT, true);
            ctx.drawText(tr, tr.trimToWidth("Игрок: " + nick, w - 24), x + 12, y + 36, Theme.TEXT_DIM, false);
        }
        y += 62;

        int bottom = c.y() + h;
        if (!OclCloud.loggedIn()) {
            // ---------- вход ----------
            Render2D.round(ctx, x, y, w, 78, MenuBackground.panel(Theme.CARD));
            ctx.drawText(tr, "Вход через Telegram", x + 12, y + 9, Theme.TEXT, true);
            ctx.drawText(tr, tr.trimToWidth("1. Нажмите кнопку — откроется бот в приложении Telegram.", w - 24), x + 12, y + 24, Theme.TEXT_DIM, false);
            ctx.drawText(tr, tr.trimToWidth("2. Нажмите Start. Без VPN можно вставить команду вручную.", w - 24), x + 12, y + 37, Theme.TEXT_DIM, false);
            ctx.drawText(tr, tr.trimToWidth("3. Вход подтвердится здесь автоматически (10 минут).", w - 24), x + 12, y + 50, Theme.TEXT_DIM, false);
            y += 86;

            OclCloud.AuthFlow flow = OclCloud.authFlow();
            if (flow != null) {
                long left = Math.max(0, (flow.expiresAt - System.currentTimeMillis()) / 1000L);
                ctx.drawText(tr, "Ожидаем подтверждение в Telegram… (" + left + " с)", x + 2, y, 0xFF7CE38B, false);
                y += 12;
                String cmd = tr.trimToWidth(flow.loginCommand, w - 8);
                Render2D.round(ctx, x, y, w, 18, MenuBackground.panel(Theme.CARD));
                ctx.drawText(tr, cmd, x + 6, y + 5, Theme.TEXT, false);
                y += 24;
                button(c, x, y, 116, 20, "Открыть Telegram", mx, my, true, OclCloud::openAuthUrl);
                button(c, x + 122, y, 128, 20, "Копировать команду", mx, my, false, () -> {
                    mc.keyboard.setClipboard(flow.loginCommand);
                    note = "Команда скопирована — отправьте её боту в Telegram";
                });
                button(c, x + 256, y, 76, 20, "Отменить", mx, my, false, () -> {
                    note = "";
                    OclCloud.cancelTelegramAuth();
                });
                y += 28;
            } else {
                button(c, x, y, 170, 22, OclCloud.busy() ? "Создаём ссылку…" : "Войти через Telegram", mx, my, true, () -> {
                    note = "";
                    OclCloud.startTelegramAuth();
                });
                button(c, x + 178, y, 150, 22, "Магазин косметики", mx, my, false,
                        () -> OclCloud.openUrl(OclCloud.storeUrl()));
                y += 30;
            }
        } else {
            // ---------- профиль ----------
            int cardH = 86;
            Render2D.round(ctx, x, y, w, cardH, MenuBackground.panel(Theme.CARD));
            int ty = y + 9;
            String premium;
            if (OclCloud.premiumActive()) {
                String tier = OclCloud.premiumTierLabel();
                premium = (tier.isEmpty() ? "OCL Premium" : "OCL Premium · " + tier)
                        + " активен до " + fmtDate(OclCloud.premiumUntil());
            } else {
                premium = "Подписка: бесплатная";
            }
            ctx.drawText(tr, tr.trimToWidth(premium, w - 24), x + 12, ty, OclCloud.premiumActive() ? 0xFF7CE38B : Theme.TEXT_DIM, false);
            ty += 14;
            ctx.drawText(tr, "Куплено косметики: " + OclCloud.ownedCount(), x + 12, ty, Theme.TEXT_DIM, false);
            ty += 14;
            String mcProfile = OclCloud.mcUsername() == null || OclCloud.mcUsername().isEmpty()
                    ? "Minecraft: не привязан (зайдите в мир — привяжется сам)"
                    : "Minecraft: " + OclCloud.mcUsername() + " (" + OclCloud.mcUuid() + ")";
            ctx.drawText(tr, tr.trimToWidth(mcProfile, w - 24), x + 12, ty, Theme.TEXT_DIM, false);
            ty += 14;
            Cosmetics.Item ce = Cosmetics.cape(), ba = Cosmetics.bandana(), sh = Cosmetics.shield();
            String equipped = "Надето: плащ — " + (ce == null ? "—" : ce.title())
                    + ", бандана — " + (ba == null ? "—" : ba.title())
                    + ", щит — " + (sh == null ? "—" : sh.title());
            ctx.drawText(tr, tr.trimToWidth(equipped, w - 24), x + 12, ty, Theme.TEXT_DIM, false);
            y += cardH + 8;

            button(c, x, y, 90, 22, "Обновить", mx, my, false, () -> {
                note = "Обновляем профиль…";
                OclCloud.refreshMeAsync(true);
            });
            button(c, x + 98, y, 150, 22, "Магазин косметики", mx, my, true,
                    () -> OclCloud.openUrl(OclCloud.storeUrl()));
            button(c, x + 256, y, 80, 22, "Выйти", mx, my, false, () -> {
                note = "";
                OclCloud.logout();
            });
            y += 30;
            ctx.drawText(tr, tr.trimToWidth("Косметика из магазина появится в разделе «Косметика».", w - 4), x + 2, y, Theme.TEXT_DIM, false);
            y += 12;
            ctx.drawText(tr, tr.trimToWidth("Другие игроки с OCL-Client видят надетое в мире автоматически.", w - 4), x + 2, y, Theme.TEXT_DIM, false);
            y += 16;
        }

        String status = note.isEmpty() ? OclCloud.status() : note;
        if (status != null && !status.isEmpty()) {
            int sy = Math.min(y + 4, bottom - 14);
            int col = status.startsWith("Нет связи") || status.contains("ошибк") || status.startsWith("Сессия") || status.startsWith("Этот Minecraft")
                    ? 0xFFFF8A8A : Theme.ACCENT;
            ctx.drawText(tr, tr.trimToWidth(status, w - 4), x + 2, sy, col, false);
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
    }
}
