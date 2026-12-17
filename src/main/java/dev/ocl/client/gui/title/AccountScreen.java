package dev.ocl.client.gui.title;

import dev.ocl.client.account.AccountManager;
import dev.ocl.client.gui.OclScreen;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Менеджер offline-аккаунтов Minecraft: сохранение ников, случайный ник,
 * добавление и применение к текущей сессии. Это не аккаунты OCL и не вход
 * через Mojang — подходит для серверов с online-mode=false.
 */
public final class AccountScreen extends OclScreen {
    private static final Identifier ICON_CLOSE   = icon("close");
    private static final Identifier ICON_CHECK   = icon("check");
    private static final Identifier ICON_SHUFFLE = icon("shuffle");

    private static final int PANEL      = 0xF20B0E13;
    private static final int EDGE       = 0x28FFFFFF;
    private static final int ROW        = 0xC414171D;
    private static final int ROW_HOVER  = 0xD820242C;
    private static final int ROW_SEL    = 0xE0262A33;
    private static final int INPUT      = 0xC8101319;
    private static final int TEXT       = 0xFFF2F4F8;
    private static final int DIM        = 0xFFA4AAB6;
    private static final int FAINT      = 0xFF7A818E;
    private static final int ACCENT     = 0xFF5B8CFF;
    private static final int ACCENT_HI  = 0xFF79A3FF;
    private static final int ERROR      = 0xFFFF6B6B;

    private static final int[] AVATARS = {
            0xFF3B6FD6, 0xFF2E9E6B, 0xFFB05A2A, 0xFF8B4FD8,
            0xFFC23B6E, 0xFF2A8FA8, 0xFFA38A24, 0xFF5A6678
    };

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final Screen parent;
    private final TitleFonts.Choice font = TitleMenuConfig.font();
    private final List<Hit> hits = new ArrayList<>();

    private String input;
    private boolean focused = true;
    private String status = "";
    private boolean statusError;

    private int scroll;
    private int maxScroll;
    private int cardX, cardY, cardW, cardH;
    private int listX, listY, listW, listH, rowH, rowGap;

    public AccountScreen(Screen parent) {
        super(Text.literal("Аккаунты"));
        this.parent = parent;
        String active = AccountManager.active();
        input = AccountManager.isValid(active) ? active : AccountManager.currentName();
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    public void close() {
        if (client != null) client.setScreen(parent);
    }

    // ------------------------------------------------------------------ отрисовка

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        hits.clear();

        float k = clamp(height / 480f, 0.8f, 1.15f);
        int pad = Math.max(14, Math.round(18 * k));
        int row = Math.max(28, Math.round(32 * k));
        int inputH = Math.max(26, Math.round(30 * k));
        int btnH = Math.max(26, Math.round(32 * k));
        int radius = Math.max(8, Math.round(12 * k));
        int gap = Math.max(5, Math.round(6 * k));

        cardW = Math.min(420, width - 28);
        cardH = Math.min(380, height - 28);
        cardX = (width - cardW) / 2;
        cardY = (height - cardH) / 2;

        if (!TitleBackgrounds.draw(ctx, width, height, mx, my)) {
            ctx.fillGradient(0, 0, width, height, 0xFF1A2230, 0xFF090B10);
        }
        ctx.fill(0, 0, width, height, 0xA6000000);

        Render2D.rounded(ctx, cardX, cardY + 4, cardW, cardH, radius, 0x55000000);
        Render2D.rounded(ctx, cardX, cardY, cardW, cardH, radius, PANEL);
        Render2D.outline(ctx, cardX, cardY, cardW, cardH, EDGE);

        int x = cardX + pad;
        int inner = cardW - pad * 2;
        int titleY = cardY + pad;
        textScaled(ctx, "Аккаунты", x, titleY, 1.35f, TEXT, true);

        int close = Math.max(13, Math.round(16 * k));
        int closeX = cardX + cardW - pad - close;
        int closeY = titleY;
        boolean closeHover = in(mx, my, closeX - 4, closeY - 4, close + 8, close + 8);
        if (closeHover) {
            Render2D.rounded(ctx, closeX - 4, closeY - 4, close + 8, close + 8,
                    Math.round(6 * k), 0x30FFFFFF);
        }
        icon(ctx, ICON_CLOSE, closeX, closeY, close, closeHover ? 0xFFFFFFFF : 0xFFB8BDC8);
        hits.add(new Hit(closeX - 4, closeY - 4, close + 8, close + 8, this::close));

        int subY = titleY + Math.round(20 * k);
        String subtitle = "Offline-вход Minecraft · сейчас: " + AccountManager.currentName();
        text(ctx, trim(subtitle, inner - close - 14), x, subY, DIM, false);

        int labelY = subY + Math.round(18 * k);
        text(ctx, "Сохранённые аккаунты", x, labelY, FAINT, false);

        int footY = cardY + cardH - pad - 10;
        int btnY = footY - 8 - btnH;
        int inputY = btnY - 10 - inputH;
        int listTop = labelY + Math.round(14 * k);
        int listBottom = inputY - 10;

        listX = x;
        listY = listTop;
        listW = inner;
        listH = Math.max(36, listBottom - listTop);
        rowH = row;
        rowGap = gap;

        drawAccounts(ctx, mx, my);

        // Поле ввода ника
        Render2D.rounded(ctx, x, inputY, inner, inputH, 6, INPUT);
        if (focused) Render2D.outline(ctx, x, inputY, inner, inputH, ACCENT);
        boolean empty = input.isEmpty();
        String field = empty ? "Введите ник…" : input;
        text(ctx, trim(field, inner - 16), x + 8, inputY + (inputH - 9) / 2 + 1,
                empty ? FAINT : TEXT, false);
        if (focused && (System.currentTimeMillis() / 500L) % 2L == 0L) {
            int caret = x + 8 + textWidth(input) + 1;
            ctx.fill(caret, inputY + 8, caret + 1, inputY + inputH - 8, 0xFFE8EAF0);
        }
        hits.add(new Hit(x, inputY, inner, inputH, () -> focused = true));

        // Кнопки: случайный ник, добавить, применить
        int randomW = Math.max(78, textWidth("Рандом") + 34);
        int rest = inner - randomW - gap * 2;
        int addW = Math.max(58, Math.min(108, rest / 2));
        int applyW = Math.max(58, rest - addW);
        int bx = x;
        randomButton(ctx, bx, btnY, randomW, btnH, mx, my);
        bx += randomW + gap;
        secondaryButton(ctx, bx, btnY, addW, btnH, "Добавить", mx, my, this::doAdd);
        bx += addW + gap;
        primaryButton(ctx, bx, btnY, applyW, btnH, "Применить", mx, my, this::doApply);

        // Нижняя строка: статус/подсказка и возврат к аккаунту лаунчера
        String hint = status.isEmpty() ? "Только для серверов с online-mode=false" : status;
        int rightW = AccountManager.hasLauncherAccount() ? textWidth("Аккаунт лаунчера") : 0;
        int leftMax = inner - (rightW > 0 ? rightW + 12 : 0);
        text(ctx, trim(hint, leftMax), x, footY,
                status.isEmpty() ? FAINT : statusError ? ERROR : ACCENT, false);

        if (rightW > 0) {
            int lx = x + inner - rightW;
            boolean hov = in(mx, my, lx - 2, footY - 3, rightW + 4, 15);
            text(ctx, "Аккаунт лаунчера", lx, footY, hov ? 0xFFFFFFFF : DIM, false);
            if (hov) ctx.fill(lx, footY + 10, lx + rightW, footY + 11, 0x99FFFFFF);
            hits.add(new Hit(lx - 2, footY - 3, rightW + 4, 15, this::useLauncher));
        }
    }

    private void drawAccounts(DrawContext ctx, int mx, int my) {
        List<String> names = AccountManager.accounts();
        int contentH = names.isEmpty() ? 0 : names.size() * rowH + (names.size() - 1) * rowGap;
        maxScroll = Math.max(0, contentH - listH);
        scroll = clamp(scroll, 0, maxScroll);

        ctx.enableScissor(listX, listY, listX + listW, listY + listH);
        if (names.isEmpty()) {
            String hint = "Сохранённых аккаунтов пока нет";
            text(ctx, hint, listX + (listW - textWidth(hint)) / 2, listY + listH / 2 - 4, FAINT, false);
            ctx.disableScissor();
            return;
        }

        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            int ry = listY - scroll + i * (rowH + rowGap);
            if (ry + rowH <= listY || ry >= listY + listH) continue;

            boolean fully = ry >= listY && ry + rowH <= listY + listH;
            boolean active = AccountManager.isActive(name);
            boolean hov = fully && in(mx, my, listX, ry, listW, rowH);
            Render2D.rounded(ctx, listX, ry, listW, rowH, 6,
                    active ? ROW_SEL : hov ? ROW_HOVER : ROW);
            if (active) Render2D.outline(ctx, listX, ry, listW, rowH, 0x905B8CFF);

            int av = rowH - 10;
            int ax = listX + 5;
            int ay = ry + 5;
            int color = AVATARS[Math.floorMod(name.toLowerCase(Locale.ROOT).hashCode(), AVATARS.length)];
            Render2D.rounded(ctx, ax, ay, av, av, 5, color);
            String initial = name.substring(0, 1).toUpperCase(Locale.ROOT);
            text(ctx, initial, ax + (av - textWidth(initial)) / 2, ay + (av - 9) / 2 + 1, 0xFFFFFFFF, true);

            int nameX = ax + av + 8;
            int nameMax = listW - (nameX - listX) - 44;
            text(ctx, trim(name, Math.max(1, nameMax)), nameX, ry + (rowH - 9) / 2 + 1,
                    active ? 0xFFFFFFFF : 0xFFE4E7ED, false);

            int delSize = Math.max(10, Math.min(14, rowH / 2));
            int delX = listX + listW - delSize - 7;
            int delY = ry + (rowH - delSize) / 2;
            boolean delHover = fully && in(mx, my, delX - 4, delY - 4, delSize + 8, delSize + 8);
            if (delHover) {
                Render2D.rounded(ctx, delX - 4, delY - 4, delSize + 8, delSize + 8, 4, 0x30FF6B6B);
            }
            icon(ctx, ICON_CLOSE, delX, delY, delSize, delHover ? ERROR : 0xFF8A909C);
            if (fully) {
                hits.add(new Hit(delX - 4, delY - 4, delSize + 8, delSize + 8, () -> delete(name)));
            }

            if (active) {
                int check = Math.max(10, Math.min(14, rowH / 2));
                icon(ctx, ICON_CHECK, delX - check - 6, ry + (rowH - check) / 2, check, ACCENT);
            }

            if (fully) {
                hits.add(new Hit(listX, ry, listW, rowH, () -> pick(name)));
            }
        }

        if (maxScroll > 0) {
            int bar = Math.max(18, listH * listH / Math.max(1, contentH));
            int barY = listY + (listH - bar) * scroll / maxScroll;
            ctx.fill(listX + listW - 2, barY, listX + listW, barY + bar, 0x66FFFFFF);
        }
        ctx.disableScissor();
    }

    private void randomButton(DrawContext ctx, int x, int y, int w, int h, int mx, int my) {
        boolean hov = in(mx, my, x, y, w, h);
        Render2D.rounded(ctx, x, y, w, h, 6, hov ? ROW_HOVER : ROW);
        int is = Math.max(11, Math.min(15, h - 12));
        icon(ctx, ICON_SHUFFLE, x + 8, y + (h - is) / 2, is, hov ? 0xFFFFFFFF : 0xFFC1C6D0);
        int tx = x + 8 + is + 6;
        text(ctx, trim("Рандом", x + w - tx - 6), tx, y + (h - 9) / 2 + 1,
                hov ? 0xFFFFFFFF : 0xFFE4E7ED, false);
        hits.add(new Hit(x, y, w, h, this::doRandom));
    }

    private void secondaryButton(DrawContext ctx, int x, int y, int w, int h, String label,
                                 int mx, int my, Runnable action) {
        boolean hov = in(mx, my, x, y, w, h);
        Render2D.rounded(ctx, x, y, w, h, 6, hov ? ROW_HOVER : ROW);
        String shown = trim(label, w - 10);
        text(ctx, shown, x + (w - textWidth(shown)) / 2, y + (h - 9) / 2 + 1,
                hov ? 0xFFFFFFFF : 0xFFE4E7ED, false);
        hits.add(new Hit(x, y, w, h, action));
    }

    private void primaryButton(DrawContext ctx, int x, int y, int w, int h, String label,
                               int mx, int my, Runnable action) {
        boolean hov = in(mx, my, x, y, w, h);
        Render2D.rounded(ctx, x, y, w, h, 6, hov ? ACCENT_HI : ACCENT);
        String shown = trim(label, w - 10);
        text(ctx, shown, x + (w - textWidth(shown)) / 2, y + (h - 9) / 2 + 1,
                0xFFFFFFFF, false);
        hits.add(new Hit(x, y, w, h, action));
    }

    // ------------------------------------------------------------------ действия

    private void pick(String name) {
        input = name;
        focused = true;
        status = "";
        click();
    }

    private void doRandom() {
        input = AccountManager.randomName();
        focused = true;
        status = "Случайный ник: " + input;
        statusError = false;
        click();
    }

    private void doAdd() {
        String n = AccountManager.normalize(input);
        if (!AccountManager.isValid(n)) {
            status = "Ник: 3–16 символов, A–Z, 0–9 и _";
            statusError = true;
            click();
            return;
        }
        if (AccountManager.add(n)) {
            status = "«" + n + "» добавлен в список";
            statusError = false;
        } else {
            status = "«" + n + "» уже есть в списке";
            statusError = false;
        }
        input = n;
        click();
    }

    private void doApply() {
        String n = AccountManager.normalize(input);
        if (!AccountManager.isValid(n)) {
            status = "Ник: 3–16 символов, A–Z, 0–9 и _";
            statusError = true;
            click();
            return;
        }
        AccountManager.apply(n);
        input = n;
        status = "Аккаунт «" + n + "» применён";
        statusError = false;
        click();
    }

    private void delete(String name) {
        AccountManager.remove(name);
        status = "«" + name + "» убран из списка";
        statusError = false;
        click();
    }

    private void useLauncher() {
        String name = AccountManager.launcherName();
        if (AccountManager.restoreLauncher()) {
            input = name;
            status = "Возвращён аккаунт лаунчера: " + name;
            statusError = false;
        }
        click();
    }

    // ------------------------------------------------------------------ ввод

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);

        if (mx < cardX || mx >= cardX + cardW || my < cardY || my >= cardY + cardH) {
            close();
            return true;
        }

        for (Hit h : hits) {
            if (h.in(mx, my)) {
                h.action().run();
                return true;
            }
        }

        focused = false;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (vertical != 0 && in(mx, my, listX, listY, listW, listH)) {
            scroll = clamp(scroll - (int) Math.round(vertical * 24), 0, maxScroll);
            return true;
        }
        return super.mouseScrolled(mx, my, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            doApply();
            return true;
        }
        if (focused) {
            if (key == GLFW.GLFW_KEY_BACKSPACE) {
                if (!input.isEmpty()) {
                    input = input.substring(0, input.length() - 1);
                    status = "";
                }
                return true;
            }
            if (key == GLFW.GLFW_KEY_V && Compat.ctrlDown()) {
                paste();
                return true;
            }
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (!focused) return super.charTyped(chr, modifiers);
        if (input.length() < 16 && AccountManager.isAllowedChar(chr)) {
            input += chr;
            status = "";
            statusError = false;
        }
        return true;
    }

    private void paste() {
        if (client == null) return;
        String clip = client.keyboard.getClipboard();
        if (clip == null) return;
        StringBuilder sb = new StringBuilder(input);
        for (int i = 0; i < clip.length() && sb.length() < 16; i++) {
            char c = clip.charAt(i);
            if (AccountManager.isAllowedChar(c)) sb.append(c);
        }
        input = sb.toString();
        status = "";
        statusError = false;
    }

    private void click() {
        if (client != null) {
            client.getSoundManager().play(Compat.uiSound(SoundEvents.UI_BUTTON_CLICK.value(), 1f, 1f));
        }
    }

    // ------------------------------------------------------------------ помощники

    private static Identifier icon(String name) {
        return Identifier.of("oclclient", "textures/gui/title/" + name + ".png");
    }

    private void icon(DrawContext ctx, Identifier id, int x, int y, int size, int color) {
        if (size == 24) {
            Compat.tex(ctx, id, x, y, 0f, 0f, 24, 24, 24, 24, color);
            return;
        }
        float s = size / 24f;
        Compat.push(ctx);
        Compat.translate(ctx, x, y, 0);
        Compat.scale(ctx, s, s, 1);
        Compat.tex(ctx, id, 0, 0, 0f, 0f, 24, 24, 24, 24, color);
        Compat.pop(ctx);
    }

    private void text(DrawContext ctx, String s, int x, int y, int color, boolean shadow) {
        ctx.drawText(textRenderer, font.styled(s), x, y, color, shadow);
    }

    private int textWidth(String s) {
        return textRenderer.getWidth(font.styled(s));
    }

    private String trim(String s, int maxWidth) {
        if (maxWidth <= 0) return "";
        return textRenderer.trimToWidth(font.styled(s), maxWidth).getString();
    }

    private void textScaled(DrawContext ctx, String s, float x, float y, float scale, int color, boolean shadow) {
        Compat.push(ctx);
        Compat.translate(ctx, x, y, 0);
        Compat.scale(ctx, scale, scale, 1);
        ctx.drawText(textRenderer, font.styled(s), 0, 0, color, shadow);
        Compat.pop(ctx);
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static int clamp(int v, int min, int max) {
        return v < min ? min : Math.min(v, max);
    }

    private static float clamp(float v, float min, float max) {
        return v < min ? min : Math.min(v, max);
    }
}
