package dev.ocl.client.gui;

import dev.ocl.client.multi.InstanceInfo;
import dev.ocl.client.multi.MultiInstanceManager;
import dev.ocl.client.multi.PrismLauncher;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Общая панель мульти-инстанса: слева список запущенных инстансов с живым предпросмотром,
 * справа большой предпросмотр и действия, ниже — запуск инстанса через PrismLauncher.
 * Используется и полноэкранным меню, и страницей внутри ClickGui.
 */
public final class MultiInstanceView {
    private static final int RED = 0xFFFF7A7A;
    private static final int MUTED = 0xFF6E6E78;
    private static final int ORANGE = 0xFFFFB04C;
    private static final int PANEL = 0xFF0B0B10;

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final List<Hit> hits = new ArrayList<>();
    private List<PrismLauncher.PrismInstance> prismInstances = new ArrayList<>();
    private List<String> accounts = new ArrayList<>();
    private long lastScan;

    private String selectedId;
    private String selectedPendingId;
    private String selectedLaunchId;
    private String selectedAccount;
    private boolean offlineMode;
    private String offlineNick = "";
    private boolean focusOffline;
    private double scroll;
    private int contentHeight;
    private int viewX, viewY, viewW, viewH;

    public MultiInstanceView() {
        MultiInstanceManager.get().refreshNow();
        reloadLaunchLists();
    }

    public void reloadLaunchLists() {
        prismInstances = PrismLauncher.instances();
        accounts = PrismLauncher.msaAccounts();
        lastScan = System.currentTimeMillis();
        if (selectedLaunchId == null || findLaunchInstance(selectedLaunchId) == null) {
            selectedLaunchId = prismInstances.isEmpty() ? null : prismInstances.get(0).id();
        }
        if (selectedAccount == null || !accounts.contains(selectedAccount)) {
            selectedAccount = accounts.isEmpty() ? null : accounts.get(0);
            if (selectedAccount == null) offlineMode = true;
        }
    }

    private PrismLauncher.PrismInstance findLaunchInstance(String id) {
        if (id == null) return null;
        for (PrismLauncher.PrismInstance i : prismInstances) if (id.equals(i.id())) return i;
        return null;
    }

    private void ensureRuntimeSelection() {
        List<InstanceInfo> list = MultiInstanceManager.get().cachedInstances();
        if (selectedId != null) {
            boolean found = false;
            for (InstanceInfo i : list) if (selectedId.equals(i.id)) { found = true; break; }
            if (!found) selectedId = null;
        }
        if (selectedId == null && !list.isEmpty()) selectedId = list.get(0).id;
        if (selectedPendingId != null && MultiInstanceManager.get().findPending(selectedPendingId) == null) {
            selectedPendingId = null;
        }
    }

    // ------------------------------------------------------------ отрисовка

    public void render(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h, int mx, int my) {
        MultiInstanceManager mgr = MultiInstanceManager.get();
        mgr.requestPreviewView();
        mgr.uploadPreviews();
        long now = System.currentTimeMillis();
        if (now - lastScan > 5000) reloadLaunchLists();
        ensureRuntimeSelection();

        viewX = x; viewY = y; viewW = w; viewH = h;
        hits.clear();
        if (w <= 0 || h <= 0) return;
        int maxScroll = Math.max(0, contentHeight - h);
        if (scroll > maxScroll) scroll = maxScroll;
        if (scroll < 0) scroll = 0;

        ctx.enableScissor(x, y, x + w, y + h);
        int cy = y - (int) scroll;

        // ---- запущенные и запускающиеся инстансы: список слева, детали справа ----
        List<InstanceInfo> list = mgr.cachedInstances();
        List<MultiInstanceManager.PendingLaunch> pending = mgr.pendingLaunches();
        int leftW = Math.max(118, Math.min(210, (int) (w * 0.42)));
        int gap = 8;
        int rightW = Math.max(90, w - leftW - gap);
        int rx = x + leftW + gap;

        int bodyTop = cy;
        int ly = bodyTop;
        int listPreviewW = leftW - 8;
        int listPreviewH = Math.max(46, Math.min(92, (int) Math.round(listPreviewW * 9 / 16.0)));
        int cardH = listPreviewH + 30;

        if (list.isEmpty() && pending.isEmpty()) {
            int emptyH = 64;
            Render2D.round(ctx, x, ly, leftW, emptyH, Theme.CARD);
            String l1 = "Нет других", l2 = "запущенных", l3 = "инстансов OCL";
            ctx.drawText(tr, l1, x + (leftW - tr.getWidth(l1)) / 2, ly + 14, MUTED, false);
            ctx.drawText(tr, l2, x + (leftW - tr.getWidth(l2)) / 2, ly + 26, MUTED, false);
            ctx.drawText(tr, l3, x + (leftW - tr.getWidth(l3)) / 2, ly + 38, MUTED, false);
            ly += emptyH + 4;
        } else {
            for (MultiInstanceManager.PendingLaunch p : pending) {
                final String pid = p.id;
                boolean sel = pid.equals(selectedPendingId);
                boolean hov = inView(mx, my) && mx >= x && mx < x + leftW && my >= ly && my < ly + cardH;
                Render2D.round(ctx, x, ly, leftW, cardH, sel ? Theme.CARD_HI : hov ? Theme.CARD_HI : Theme.CARD);
                if (sel) Render2D.outline(ctx, x, ly, leftW, cardH, ORANGE);
                drawPendingPreview(ctx, tr, x + 4, ly + 4, listPreviewW, listPreviewH, p, false, now);
                String badge = p.connectionFailed ? "нет связи" : p.processSeen ? "загрузка" : "запуск";
                int badgeCol = p.connectionFailed ? RED : ORANGE;
                int bw = tr.getWidth(badge) + 6;
                int bx = x + leftW - 6 - bw, by = ly + 7;
                Render2D.round(ctx, bx, by, bw, 11, 0xD0101018);
                ctx.drawText(tr, badge, bx + 3, by + 2, badgeCol, false);
                ctx.drawText(tr, tr.trimToWidth(p.label, leftW - 8), x + 4, ly + listPreviewH + 6, Theme.TEXT, true);
                String sub = (p.account == null || p.account.isEmpty() ? "" : p.account + " · ")
                        + p.stageText() + " · " + p.elapsedSec(now) + " с";
                ctx.drawText(tr, tr.trimToWidth(sub, leftW - 8), x + 4, ly + listPreviewH + 16, Theme.TEXT_DIM, false);
                addHit(x, ly, leftW, cardH, () -> {
                    selectedPendingId = pid;
                    selectedId = null;
                });
                ly += cardH + 4;
            }
            for (InstanceInfo info : list) {
                final String id = info.id;
                boolean sel = id.equals(selectedId) && selectedPendingId == null;
                boolean hov = inView(mx, my) && mx >= x && mx < x + leftW && my >= ly && my < ly + cardH;
                Render2D.round(ctx, x, ly, leftW, cardH, sel ? Theme.CARD_HI : hov ? Theme.CARD_HI : Theme.CARD);
                if (sel) Render2D.outline(ctx, x, ly, leftW, cardH, Theme.ACCENT);
                drawPreviewBox(ctx, tr, x + 4, ly + 4, listPreviewW, listPreviewH, id, false);
                String badge = badgeFor(mgr, info);
                if (badge != null) {
                    int bw = tr.getWidth(badge) + 6;
                    int bx = x + leftW - 6 - bw, by = ly + 7;
                    Render2D.round(ctx, bx, by, bw, 11, 0xD0101018);
                    ctx.drawText(tr, badge, bx + 3, by + 2, badgeColor(mgr, info), false);
                }
                ctx.drawText(tr, tr.trimToWidth(info.label(), leftW - 8), x + 4, ly + listPreviewH + 6, Theme.TEXT, true);
                String acc = info.account == null ? "" : info.account;
                String sub = acc + (info.inWorld ? " · в мире" : " · в меню");
                ctx.drawText(tr, tr.trimToWidth(sub, leftW - 8), x + 4, ly + listPreviewH + 16, Theme.TEXT_DIM, false);
                addHit(x, ly, leftW, cardH, () -> {
                    selectedId = id;
                    selectedPendingId = null;
                });
                ly += cardH + 4;
            }
        }

        // ---- выбранный инстанс справа ----
        MultiInstanceManager.PendingLaunch selPending = selectedPendingId == null ? null : mgr.findPending(selectedPendingId);
        InstanceInfo selInfo = selPending == null ? mgr.findInstance(selectedId) : null;
        int ry = bodyTop;
        int boxH = Math.max(84, Math.min(180, (int) Math.round(rightW * 9 / 16.0)));
        int rightEnd;
        if (selPending != null) {
            final MultiInstanceManager.PendingLaunch targetPending = selPending;
            ctx.drawText(tr, tr.trimToWidth(selPending.label, rightW), rx, ry, Theme.TEXT, true);
            String acc = selPending.account == null || selPending.account.isEmpty() ? "" : selPending.account + " · ";
            String accLine = acc + selPending.stageText() + " · " + selPending.elapsedSec(now) + " с";
            ctx.drawText(tr, tr.trimToWidth(accLine, rightW), rx, ry + 11, ORANGE, false);
            drawPendingPreview(ctx, tr, rx, ry + 24, rightW, boxH, selPending, true, now);
            int by = ry + 24 + boxH + 5;
            drawButton(ctx, tr, mx, my, rx, by, rightW, 20,
                    selPending.connectionFailed ? "Нет подключения" : "Ожидание подключения…",
                    false, true, null);
            by += 24;
            drawButton(ctx, tr, mx, my, rx, by, rightW, 20, "Убрать из списка", false, false, () -> {
                mgr.dismissPending(targetPending.id);
                selectedPendingId = null;
            });
            by += 24;
            String hint;
            if (selPending.connectionFailed) {
                hint = "Minecraft запущен, но OCL Client в этом инстансе не зарегистрировался. Скорее всего, установлена старая версия OCL Client — обнови jar в папке mods этого инстанса. После закрытия игры запись исчезнет автоматически.";
            } else if (selPending.processSeen) {
                hint = "Minecraft запущен и загружается. Инстанс появится в списке, когда OCL Client зарегистрируется.";
            } else {
                hint = "PrismLauncher запускает Minecraft. Первый запуск может занять время — статус обновляется автоматически.";
            }
            rightEnd = drawWrapped(ctx, tr, hint, rx, by, rightW, selPending.connectionFailed ? RED : MUTED, 10);
        } else if (selInfo != null) {
            final InstanceInfo target = selInfo;
            ctx.drawText(tr, tr.trimToWidth(selInfo.label(), rightW), rx, ry, Theme.TEXT, true);
            String accLine = (selInfo.account == null ? "" : selInfo.account) + " · " + (selInfo.inWorld ? "в мире" : "в меню");
            ctx.drawText(tr, tr.trimToWidth(accLine, rightW), rx, ry + 11, Theme.TEXT_DIM, false);
            drawPreviewBox(ctx, tr, rx, ry + 24, rightW, boxH, selInfo.id, true);
            int by = ry + 24 + boxH + 5;
            boolean isCtrl = selInfo.id.equals(mgr.controllingId());
            boolean pendingCtrl = selInfo.id.equals(mgr.pendingControlId());
            boolean busyByOther = !isCtrl && selInfo.controlledBy != null && !selInfo.controlledBy.isEmpty()
                    && !selInfo.controlledBy.equals(mgr.selfId());
            String ctrlLabel;
            if (isCtrl) ctrlLabel = "Остановить управление";
            else if (pendingCtrl) ctrlLabel = "Подключение...";
            else if (busyByOther) ctrlLabel = "Управление занято";
            else ctrlLabel = "Перехватить управление";
            boolean accent = !isCtrl && !pendingCtrl && !busyByOther;
            drawButton(ctx, tr, mx, my, rx, by, rightW, 20, ctrlLabel, accent, pendingCtrl || busyByOther, () -> {
                if (isCtrl) mgr.stopControl("Управление остановлено");
                else mgr.requestControl(target.id);
            });
            by += 24;
            boolean canDisc = selInfo.inWorld;
            drawButton(ctx, tr, mx, my, rx, by, rightW, 20, "Выйти из сервера", false, !canDisc,
                    () -> mgr.disconnectTarget(target.id));
            by += 20;
            rightEnd = by;
        } else {
            ctx.drawText(tr, "Инстанс не выбран", rx, ry, Theme.TEXT, true);
            drawPreviewBox(ctx, tr, rx, ry + 24, rightW, boxH, null, true);
            String tip = "Выбери запущенный инстанс слева";
            ctx.drawText(tr, tr.trimToWidth(tip, rightW), rx, ry + 24 + boxH + 8, MUTED, false);
            rightEnd = ry + 24 + boxH + 22;
        }

        cy = Math.max(ly, rightEnd) + 10;

        // ---- запуск через PrismLauncher ----
        ctx.drawText(tr, "Запуск инстанса", x, cy, Theme.TEXT, true);
        int refreshW = 82;
        drawButton(ctx, tr, mx, my, x + w - refreshW, cy - 3, refreshW, 15, "Обновить", false, false, this::reloadLaunchLists);
        cy += 13;
        cy = drawWrapped(ctx, tr, "Инстансы PrismLauncher, в которых установлен OCL Client:", x, cy, w, Theme.TEXT_DIM, 10);
        cy += 3;

        if (prismInstances.isEmpty()) {
            cy = drawWrapped(ctx, tr, "Не найдено инстансов Prism с установленным OCL Client (нужен ocl-client-*.jar в папке mods).",
                    x, cy, w, RED, 10);
            cy += 4;
        } else {
            for (PrismLauncher.PrismInstance inst : prismInstances) {
                boolean sel = inst.id().equals(selectedLaunchId);
                boolean hov = inView(mx, my) && mx >= x && mx < x + w && my >= cy && my < cy + 18;
                Render2D.round(ctx, x, cy, w, 18, sel || hov ? Theme.CARD_HI : Theme.CARD);
                ctx.fill(x + 6, cy + 5, x + 14, cy + 13, sel ? Theme.ACCENT : Theme.OFF);
                if (sel) ctx.fill(x + 8, cy + 7, x + 12, cy + 11, Theme.TEXT);
                ctx.drawText(tr, tr.trimToWidth(inst.label(), w - 28), x + 20, cy + 5, Theme.TEXT, false);
                MultiInstanceManager.PendingLaunch lp = mgr.findPendingByDir(inst.dir());
                if (lp != null) {
                    String st = lp.connectionFailed ? "нет связи" : lp.processSeen ? "загрузка…" : "запуск…";
                    ctx.drawText(tr, st, x + w - 6 - tr.getWidth(st), cy + 5, lp.connectionFailed ? RED : ORANGE, false);
                }
                addHit(x, cy, w, 18, () -> selectedLaunchId = inst.id());
                cy += 21;
            }
            cy += 3;
        }

        ctx.drawText(tr, "Аккаунт", x, cy, Theme.TEXT, true);
        cy += 12;
        for (String acc : accounts) {
            boolean sel = !offlineMode && acc.equals(selectedAccount);
            boolean hov = inView(mx, my) && mx >= x && mx < x + w && my >= cy && my < cy + 18;
            Render2D.round(ctx, x, cy, w, 18, sel || hov ? Theme.CARD_HI : Theme.CARD);
            ctx.fill(x + 6, cy + 5, x + 14, cy + 13, sel ? Theme.ACCENT : Theme.OFF);
            if (sel) ctx.fill(x + 8, cy + 7, x + 12, cy + 11, Theme.TEXT);
            ctx.drawText(tr, tr.trimToWidth("MSA · " + acc, w - 28), x + 20, cy + 5, Theme.TEXT, false);
            addHit(x, cy, w, 18, () -> {
                selectedAccount = acc;
                offlineMode = false;
                focusOffline = false;
            });
            cy += 21;
        }

        // поле офлайн-ника
        int fieldH = 22;
        boolean hovField = inView(mx, my) && mx >= x && mx < x + w && my >= cy && my < cy + fieldH;
        Render2D.round(ctx, x, cy, w, fieldH, focusOffline || hovField ? Theme.CARD_HI : Theme.CARD);
        if (focusOffline) Render2D.outline(ctx, x, cy, w, fieldH, Theme.ACCENT);
        ctx.fill(x + 6, cy + 7, x + 14, cy + 15, offlineMode ? Theme.ACCENT : Theme.OFF);
        if (offlineMode) ctx.fill(x + 8, cy + 9, x + 12, cy + 13, Theme.TEXT);
        boolean blink = (System.currentTimeMillis() / 500) % 2 == 0;
        String cursor = focusOffline && blink ? "_" : "";
        String shown;
        int col;
        if (offlineNick.isEmpty() && !focusOffline) {
            shown = "Офлайн-ник (нажми, чтобы ввести)";
            col = MUTED;
        } else {
            shown = "Офлайн-ник: " + offlineNick + cursor;
            col = Theme.TEXT;
        }
        ctx.drawText(tr, tr.trimToWidth(shown, w - 28), x + 20, cy + 7, col, false);
        addHit(x, cy, w, fieldH, () -> {
            offlineMode = true;
            focusOffline = true;
        });
        cy += fieldH + 4;

        final PrismLauncher.PrismInstance launchInst = findLaunchInstance(selectedLaunchId);
        MultiInstanceManager.PendingLaunch launchPending = launchInst == null ? null : mgr.findPendingByDir(launchInst.dir());
        boolean launching = launchPending != null;
        boolean ready = launchInst != null && !launching && (offlineMode ? !offlineNick.trim().isEmpty()
                : (selectedAccount != null && !selectedAccount.isBlank()));
        String launchLabel;
        if (!launching) launchLabel = "Запустить";
        else if (launchPending.connectionFailed) launchLabel = "Запущен, нет связи";
        else if (launchPending.processSeen) launchLabel = "Minecraft загружается…";
        else launchLabel = "Запускается…";
        drawButton(ctx, tr, mx, my, x, cy, w, 24, launchLabel, true, !ready, () -> {
            if (launchInst == null) {
                Toasts.push("Выбери инстанс PrismLauncher");
                return;
            }
            focusOffline = false;
            PrismLauncher.LaunchResult res = offlineMode
                    ? mgr.launchInstance(launchInst, null, offlineNick)
                    : mgr.launchInstance(launchInst, selectedAccount, null);
            Toasts.push(res.message());
            if (res.ok()) {
                MultiInstanceManager.PendingLaunch p = mgr.findPendingByDir(launchInst.dir());
                if (p != null) {
                    selectedPendingId = p.id;
                    selectedId = null;
                }
            }
        });
        cy += 24 + 4;
        cy = drawWrapped(ctx, tr, "Аккаунт выбирается до запуска; запуск идёт через PrismLauncher CLI. Запуск Minecraft занимает время — инстанс сразу появляется в списке слева со статусом загрузки.",
                x, cy, w, MUTED, 10);
        cy += 2;
        for (MultiInstanceManager.PendingLaunch p : pending) {
            String line = "Запускается: " + p.label + (p.account == null || p.account.isEmpty() ? "" : " · " + p.account)
                    + " · " + p.stageText() + " · " + p.elapsedSec(now) + " с";
            cy = drawWrapped(ctx, tr, line, x, cy, w, ORANGE, 10);
        }
        cy += 2;

        ctx.disableScissor();
        contentHeight = (cy - y) + (int) scroll + 2;
    }

    private String badgeFor(MultiInstanceManager mgr, InstanceInfo info) {
        if (info.id.equals(mgr.controllingId())) return "управляешь";
        if (info.controlledBy != null && !info.controlledBy.isEmpty() && !info.controlledBy.equals(mgr.selfId())) {
            String n = info.controlledByName;
            return n == null || n.isBlank() ? "занят" : n;
        }
        return null;
    }

    private int badgeColor(MultiInstanceManager mgr, InstanceInfo info) {
        if (info.id.equals(mgr.controllingId())) return Theme.ACCENT;
        return ORANGE;
    }

    private void drawPreviewBox(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h, String id, boolean large) {
        Render2D.round(ctx, x, y, w, h, PANEL);
        MultiInstanceManager.PreviewTexture tex = id == null ? null : MultiInstanceManager.get().previewTexture(id);
        if (tex != null && tex.width() > 0 && tex.height() > 0) {
            float scale = Math.min(w / (float) tex.width(), h / (float) tex.height());
            int dw = Math.max(1, Math.round(tex.width() * scale));
            int dh = Math.max(1, Math.round(tex.height() * scale));
            int dx = x + (w - dw) / 2, dy = y + (h - dh) / 2;
            Compat.tex(ctx, tex.id(), dx, dy, 0f, 0f, dw, dh, tex.width(), tex.height());
        } else {
            String t = id == null ? "Нет выбранного инстанса" : "Нет сигнала предпросмотра";
            if (!large) t = "Нет кадра";
            ctx.drawText(tr, tr.trimToWidth(t, w - 4), x + (w - tr.getWidth(tr.trimToWidth(t, w - 4))) / 2, y + (h - 8) / 2, MUTED, false);
        }
    }

    private void drawPendingPreview(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h, MultiInstanceManager.PendingLaunch p, boolean large, long now) {
        Render2D.round(ctx, x, y, w, h, PANEL);
        int dots = 1 + (int) ((now / 400) % 3);
        String t;
        int color;
        boolean animate;
        if (p != null && p.connectionFailed) {
            t = large ? "Minecraft запущен, но OCL Client не подключился" : "Нет связи";
            color = RED;
            animate = false;
        } else if (p != null && p.processSeen) {
            t = (large ? "Minecraft загружается" : "Загрузка") + ".".repeat(dots);
            color = ORANGE;
            animate = true;
        } else {
            t = (large ? "Minecraft запускается" : "Запуск") + ".".repeat(dots);
            color = ORANGE;
            animate = true;
        }
        String shown = tr.trimToWidth(t, w - 4);
        int tx = x + Math.max(2, (w - tr.getWidth(shown)) / 2);
        int ty = y + (h - 8) / 2 - (animate && h >= 50 ? 6 : 0);
        ctx.drawText(tr, shown, tx, ty, color, false);
        if (animate && h >= 46 && w >= 80) {
            int barW = Math.max(40, Math.min(w - 24, 180));
            int bx = x + (w - barW) / 2;
            int by = ty + 14;
            ctx.fill(bx, by, bx + barW, by + 3, Theme.OFF);
            int seg = Math.max(18, barW / 3);
            int range = barW - seg;
            int pos = range <= 0 ? 0 : (int) ((now / 12) % (range * 2));
            if (pos > range) pos = range * 2 - pos;
            ctx.fill(bx + pos, by, bx + pos + seg, by + 3, ORANGE);
        }
    }

    private void drawButton(DrawContext ctx, TextRenderer tr, int mx, int my, int x, int y, int w, int h,
                            String label, boolean accent, boolean disabled, Runnable action) {
        boolean hov = !disabled && inView(mx, my) && mx >= x && mx < x + w && my >= y && my < y + h;
        int bg;
        if (disabled) bg = 0xFF24242B;
        else if (accent) bg = hov ? 0xFF6AA2FF : Theme.ACCENT;
        else bg = hov ? Theme.CARD_HI : Theme.CARD;
        Render2D.round(ctx, x, y, w, h, bg);
        int col = disabled ? MUTED : Theme.TEXT;
        String t = tr.trimToWidth(label, w - 6);
        ctx.drawText(tr, t, x + (w - tr.getWidth(t)) / 2, y + (h - 8) / 2, col, false);
        if (!disabled && action != null) addHit(x, y, w, h, action);
    }

    private void addHit(int x, int y, int w, int h, Runnable action) {
        if (y + h < viewY || y > viewY + viewH) return;
        hits.add(new Hit(x, y, w, h, action));
    }

    private boolean inView(double mx, double my) {
        return mx >= viewX && mx < viewX + viewW && my >= viewY && my < viewY + viewH;
    }

    private int drawWrapped(DrawContext ctx, TextRenderer tr, String text, int x, int y, int maxW, int color, int lineH) {
        for (String line : wrapLines(tr, text, maxW)) {
            ctx.drawText(tr, line, x, y, color, false);
            y += lineH;
        }
        return y;
    }

    private static List<String> wrapLines(TextRenderer tr, String text, int maxW) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isEmpty() || maxW <= 0) return out;
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (word.isEmpty()) continue;
            String cand = line.length() == 0 ? word : line + " " + word;
            if (line.length() > 0 && tr.getWidth(cand) > maxW) {
                out.add(tr.trimToWidth(line.toString(), maxW));
                line.setLength(0);
                line.append(word);
            } else {
                if (line.length() > 0) line.append(' ');
                line.append(word);
            }
        }
        if (line.length() > 0) out.add(tr.trimToWidth(line.toString(), maxW));
        return out;
    }

    // ------------------------------------------------------------ ввод

    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return false;
        if (!inView(mx, my)) return false;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (h.in(mx, my)) {
                h.action().run();
                return true;
            }
        }
        if (focusOffline) {
            focusOffline = false;
            return true;
        }
        return false;
    }

    public boolean scrolled(double amount) {
        int max = Math.max(0, contentHeight - viewH);
        if (max <= 0) return false;
        scroll = Math.max(0, Math.min(max, scroll - amount * 28));
        return true;
    }

    public boolean keyPressed(int key, int scan, int mods) {
        if (!focusOffline) return false;
        if (key == GLFW.GLFW_KEY_BACKSPACE) {
            if (!offlineNick.isEmpty()) offlineNick = offlineNick.substring(0, offlineNick.length() - 1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            focusOffline = false;
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            focusOffline = false;
            return true;
        }
        if (key == GLFW.GLFW_KEY_V && (mods & GLFW.GLFW_MOD_CONTROL) != 0) {
            pasteNick();
            return true;
        }
        if (key == GLFW.GLFW_KEY_U && (mods & GLFW.GLFW_MOD_CONTROL) != 0) {
            offlineNick = "";
            return true;
        }
        return true;
    }

    public boolean charTyped(char chr, int mods) {
        if (!focusOffline) return false;
        if ((chr >= 'a' && chr <= 'z') || (chr >= 'A' && chr <= 'Z') || (chr >= '0' && chr <= '9') || chr == '_') {
            if (offlineNick.length() < 16) offlineNick += chr;
            offlineMode = true;
            return true;
        }
        return false;
    }

    private void pasteNick() {
        try {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc == null || mc.keyboard == null) return;
            String clip = mc.keyboard.getClipboard();
            if (clip == null) return;
            StringBuilder sb = new StringBuilder(offlineNick);
            for (int i = 0; i < clip.length() && sb.length() < 16; i++) {
                char ch = clip.charAt(i);
                if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9') || ch == '_') {
                    sb.append(ch);
                }
            }
            offlineNick = sb.toString();
            offlineMode = true;
        } catch (Throwable ignored) {}
    }

    public void blur() {
        focusOffline = false;
    }
}
