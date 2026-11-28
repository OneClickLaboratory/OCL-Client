package dev.ocl.client.util;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.waypoint.WaypointManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.Style;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Контекстное меню над координатами в чате (ПКМ). Левый клик копирует (обычный ClickEvent). */
public final class CoordsMenu {
    /** Тройка чисел X Y Z (Y в разумных пределах, чтобы не ловить обычные числа). */
    public static final Pattern TRIPLE = Pattern.compile(
            "(?<![\\w.\\-])(-?\\d{1,8}(?:\\.\\d+)?)(?:\\s*[,;]\\s*|\\s+)(-?\\d{1,4}(?:\\.\\d+)?)(?:\\s*[,;]\\s*|\\s+)(-?\\d{1,8}(?:\\.\\d+)?)(?![\\w.])");
    /** Подписанные координаты: x: 1 y: 2 z: 3 */
    public static final Pattern LABELED = Pattern.compile(
            "(?i)\\bx\\s*[:=]?\\s*(-?\\d{1,8}(?:\\.\\d+)?)[,;\\s]+y\\s*[:=]?\\s*(-?\\d{1,4}(?:\\.\\d+)?)[,;\\s]+z\\s*[:=]?\\s*(-?\\d{1,8}(?:\\.\\d+)?)");
    private static final Pattern VALUE = Pattern.compile("^(-?\\d+) (-?\\d+) (-?\\d+)$");

    private record Item(String label, Runnable action) {}

    private static boolean open;
    private static int ox, oy, bx, by, bz;
    private static final List<Item> items = new ArrayList<>();
    private static final int W = 168, ROW = 14;

    private CoordsMenu() {}

    /** Строка «x y z» (целые), если число выглядит как координаты. null — нет. */
    public static String normalize(Matcher m) {
        try {
            double y = Double.parseDouble(m.group(2));
            if (y < -70 || y > 330) return null;
            return (int) Math.floor(Double.parseDouble(m.group(1))) + " " + (int) Math.floor(y) + " "
                    + (int) Math.floor(Double.parseDouble(m.group(3)));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Координаты из стиля (если это наш кликабельный кусок). */
    public static int[] fromStyle(Style s) {
        if (s == null || s.getClickEvent() == null) return null;
        ClickEvent ce = s.getClickEvent();
        if (ce.getAction() != ClickEvent.Action.COPY_TO_CLIPBOARD) return null;
        Matcher m = VALUE.matcher(ce.getValue());
        if (!m.matches()) return null;
        return new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3))};
    }

    public static boolean isOpen() { return open; }
    public static void close() { open = false; items.clear(); }

    public static void openAt(int[] c, int mx, int my) {
        MinecraftClient mc = MinecraftClient.getInstance();
        bx = c[0]; by = c[1]; bz = c[2];
        ox = mx; oy = my;
        items.clear();
        String xyz = bx + " " + by + " " + bz;
        items.add(new Item("Копировать координаты", () -> copy(xyz, "Скопировано: " + xyz)));
        items.add(new Item("Копировать через запятую", () -> copy(bx + ", " + by + ", " + bz, "Скопировано")));
        items.add(new Item("Копировать /tp", () -> copy("/tp " + xyz, "Скопировано: /tp " + xyz)));
        items.add(new Item("Вставить в поле чата", () -> {
            if (mc.currentScreen instanceof ChatScreen cs) insert(cs, xyz);
        }));
        items.add(new Item("Создать метку (Waypoint)", () -> {
            WaypointManager.add("Чат " + xyz, bx, by, bz, WaypointManager.PALETTE[0]);
            Toasts.push("Метка создана: " + xyz);
        }));
        open = true;
    }

    private static void copy(String text, String toast) {
        MinecraftClient.getInstance().keyboard.setClipboard(text);
        Toasts.push(toast);
    }

    private static void insert(ChatScreen cs, String text) {
        try {
            java.lang.reflect.Method m = ChatScreen.class.getDeclaredMethod("insertText", String.class, boolean.class);
            m.setAccessible(true);
            m.invoke(cs, text, false);
        } catch (Throwable t) {
            copy(text, "Скопировано: " + text);
        }
    }

    private static int menuH() { return 16 + items.size() * ROW + 4; }

    private static int[] pos(Screen s) {
        int x = Math.min(ox, s.width - W - 2);
        int y = Math.min(oy, s.height - menuH() - 2);
        return new int[]{Math.max(2, x), Math.max(2, y)};
    }

    public static void render(DrawContext ctx, Screen s, int mx, int my) {
        if (!open) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        int[] p = pos(s);
        int x = p[0], y = p[1];
        ctx.getMatrices().push();
        ctx.getMatrices().translate(0f, 0f, 600f);
        Render2D.round(ctx, x - 1, y - 1, W + 2, menuH() + 2, Theme.ACCENT);
        Render2D.round(ctx, x, y, W, menuH(), Theme.bg() | 0xFF000000);
        double dist = 0;
        if (mc.player != null) dist = Math.sqrt(mc.player.squaredDistanceTo(bx + 0.5, by + 0.5, bz + 0.5));
        String head = bx + " " + by + " " + bz + "  ·  " + String.format(Locale.ROOT, "%.0f м", dist);
        ctx.drawText(mc.textRenderer, head, x + 6, y + 5, Theme.TEXT_DIM, false);
        int iy = y + 16;
        for (Item it : items) {
            boolean hov = mx >= x && mx < x + W && my >= iy && my < iy + ROW;
            if (hov) ctx.fill(x + 2, iy, x + W - 2, iy + ROW, Theme.CARD_HI);
            ctx.drawText(mc.textRenderer, it.label, x + 8, iy + 3, hov ? Theme.TEXT : 0xFFC8CCD4, false);
            iy += ROW;
        }
        ctx.getMatrices().pop();
    }

    /** @return true — клик поглощён меню. */
    public static boolean click(Screen s, double mx, double my, int button) {
        if (!open) return false;
        int[] p = pos(s);
        int x = p[0], y = p[1];
        boolean inside = mx >= x && mx < x + W && my >= y && my < y + menuH();
        if (inside && button == 0) {
            int iy = y + 16;
            for (Item it : items) {
                if (my >= iy && my < iy + ROW) {
                    close();
                    it.action.run();
                    return true;
                }
                iy += ROW;
            }
            return true;
        }
        close();
        return inside; // клик вне меню закрывает его и проходит дальше
    }
}
