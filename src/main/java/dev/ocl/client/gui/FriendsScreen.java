package dev.ocl.client.gui;

import dev.ocl.client.friends.FriendsManager;
import dev.ocl.client.friends.FriendsManager.Friend;
import dev.ocl.client.friends.FriendsManager.Snapshot;
import dev.ocl.client.module.player.FriendsModule;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.Toasts;
import dev.ocl.client.waypoint.WaypointManager;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Меню друзей (открывается кнопкой в настройках функции «Друзья»): добавление, список, подробности друга
 * (координаты, здоровье, броня и руки, хотбар, инвентарь), луч «Обозначить в мире», цвета, удаление.
 */
public class FriendsScreen extends OclScreen {
    private static final int W = 470, H = 330, ROW = 24, SLOT = 20;
    private static final int LEFT_W = 170;

    private record Hit(int x, int y, int w, int h, boolean listItem, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private TextFieldWidget field;
    private boolean nearbyTab;
    private String selected;
    private double scroll;
    private int x0, y0, listTop, listBottom;
    private final List<Hit> hits = new ArrayList<>();

    public FriendsScreen() { super(Text.literal("Друзья")); }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void init() {
        x0 = (width - W) / 2;
        y0 = (height - H) / 2;
        field = new TextFieldWidget(textRenderer, x0 + 10, y0 + 30, LEFT_W - 40, 16, Text.literal("Ник"));
        field.setMaxLength(16);
        field.setPlaceholder(Text.literal("Ник игрока"));
        field.setFocused(true);
    }

    @Override public void removed() { FriendsManager.save(); }

    // ---------- действия ----------
    private void addFromField() {
        String n = field.getText().trim();
        if (!FriendsManager.validName(n)) { Toasts.push("Друзья: ник — 3–16 символов (буквы, цифры, _)"); return; }
        if (FriendsManager.add(n) == null) { Toasts.push("Друзья: " + n + " уже в списке"); return; }
        selected = n;
        field.setText("");
    }

    private Friend sel() { return selected == null ? null : FriendsManager.get(selected); }

    private void button(DrawContext ctx, int x, int y, int w, int h, String t, int mx, int my, boolean on) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, on ? Theme.ACCENT : hov ? Theme.ACCENT : Theme.CARD_HI);
        ctx.drawText(textRenderer, t, x + (w - textRenderer.getWidth(t)) / 2, y + (h - 8) / 2, Theme.TEXT, false);
    }

    private void hit(int x, int y, int w, int h, boolean list, Runnable r) { hits.add(new Hit(x, y, w, h, list, r)); }

    private void swatch(DrawContext ctx, int x, int y, int rgb) {
        ctx.fill(x, y, x + 14, y + 14, 0xFF000000);
        ctx.fill(x + 1, y + 1, x + 13, y + 13, 0xFF000000 | rgb);
    }

    private static int nextColor(int cur) {
        int[] p = WaypointManager.PALETTE;
        int idx = -1;
        for (int i = 0; i < p.length; i++) if ((p[i] & 0xFFFFFF) == cur) idx = i;
        return p[(idx + 1) % p.length] & 0xFFFFFF;
    }

    private void slot(DrawContext ctx, int x, int y, ItemStack st) {
        ctx.fill(x, y, x + SLOT, y + SLOT, 0xFF0E0E11);
        ctx.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, Theme.CARD_HI);
        if (st != null && !st.isEmpty()) {
            ctx.drawItem(st, x + 2, y + 2);
            ctx.drawStackOverlay(textRenderer, st, x + 2, y + 2);
        }
    }

    // ---------- отрисовка ----------
    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        x0 = (width - W) / 2;
        y0 = (height - H) / 2;
        hits.clear();

        ctx.fill(0, 0, width, height, 0x80000000);
        Render2D.round(ctx, x0, y0, W, H, Theme.bg());
        ctx.drawText(textRenderer, "Друзья", x0 + 10, y0 + 10, Theme.TEXT, false);

        // верхние кнопки
        int bx = x0 + W - 10 - 110;
        button(ctx, bx, y0 + 7, 110, 16, "Снять все лучи", mx, my, false);
        hit(bx, y0 + 7, 110, 16, false, () -> { for (Friend f : FriendsManager.list()) f.beam = false; FriendsManager.save(); });
        bx -= 6 + 150;
        button(ctx, bx, y0 + 7, 150, 16, "Обозначить всех в мире", mx, my, false);
        hit(bx, y0 + 7, 150, 16, false, () -> { for (Friend f : FriendsManager.list()) f.beam = true; FriendsManager.save(); });

        drawLeft(ctx, mx, my, delta);
        drawRight(ctx, mx, my);
    }

    private void drawLeft(DrawContext ctx, int mx, int my, float delta) {
        int lx = x0 + 10;
        field.setX(lx);
        field.setY(y0 + 30);
        field.render(ctx, mx, my, delta);
        button(ctx, lx + LEFT_W - 36, y0 + 29, 26, 18, "+", mx, my, false);
        hit(lx + LEFT_W - 36, y0 + 29, 26, 18, false, this::addFromField);

        int nFriends = FriendsManager.list().size();
        List<String> near = nearbyNames();
        int tw = (LEFT_W - 6) / 2;
        button(ctx, lx, y0 + 52, tw, 16, "Друзья (" + nFriends + ")", mx, my, !nearbyTab);
        hit(lx, y0 + 52, tw, 16, false, () -> { nearbyTab = false; scroll = 0; });
        button(ctx, lx + tw + 6, y0 + 52, tw, 16, "Рядом (" + near.size() + ")", mx, my, nearbyTab);
        hit(lx + tw + 6, y0 + 52, tw, 16, false, () -> { nearbyTab = true; scroll = 0; });

        listTop = y0 + 74;
        listBottom = y0 + H - 10;
        int count = nearbyTab ? near.size() : nFriends;
        double maxScroll = Math.max(0, count * ROW - (listBottom - listTop));
        scroll = Math.max(0, Math.min(maxScroll, scroll));

        ctx.enableScissor(lx - 4, listTop, lx + LEFT_W, listBottom);
        int y = listTop - (int) scroll;
        if (nearbyTab) {
            if (near.isEmpty()) ctx.drawText(textRenderer, "Рядом никого нет", lx + 4, listTop + 6, Theme.TEXT_DIM, false);
            for (String n : near) {
                Render2D.round(ctx, lx, y, LEFT_W - 10, ROW - 4, Theme.CARD);
                ctx.drawText(textRenderer, n, lx + 8, y + 6, Theme.TEXT, false);
                button(ctx, lx + LEFT_W - 10 - 46, y + 2, 42, 16, "+ друг", mx, my, false);
                hit(lx + LEFT_W - 10 - 46, y + 2, 42, 16, true, () -> {
                    if (FriendsManager.add(n) != null) { selected = n; nearbyTab = false; }
                });
                y += ROW;
            }
        } else {
            if (FriendsManager.list().isEmpty())
                ctx.drawText(textRenderer, "Список пуст. Введи ник и нажми +", lx + 4, listTop + 6, Theme.TEXT_DIM, false);
            for (Friend f : new ArrayList<>(FriendsManager.list())) {
                boolean isSel = f.name.equalsIgnoreCase(selected);
                Render2D.round(ctx, lx, y, LEFT_W - 10, ROW - 4, isSel ? Theme.CARD_HI : Theme.CARD);
                if (isSel) Render2D.outline(ctx, lx, y, LEFT_W - 10, ROW - 4, Theme.ACCENT);
                swatch(ctx, lx + 5, y + 3, f.color);
                Snapshot s = FriendsManager.snapshot(f);
                boolean loaded = s != null && s.loaded;
                ctx.drawText(textRenderer, f.name, lx + 24, y + 3, Theme.TEXT, false);
                ctx.drawText(textRenderer, loaded ? "в зоне видимости" : "не виден", lx + 24, y + 12, loaded ? 0xFF55FF55 : Theme.TEXT_DIM, false);
                if (f.beam) ctx.drawText(textRenderer, "|", lx + LEFT_W - 22, y + 6, 0xFF000000 | f.color, false);
                hit(lx, y, LEFT_W - 10, ROW - 4, true, () -> selected = f.name);
                y += ROW;
            }
        }
        ctx.disableScissor();
    }

    private List<String> nearbyNames() {
        List<String> r = new ArrayList<>();
        if (client == null || client.world == null) return r;
        for (var p : client.world.getPlayers()) {
            if (p == client.player) continue;
            String n = p.getName().getString();
            if (!FriendsManager.isFriend(n)) r.add(n);
        }
        r.sort(String.CASE_INSENSITIVE_ORDER);
        return r;
    }

    private void drawRight(DrawContext ctx, int mx, int my) {
        int rx = x0 + LEFT_W + 20, rw = W - LEFT_W - 30;
        Render2D.round(ctx, rx, y0 + 30, rw, H - 40, Theme.CARD);
        Friend f = sel();
        if (f == null) {
            ctx.drawText(textRenderer, "Выбери друга слева или добавь нового.", rx + 12, y0 + 44, Theme.TEXT_DIM, false);
            ctx.drawText(textRenderer, "Здесь — координаты, здоровье, броня, руки,", rx + 12, y0 + 64, Theme.TEXT_DIM, false);
            ctx.drawText(textRenderer, "хотбар и инвентарь, луч «Обозначить в мире».", rx + 12, y0 + 76, Theme.TEXT_DIM, false);
            return;
        }
        Snapshot s = FriendsManager.snapshot(f);
        boolean loaded = s != null && s.loaded;
        int x = rx + 12, y = y0 + 38;

        swatch(ctx, x, y, f.color);
        ctx.drawText(textRenderer, f.name, x + 20, y + 3, Theme.TEXT, false);
        String st = loaded ? "в зоне видимости" : (f.seen > 0 ? "не виден · последний раз " + FriendsModule.ago(System.currentTimeMillis() - f.seen) + " назад" : "ещё не встречен");
        ctx.drawText(textRenderer, st, x + 24 + textRenderer.getWidth(f.name), y + 3, loaded ? 0xFF55FF55 : Theme.TEXT_DIM, false);
        y += 20;

        // координаты
        String dim = WaypointManager.dimId(), world = WaypointManager.worldId();
        double cx, cy, cz; String cdim; boolean have;
        if (s != null) { cx = s.x; cy = s.y; cz = s.z; cdim = s.dim; have = true; }
        else if (world.equals(f.world)) { cx = f.x; cy = f.y; cz = f.z; cdim = f.dim; have = true; }
        else { cx = cy = cz = 0; cdim = ""; have = false; }
        String coords = have ? "Координаты: " + Math.round(cx) + " " + Math.round(cy) + " " + Math.round(cz) + "  ·  " + WaypointManager.dimTitle(cdim) : "Координаты: нет данных на этом сервере";
        if (have && dim.equals(cdim) && client != null && client.player != null) {
            double dx = cx - client.player.getX(), dy = cy - client.player.getY(), dz = cz - client.player.getZ();
            coords += "  ·  " + Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz)) + " м";
        }
        ctx.drawText(textRenderer, coords, x, y, Theme.TEXT, false);
        y += 14;

        // здоровье
        float hp = s != null ? s.hp : f.hp, max = s != null ? s.maxHp : f.maxHp;
        if (hp >= 0 && max > 0) {
            int bw = 120;
            ctx.fill(x, y, x + bw, y + 8, 0xFF0E0E11);
            ctx.fill(x + 1, y + 1, x + 1 + (int) ((bw - 2) * Math.min(1f, hp / max)), y + 7, 0xFFE24B4B);
            String t = Math.round(hp * 10) / 10f + " / " + Math.round(max * 10) / 10f + (s != null && s.absorption > 0 ? "  (+" + Math.round(s.absorption) + ")" : "");
            ctx.drawText(textRenderer, t, x + bw + 8, y, Theme.TEXT, false);
        } else {
            ctx.drawText(textRenderer, "Здоровье: нет данных", x, y, Theme.TEXT_DIM, false);
        }
        y += 16;

        // броня и руки
        ctx.drawText(textRenderer, "Броня и руки", x, y, Theme.TEXT_DIM, false);
        y += 11;
        for (int i = 0; i < 4; i++) slot(ctx, x + i * (SLOT + 2), y, s != null ? s.armor[i] : null);
        slot(ctx, x + 4 * (SLOT + 2) + 12, y, s != null ? s.main : null);
        slot(ctx, x + 5 * (SLOT + 2) + 12, y, s != null ? s.off : null);
        y += SLOT + 8;

        // хотбар
        boolean hasHot = s != null && s.hasHotbar;
        ctx.drawText(textRenderer, "Хотбар" + (hasHot ? "" : "  —  нужен канал OCL между клиентами"), x, y, Theme.TEXT_DIM, false);
        y += 11;
        for (int i = 0; i < 9; i++) slot(ctx, x + i * (SLOT + 2), y, hasHot ? s.hotbar[i] : null);
        y += SLOT + 8;

        // инвентарь
        boolean hasInv = s != null && s.hasInv;
        ctx.drawText(textRenderer, "Инвентарь" + (hasInv ? "" : "  —  нужен канал OCL между клиентами"), x, y, Theme.TEXT_DIM, false);
        y += 11;
        for (int row = 0; row < 3; row++)
            for (int col = 0; col < 9; col++) slot(ctx, x + col * (SLOT + 2), y + row * (SLOT + 2), hasInv ? s.inv[row * 9 + col] : null);
        y += 3 * (SLOT + 2) + 6;

        // кнопки
        int bw = (rw - 24 - 6) / 2;
        button(ctx, x, y, bw, 16, f.beam ? "Луч в мире: ВКЛ" : "Обозначить в мире", mx, my, f.beam);
        hit(x, y, bw, 16, false, () -> { f.beam = !f.beam; FriendsManager.save(); });
        button(ctx, x + bw + 6, y, bw, 16, f.hud ? "В списке на экране: ВКЛ" : "В списке на экране: ВЫКЛ", mx, my, f.hud);
        hit(x + bw + 6, y, bw, 16, false, () -> { f.hud = !f.hud; FriendsManager.save(); });
        y += 20;

        button(ctx, x, y, bw, 16, "Цвет метки и луча", mx, my, false);
        swatch(ctx, x + bw - 18, y + 1, f.color);
        hit(x, y, bw, 16, false, () -> { f.color = nextColor(f.color); FriendsManager.save(); });
        int ac = f.armorColor >= 0 ? f.armorColor : 0x55FF55;
        button(ctx, x + bw + 6, y, bw, 16, f.armorColor >= 0 ? "Цвет брони" : "Цвет брони: общий", mx, my, false);
        swatch(ctx, x + bw + 6 + bw - 18, y + 1, ac);
        hit(x + bw + 6, y, bw, 16, false, () -> {
            // по кругу: общий → палитра → общий
            if (f.armorColor < 0) f.armorColor = nextColor(-1);
            else {
                int n = nextColor(f.armorColor);
                f.armorColor = n == (WaypointManager.PALETTE[0] & 0xFFFFFF) ? -1 : n;
            }
            FriendsManager.save();
        });
        y += 20;

        button(ctx, x, y, rw - 24, 16, "Удалить из друзей", mx, my, false);
        hit(x, y, rw - 24, 16, false, () -> { FriendsManager.remove(f); selected = null; });
    }

    // ---------- ввод ----------
    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (Compat.widgetClick(field, mx, my, button)) { field.setFocused(true); return true; }
        if (button == 0) {
            for (Hit h : hits) {
                if (!h.in(mx, my)) continue;
                if (h.listItem() && (my < listTop || my >= listBottom)) continue;
                h.action().run();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        scroll -= vertical * 20;
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) { close(); return true; }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) { addFromField(); return true; }
        if (Compat.widgetKey(field, keyCode, scanCode, modifiers)) return true;
        return true;
    }

    @Override
    public boolean charTyped(char chr, int modifiers) { return Compat.widgetChar(field, chr, modifiers); }
}
