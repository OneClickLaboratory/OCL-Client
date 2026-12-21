package dev.ocl.client.gui.title;

import dev.ocl.client.gui.ClickGuiScreen;
import dev.ocl.client.gui.OclScreen;
import dev.ocl.client.gui.menu.Icons;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Render2D;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.option.LanguageOptionsScreen;
import net.minecraft.client.gui.screen.option.OptionsScreen;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.client.gui.screen.world.SymlinkWarningScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.option.ServerList;
import net.minecraft.client.realms.gui.screen.RealmsMainScreen;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.world.level.storage.LevelStorage;
import net.minecraft.world.level.storage.LevelSummary;
import org.lwjgl.glfw.GLFW;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Главное меню OCL: фон-пейзаж, тёмная панель слева, ник из сессии, кнопки игры,
 * превью фонов справа сверху и выдвижная панель оформления (шестерёнка).
 *
 * Экран подменяет ванильный TitleScreen. Вернуть обычное меню можно в панели
 * оформления; на ванильном экране появится кнопка «Меню OCL» для возврата.
 */
public final class OclTitleScreen extends OclScreen {
    private static final String MODS_SCREEN = "com.terraformersmc.modmenu.gui.ModsScreen";

    private static final int ROW        = 0xC414171D;
    private static final int ROW_HOVER  = 0xD820242C;
    private static final int PRIMARY    = 0xEDF1F4F8;
    private static final int PRIMARY_HI = 0xFFFFFFFF;
    private static final int TEXT       = 0xFFF2F4F8;
    private static final int DIM        = 0xFFA4AAB6;
    private static final int FAINT      = 0xFF7A818E;
    private static final int ACCENT     = 0xFF5B8CFF;
    private static final int CARD       = 0x8A14171D;
    private static final int CARD_HOVER = 0x9C20242C;
    private static final int CARD_SEL   = 0xB0262A33;

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private record Link(String label, Runnable action) {}

    private record Tip(int x, int y, int w, int h, String text) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private record DdItem(String title, String icon, Identifier iconTex, Runnable action, boolean danger) {
        DdItem(String title, String icon, Runnable action, boolean danger) {
            this(title, icon, null, action, danger);
        }

        boolean enabled() { return action != null; }
    }

    private static final class DdColumn {
        final List<DdItem> items = new ArrayList<>();
        final List<DdItem> footer = new ArrayList<>();
    }

    private static final class IconTex {
        final Identifier id;
        String signature;
        NativeImageBackedTexture texture;

        IconTex(Identifier id) {
            this.id = id;
        }
    }

    private interface IconSource {
        NativeImage read() throws Exception;
    }

    private static final String[] DD_TABS = {"Одиночная игра", "Сетевая игра", "Возможности"};
    private static final String[] DD_TAB_ICONS = {"person", "world", "settings"};

    private final List<Hit> hits = new ArrayList<>();
    private final List<Hit> drawerHits = new ArrayList<>();
    private final List<Tip> tips = new ArrayList<>();

    private boolean drawerOpen;
    private float drawer;
    private long lastFrame = System.currentTimeMillis();
    private boolean modsAvailable;
    private TitleFonts.Choice fontChoice = TitleFonts.Choice.VANILLA;

    // новое меню: вкладки и выпадающие колонки
    private boolean dropdownLayout = true;
    private boolean ddTabsBottom;
    private final float[] ddAnim = new float[3];
    private int ddActive = -1;
    private final int[] ddTabX = new int[3];
    private final int[] ddTabW = new int[3];
    private final int[] ddPanelX = new int[3];
    private final int[] ddPanelY = new int[3];
    private final int[] ddPanelW = new int[3];
    private final int[] ddPanelH = new int[3];
    private final int[] ddMaxScroll = new int[3];
    private final float[] ddScroll = new float[3];
    private int ddTabY, ddTabH, ddPanelRow, ddPanelPad;
    private int ddPanelIcon, ddPanelPadL, ddPanelIconGap, ddPanelPadR, ddPanelArrow;
    private List<DdColumn> ddColumns;

    // сохранённые миры и серверы для колонок
    private List<LevelSummary> worlds = List.of();
    private List<ServerInfo> servers = List.of();
    private boolean worldsLoading;
    private int worldsRequest;
    private long worldsRefreshedAt;

    // иконки миров и фавиконки серверов (динамические текстуры)
    private final Map<String, IconTex> iconCache = new HashMap<>();
    private final Map<String, Identifier> worldIcons = new HashMap<>();
    private final Map<String, Identifier> serverIcons = new HashMap<>();
    private int iconTexSeq;

    // раскладка панели, пересчитывается каждый кадр
    private int panelX, panelY, panelW, panelH, pad, rowH, gap;

    public OclTitleScreen() {
        super(Text.literal("OCL-Client"));
    }

    @Override
    protected void init() {
        TitleBackgrounds.preload();
        TitleBackgrounds.begin(TitleMenuConfig.background());
        fontChoice = TitleMenuConfig.font();
        dropdownLayout = TitleMenuConfig.layoutDropdown();
        ddTabsBottom = TitleMenuConfig.tabsBottom();
        ddActive = -1;
        ddColumns = null;
        for (int i = 0; i < ddAnim.length; i++) {
            ddAnim[i] = 0f;
            ddScroll[i] = 0f;
            ddMaxScroll[i] = 0;
        }
        modsAvailable = findModsScreen() != null;
        refreshWorlds();
        loadServers();
    }

    @Override public boolean shouldPause() { return false; }
    @Override public boolean shouldCloseOnEsc() { return false; }

    @Override
    public void close() {
        // Обычный Screen.close() выставил бы currentScreen = null; на главном меню это не нужно.
        if (drawerOpen) drawerOpen = false;
    }

    @Override
    public void removed() {
        // Отменяем фоновую загрузку и освобождаем динамические текстуры иконок.
        worldsRequest++;
        destroyAllIcons();
        super.removed();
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

        if (!TitleBackgrounds.draw(ctx, width, height, mx, my)) {
            ctx.fillGradient(0, 0, width, height, 0xFF1A2230, 0xFF090B10);
        }
        ctx.fill(0, 0, width, height, 0x1C000000);

        if (dropdownLayout) {
            if (drawer < 0.999f) drawDropdownLayout(ctx, mx, my, dt);
        } else {
            // Меню прячем, когда шторка полностью открыта: так ник и строки
            // гарантированно не просвечивают сквозь настройки.
            if (drawer < 0.999f) drawPanel(ctx, mx, my);
            drawLinks(ctx, mx, my);
        }
        drawDrawer(ctx, mx, my);

        for (Tip t : tips) {
            if (t.in(mx, my)) drawTooltip(ctx, t.text(), mx, my);
        }
    }

    private void drawPanel(DrawContext ctx, int mx, int my) {
        float k = k();
        pad = Math.max(9, Math.round(15 * k));
        rowH = Math.max(23, Math.round(38 * k));
        gap = Math.max(3, Math.round(6 * k));
        int headerH = Math.round(72 * k);
        panelW = clamp(Math.round(width * 0.30f), Math.round(230 * k), 350);
        panelH = pad * 2 + headerH + rowH * 4 + gap * 3;
        panelX = Math.max(12, Math.round(width * 0.022f));
        panelY = Math.max(8, (height - panelH) / 2);
        if (panelY + panelH > height - 8) panelY = Math.max(8, height - 8 - panelH);

        // Фон не перекрываем: кнопки и текст лежат прямо на пейзаже.
        int x = panelX + pad;
        int y = panelY + pad;

        // Шапка: приветствие и ник
        text(ctx, "С возвращением,", x, y, DIM, true);
        String nick = client != null && client.getSession() != null ? client.getSession().getUsername() : "Игрок";
        float ns = 1.55f * k;
        int gear = Math.max(14, Math.round(18 * k));
        int gearX = panelX + panelW - pad - gear;
        int maxNick = Math.max(40, Math.round((gearX - x - 8) / ns));
        String nickText = nick + ".";
        if (textWidth(nickText) > maxNick) {
            nickText = trim(nick, Math.max(1, maxNick - textWidth("…"))) + "…";
        }
        textScaled(ctx, nickText, x, y + Math.round(11 * k), ns, TEXT, true);
        text(ctx, "Выберите сервер, чтобы начать играть.", x, y + Math.round(39 * k), FAINT, true);

        // Шестерёнка: панель оформления
        int gearY = y - Math.round(2 * k);
        boolean gearHover = in(mx, my, gearX - 4, gearY - 4, gear + 8, gear + 8);
        if (gearHover) {
            Render2D.rounded(ctx, gearX - 4, gearY - 4, gear + 8, gear + 8, Math.round(6 * k), 0x33FFFFFF);
        }
        Icons.drawGoogle(ctx, "settings", gearX, gearY, gear, gearHover ? 0xFFFFFFFF : 0xFFDCE0E8);
        hits.add(new Hit(gearX - 4, gearY - 4, gear + 8, gear + 8, () -> drawerOpen = true));
        tips.add(new Tip(gearX - 4, gearY - 4, gear + 8, gear + 8, "Настройки меню"));

        // Кнопки
        int rx = panelX + pad;
        int rw = panelW - pad * 2;
        int ry = panelY + pad + headerH;

        primaryRow(ctx, rx, ry, rw, rowH, "Сетевая игра", "Серверы и друзья", "world", mx, my,
                () -> open(new MultiplayerScreen(this)));
        ry += rowH + gap;
        darkRow(ctx, rx, ry, rw, rowH, "Одиночная игра", "person", mx, my,
                () -> open(new SelectWorldScreen(this)));
        ry += rowH + gap;
        darkRow(ctx, rx, ry, rw, rowH, "Сменить аккаунт", "group", mx, my,
                () -> open(new AccountScreen(this)));
        ry += rowH + gap;

        int half = (rw - gap) / 2;
        compactRow(ctx, rx, ry, half, rowH, "Настройки", "tune", mx, my,
                () -> open(new OptionsScreen(this, client == null ? null : client.options)));
        compactRow(ctx, rx + half + gap, ry, rw - half - gap, rowH, "Выйти", "power", mx, my,
                () -> { if (client != null) client.scheduleStop(); });
    }

    private void primaryRow(DrawContext ctx, int x, int y, int w, int h, String title, String sub,
                            String iconName, int mx, int my, Runnable action) {
        boolean hov = in(mx, my, x, y, w, h);
        float k = k();
        Render2D.rounded(ctx, x, y, w, h, Math.max(5, Math.round(8 * k)), hov ? PRIMARY_HI : PRIMARY);
        int tx = x + Math.round(12 * k);
        text(ctx, title, tx, y + Math.round(7 * k), 0xFF15171C, false);
        if (h >= 32) {
            text(ctx, sub, tx, y + Math.round(21 * k), 0xFF555B66, false);
        }
        int is = Math.max(12, Math.round(15 * k));
        int ix = x + w - Math.round(12 * k) - is;
        Icons.drawGoogle(ctx, iconName, ix, y + (h - is) / 2, is, 0xFF252A33);
        hits.add(new Hit(x, y, w, h, action));
    }

    private void darkRow(DrawContext ctx, int x, int y, int w, int h, String title,
                         String iconName, int mx, int my, Runnable action) {
        boolean hov = in(mx, my, x, y, w, h);
        float k = k();
        int radius = Math.max(5, Math.round(8 * k));
        Render2D.rounded(ctx, x, y, w, h, radius, hov ? ROW_HOVER : ROW);
        ctx.fill(x + radius, y, x + w - radius, y + 1, hov ? 0x40FFFFFF : 0x1CFFFFFF);

        int is = Math.max(11, Math.round(15 * k));
        int ix = x + Math.round(11 * k);
        int iy = y + (h - is) / 2;
        int tint = "group".equals(iconName) ? 0xFF7DA2FF : hov ? 0xFFFFFFFF : 0xFFC1C6D0;
        Icons.drawGoogle(ctx, iconName, ix, iy, is, tint);

        int tx = ix + is + Math.round(8 * k);
        int max = w - (tx - x) - Math.round(10 * k);
        String label = trim(title, Math.max(1, max));
        text(ctx, label, tx, y + (h - 9) / 2 + 1, 0xFFE8EAF0, false);
        hits.add(new Hit(x, y, w, h, action));
    }

    private void compactRow(DrawContext ctx, int x, int y, int w, int h, String title,
                            String iconName, int mx, int my, Runnable action) {
        boolean hov = in(mx, my, x, y, w, h);
        float k = k();
        int radius = Math.max(5, Math.round(8 * k));
        Render2D.rounded(ctx, x, y, w, h, radius, hov ? ROW_HOVER : ROW);

        int is = Math.max(10, Math.round(13 * k));
        boolean withIcon = w >= Math.round(78 * k);
        int color = hov ? 0xFFFFFFFF : 0xFFC1C6D0;
        String label = trim(title, w - Math.round(12 * k) - (withIcon ? is + 6 : 0));
        if (withIcon) {
            int ix = x + Math.round(9 * k);
            int iy = y + (h - is) / 2;
            Icons.drawGoogle(ctx, iconName, ix, iy, is, color);
            text(ctx, label, ix + is + Math.round(6 * k), y + (h - 9) / 2 + 1, 0xFFE8EAF0, false);
        } else {
            text(ctx, label, x + (w - textWidth(label)) / 2, y + (h - 9) / 2 + 1, 0xFFE8EAF0, false);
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
        for (Link l : links) total += textWidth(l.label()) + sep;
        int x = width - Math.max(16, Math.round(width * 0.018f)) - total;
        int y = height - 18;
        for (Link l : links) {
            int lw = textWidth(l.label());
            boolean hov = in(mx, my, x - 3, y - 3, lw + 6, 15);
            text(ctx, l.label(), x, y, hov ? 0xFFFFFFFF : 0xFFB6BBC6, false);
            if (hov) ctx.fill(x, y + 10, x + lw, y + 11, 0x99FFFFFF);
            hits.add(new Hit(x - 3, y - 3, lw + 6, 15, l.action()));
            x += lw + sep;
        }
    }

    // ------------------------------------------------------------------ новое меню: вкладки и колонки

    private List<DdColumn> buildDropdownColumns() {
        List<DdColumn> cols = new ArrayList<>();

        DdColumn single = new DdColumn();
        if (worldsLoading && worlds.isEmpty()) {
            single.items.add(new DdItem("Загрузка миров…", "refresh", null, false));
        } else if (worlds.isEmpty()) {
            single.items.add(new DdItem("Миров пока нет", "folder", null, false));
        } else {
            for (LevelSummary summary : worlds) {
                String title = summary.getDisplayName();
                if (title == null || title.isBlank()) title = summary.getName();
                Identifier logo = summary.getName() == null ? null : worldIcons.get(summary.getName());
                single.items.add(new DdItem(title, "play", logo, () -> launchWorld(summary), false));
            }
        }
        single.footer.add(new DdItem("Создать новый мир", "add", this::openCreateWorld, false));
        single.footer.add(new DdItem("Все миры", "folder", () -> open(new SelectWorldScreen(this)), false));
        cols.add(single);

        DdColumn multi = new DdColumn();
        if (servers.isEmpty()) {
            multi.items.add(new DdItem("Серверов пока нет", "dns", null, false));
        } else {
            for (int si = 0; si < servers.size(); si++) {
                ServerInfo info = servers.get(si);
                String title = info.name;
                if (title == null || title.isBlank()) title = info.address;
                if (title == null || title.isBlank()) title = "Сервер";
                Identifier logo = serverIcons.get(serverIconKey(info, si));
                multi.items.add(new DdItem(title, "dns", logo, () -> connectServer(info), false));
            }
        }
        multi.footer.add(new DdItem("Все серверы", "list", () -> open(new MultiplayerScreen(this)), false));
        if (client != null && client.isRealmsEnabled()) {
            multi.footer.add(new DdItem("Realms", "group", () -> open(new RealmsMainScreen(this)), false));
        }
        multi.footer.add(new DdItem("Сменить аккаунт", "account", () -> open(new AccountScreen(this)), false));
        cols.add(multi);

        DdColumn extra = new DdColumn();
        extra.items.add(new DdItem("Настройки OCL", "settings", () -> openOclCategory("settings"), false));
        extra.items.add(new DdItem("Настройки Minecraft", "tune", () -> {
            if (client != null) open(new OptionsScreen(this, client.options));
        }, false));
        extra.items.add(new DdItem("Облако", "cloud", () -> openOclCategory("cloud"), false));
        extra.items.add(new DdItem("Настройки меню", "menu", () -> drawerOpen = true, false));
        extra.items.add(new DdItem("Язык", "translate", () -> {
            if (client != null) open(new LanguageOptionsScreen(this, client.options, client.getLanguageManager()));
        }, false));
        if (modsAvailable) extra.items.add(new DdItem("Моды", "extension", this::openMods, false));
        extra.items.add(new DdItem("Выйти из игры", "power", () -> {
            if (client != null) client.scheduleStop();
        }, true));
        cols.add(extra);
        return cols;
    }

    private void refreshWorlds() {
        if (client == null) {
            worlds = List.of();
            worldsLoading = false;
            refreshWorldIcons();
            ddColumns = null;
            return;
        }
        final int req = ++worldsRequest;
        worldsLoading = true;
        worldsRefreshedAt = System.currentTimeMillis();
        try {
            LevelStorage.LevelList list = client.getLevelStorage().getLevelList();
            client.getLevelStorage().loadSummaries(list).whenComplete((summaries, error) -> {
                Runnable apply = () -> {
                    if (req != worldsRequest) return;
                    worldsLoading = false;
                    if (error != null || summaries == null) {
                        worlds = List.of();
                    } else {
                        List<LevelSummary> sorted = new ArrayList<>(summaries);
                        sorted.sort(Comparator.comparingLong(LevelSummary::getLastPlayed).reversed());
                        worlds = sorted;
                    }
                    refreshWorldIcons();
                    ddColumns = null;
                };
                if (client != null) client.execute(apply);
            });
        } catch (Throwable t) {
            worldsLoading = false;
            worlds = List.of();
            refreshWorldIcons();
            ddColumns = null;
        }
    }

    private void loadServers() {
        if (client == null) {
            servers = List.of();
            refreshServerIcons();
            ddColumns = null;
            return;
        }
        try {
            ServerList list = new ServerList(client);
            list.loadFile();
            List<ServerInfo> loaded = new ArrayList<>();
            for (int i = 0; i < list.size(); i++) {
                ServerInfo info = list.get(i);
                if (info != null) loaded.add(info);
            }
            servers = loaded;
        } catch (Throwable t) {
            servers = List.of();
        }
        refreshServerIcons();
        ddColumns = null;
    }

    private static String serverIconKey(ServerInfo info, int index) {
        String address = info == null || info.address == null ? "" : info.address.trim();
        return address.isEmpty() ? "server#" + index : address;
    }

    private void refreshWorldIcons() {
        Map<String, Identifier> fresh = new HashMap<>();
        if (client != null) {
            for (LevelSummary summary : worlds) {
                String name = summary.getName();
                if (name == null || name.isEmpty()) continue;
                Identifier id = loadWorldIcon(name, summary);
                if (id != null) fresh.put(name, id);
            }
        }
        pruneIconGroup("w:", fresh.keySet());
        worldIcons.clear();
        worldIcons.putAll(fresh);
    }

    private Identifier loadWorldIcon(String name, LevelSummary summary) {
        if (client == null) return null;
        Path path;
        try {
            path = summary.getIconPath();
        } catch (Throwable t) {
            return null;
        }
        if (path == null) return null;
        try {
            if (!Files.isRegularFile(path)) return null;
            String sig = path + "|" + Files.getLastModifiedTime(path).toMillis() + "|" + Files.size(path);
            final Path iconPath = path;
            return loadIcon("w:" + name, sig, () -> {
                try (InputStream in = Files.newInputStream(iconPath)) {
                    return NativeImage.read(in);
                }
            });
        } catch (Throwable t) {
            return null;
        }
    }

    private void refreshServerIcons() {
        Map<String, Identifier> fresh = new HashMap<>();
        if (client != null) {
            for (int i = 0; i < servers.size(); i++) {
                ServerInfo info = servers.get(i);
                String key = serverIconKey(info, i);
                byte[] favicon = info.getFavicon();
                if (favicon == null || favicon.length == 0) continue;
                String sig = favicon.length + ":" + Arrays.hashCode(favicon);
                final byte[] bytes = favicon;
                Identifier id = loadIcon("s:" + key, sig, () -> NativeImage.read(bytes));
                if (id != null) fresh.put(key, id);
            }
        }
        pruneIconGroup("s:", fresh.keySet());
        serverIcons.clear();
        serverIcons.putAll(fresh);
    }

    private Identifier loadIcon(String cacheKey, String signature, IconSource source) {
        if (client == null) return null;
        IconTex entry = iconCache.get(cacheKey);
        if (entry == null) {
            entry = new IconTex(Identifier.of("oclclient", "title_icon/" + (iconTexSeq++)));
            iconCache.put(cacheKey, entry);
        } else if (entry.texture != null && signature.equals(entry.signature)) {
            return entry.id;
        }
        if (entry.texture != null) destroyIcon(entry);

        NativeImage image = null;
        NativeImageBackedTexture texture = null;
        try {
            image = source.read();
            if (image == null) {
                entry.signature = null;
                return null;
            }
            texture = Compat.nativeTex(image, false);
            image = null; // картинкой теперь владеет текстура
            client.getTextureManager().registerTexture(entry.id, texture);
            entry.texture = texture;
            entry.signature = signature;
            return entry.id;
        } catch (Throwable t) {
            if (texture != null) {
                try { texture.close(); } catch (Throwable ignored) {}
            } else if (image != null) {
                try { image.close(); } catch (Throwable ignored) {}
            }
            entry.signature = null;
            return null;
        }
    }

    private void destroyIcon(IconTex entry) {
        if (entry == null) return;
        if (entry.texture != null) {
            entry.texture = null;
            if (client != null) {
                try { client.getTextureManager().destroyTexture(entry.id); } catch (Throwable ignored) {}
            }
        }
        entry.signature = null;
    }

    private void pruneIconGroup(String prefix, Set<String> keepKeys) {
        iconCache.entrySet().removeIf(e -> {
            if (!e.getKey().startsWith(prefix)) return false;
            if (keepKeys.contains(e.getKey().substring(prefix.length()))) return false;
            destroyIcon(e.getValue());
            return true;
        });
    }

    private void destroyAllIcons() {
        for (IconTex entry : iconCache.values()) destroyIcon(entry);
        iconCache.clear();
        worldIcons.clear();
        serverIcons.clear();
    }

    private void launchWorld(LevelSummary summary) {
        if (client == null || summary == null) return;
        if (summary instanceof LevelSummary.SymlinkLevelSummary) {
            client.setScreen(SymlinkWarningScreen.world(() -> client.setScreen(new SelectWorldScreen(this))));
            return;
        }
        if (!summary.isSelectable()) {
            open(new SelectWorldScreen(this));
            return;
        }
        client.createIntegratedServerLoader().start(summary.getName(), () -> client.setScreen(this));
    }

    private void openCreateWorld() {
        if (client == null) return;
        try {
            // 1.21.4: CreateWorldScreen.show(MinecraftClient, Screen parent)
            Method m = CreateWorldScreen.class.getMethod("show", MinecraftClient.class, Screen.class);
            m.invoke(null, client, this);
            return;
        } catch (NoSuchMethodException ignored) {
            // 1.21.11+: CreateWorldScreen.show(MinecraftClient, Runnable onClosed)
        } catch (Throwable t) {
            open(new SelectWorldScreen(this));
            return;
        }
        try {
            Method m = CreateWorldScreen.class.getMethod("show", MinecraftClient.class, Runnable.class);
            m.invoke(null, client, (Runnable) () -> client.setScreen(this));
        } catch (Throwable t) {
            open(new SelectWorldScreen(this));
        }
    }

    private void connectServer(ServerInfo info) {
        if (client == null || info == null) return;
        String address = info.address == null ? "" : info.address.trim();
        if (address.isEmpty()) {
            open(new MultiplayerScreen(this));
            return;
        }
        ConnectScreen.connect(this, client, ServerAddress.parse(address), info, false, null);
    }

    private void openOclCategory(String id) {
        ClickGuiScreen gui = ClickGuiScreen.create(this);
        if (gui == null) return;
        gui.openCategory(id);
        open(gui);
    }

    private void drawDropdownLayout(DrawContext ctx, int mx, int my, float dt) {
        float k = k();
        if (ddColumns == null) ddColumns = buildDropdownColumns();
        List<DdColumn> columns = ddColumns;

        // Вкладки компактные и встроены в верхний или нижний край экрана.
        ddTabH = Math.max(20, Math.round(23 * k));
        ddPanelRow = Math.max(18, Math.round(20 * k));
        ddPanelPad = Math.max(3, Math.round(4 * k));
        ddTabY = ddTabsBottom ? height - ddTabH : 0;

        int gap = Math.max(4, Math.round(5 * k));
        int tabPadX = Math.max(8, Math.round(9 * k));
        int tabIcon = Math.max(10, Math.round(11 * k));
        int tabArrow = Math.max(9, Math.round(10 * k));
        int tabIconGap = Math.max(3, Math.round(4 * k));
        int arrowGap = Math.max(2, Math.round(3 * k));

        float tabScale = clampF(0.86f * k, 0.74f, 0.96f);
        int total = 0;
        for (int guard = 0; guard < 16; guard++) {
            total = 0;
            for (int i = 0; i < DD_TABS.length; i++) {
                int lw = Math.round(textWidth(DD_TABS[i]) * tabScale);
                ddTabW[i] = Math.max(Math.round(80 * k),
                        tabPadX * 2 + tabIcon + tabIconGap + lw + arrowGap + tabArrow);
                total += ddTabW[i] + (i > 0 ? gap : 0);
            }
            if (total <= width - 24 || tabScale <= 0.60f) break;
            tabScale = Math.max(0.60f, tabScale - 0.05f);
        }
        int tabX = Math.max(8, (width - total) / 2);
        for (int i = 0; i < DD_TABS.length; i++) {
            ddTabX[i] = tabX;
            tabX += ddTabW[i] + gap;
        }

        int rowH = ddPanelRow;
        int padPanel = ddPanelPad;
        ddPanelIcon = Math.max(12, Math.round(14 * k));
        ddPanelPadL = Math.max(8, Math.round(9 * k));
        ddPanelIconGap = Math.max(5, Math.round(6 * k));
        ddPanelPadR = Math.max(8, Math.round(9 * k));
        ddPanelArrow = Math.max(9, Math.round(10 * k));
        int rowIcon = ddPanelIcon;
        int rowPadL = ddPanelPadL;
        int rowIconGap = ddPanelIconGap;
        int rowPadR = ddPanelPadR;
        int rowArrow = ddPanelArrow;
        int selectGap = Math.max(3, Math.round(4 * k));
        int minPw = Math.max(128, Math.round(136 * k));
        int maxPw = Math.min(Math.max(120, width - 16), Math.max(190, Math.round(230 * k)));
        int bottomMargin = Math.max(6, Math.round(8 * k));
        int availH = Math.max(0, height - ddTabH - bottomMargin);

        for (int i = 0; i < DD_TABS.length; i++) {
            DdColumn col = columns.get(i);
            int maxTextW = 0;
            for (DdItem item : col.items) maxTextW = Math.max(maxTextW, textWidth(item.title()));
            for (DdItem item : col.footer) maxTextW = Math.max(maxTextW, textWidth(item.title()));
            int needed = rowPadL + rowIcon + rowIconGap + maxTextW + rowPadR + rowArrow;
            int pw = clamp(needed, Math.min(minPw, maxPw), maxPw);
            ddPanelW[i] = pw;
            int px = ddTabX[i] + (ddTabW[i] - pw) / 2;
            ddPanelX[i] = clamp(px, 8, Math.max(8, width - pw - 8));

            int footerArea = col.footer.isEmpty() ? 0 : selectGap + col.footer.size() * rowH;
            int listContentH = Math.max(1, col.items.size()) * rowH;
            int minAllowedH = padPanel * 2 + rowH + footerArea;
            int maxAllowedH = Math.max(minAllowedH, availH);
            int contentH = padPanel * 2 + listContentH + footerArea;
            int panelH = Math.min(contentH, maxAllowedH);
            int listViewH = Math.max(rowH, panelH - padPanel * 2 - footerArea);
            ddPanelY[i] = ddTabsBottom ? ddTabY - panelH : ddTabY + ddTabH;
            ddPanelH[i] = panelH;
            ddMaxScroll[i] = Math.max(0, listContentH - listViewH);
            ddScroll[i] = clampF(ddScroll[i], 0f, ddMaxScroll[i]);
        }

        // Какая вкладка раскрыта: наведение на вкладку или её колонку.
        if (drawerOpen) {
            ddActive = -1;
        } else {
            int hovTab = -1;
            for (int i = 0; i < DD_TABS.length; i++) {
                if (in(mx, my, ddTabX[i], ddTabY, ddTabW[i], ddTabH)) {
                    hovTab = i;
                    break;
                }
            }
            if (hovTab >= 0) {
                if (hovTab == 0 && ddActive != 0 && !worldsLoading
                        && System.currentTimeMillis() - worldsRefreshedAt > 2500L) {
                    refreshWorlds();
                    ddColumns = buildDropdownColumns();
                }
                ddActive = hovTab;
            } else if (ddActive >= 0) {
                int i = ddActive;
                boolean inside = mx >= ddPanelX[i] && mx < ddPanelX[i] + ddPanelW[i]
                        && my >= ddPanelY[i] && my < ddPanelY[i] + ddPanelH[i];
                if (!inside) ddActive = -1;
            }
        }

        for (int i = 0; i < DD_TABS.length; i++) {
            float target = i == ddActive && !drawerOpen ? 1f : 0f;
            float speed = target > ddAnim[i] ? 22f : 16f;
            ddAnim[i] += (target - ddAnim[i]) * (1f - (float) Math.exp(-speed * dt));
            if (Math.abs(target - ddAnim[i]) < 0.001f) ddAnim[i] = target;
        }

        // Вкладки: верхний край прилегает к потолку, нижний — к полу экрана.
        int tabRadius = Math.max(5, Math.round(7 * k));
        for (int i = 0; i < DD_TABS.length; i++) {
            boolean act = i == ddActive || ddAnim[i] > 0.55f;
            boolean hov = !drawerOpen && in(mx, my, ddTabX[i], ddTabY, ddTabW[i], ddTabH);
            int fill = act ? 0xEE262630 : hov ? 0xE6202027 : 0xDC18181E;
            int border = act ? 0x664C8DFF : 0x333A3A55;
            if (ddTabsBottom) {
                drawFloorTab(ctx, ddTabX[i], ddTabY, ddTabW[i], ddTabH, tabRadius, fill, border);
                if (act) {
                    ctx.fill(ddTabX[i] + tabRadius, ddTabY,
                            ddTabX[i] + ddTabW[i] - tabRadius, ddTabY + 2, ACCENT);
                }
            } else {
                drawCeilingTab(ctx, ddTabX[i], ddTabW[i], ddTabH, tabRadius, fill, border);
                if (act) {
                    ctx.fill(ddTabX[i] + tabRadius, ddTabH - 2,
                            ddTabX[i] + ddTabW[i] - tabRadius, ddTabH, ACCENT);
                }
            }
            String label = DD_TABS[i];
            int lw = Math.round(textWidth(label) * tabScale);
            int contentW = tabIcon + tabIconGap + lw + arrowGap + tabArrow;
            int cx = ddTabX[i] + (ddTabW[i] - contentW) / 2;
            int iy = ddTabY + (ddTabH - tabIcon) / 2;
            Icons.drawGoogle(ctx, DD_TAB_ICONS[i], cx, iy, tabIcon,
                    act || hov ? 0xFFFFFFFF : 0xFFB9C4DC);
            int labelY = ddTabY + (ddTabH - Math.round(9 * tabScale)) / 2 + 1;
            textScaled(ctx, label, cx + tabIcon + tabIconGap, labelY, tabScale,
                    act || hov ? 0xFFFFFFFF : 0xFFD6DAE2, true);
            int arrowX = cx + tabIcon + tabIconGap + lw + arrowGap;
            int ay = ddTabY + (ddTabH - tabArrow) / 2;
            String arrowIcon = act ? (ddTabsBottom ? "expand_more" : "expand_less")
                    : (ddTabsBottom ? "expand_less" : "expand_more");
            Icons.drawGoogle(ctx, arrowIcon, arrowX, ay, tabArrow,
                    act || hov ? 0xFFFFFFFF : 0xFFA4AAB6);
        }

        // Выпадающие колонки без заголовка: строки списка и закреплённые действия внизу.
        int radius = Math.max(6, Math.round(8 * k));
        for (int i = 0; i < DD_TABS.length; i++) {
            if (ddAnim[i] <= 0.001f) continue;
            float e = ease(ddAnim[i]);
            int px = ddPanelX[i], pw = ddPanelW[i], fullTop = ddPanelY[i];
            int ph = Math.max(1, Math.round(ddPanelH[i] * e));
            int drawTop = ddTabsBottom ? ddTabY - ph : fullTop;
            int visTop = drawTop + 1;
            int visBottom = drawTop + ph - 1;
            DdColumn col = columns.get(i);
            int footerArea = col.footer.isEmpty() ? 0 : selectGap + col.footer.size() * rowH;
            int listTop = fullTop + padPanel;
            int listBottom = listTop + Math.max(rowH, ddPanelH[i] - padPanel * 2 - footerArea);
            int listViewH = listBottom - listTop;
            int listContentH = Math.max(1, col.items.size()) * rowH;
            boolean interactive = i == ddActive && !drawerOpen && ddAnim[i] > 0.45f;

            Render2D.rounded(ctx, px, drawTop + (ddTabsBottom ? -3 : 3), pw, ph, radius, 0x45000000);
            Render2D.rounded(ctx, px, drawTop, pw, ph, radius, 0xE81D1D23);

            int listClipTop = Math.max(listTop, visTop);
            int listClipBottom = Math.min(listBottom, visBottom);
            if (listClipBottom > listClipTop) {
                ctx.enableScissor(px + 2, listClipTop, px + pw - 2, listClipBottom);
                int scrollPx = Math.round(ddScroll[i]);
                int first = Math.max(0, scrollPx / rowH);
                int last = Math.min(col.items.size() - 1, (scrollPx + listViewH + rowH - 1) / rowH);
                for (int idx = first; idx <= last; idx++) {
                    DdItem item = col.items.get(idx);
                    int ry = listTop + idx * rowH - scrollPx;
                    boolean fully = ry >= listTop && ry + rowH <= listBottom
                            && ry >= visTop && ry + rowH <= visBottom;
                    boolean rowHov = interactive && fully && item.enabled()
                            && mx >= px + 4 && mx < px + pw - 4 && my >= ry && my < ry + rowH;
                    drawDdRow(ctx, px, pw, ry, rowH, rowIcon, k, item, rowHov, interactive && fully);
                }
                ctx.disableScissor();
            }

            if (ddMaxScroll[i] > 0) {
                int barX = px + pw - Math.max(4, Math.round(5 * k));
                int barTop = Math.max(listTop + 2, visTop);
                int barBottom = Math.min(listBottom - 2, visBottom);
                if (barBottom - barTop >= 8) {
                    ctx.fill(barX, barTop, barX + 2, barBottom, 0x22FFFFFF);
                    int trackH = barBottom - barTop;
                    int thumbH = Math.min(trackH, Math.max(14, Math.round(trackH * (float) listViewH
                            / Math.max(1, listContentH))));
                    int thumbY = barTop + Math.round(Math.max(0, trackH - thumbH)
                            * (ddScroll[i] / Math.max(1, ddMaxScroll[i])));
                    ctx.fill(barX, thumbY, barX + 2, thumbY + thumbH, 0x99FFFFFF);
                }
            }

            if (!col.footer.isEmpty()) {
                int footerTop = listBottom + selectGap;
                int footerBottom = footerTop + col.footer.size() * rowH;
                int sepY = footerTop - Math.max(2, selectGap / 2);
                if (sepY >= visTop && sepY < visBottom) {
                    ctx.fill(px + 8, sepY, px + pw - 8, sepY + 1, 0x333A3A55);
                }
                int footerClipTop = Math.max(footerTop, visTop);
                int footerClipBottom = Math.min(footerBottom, visBottom);
                if (footerClipBottom > footerClipTop) {
                    ctx.enableScissor(px + 2, footerClipTop, px + pw - 2, footerClipBottom);
                    for (int idx = 0; idx < col.footer.size(); idx++) {
                        DdItem item = col.footer.get(idx);
                        int ry = footerTop + idx * rowH;
                        boolean fully = ry >= visTop && ry + rowH <= visBottom;
                        boolean rowHov = interactive && fully && item.enabled()
                                && mx >= px + 4 && mx < px + pw - 4 && my >= ry && my < ry + rowH;
                        drawDdRow(ctx, px, pw, ry, rowH, rowIcon, k, item, rowHov, interactive && fully);
                    }
                    ctx.disableScissor();
                }
            }

            Render2D.shapeOutline(ctx, px, drawTop, pw, ph, Math.max(0, radius - 1), 1, 0x553A3A55);
        }

        // Шестерёнка настроек меню справа сверху
        int gs = Math.max(12, Math.round(14 * k));
        int gpad = Math.max(3, Math.round(4 * k));
        int gx = width - Math.max(10, Math.round(12 * k)) - gs;
        int gy = ddTabY + (ddTabH - gs) / 2;
        boolean gearHover = !drawerOpen && in(mx, my, gx - gpad, gy - gpad, gs + gpad * 2, gs + gpad * 2);
        if (gearHover) Render2D.rounded(ctx, gx - gpad, gy - gpad, gs + gpad * 2, gs + gpad * 2, Math.round(5 * k), 0x33FFFFFF);
        Icons.drawGoogle(ctx, "settings", gx, gy, gs, gearHover ? 0xFFFFFFFF : 0xFFDCE0E8);
        if (!drawerOpen) {
            hits.add(new Hit(gx - gpad, gy - gpad, gs + gpad * 2, gs + gpad * 2, () -> drawerOpen = true));
            tips.add(new Tip(gx - gpad, gy - gpad, gs + gpad * 2, gs + gpad * 2, "Настройки меню"));
        }
    }

    private static void drawCeilingTab(DrawContext ctx, int x, int w, int h, int radius,
                                       int fill, int border) {
        ceilingTabFill(ctx, x, 0, w, h, radius, border);
        ceilingTabFill(ctx, x + 1, 0, w - 2, h - 1, Math.max(0, radius - 1), fill);
    }

    private static void ceilingTabFill(DrawContext ctx, int x, int y, int w, int h,
                                       int radius, int color) {
        if (w <= 0 || h <= 0) return;
        if (radius <= 0) {
            ctx.fill(x, y, x + w, y + h, color);
            return;
        }
        Render2D.rounded(ctx, x, y, w, h, radius, color);
        ctx.fill(x, y, x + w, y + Math.min(radius, h / 2), color);
    }

    private static void drawFloorTab(DrawContext ctx, int x, int y, int w, int h, int radius,
                                     int fill, int border) {
        floorTabFill(ctx, x, y, w, h, radius, border);
        floorTabFill(ctx, x + 1, y + 1, w - 2, h - 1, Math.max(0, radius - 1), fill);
    }

    private static void floorTabFill(DrawContext ctx, int x, int y, int w, int h,
                                     int radius, int color) {
        if (w <= 0 || h <= 0) return;
        if (radius <= 0) {
            ctx.fill(x, y, x + w, y + h, color);
            return;
        }
        Render2D.rounded(ctx, x, y, w, h, radius, color);
        ctx.fill(x, y + h - Math.min(radius, h / 2), x + w, y + h, color);
    }

    private void drawDdRow(DrawContext ctx, int px, int pw, int ry, int rowH, int iconSize, float k,
                           DdItem item, boolean hov, boolean visible) {
        if (hov) {
            Render2D.rounded(ctx, px + 4, ry, pw - 8, rowH, Math.max(4, Math.round(5 * k)),
                    item.danger() ? 0x66FF5A5A : 0x6626262E);
        }
        int ix = px + ddPanelPadL;
        int iy = ry + (rowH - iconSize) / 2;
        if (item.iconTex() != null) {
            Compat.tex(ctx, item.iconTex(), ix, iy, 0f, 0f, iconSize, iconSize, iconSize, iconSize, 0xFFFFFFFF);
        } else {
            int iconColor;
            if (!item.enabled()) iconColor = 0xFF6E7482;
            else if (item.danger()) iconColor = hov ? 0xFFFF9A9A : 0xFFFF7070;
            else iconColor = hov ? 0xFFFFFFFF : 0xFF9DB7F5;
            Icons.drawGoogle(ctx, item.icon(), ix, iy, iconSize, iconColor);
        }

        int textX = ix + iconSize + ddPanelIconGap;
        int maxTextW = Math.max(1, px + pw - textX - ddPanelPadR - ddPanelArrow - 2);
        String title = item.title();
        String shown = trim(title, maxTextW);
        int textColor;
        if (!item.enabled()) textColor = 0xFF8A909C;
        else if (item.danger()) textColor = hov ? 0xFFFFE0E0 : 0xFFFFB4B4;
        else textColor = hov ? 0xFFFFFFFF : 0xFFD6DAE2;
        text(ctx, shown, textX, ry + (rowH - 9) / 2 + 1, textColor, false);
        if (item.enabled() && hov) {
            int arrow = ddPanelArrow;
            int ax = px + pw - ddPanelPadR - arrow;
            int ay = ry + (rowH - arrow) / 2;
            Icons.drawGoogle(ctx, "chevron_right", ax, ay, arrow, 0xCCFFFFFF);
        }
        if (visible && item.enabled()) {
            hits.add(new Hit(px + 4, ry, pw - 8, rowH, item.action()));
        }
        if (!shown.equals(title) && visible && hov) {
            tips.add(new Tip(px + 4, ry, pw - 8, rowH, title));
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

        // Полностью непрозрачно: сквозь настройки не должен просвечивать ник.
        ctx.fill(dx, 0, dx + dw, height, 0xFF0B0D12);
        ctx.fill(dx + dw - 1, 0, dx + dw, height, 0x30FFFFFF);
        for (int i = 1; i <= 6; i++) {
            ctx.fill(dx + dw + i - 1, 0, dx + dw + i, height, (0x22 / i) << 24);
        }

        int dp = Math.max(14, Math.round(16 * k));
        int titleY = Math.max(14, Math.round(18 * k));
        textScaled(ctx, "Настройки меню", dx + dp, titleY, 1.25f * k, TEXT, true);
        text(ctx, "Фон, вид и шрифт главного меню", dx + dp, titleY + Math.round(19 * k), FAINT, false);

        int cs = Math.max(13, Math.round(16 * k));
        int cx = dx + dw - dp - cs;
        int cy = titleY;
        boolean closeHover = in(mx, my, cx - 4, cy - 4, cs + 8, cs + 8);
        if (closeHover) Render2D.rounded(ctx, cx - 4, cy - 4, cs + 8, cs + 8, Math.round(6 * k), 0x30FFFFFF);
        Icons.drawGoogle(ctx, "close", cx, cy, cs, closeHover ? 0xFFFFFFFF : 0xFFB8BDC8);
        drawerHits.add(new Hit(cx - 4, cy - 4, cs + 8, cs + 8, () -> drawerOpen = false));

        int listTop = titleY + Math.round(50 * k);
        int bottom = dp;
        int dg = Math.max(4, Math.round(6 * k));
        int vanillaH = Math.max(30, Math.round(40 * k));
        int layoutLabelH = Math.max(10, Math.round(15 * k));
        int layoutChipH = Math.max(20, Math.round(26 * k));
        int dockLabelH = dropdownLayout ? Math.max(10, Math.round(15 * k)) : 0;
        int dockChipH = dropdownLayout ? Math.max(20, Math.round(26 * k)) : 0;
        int dockGap = dropdownLayout ? Math.max(4, Math.round(8 * k)) : 0;
        int fontLabelH = Math.max(10, Math.round(15 * k));
        int chipH = Math.max(18, Math.round(28 * k));
        int sectionGap = Math.max(8, Math.round(14 * k));
        int footH = Math.round(14 * k);
        int tailGap = Math.round(10 * k);
        int fixed = listTop + bottom + dg * 5 + vanillaH + sectionGap * 2
                + layoutLabelH + layoutChipH + dockGap + dockLabelH + dockChipH
                + fontLabelH + chipH + tailGap + footH;
        int rh = clamp(Math.round((height - fixed) / 4f), 24, 72);

        int x = dx + dp;
        int w = dw - dp * 2;
        int y = listTop;
        for (int i = 0; i < TitleBackgrounds.PRESETS.length; i++) {
            presetRow(ctx, x, y, w, rh, i, mx, my);
            y += rh + dg;
        }
        y += dg;
        vanillaRow(ctx, x, y, w, vanillaH, mx, my);
        y += vanillaH + sectionGap;

        text(ctx, "Вид меню", x, y, DIM, false);
        y += layoutLabelH;
        layoutChips(ctx, x, y, w, layoutChipH, mx, my);
        y += layoutChipH;
        if (dropdownLayout) {
            y += dockGap;
            text(ctx, "Положение кнопок", x, y, DIM, false);
            y += dockLabelH;
            dockChips(ctx, x, y, w, dockChipH, mx, my);
            y += dockChipH;
        }
        y += sectionGap;

        text(ctx, "Шрифт", x, y, DIM, false);
        y += fontLabelH;
        fontChips(ctx, x, y, w, chipH, mx, my);

        int fy = y + chipH + tailGap;
        if (fy + 10 < height - dp) {
            text(ctx, "Выбор сохраняется автоматически", x, fy, 0xFF6E7482, false);
        }
    }

    private void layoutChips(DrawContext ctx, int x, int y, int w, int h, int mx, int my) {
        float k = k();
        int gap = Math.max(4, Math.round(6 * k));
        int cw = (w - gap) / 2;
        String[] labels = {"Текущее", "Колонки"};
        boolean[] selected = {!dropdownLayout, dropdownLayout};
        for (int i = 0; i < 2; i++) {
            int cx = x + i * (cw + gap);
            boolean sel = selected[i];
            boolean hov = in(mx, my, cx, y, cw, h);
            Render2D.rounded(ctx, cx, y, cw, h, 6, sel ? CARD_SEL : hov ? CARD_HOVER : CARD);
            if (sel) Render2D.outline(ctx, cx, y, cw, h, ACCENT);
            int tw = textWidth(labels[i]);
            text(ctx, labels[i], cx + (cw - tw) / 2, y + (h - 9) / 2 + 1,
                    sel ? 0xFFFFFFFF : 0xFFD6DAE2, false);
            final boolean dropdown = i == 1;
            drawerHits.add(new Hit(cx, y, cw, h, () -> selectLayout(dropdown)));
        }
    }

    private void dockChips(DrawContext ctx, int x, int y, int w, int h, int mx, int my) {
        float k = k();
        int gap = Math.max(4, Math.round(6 * k));
        int cw = (w - gap) / 2;
        String[] labels = {"Сверху", "Снизу"};
        boolean[] selected = {!ddTabsBottom, ddTabsBottom};
        for (int i = 0; i < 2; i++) {
            int cx = x + i * (cw + gap);
            boolean sel = selected[i];
            boolean hov = in(mx, my, cx, y, cw, h);
            Render2D.rounded(ctx, cx, y, cw, h, 6, sel ? CARD_SEL : hov ? CARD_HOVER : CARD);
            if (sel) Render2D.outline(ctx, cx, y, cw, h, ACCENT);
            int tw = textWidth(labels[i]);
            text(ctx, labels[i], cx + (cw - tw) / 2, y + (h - 9) / 2 + 1,
                    sel ? 0xFFFFFFFF : 0xFFD6DAE2, false);
            final boolean bottom = i == 1;
            drawerHits.add(new Hit(cx, y, cw, h, () -> selectDock(bottom)));
        }
    }

    private void fontChips(DrawContext ctx, int x, int y, int w, int h, int mx, int my) {
        float k = k();
        int gap = Math.max(4, Math.round(6 * k));
        int cw = (w - gap * 2) / 3;
        for (int i = 0; i < TitleFonts.CHOICES.length; i++) {
            TitleFonts.Choice choice = TitleFonts.CHOICES[i];
            int cx = x + i * (cw + gap);
            boolean sel = fontChoice == choice;
            boolean hov = in(mx, my, cx, y, cw, h);
            Render2D.rounded(ctx, cx, y, cw, h, 6, sel ? CARD_SEL : hov ? CARD_HOVER : CARD);
            if (sel) Render2D.outline(ctx, cx, y, cw, h, ACCENT);

            // Название рисуем его же шрифтом — так выбор видно сразу.
            Text label = choice.styled(choice.label());
            int tx = cx + (cw - textRenderer.getWidth(label)) / 2;
            ctx.drawText(textRenderer, label, tx, y + (h - 9) / 2 + 1,
                    sel ? 0xFFFFFFFF : 0xFFD6DAE2, false);
            drawerHits.add(new Hit(cx, y, cw, h, () -> selectFont(choice)));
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
        String name = trim(TitleBackgrounds.PRESETS[index].name(), Math.max(1, nameW));
        text(ctx, name, nameX, y + (h - 9) / 2 + 1, sel ? 0xFFFFFFFF : 0xFFD6DAE2, false);

        if (sel) {
            int check = Math.max(10, Math.min(16, h / 3));
            Icons.drawGoogle(ctx, "check", x + w - check - 8, y + (h - check) / 2, check, ACCENT);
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
        text(ctx, "Обычное меню", nameX, nameY, 0xFFE8EAF0, false);
        if (two) {
            text(ctx, "Ванильный экран Minecraft", nameX, nameY + 12, FAINT, false);
        }
        drawerHits.add(new Hit(x, y, w, h, this::useVanilla));
    }

    // ------------------------------------------------------------------ действия

    private void select(int index) {
        TitleMenuConfig.setBackground(index);
        TitleBackgrounds.begin(index);
    }

    private void selectFont(TitleFonts.Choice choice) {
        if (choice == null) choice = TitleFonts.Choice.VANILLA;
        fontChoice = choice;
        TitleMenuConfig.setFont(choice);
    }

    private void selectLayout(boolean dropdown) {
        if (dropdownLayout == dropdown) return;
        dropdownLayout = dropdown;
        TitleMenuConfig.setLayoutDropdown(dropdown);
        ddActive = -1;
        for (int i = 0; i < ddAnim.length; i++) ddAnim[i] = 0f;
        drawerOpen = false;
    }

    private void selectDock(boolean bottom) {
        if (ddTabsBottom == bottom) return;
        ddTabsBottom = bottom;
        TitleMenuConfig.setTabsBottom(bottom);
        ddActive = -1;
        for (int i = 0; i < ddAnim.length; i++) ddAnim[i] = 0f;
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
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (!drawerOpen && vertical != 0 && ddActive >= 0) {
            int i = ddActive;
            if (mx >= ddPanelX[i] && mx < ddPanelX[i] + ddPanelW[i]
                    && my >= ddPanelY[i] && my < ddPanelY[i] + ddPanelH[i]
                    && ddMaxScroll[i] > 0) {
                float next = clampF(ddScroll[i] - (float) vertical * Math.max(24f, ddPanelRow * 1.5f),
                        0f, ddMaxScroll[i]);
                if (next != ddScroll[i]) {
                    ddScroll[i] = next;
                    return true;
                }
            }
        }
        return super.mouseScrolled(mx, my, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE && drawerOpen) {
            drawerOpen = false;
            click();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && ddActive >= 0) {
            ddActive = -1;
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    private void click() {
        if (client != null) client.getSoundManager().play(Compat.uiSound(SoundEvents.UI_BUTTON_CLICK.value(), 1f, 1f));
    }

    // ------------------------------------------------------------------ мелкие помощники

    /** Текст выбранным шрифтом меню. */
    private void text(DrawContext ctx, String s, int x, int y, int color, boolean shadow) {
        ctx.drawText(textRenderer, fontChoice.styled(s), x, y, color, shadow);
    }

    private int textWidth(String s) {
        return textRenderer.getWidth(fontChoice.styled(s));
    }

    private String trim(String s, int maxWidth) {
        if (maxWidth <= 0) return "";
        return textRenderer.trimToWidth(fontChoice.styled(s), maxWidth).getString();
    }

    private void drawTooltip(DrawContext ctx, String s, int mx, int my) {
        int w = textWidth(s) + 10;
        int x = Math.max(2, Math.min(mx + 10, width - w - 2));
        int y = Math.max(2, my - 22);
        Compat.push(ctx);
        Compat.translate(ctx, 0, 0, 400);
        Render2D.rounded(ctx, x, y, w, 16, 4, 0xF0100014);
        Render2D.outline(ctx, x, y, w, 16, 0xFF3A3A55);
        text(ctx, s, x + 5, y + 4, 0xFFFFFFFF, false);
        Compat.pop(ctx);
    }

    private void textScaled(DrawContext ctx, String s, float x, float y, float scale, int color, boolean shadow) {
        Compat.push(ctx);
        Compat.translate(ctx, x, y, 0);
        Compat.scale(ctx, scale, scale, 1);
        ctx.drawText(textRenderer, fontChoice.styled(s), 0, 0, color, shadow);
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
