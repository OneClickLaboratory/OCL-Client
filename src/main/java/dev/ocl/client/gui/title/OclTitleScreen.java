package dev.ocl.client.gui.title;

import dev.ocl.client.gui.ClickGuiScreen;
import dev.ocl.client.gui.OclScreen;
import dev.ocl.client.util.ClientInfo;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Render2D;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.option.LanguageOptionsScreen;
import net.minecraft.client.gui.screen.option.OptionsScreen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.realms.gui.screen.RealmsMainScreen;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Главное меню OCL: фон-пейзаж, тёмная панель слева, ник из сессии, кнопки игры,
 * превью фонов справа сверху и выдвижная панель оформления (шестерёнка).
 *
 * Экран подменяет ванильный TitleScreen. Вернуть обычное меню можно в панели
 * оформления; на ванильном экране появится кнопка «Меню OCL» для возврата.
 */
public final class OclTitleScreen extends OclScreen {
    private static final String MODS_SCREEN = "com.terraformersmc.modmenu.gui.ModsScreen";

    private static final int PANEL      = 0xD20E1015;
    private static final int ROW        = 0x7A12151B;
    private static final int ROW_HOVER  = 0xB0232730;
    private static final int PRIMARY    = 0xEDF1F4F8;
    private static final int PRIMARY_HI = 0xFFFFFFFF;
    private static final int TEXT       = 0xFFF2F4F8;
    private static final int DIM        = 0xFFA4AAB6;
    private static final int FAINT      = 0xFF7A818E;
    private static final int ACCENT     = 0xFF5B8CFF;
    private static final int CARD       = 0x8A14171D;
    private static final int CARD_HOVER = 0x9C20242C;
    private static final int CARD_SEL   = 0xB0262A33;

    private static final Identifier ICON_GLOBE   = icon("globe");
    private static final Identifier ICON_PERSON  = icon("person");
    private static final Identifier ICON_ACCOUNT = icon("account");
    private static final Identifier ICON_SLIDERS = icon("sliders");
    private static final Identifier ICON_POWER   = icon("power");
    private static final Identifier ICON_GEAR    = icon("gear");
    private static final Identifier ICON_CLOSE   = icon("close");
    private static final Identifier ICON_CHECK   = icon("check");

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private record Link(String label, Runnable action) {}

    private record Tip(int x, int y, int w, int h, String text) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final List<Hit> hits = new ArrayList<>();
    private final List<Hit> drawerHits = new ArrayList<>();
    private final List<Tip> tips = new ArrayList<>();

    private boolean drawerOpen;
    private float drawer;
    private long lastFrame = System.currentTimeMillis();
    private boolean modsAvailable;

    // раскладка панели, пересчитывается каждый кадр
    private int panelX, panelY, panelW, panelH, pad, rowH, gap;

    public OclTitleScreen() {
        super(Text.literal("OCL-Client"));
    }

    @Override
    protected void init() {
        TitleBackgrounds.preload();
        TitleBackgrounds.begin(TitleMenuConfig.background());
        modsAvailable = findModsScreen() != null;
    }

    @Override public boolean shouldPause() { return false; }
    @Override public boolean shouldCloseOnEsc() { return false; }

    @Override
    public void close() {
        // Обычный Screen.close() выставил бы currentScreen = null; на главном меню это не нужно.
        if (drawerOpen) drawerOpen = false;
    }

    // ------------------------------------------------------------------ отрисовка

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        hits.clear();
        drawerHits.clear();
        tips.clear();

        long now = System.currentTimeMillis();
        float dt = Math.min(0.10f, (now - lastFrame) / 1000f);
        lastFrame = now;
        float target = drawerOpen ? 1f : 0f;
        drawer += (target - drawer) * (1f - (float) Math.exp(-16f * dt));
        if (Math.abs(drawer - target) < 0.001f) drawer = target;

        if (!TitleBackgrounds.draw(ctx, width, height)) {
            ctx.fillGradient(0, 0, width, height, 0xFF1A2230, 0xFF090B10);
        }
        ctx.fill(0, 0, width, height, 0x1C000000);

        drawPanel(ctx, mx, my);
        drawChip(ctx);
        drawLinks(ctx, mx, my);
        drawDrawer(ctx, mx, my);

        for (Tip t : tips) {
            if (t.in(mx, my)) Render2D.tooltip(ctx, textRenderer, t.text(), mx, my, width);
        }
    }

    private void drawChip(DrawContext ctx) {
        if (panelY < 52) return;
        String label = ClientInfo.NAME;
        int w = textRenderer.getWidth(label) + 26;
        Render2D.rounded(ctx, 16, 14, w, 20, 10, 0x66000000);
        ctx.fill(24, 21, 30, 27, ACCENT);
        ctx.drawText(textRenderer, label, 36, 20, 0xFFE7EAF0, false);
    }

    private void drawPanel(DrawContext ctx, int mx, int my) {
        float k = k();
        pad = Math.max(9, Math.round(15 * k));
        rowH = Math.max(23, Math.round(38 * k));
        gap = Math.max(3, Math.round(6 * k));
        int headerH = Math.round(72 * k);
        int brandH = Math.max(15, Math.round(24 * k));
        panelW = clamp(Math.round(width * 0.30f), Math.round(230 * k), 350);
        panelH = pad * 2 + headerH + rowH * 4 + gap * 3 + brandH + Math.round(8 * k);
        panelX = Math.max(12, Math.round(width * 0.022f));
        panelY = Math.max(8, (height - panelH) / 2);
        if (panelY + panelH > height - 8) panelY = Math.max(8, height - 8 - panelH);

        int radius = Math.max(7, Math.round(12 * k));
        Render2D.rounded(ctx, panelX, panelY, panelW, panelH, radius, PANEL);
        ctx.fill(panelX + radius, panelY, panelX + panelW - radius, panelY + 1, 0x22FFFFFF);

        int x = panelX + pad;
        int y = panelY + pad;

        // Шапка: приветствие и ник
        ctx.drawText(textRenderer, "С возвращением,", x, y, DIM, false);
        String nick = client != null && client.getSession() != null ? client.getSession().getUsername() : "Игрок";
        float ns = 1.55f * k;
        int gear = Math.max(14, Math.round(18 * k));
        int gearX = panelX + panelW - pad - gear;
        int maxNick = Math.max(40, Math.round((gearX - x - 8) / ns));
        String nickText = nick + ".";
        if (textRenderer.getWidth(nickText) > maxNick) {
            nickText = textRenderer.trimToWidth(nick, Math.max(1, maxNick - textRenderer.getWidth("…"))) + "…";
        }
        textScaled(ctx, nickText, x, y + Math.round(11 * k), ns, TEXT, true);
        ctx.drawText(textRenderer, "Выберите сервер, чтобы начать играть.", x, y + Math.round(39 * k), FAINT, false);

        // Шестерёнка: панель оформления
        int gearY = y - Math.round(2 * k);
        boolean gearHover = in(mx, my, gearX - 4, gearY - 4, gear + 8, gear + 8);
        if (gearHover) {
            Render2D.rounded(ctx, gearX - 4, gearY - 4, gear + 8, gear + 8, Math.round(6 * k), 0x33FFFFFF);
        }
        icon(ctx, ICON_GEAR, gearX, gearY, gear, gearHover ? 0xFFFFFFFF : 0xFFDCE0E8);
        hits.add(new Hit(gearX - 4, gearY - 4, gear + 8, gear + 8, () -> drawerOpen = true));
        tips.add(new Tip(gearX - 4, gearY - 4, gear + 8, gear + 8, "Фон меню"));

        // Кнопки
        int rx = panelX + pad;
        int rw = panelW - pad * 2;
        int ry = panelY + pad + headerH;

        primaryRow(ctx, rx, ry, rw, rowH, "Сетевая игра", "Серверы и друзья", ICON_GLOBE, mx, my,
                () -> open(new MultiplayerScreen(this)));
        ry += rowH + gap;
        darkRow(ctx, rx, ry, rw, rowH, "Одиночная игра", ICON_PERSON, mx, my,
                () -> open(new SelectWorldScreen(this)));
        ry += rowH + gap;
        darkRow(ctx, rx, ry, rw, rowH, "Сменить аккаунт", ICON_ACCOUNT, mx, my,
                () -> open(ClickGuiScreen.account(this)));
        ry += rowH + gap;

        int half = (rw - gap) / 2;
        compactRow(ctx, rx, ry, half, rowH, "Настройки", ICON_SLIDERS, mx, my,
                () -> open(new OptionsScreen(this, client == null ? null : client.options)));
        compactRow(ctx, rx + half + gap, ry, rw - half - gap, rowH, "Выйти", ICON_POWER, mx, my,
                () -> { if (client != null) client.scheduleStop(); });

        // Подпись клиента внизу панели
        int by = panelY + panelH - pad - 10;
        int dot = Math.max(5, Math.round(7 * k));
        Render2D.rounded(ctx, x, by + 4 - dot / 2, dot, dot, dot / 2, ACCENT);
        int tx = x + dot + 7;
        ctx.drawText(textRenderer, ClientInfo.NAME, tx, by, 0xFFD3D7DF, false);
        ctx.drawText(textRenderer, ClientInfo.VERSION, tx + textRenderer.getWidth(ClientInfo.NAME) + 6, by, FAINT, false);
    }

    private void primaryRow(DrawContext ctx, int x, int y, int w, int h, String title, String sub,
                            Identifier iconId, int mx, int my, Runnable action) {
        boolean hov = in(mx, my, x, y, w, h);
        float k = k();
        Render2D.rounded(ctx, x, y, w, h, Math.max(5, Math.round(8 * k)), hov ? PRIMARY_HI : PRIMARY);
        int tx = x + Math.round(12 * k);
        ctx.drawText(textRenderer, title, tx, y + Math.round(7 * k), 0xFF15171C, false);
        if (h >= 32) {
            ctx.drawText(textRenderer, sub, tx, y + Math.round(21 * k), 0xFF555B66, false);
        }
        int is = Math.max(12, Math.round(15 * k));
        int ix = x + w - Math.round(12 * k) - is;
        icon(ctx, iconId, ix, y + (h - is) / 2, is, 0xFF252A33);
        hits.add(new Hit(x, y, w, h, action));
    }

    private void darkRow(DrawContext ctx, int x, int y, int w, int h, String title,
                         Identifier iconId, int mx, int my, Runnable action) {
        boolean hov = in(mx, my, x, y, w, h);
        float k = k();
        int radius = Math.max(5, Math.round(8 * k));
        Render2D.rounded(ctx, x, y, w, h, radius, hov ? ROW_HOVER : ROW);
        ctx.fill(x + radius, y, x + w - radius, y + 1, hov ? 0x40FFFFFF : 0x1CFFFFFF);

        int is = Math.max(11, Math.round(15 * k));
        int ix = x + Math.round(11 * k);
        int iy = y + (h - is) / 2;
        int tint = iconId == ICON_ACCOUNT ? 0xFF7DA2FF : hov ? 0xFFFFFFFF : 0xFFC1C6D0;
        icon(ctx, iconId, ix, iy, is, tint);

        int tx = ix + is + Math.round(8 * k);
        int max = w - (tx - x) - Math.round(10 * k);
        String label = textRenderer.trimToWidth(title, Math.max(1, max));
        ctx.drawText(textRenderer, label, tx, y + (h - 9) / 2 + 1, 0xFFE8EAF0, false);
        hits.add(new Hit(x, y, w, h, action));
    }

    private void compactRow(DrawContext ctx, int x, int y, int w, int h, String title,
                            Identifier iconId, int mx, int my, Runnable action) {
        boolean hov = in(mx, my, x, y, w, h);
        float k = k();
        int radius = Math.max(5, Math.round(8 * k));
        Render2D.rounded(ctx, x, y, w, h, radius, hov ? ROW_HOVER : ROW);
        ctx.fill(x + radius, y, x + w - radius, y + 1, hov ? 0x40FFFFFF : 0x1CFFFFFF);

        int is = Math.max(10, Math.round(13 * k));
        boolean withIcon = w >= Math.round(78 * k);
        int color = hov ? 0xFFFFFFFF : 0xFFC1C6D0;
        String label = textRenderer.trimToWidth(title, w - Math.round(12 * k) - (withIcon ? is + 6 : 0));
        if (withIcon) {
            int ix = x + Math.round(9 * k);
            int iy = y + (h - is) / 2;
            icon(ctx, iconId, ix, iy, is, color);
            ctx.drawText(textRenderer, label, ix + is + Math.round(6 * k), y + (h - 9) / 2 + 1, 0xFFE8EAF0, false);
        } else {
            ctx.drawText(textRenderer, label, x + (w - textRenderer.getWidth(label)) / 2, y + (h - 9) / 2 + 1, 0xFFE8EAF0, false);
        }
        hits.add(new Hit(x, y, w, h, action));
    }

    private void drawLinks(DrawContext ctx, int mx, int my) {
        List<Link> links = new ArrayList<>();
        links.add(new Link("Язык", () -> {
            if (client != null) open(new LanguageOptionsScreen(this, client.options, client.getLanguageManager()));
        }));
        if (client != null && client.isRealmsEnabled()) {
            links.add(new Link("Realms", () -> open(new RealmsMainScreen(this))));
        }
        if (modsAvailable) links.add(new Link("Моды", this::openMods));

        int sep = 14;
        int total = -sep;
        for (Link l : links) total += textRenderer.getWidth(l.label()) + sep;
        int x = width - Math.max(16, Math.round(width * 0.018f)) - total;
        int y = height - 18;
        for (Link l : links) {
            int lw = textRenderer.getWidth(l.label());
            boolean hov = in(mx, my, x - 3, y - 3, lw + 6, 15);
            ctx.drawText(textRenderer, l.label(), x, y, hov ? 0xFFFFFFFF : 0xFFB6BBC6, false);
            if (hov) ctx.fill(x, y + 10, x + lw, y + 11, 0x99FFFFFF);
            hits.add(new Hit(x - 3, y - 3, lw + 6, 15, l.action()));
            x += lw + sep;
        }
    }

    // ------------------------------------------------------------------ панель оформления

    private int drawerWidth() {
        return Math.min(width - 24, Math.max(250, Math.round(width * 0.40f)));
    }

    private int drawerX() {
        return Math.round((ease(drawer) - 1f) * (drawerWidth() + 10f));
    }

    private void drawDrawer(DrawContext ctx, int mx, int my) {
        if (drawer <= 0.001f) return;
        float k = k();
        int dw = drawerWidth();
        int dx = drawerX();

        ctx.fill(dx, 0, dx + dw, height, 0xF40A0C10);
        ctx.fill(dx + dw - 1, 0, dx + dw, height, 0x30FFFFFF);
        for (int i = 1; i <= 6; i++) {
            ctx.fill(dx + dw + i - 1, 0, dx + dw + i, height, (0x22 / i) << 24);
        }

        int dp = Math.max(14, Math.round(16 * k));
        int titleY = Math.max(14, Math.round(18 * k));
        textScaled(ctx, "Фон меню", dx + dp, titleY, 1.25f * k, TEXT, true);
        ctx.drawText(textRenderer, "Оформление главного меню", dx + dp, titleY + Math.round(19 * k), FAINT, false);

        int cs = Math.max(13, Math.round(16 * k));
        int cx = dx + dw - dp - cs;
        int cy = titleY;
        boolean closeHover = in(mx, my, cx - 4, cy - 4, cs + 8, cs + 8);
        if (closeHover) Render2D.rounded(ctx, cx - 4, cy - 4, cs + 8, cs + 8, Math.round(6 * k), 0x30FFFFFF);
        icon(ctx, ICON_CLOSE, cx, cy, cs, closeHover ? 0xFFFFFFFF : 0xFFB8BDC8);
        drawerHits.add(new Hit(cx - 4, cy - 4, cs + 8, cs + 8, () -> drawerOpen = false));

        int listTop = titleY + Math.round(50 * k);
        int bottom = dp;
        int dg = Math.max(4, Math.round(6 * k));
        int vanillaH = Math.max(30, Math.round(40 * k));
        int avail = height - listTop - bottom - vanillaH - dg * 4;
        int rh = clamp(Math.round((avail - dg * 3) / 4f), 26, 72);

        int x = dx + dp;
        int w = dw - dp * 2;
        int y = listTop;
        for (int i = 0; i < TitleBackgrounds.PRESETS.length; i++) {
            presetRow(ctx, x, y, w, rh, i, mx, my);
            y += rh + dg;
        }
        y += dg;
        vanillaRow(ctx, x, y, w, vanillaH, mx, my);

        int fy = y + vanillaH + Math.round(12 * k);
        if (fy + 10 < height - dp) {
            ctx.drawText(textRenderer, "Выбор сохраняется автоматически", x, fy, 0xFF6E7482, false);
        }
    }

    private void presetRow(DrawContext ctx, int x, int y, int w, int h, int index, int mx, int my) {
        boolean sel = TitleMenuConfig.background() == index;
        boolean hov = in(mx, my, x, y, w, h);
        Render2D.rounded(ctx, x, y, w, h, 6, sel ? CARD_SEL : hov ? CARD_HOVER : CARD);
        if (sel) {
            int inset = Math.max(3, h / 5);
            ctx.fill(x, y + inset, x + 2, y + h - inset, ACCENT);
        }

        int th = Math.max(18, h - 10);
        int tw = Math.max(24, Math.round(th * 16f / 9f));
        int tx = x + 5;
        int ty = y + 5;
        Identifier id = TitleBackgrounds.preview(index);
        if (id != null) {
            // drawTexture считает w/h ещё и областью выборки из текстуры, поэтому
            // рисуем полное превью 320×180 через масштабирующую матрицу.
            Compat.push(ctx);
            Compat.translate(ctx, tx, ty, 0);
            Compat.scale(ctx, tw / 320f, th / 180f, 1);
            Compat.tex(ctx, id, 0, 0, 0f, 0f, 320, 180, 320, 180);
            Compat.pop(ctx);
        } else {
            ctx.fill(tx, ty, tx + tw, ty + th, 0xFF1D222B);
        }
        Render2D.outline(ctx, tx - 1, ty - 1, tw + 2, th + 2, 0x30FFFFFF);

        int nameX = tx + tw + 8;
        int nameW = w - (nameX - x) - 24;
        String name = textRenderer.trimToWidth(TitleBackgrounds.PRESETS[index].name(), Math.max(1, nameW));
        ctx.drawText(textRenderer, name, nameX, y + (h - 9) / 2 + 1, sel ? 0xFFFFFFFF : 0xFFD6DAE2, false);

        if (sel) {
            int check = Math.max(10, Math.min(16, h / 3));
            icon(ctx, ICON_CHECK, x + w - check - 8, y + (h - check) / 2, check, ACCENT);
        }
        drawerHits.add(new Hit(x, y, w, h, () -> select(index)));
    }

    private void vanillaRow(DrawContext ctx, int x, int y, int w, int h, int mx, int my) {
        boolean hov = in(mx, my, x, y, w, h);
        Render2D.rounded(ctx, x, y, w, h, 6, hov ? CARD_HOVER : CARD);

        int ih = Math.max(18, h - 10);
        int iw = Math.max(24, Math.round(ih * 16f / 9f));
        int ix = x + 5;
        int iy = y + 5;
        int horizon = iy + ih * 3 / 4;
        ctx.fillGradient(ix, iy, ix + iw, horizon, 0xFF79B7F0, 0xFFBBDDF7);
        ctx.fillGradient(ix, horizon, ix + iw, iy + ih, 0xFF57A04A, 0xFF2D5726);
        ctx.fill(ix, horizon, ix + iw, horizon + 1, 0xFF3E7A32);
        Render2D.outline(ctx, ix - 1, iy - 1, iw + 2, ih + 2, 0x30FFFFFF);

        int nameX = ix + iw + 8;
        boolean two = h >= 38;
        int nameY = y + (h - 9) / 2 + 1 - (two ? 5 : 0);
        ctx.drawText(textRenderer, "Обычное меню", nameX, nameY, 0xFFE8EAF0, false);
        if (two) {
            ctx.drawText(textRenderer, "Ванильный экран Minecraft", nameX, nameY + 12, FAINT, false);
        }
        drawerHits.add(new Hit(x, y, w, h, this::useVanilla));
    }

    // ------------------------------------------------------------------ действия

    private void select(int index) {
        TitleMenuConfig.setBackground(index);
        TitleBackgrounds.begin(index);
    }

    private void useVanilla() {
        TitleMenuConfig.setCustom(false);
        if (client != null) client.setScreen(new TitleScreen());
    }

    private void open(Screen screen) {
        if (client != null) client.setScreen(screen);
    }

    private void openMods() {
        try {
            Class<?> c = findModsScreen();
            if (c == null) return;
            Screen s = (Screen) c.getConstructor(Screen.class).newInstance(this);
            open(s);
        } catch (Throwable ignored) {}
    }

    private static Class<?> findModsScreen() {
        try {
            return Class.forName(MODS_SCREEN);
        } catch (Throwable e) {
            return null;
        }
    }

    /** Кнопка возврата фирменного меню на ванильном экране. */
    public static void addSwitchButton(MinecraftClient client, Screen screen) {
        for (ClickableWidget widget : Screens.getButtons(screen)) {
            if (widget instanceof ButtonWidget b && b.getMessage().getString().equals("Меню OCL")) return;
        }
        Screens.getButtons(screen).add(ButtonWidget.builder(Text.literal("Меню OCL"), b -> {
            TitleMenuConfig.setCustom(true);
            client.setScreen(new OclTitleScreen());
        }).dimensions(6, 6, 84, 20).build());
    }

    // ------------------------------------------------------------------ ввод

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);

        if (drawerOpen) {
            for (Hit h : drawerHits) {
                if (h.in(mx, my)) {
                    click();
                    h.action().run();
                    return true;
                }
            }
            int dw = drawerWidth();
            int dx = drawerX();
            if (mx < dx || mx >= dx + dw) {
                drawerOpen = false;
                click();
            }
            return true;
        }

        for (Hit h : hits) {
            if (h.in(mx, my)) {
                click();
                h.action().run();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE && drawerOpen) {
            drawerOpen = false;
            click();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    private void click() {
        if (client != null) client.getSoundManager().play(Compat.uiSound(SoundEvents.UI_BUTTON_CLICK.value(), 1f, 1f));
    }

    // ------------------------------------------------------------------ мелкие помощники

    private static Identifier icon(String name) {
        return Identifier.of("oclclient", "textures/gui/title/" + name + ".png");
    }

    private void icon(DrawContext ctx, Identifier id, int x, int y, int size, int color) {
        // Текстуры иконок — 24×24, а рисуем мы их меньшего размера. drawTexture берёт
        // из текстуры область размером с место назначения, поэтому масштабируем матрицей,
        // иначе от иконки остаётся только левый верхний угол.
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

    private void textScaled(DrawContext ctx, String s, float x, float y, float scale, int color, boolean shadow) {
        Compat.push(ctx);
        Compat.translate(ctx, x, y, 0);
        Compat.scale(ctx, scale, scale, 1);
        ctx.drawText(textRenderer, s, 0, 0, color, shadow);
        Compat.pop(ctx);
    }

    private float k() {
        return clampF(height / 480f, 0.62f, 1.15f);
    }

    private static float clampF(float v, float min, float max) {
        return v < min ? min : Math.min(v, max);
    }

    private static int clamp(int v, int min, int max) {
        return v < min ? min : Math.min(v, max);
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static float ease(float t) {
        float u = 1f - Math.max(0f, Math.min(1f, t));
        return 1f - u * u * u;
    }
}
