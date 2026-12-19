package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.cloud.CloudSync;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.menu.Icons;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.gui.menu.SmoothScroll;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/**
 * Облако: сохранение и загрузка данных клиента через приватный репозиторий GitHub.
 * В репозитории создаётся папка OCL-Clients/ с подпапками для ресурспаков, конфигов,
 * шейдеров, серверов, одиночных миров и аккаунтов.
 * Две кнопки сверху: «Гайд» (пошаговая инструкция со ссылками) и «Настройки» (репозиторий, ветка, токен).
 */
public final class CloudPage extends MenuModel.Page {
    private enum Field { REPO, BRANCH, TOKEN }

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private record GuideLink(String label, Runnable action) {}

    private static final int MODE_MAIN = 0;
    private static final int MODE_GUIDE = 1;
    private static final int MODE_SETTINGS = 2;

    private static final int GREEN = 0xFF6FD98A;
    private static final int RED = 0xFFFF7A7A;
    private static final int MUTED = 0xFF6E6E78;

    private final List<Hit> hits = new ArrayList<>();
    private String repoText = CloudSync.repo();
    private String branchText = CloudSync.branch();
    private String tokenText = CloudSync.token();
    private Field focus;
    private int mode = MODE_MAIN;
    private final SmoothScroll scroll = new SmoothScroll();
    private int contentHeight;
    private int viewX, viewY, viewW, viewH;

    @Override
    public void render(PageContext c, int mx, int my) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        viewX = c.x();
        viewY = c.y();
        viewW = c.w();
        viewH = c.h();
        int maxScroll = Math.max(0, contentHeight - viewH);
        int offset = (int) scroll.update(maxScroll);
        hits.clear();

        int x = viewX;
        int w = viewW;
        int y = viewY - offset;
        ctx.enableScissor(viewX, viewY, viewX + viewW, viewY + viewH);

        if (mode == MODE_GUIDE) {
            y = renderGuide(ctx, tr, x, y, w, mx, my);
        } else if (mode == MODE_SETTINGS) {
            y = renderSettings(ctx, tr, x, y, w, mx, my);
        } else {
            y = renderMain(ctx, tr, x, y, w, mx, my);
        }

        ctx.disableScissor();
        contentHeight = (y - viewY) + offset + 2;

        // тонкая полоса прокрутки справа, когда содержимое не помещается
        int max = Math.max(0, contentHeight - viewH);
        if (max > 0) {
            int trackY = viewY + 2, trackH = viewH - 4;
            int thumbH = Math.max(14, (int) (trackH * (double) viewH / contentHeight));
            int thumbY = trackY + (int) ((trackH - thumbH) * scroll.fraction());
            ctx.fill(viewX + viewW - 3, trackY, viewX + viewW - 1, trackY + trackH, 0x22FFFFFF);
            ctx.fill(viewX + viewW - 3, thumbY, viewX + viewW - 1, thumbY + thumbH, 0x66FFFFFF);
        }
    }

    // ---------------------------------------------------------------- главная

    private int renderMain(DrawContext ctx, TextRenderer tr, int x, int y, int w, int mx, int my) {
        y = drawWrapped(ctx, tr, "Синхронизация с GitHub: сохраняются только новые и изменённые файлы (большие — частями) в "
                + CloudSync.REPO_FOLDER + "/ (внутри папки по разделам).",
                x, y, w, Theme.TEXT_DIM, 10);
        y += 6;

        int gap = 6;
        int guideW = iconButtonWidth(tr, "Гайд", 20);
        int settingsW = iconButtonWidth(tr, "Настройки", 20);
        int bx = x + w - guideW - gap - settingsW;
        iconButton(ctx, tr, mx, my, bx, y, 20, "Гайд", "cloud_guide", false, false, () -> switchMode(MODE_GUIDE));
        iconButton(ctx, tr, mx, my, bx + guideW + gap, y, 20, "Настройки", "cloud_settings", false, false,
                () -> switchMode(MODE_SETTINGS));
        y += 28;

        boolean busy = CloudSync.isRunning();
        int checkW = Math.min(94, w / 4);
        int saveW = (w - checkW - gap * 2) / 2;
        int loadW = w - checkW - gap * 2 - saveW;
        drawButton(ctx, tr, mx, my, x, y, checkW, 20, "Проверить", false, busy, () -> {
            commitFields();
            CloudSync.startCheck();
        });
        drawButton(ctx, tr, mx, my, x + checkW + gap, y, saveW, 20, "Сохранить в облако", true, busy, () -> {
            commitFields();
            CloudSync.startUpload();
        });
        drawButton(ctx, tr, mx, my, x + checkW + gap * 2 + saveW, y, loadW, 20, "Загрузить из облака", false, busy, () -> {
            commitFields();
            CloudSync.startDownload();
        });
        y += 28;

        CloudSync.Progress p = CloudSync.progress();
        if (p.running()) {
            int panelH = 41;
            Render2D.round(ctx, x, y, w, panelH, Theme.CARD);
            ctx.fill(x, y, x + 2, y + panelH, Theme.ACCENT);
            String title = p.action() + (p.phase().isEmpty() ? "" : " · " + p.phase());
            ctx.drawText(tr, tr.trimToWidth(title, w - 16), x + 8, y + 6, Theme.TEXT, false);
            String det = p.detail();
            if (det.isEmpty()) det = p.total() > 0 ? "Файлов: " + p.total() : "Подожди...";
            int countW = p.total() > 0 ? tr.getWidth(p.done() + "/" + p.total()) + 6 : 0;
            ctx.drawText(tr, tr.trimToWidth(det, w - 16 - countW), x + 8, y + 18, Theme.TEXT_DIM, false);
            if (p.total() > 0) {
                String count = p.done() + "/" + p.total();
                ctx.drawText(tr, count, x + w - 8 - tr.getWidth(count), y + 18, Theme.TEXT_DIM, false);
            }
            int barX = x + 8, barY = y + 32, barW = w - 16;
            ctx.fill(barX, barY, barX + barW, barY + 4, Theme.OFF);
            float frac;
            if (p.total() > 0) {
                frac = Math.min(1f, p.done() / (float) p.total());
            } else {
                frac = 0.25f + 0.15f * (float) Math.sin(System.currentTimeMillis() / 250.0);
            }
            int fill = Math.max(4, Math.round(barW * Math.max(0f, Math.min(1f, frac))));
            ctx.fill(barX, barY, barX + fill, barY + 4, Theme.ACCENT);
            y += panelH + 8;
        } else if (p.hasResult()) {
            List<String> lines = wrapLines(tr, p.result(), w - 16);
            int panelH = 8 + Math.max(1, lines.size()) * 10;
            Render2D.round(ctx, x, y, w, panelH, Theme.CARD);
            int col = p.resultOk() ? GREEN : RED;
            ctx.fill(x, y, x + 2, y + panelH, col);
            int ly = y + 6;
            for (String line : lines) {
                ctx.drawText(tr, line, x + 8, ly, col, false);
                ly += 10;
            }
            y += panelH + 8;
        }

        ctx.drawText(tr, "Что синхронизировать", x, y, Theme.TEXT, true);
        y += 12;
        int colGap = 6;
        int colW = (w - colGap) / 2;
        int cardH = 27, cardGap = 4;
        CloudSync.Scope[] scopes = CloudSync.Scope.values();
        for (int i = 0; i < scopes.length; i++) {
            int col = i % 2;
            int row = i / 2;
            drawScope(ctx, tr, mx, my, x + col * (colW + colGap), y + row * (cardH + cardGap),
                    colW, cardH, scopes[i]);
        }
        int rows = (scopes.length + 1) / 2;
        y += rows * (cardH + cardGap) + 4;

        y = drawWrapped(ctx, tr, "Не сохраняй в облако мир, пока играешь в нём: файлы могут быть заняты. "
                + "Загрузка перезаписывает локальные файлы выбранных разделов.", x, y, w, Theme.TEXT_DIM, 10);
        return y;
    }

    // ---------------------------------------------------------------- настройки

    private int renderSettings(DrawContext ctx, TextRenderer tr, int x, int y, int w, int mx, int my) {
        int backW = iconButtonWidth(tr, "Назад", 18);
        iconButton(ctx, tr, mx, my, x, y, 18, "Назад", "arrow_back", false, false, () -> switchMode(MODE_MAIN));
        ctx.drawText(tr, "Настройки подключения", x + backW + 8, y + 5, Theme.TEXT, false);
        y += 28;

        int branchW = Math.min(100, w / 3);
        int repoW = w - branchW - 6;
        int rowH = 31;
        drawField(ctx, tr, mx, my, x, y, repoW, Field.REPO, "Репозиторий (owner/name)",
                repoText, "например, user/ocl-cloud");
        drawField(ctx, tr, mx, my, x + repoW + 6, y, branchW, Field.BRANCH, "Ветка",
                branchText, "по умолч.");
        y += rowH;
        drawField(ctx, tr, mx, my, x, y, w, Field.TOKEN, "Токен GitHub",
                tokenText, "Fine-grained token: Contents Read and write");
        y += rowH;
        ctx.drawText(tr, "Токен хранится только локально и в облако не попадает", x + 2, y, MUTED, false);
        y += 15;

        int gap = 6;
        int saveW = 110;
        drawButton(ctx, tr, mx, my, x, y, saveW, 20, "Сохранить", true, false, () -> {
            commitFields();
            switchMode(MODE_MAIN);
        });
        iconButton(ctx, tr, mx, my, x + saveW + gap, y, 20, "Гайд", "cloud_guide", false, false,
                () -> switchMode(MODE_GUIDE));
        y += 28;

        y = drawWrapped(ctx, tr, "Нужен fine-grained token GitHub с доступом к репозиторию и правом Contents: Read and write. "
                + "Репозиторий указывается как owner/name; ветку можно оставить пустой — тогда берётся ветка по умолчанию.",
                x, y, w, Theme.TEXT_DIM, 10);
        return y;
    }

    // ---------------------------------------------------------------- гайд

    private int renderGuide(DrawContext ctx, TextRenderer tr, int x, int y, int w, int mx, int my) {
        int backW = iconButtonWidth(tr, "Назад", 18);
        iconButton(ctx, tr, mx, my, x, y, 18, "Назад", "arrow_back", false, false, () -> switchMode(MODE_MAIN));
        ctx.drawText(tr, "Гайд по настройке облака", x + backW + 8, y + 5, Theme.TEXT, false);
        y += 26;

        y = drawWrapped(ctx, tr, "Пошаговая инструкция: от создания репозитория до первой синхронизации. Ссылки открываются в браузере.",
                x, y, w, Theme.TEXT_DIM, 10);
        y += 6;

        y = guideStep(ctx, tr, x, y, w, 1, "Создай репозиторий на GitHub",
                "Создай новый репозиторий (лучше приватный), например ocl-cloud. README и .gitignore можно не добавлять — клиент сам создаст папку "
                        + CloudSync.REPO_FOLDER + "/.",
                List.of(urlLink("Открыть github.com/new", "https://github.com/new")), mx, my);

        y = guideStep(ctx, tr, x, y, w, 2, "Создай токен доступа",
                "В GitHub открой Settings → Developer settings → Personal access tokens → Fine-grained tokens и нажми Generate new token. "
                        + "В Repository access выбери «Only select repositories» и свой репозиторий. В Permissions → Repository permissions включи Contents: Read and write. "
                        + "Скопируй токен сразу — потом он не показывается.",
                List.of(
                        urlLink("Создать fine-grained token", "https://github.com/settings/personal-access-tokens/new"),
                        urlLink("Документация GitHub о токенах", "https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/managing-your-personal-access-tokens")
                ), mx, my);

        y = guideStep(ctx, tr, x, y, w, 3, "Укажи данные в настройках",
                "Открой «Настройки» и заполни поля: репозиторий в формате owner/name (например, OneClickLaboratory/OCL-Cloud), "
                        + "ветка (для нового репозитория обычно main; можно оставить пустой) и токен GitHub. Нажми «Сохранить» или Enter.",
                List.of(actionLink("Открыть настройки", () -> switchMode(MODE_SETTINGS))), mx, my);

        List<GuideLink> checkLinks = new ArrayList<>();
        checkLinks.add(actionLink("Проверить подключение сейчас", () -> {
            commitFields();
            switchMode(MODE_MAIN);
            CloudSync.startCheck();
        }));
        String repo = CloudSync.repo();
        if (!repo.isEmpty()) checkLinks.add(urlLink("Открыть репозиторий на GitHub", "https://github.com/" + repo));
        y = guideStep(ctx, tr, x, y, w, 4, "Проверь подключение",
                "Вернись на главную и нажми «Проверить». При успехе появится сообщение с веткой и количеством файлов в облаке. "
                        + "Если ошибка — проверь имя репозитория, ветку и права токена (Contents: Read and write).",
                checkLinks, mx, my);

        y = guideStep(ctx, tr, x, y, w, 5, "Выбери разделы и синхронизируй",
                "На главной включи нужные разделы в блоке «Что синхронизировать». Кнопка «Сохранить в облако» отправит только новые и изменённые файлы в папку "
                        + CloudSync.REPO_FOLDER + "/ (большие файлы — частями). Кнопка «Загрузить из облака» скачает файлы и перезапишет локальные данные выбранных разделов. "
                        + "Не выгружай мир, пока играешь в нём, а перед загрузкой на всякий случай сделай резервную копию.",
                List.of(), mx, my);

        y = guideStep(ctx, tr, x, y, w, 6, "Что важно знать",
                "Токен и настройки подключения хранятся только на этом компьютере и в облако не попадают. Служебные файлы вроде config/oclclient/cloud.json не синхронизируются. "
                        + "Файлы, исключённые из синхронизации (например, капчи и модели), тоже не загружаются. Синхронизация идёт только по включённым разделам.",
                List.of(), mx, my);

        return y;
    }

    private int guideStep(DrawContext ctx, TextRenderer tr, int x, int y, int w, int num, String title,
                          String text, List<GuideLink> links, int mx, int my) {
        int bx = x + 8, badgeW = 18;
        int tx = x + 32, tw = w - 32 - 10;
        List<String> lines = wrapLines(tr, text, tw);
        int h = 8 + 9 + (lines.isEmpty() ? 0 : 3 + lines.size() * 10) + (links.isEmpty() ? 0 : 4 + links.size() * 12) + 7;
        Render2D.round(ctx, x, y, w, h, Theme.CARD);
        ctx.fill(x, y + 4, x + 2, y + h - 4, Theme.ACCENT);
        Render2D.round(ctx, bx, y + 7, badgeW, 14, Theme.CARD_HI);
        String ns = Integer.toString(num);
        ctx.drawText(tr, ns, bx + (badgeW - tr.getWidth(ns)) / 2, y + 10, Theme.ACCENT, false);
        ctx.drawText(tr, tr.trimToWidth(title, tw), tx, y + 8, Theme.TEXT, false);
        int cy = y + 21;
        for (String line : lines) {
            ctx.drawText(tr, line, tx, cy, Theme.TEXT_DIM, false);
            cy += 10;
        }
        if (!links.isEmpty()) {
            cy += 3;
            for (GuideLink l : links) {
                String full = tr.trimToWidth("→ " + l.label, tw);
                int lw = tr.getWidth(full);
                boolean hov = inView(mx, my) && mx >= tx - 2 && mx < tx + lw + 2 && my >= cy - 1 && my < cy + 11;
                int col = hov ? 0xFF8AB8FF : Theme.ACCENT;
                ctx.drawText(tr, full, tx, cy, col, false);
                if (hov) ctx.fill(tx + tr.getWidth("→ "), cy + 9, tx + lw, cy + 10, col);
                hits.add(new Hit(tx - 2, cy - 1, lw + 4, 11, l.action()));
                cy += 12;
            }
        }
        return y + h + 6;
    }

    private static GuideLink urlLink(String label, String url) {
        return new GuideLink(label, () -> {
            try {
                Util.getOperatingSystem().open(URI.create(url));
            } catch (Throwable ignored) {}
        });
    }

    private static GuideLink actionLink(String label, Runnable action) {
        return new GuideLink(label, action);
    }

    private void switchMode(int next) {
        if (next == mode) return;
        if (mode == MODE_SETTINGS) {
            commitFields();
            focus = null;
        }
        if (next == MODE_SETTINGS) {
            repoText = CloudSync.repo();
            branchText = CloudSync.branch();
            tokenText = CloudSync.token();
            focus = null;
        }
        mode = next;
        scroll.reset();
        contentHeight = 0;
    }

    // ---------------------------------------------------------------- элементы

    private void drawField(DrawContext ctx, TextRenderer tr, int mx, int my, int x, int y, int w,
                           Field field, String label, String value, String placeholder) {
        ctx.drawText(tr, label, x, y, Theme.TEXT_DIM, false);
        int fy = y + 10;
        int fh = 18;
        boolean focused = focus == field;
        boolean hov = inView(mx, my) && mx >= x && mx < x + w && my >= fy && my < fy + fh;
        Render2D.round(ctx, x, fy, w, fh, focused || hov ? Theme.CARD_HI : Theme.CARD);
        if (focused) Render2D.outline(ctx, x, fy, w, fh, Theme.ACCENT);

        boolean blink = (System.currentTimeMillis() / 500) % 2 == 0;
        String cursor = focused && blink ? "_" : "";
        String shown;
        int color;
        if (value.isEmpty() && !focused) {
            shown = placeholder;
            color = MUTED;
        } else if (field == Field.TOKEN) {
            shown = "*".repeat(value.length()) + cursor;
            color = Theme.TEXT;
        } else {
            shown = value + cursor;
            color = Theme.TEXT;
        }
        ctx.drawText(tr, tr.trimToWidth(shown, w - 8), x + 4, fy + 5, color, false);
        hits.add(new Hit(x, fy, w, fh, () -> focusField(field)));
    }

    private static int iconButtonWidth(TextRenderer tr, String label, int h) {
        int icon = h >= 20 ? 12 : 10;
        int pad = h >= 20 ? 9 : 7;
        int gap = h >= 20 ? 5 : 4;
        return pad + icon + gap + tr.getWidth(label) + pad;
    }

    /** Кнопка с иконкой, ширина подбирается под текст. */
    private void iconButton(DrawContext ctx, TextRenderer tr, int mx, int my, int x, int y, int h,
                            String label, String icon, boolean accent, boolean disabled, Runnable action) {
        int iconSize = h >= 20 ? 12 : 10;
        int pad = h >= 20 ? 9 : 7;
        int gap = h >= 20 ? 5 : 4;
        int w = iconButtonWidth(tr, label, h);
        boolean hov = !disabled && inView(mx, my) && mx >= x && mx < x + w && my >= y && my < y + h;
        int bg;
        if (disabled) bg = 0xFF24242B;
        else if (accent) bg = hov ? 0xFF6AA2FF : Theme.ACCENT;
        else bg = hov ? Theme.CARD_HI : Theme.CARD;
        Render2D.round(ctx, x, y, w, h, bg);
        int col = disabled ? MUTED : Theme.TEXT;
        Icons.draw(ctx, icon, x + pad, y + (h - iconSize) / 2, iconSize, col);
        ctx.drawText(tr, label, x + pad + iconSize + gap, y + (h - 8) / 2, col, false);
        if (!disabled) hits.add(new Hit(x, y, w, h, action));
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
        if (!disabled) hits.add(new Hit(x, y, w, h, action));
    }

    private void drawScope(DrawContext ctx, TextRenderer tr, int mx, int my, int x, int y, int w, int h,
                           CloudSync.Scope sc) {
        boolean on = CloudSync.scopeEnabled(sc);
        boolean hov = inView(mx, my) && mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, hov ? Theme.CARD_HI : Theme.CARD);
        int tx = x + w - 27, ty = y + 8;
        Render2D.round(ctx, tx, ty, 18, 9, on ? Theme.ACCENT : Theme.OFF);
        int kx = on ? tx + 10 : tx + 1;
        ctx.fill(kx, ty + 1, kx + 7, ty + 8, Theme.TEXT);
        ctx.drawText(tr, tr.trimToWidth(sc.title(), w - 38), x + 7, y + 4, Theme.TEXT, false);
        ctx.drawText(tr, tr.trimToWidth(sc.folder() + "/", w - 14), x + 7, y + 15, MUTED, false);
        hits.add(new Hit(x, y, w, h, () -> CloudSync.setScope(sc, !CloudSync.scopeEnabled(sc))));
    }

    private boolean inView(double mx, double my) {
        return mx >= viewX && mx < viewX + viewW && my >= viewY && my < viewY + viewH;
    }

    private int drawWrapped(DrawContext ctx, TextRenderer tr, String text, int x, int y, int maxW,
                            int color, int lineH) {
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

    // ---------------------------------------------------------------- ввод

    private void commitFields() {
        CloudSync.setConnection(repoText, branchText, tokenText);
        repoText = CloudSync.repo();
        branchText = CloudSync.branch();
        tokenText = CloudSync.token();
    }

    private void focusField(Field f) {
        if (focus == f) return;
        commitFields();
        focus = f;
    }

    private String fieldText() {
        if (focus == Field.REPO) return repoText;
        if (focus == Field.BRANCH) return branchText;
        if (focus == Field.TOKEN) return tokenText;
        return "";
    }

    private void setFieldText(String value) {
        if (focus == Field.REPO) repoText = value;
        else if (focus == Field.BRANCH) branchText = value;
        else if (focus == Field.TOKEN) tokenText = value;
    }

    private static boolean allowedChar(Field field, char ch) {
        if (ch < 33 || ch > 126) return false;
        if (field == Field.TOKEN) return true;
        boolean base = Character.isLetterOrDigit(ch) || "/-_.+".indexOf(ch) >= 0;
        if (field == Field.REPO) return base || ch == ':';
        return base;
    }

    private void deleteLast() {
        String s = fieldText();
        if (s.isEmpty()) return;
        int cut = s.offsetByCodePoints(s.length(), -1);
        setFieldText(s.substring(0, cut));
    }

    private void paste() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) return;
        String clip;
        try {
            clip = mc.keyboard.getClipboard();
        } catch (Throwable t) {
            return;
        }
        if (clip == null || clip.isEmpty()) return;
        int max = focus == Field.TOKEN ? 512 : 200;
        StringBuilder sb = new StringBuilder(fieldText());
        for (int i = 0; i < clip.length() && sb.length() < max; i++) {
            char ch = clip.charAt(i);
            if (allowedChar(focus, ch)) sb.append(ch);
        }
        setFieldText(sb.toString());
    }

    @Override
    public boolean mouseClicked(PageContext c, double mx, double my, int button) {
        if (button != 0) return false;
        if (!inView(mx, my)) return false;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (h.in(mx, my)) {
                h.action().run();
                return true;
            }
        }
        if (focus != null) {
            focus = null;
            commitFields();
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (focus == null) {
            if (mode != MODE_MAIN && key == GLFW.GLFW_KEY_ESCAPE) {
                switchMode(MODE_MAIN);
                return true;
            }
            return false;
        }
        if (key == GLFW.GLFW_KEY_BACKSPACE) {
            deleteLast();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            commitFields();
            focus = null;
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            commitFields();
            focus = null;
            return true;
        }
        if (key == GLFW.GLFW_KEY_V && (mods & GLFW.GLFW_MOD_CONTROL) != 0) {
            paste();
            return true;
        }
        if (key == GLFW.GLFW_KEY_U && (mods & GLFW.GLFW_MOD_CONTROL) != 0) {
            setFieldText("");
            return true;
        }
        return true;
    }

    @Override
    public boolean charTyped(char chr, int mods) {
        if (focus == null) return false;
        if (!allowedChar(focus, chr)) return false;
        int max = focus == Field.TOKEN ? 512 : 200;
        String cur = fieldText();
        if (cur.length() >= max) return false;
        setFieldText(cur + chr);
        return true;
    }

    @Override
    public boolean scrolled(double amount) {
        int max = Math.max(0, contentHeight - viewH);
        if (max <= 0) return false;
        scroll.scrollBy(-amount * 28);
        return true;
    }

    @Override
    public void blur() {
        focus = null;
        commitFields();
    }
}
