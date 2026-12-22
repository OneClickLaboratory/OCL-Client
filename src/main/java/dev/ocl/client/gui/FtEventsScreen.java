package dev.ocl.client.gui;

import dev.ocl.client.util.FunTimeEvents;
import dev.ocl.client.util.FunTimeEvents.Event;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Список ивентов FunTime (открывается кнопкой в настройках FT Helper).
 * Данные берутся из публичного API FunTime и обновляются в фоне раз в 30 секунд.
 */
public class FtEventsScreen extends OclScreen {
    private static final int MAX_W = 520;
    private static final int MAX_H = 332;
    private static final int ROW = 34;
    private static final int HEADER = 70;
    private static final int FOOTER = 24;

    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final Screen parent;
    private final List<Hit> hits = new ArrayList<>();

    private boolean onlyPending = true;
    private boolean showLoot = true;
    private boolean showPhase = true;
    private boolean sortByServer;
    private double scroll;
    private double maxScroll;

    private int x0, y0, pw, ph;
    private int listX, listY, listW, listH;

    public FtEventsScreen(Screen parent) {
        super(Text.literal("FT Events"));
        this.parent = parent;
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    public void close() {
        if (client != null) client.setScreen(parent);
    }

    @Override
    protected void init() {
        layout();
        FunTimeEvents.ensureFresh();
    }

    private void layout() {
        pw = Math.min(width - 10, MAX_W);
        ph = Math.min(height - 10, MAX_H);
        x0 = (width - pw) / 2;
        y0 = (height - ph) / 2;
        listX = x0 + 10;
        listY = y0 + HEADER;
        listW = pw - 20;
        listH = ph - HEADER - FOOTER;
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал бы готовый интерфейс
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        layout();
        hits.clear();
        FunTimeEvents.ensureFresh();

        List<Event> events = FunTimeEvents.snapshot(onlyPending, sortByServer);

        ctx.fill(0, 0, width, height, 0x90000000);
        Render2D.round(ctx, x0, y0, pw, ph, Theme.bg());
        Render2D.shapeOutline(ctx, x0, y0, pw, ph, 1, 1, 0x28FFFFFF);
        ctx.fill(x0 + 1, y0, x0 + pw - 1, y0 + 2, Theme.ACCENT);

        drawHeader(ctx, mx, my, events.size());
        drawFilters(ctx, mx, my);
        drawList(ctx, mx, my, events);
        drawFooter(ctx, events.size());

        super.render(ctx, mx, my, delta);
    }

    private void drawHeader(DrawContext ctx, int mx, int my, int count) {
        int titleY = y0 + 12;
        ctx.fill(x0 + 10, titleY + 1, x0 + 13, titleY + 17, Theme.ACCENT);
        ctx.drawText(textRenderer, "FT Events", x0 + 20, titleY, Theme.TEXT, true);
        ctx.drawText(textRenderer, "Ивенты FunTime · " + count + " в списке",
                x0 + 20, titleY + 12, Theme.TEXT_DIM, false);

        int dotColor = FunTimeEvents.fetching() ? 0xFFFFC850
                : hasError() ? 0xFFFF6B6B : 0xFF55FF55;
        Render2D.rounded(ctx, x0 + 10, titleY + 12, 3, 3, 3, dotColor);

        int closeW = 18;
        int closeX = x0 + pw - 10 - closeW;
        button(ctx, closeX, titleY, closeW, 18, "×", mx, my, false, this::close);
        int refreshW = 76;
        int refreshX = closeX - 6 - refreshW;
        button(ctx, refreshX, titleY, refreshW, 18, "Обновить", mx, my, false, FunTimeEvents::refresh);
    }

    private void drawFilters(DrawContext ctx, int mx, int my) {
        int y = y0 + 46;
        int x = x0 + 10;
        x += chip(ctx, x, y, "Только ожидающие", onlyPending, mx, my,
                () -> { onlyPending = !onlyPending; scroll = 0; }) + 6;
        x += chip(ctx, x, y, "Лут", showLoot, mx, my,
                () -> showLoot = !showLoot) + 6;
        chip(ctx, x, y, "Фаза", showPhase, mx, my, () -> showPhase = !showPhase);

        String sort = "Сортировка: " + (sortByServer ? "сервер" : "время");
        int sortW = textRenderer.getWidth(sort) + 16;
        chip(ctx, x0 + pw - 10 - sortW, y, sort, false, mx, my,
                () -> { sortByServer = !sortByServer; scroll = 0; });
    }

    private void drawList(DrawContext ctx, int mx, int my, List<Event> events) {
        Render2D.round(ctx, listX, listY, listW, listH, Theme.sidebar());

        if (events.isEmpty()) {
            drawEmpty(ctx);
            return;
        }

        maxScroll = Math.max(0, events.size() * ROW - listH);
        scroll = Math.max(0, Math.min(maxScroll, scroll));

        Event hovered = null;
        ctx.enableScissor(listX, listY, listX + listW, listY + listH);
        for (int i = 0; i < events.size(); i++) {
            int ry = listY - (int) scroll + i * ROW + 2;
            if (ry + ROW <= listY || ry >= listY + listH) continue;

            Event event = events.get(i);
            int rx = listX + 4;
            int rw = listW - 8;
            int rh = ROW - 4;
            boolean hov = mx >= rx && mx < rx + rw
                    && my >= Math.max(ry, listY) && my < Math.min(ry + rh, listY + listH);
            drawRow(ctx, event, rx, ry, rw, rh, hov);
            if (hov) hovered = event;
        }
        ctx.disableScissor();

        if (maxScroll > 0) {
            int barX = listX + listW - 3;
            int barH = Math.max(18, (int) (listH * listH / (events.size() * (double) ROW)));
            int barY = listY + (int) ((listH - barH) * (scroll / maxScroll));
            Render2D.round(ctx, barX, listY + 2, 2, listH - 4, 0x22FFFFFF);
            Render2D.round(ctx, barX, barY, 2, barH, Theme.ACCENT);
        }

        if (hovered != null) {
            StringBuilder tip = new StringBuilder(hovered.name())
                    .append(" · ").append(hovered.server);
            if (!hovered.loot.isEmpty()) tip.append(" · лут: ").append(hovered.loot);
            if (hovered.hasUsefulLocation()) {
                tip.append(" · x ").append(hovered.x).append(" y ").append(hovered.y).append(" z ").append(hovered.z);
            }
            tip.append(" · ").append(timeText(hovered));
            Render2D.tooltip(ctx, textRenderer, textRenderer.trimToWidth(tip.toString(), 320), mx, my, width);
        }
    }

    private void drawRow(DrawContext ctx, Event event, int rx, int ry, int rw, int rh, boolean hovered) {
        int color = phaseColor(event);
        Render2D.round(ctx, rx, ry, rw, rh, hovered ? Theme.CARD_HI : Theme.CARD);
        ctx.fill(rx, ry + 6, rx + 2, ry + rh - 6, color);
        ctx.drawItem(new ItemStack(icon(event)), rx + 10, ry + 7);

        int tx = rx + 32;
        ctx.drawText(textRenderer, textRenderer.trimToWidth(event.name(), rw - 150),
                tx, ry + 5, Theme.TEXT, false);

        String server = FunTimeEvents.shortServer(event.server);
        int badgeW = textRenderer.getWidth(server) + 8;
        Render2D.round(ctx, tx, ry + 18, badgeW, 10, 0x2E4C8DFF);
        ctx.drawText(textRenderer, server, tx + 4, ry + 19, 0xFF9CC3FF, false);

        if (showLoot && !event.loot.isEmpty()) {
            int lootX = tx + badgeW + 6;
            int avail = rx + rw - 130 - lootX;
            if (avail > 12) {
                ctx.drawText(textRenderer, textRenderer.trimToWidth("лут: " + event.loot, avail),
                        lootX, ry + 19, Theme.TEXT_DIM, false);
            }
        }

        int right = rx + rw - 10;
        String time = timeText(event);
        int timeW = textRenderer.getWidth(time);
        ctx.drawText(textRenderer, time, right - timeW, ry + 5,
                event.running() ? 0xFF55FF55 : 0xFFFFC850, true);

        if (showPhase) {
            String phase = event.running() ? "на сервере" : event.phaseLabel();
            int phaseW = textRenderer.getWidth(phase);
            ctx.drawText(textRenderer, phase, right - phaseW, ry + 19, color, false);
        }
    }

    private void drawEmpty(DrawContext ctx) {
        String status = FunTimeEvents.status();
        boolean error = hasError();
        int cx = listX + listW / 2;
        int cy = listY + listH / 2;

        ctx.drawItem(new ItemStack(error ? Items.BARRIER : Items.CLOCK), cx - 8, cy - 28);

        String title;
        String subtitle;
        int titleColor = Theme.TEXT;
        if (FunTimeEvents.fetching()) {
            title = "Загрузка ивентов…";
            subtitle = "Запрашиваем FunTime API";
        } else if (error) {
            title = "Не удалось загрузить";
            subtitle = status;
            titleColor = 0xFFFF7070;
        } else {
            title = "Ивентов сейчас нет";
            subtitle = "Загляните позже или нажмите «Обновить»";
        }

        ctx.drawText(textRenderer, title, cx - textRenderer.getWidth(title) / 2, cy - 4, titleColor, false);
        ctx.drawText(textRenderer, textRenderer.trimToWidth(subtitle, listW - 40),
                cx - textRenderer.getWidth(textRenderer.trimToWidth(subtitle, listW - 40)) / 2,
                cy + 8, Theme.TEXT_DIM, false);
    }

    private void drawFooter(DrawContext ctx, int count) {
        int y = y0 + ph - 17;
        String status = FunTimeEvents.status();
        String text;
        int color = Theme.TEXT_DIM;
        if (FunTimeEvents.fetching()) {
            text = "Обновление…";
            color = 0xFFFFC850;
        } else if (!status.isEmpty()) {
            text = status;
            color = "Ивентов сейчас нет".equals(status) ? Theme.TEXT_DIM : 0xFFFF7070;
        } else {
            long last = FunTimeEvents.lastSuccess();
            long secs = last <= 0 ? -1 : Math.max(0, (System.currentTimeMillis() - last) / 1000);
            if (secs < 0) {
                text = "Ожидание данных";
            } else if (secs < 5) {
                text = "Обновлено только что";
            } else if (secs < 60) {
                text = "Обновлено " + secs + " с назад";
            } else {
                text = "Обновлено " + (secs / 60) + " мин назад";
            }
            text += " · автообновление 30 с";
        }

        ctx.drawText(textRenderer, textRenderer.trimToWidth(text, pw - 150), x0 + 10, y, color, false);
        String right = "В списке: " + count;
        ctx.drawText(textRenderer, right, x0 + pw - 10 - textRenderer.getWidth(right), y, Theme.TEXT_DIM, false);
    }

    private void button(DrawContext ctx, int x, int y, int w, int h, String label,
                        int mx, int my, boolean accent, Runnable action) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, accent ? Theme.ACCENT : hov ? Theme.CARD_HI : Theme.CARD);
        if (accent) Render2D.outline(ctx, x, y, w, h, 0x66FFFFFF);
        ctx.drawText(textRenderer, label, x + (w - textRenderer.getWidth(label)) / 2, y + (h - 8) / 2,
                accent ? Theme.TEXT : hov ? Theme.TEXT : Theme.TEXT_DIM, false);
        hits.add(new Hit(x, y, w, h, action));
    }

    private int chip(DrawContext ctx, int x, int y, String label, boolean on,
                     int mx, int my, Runnable action) {
        int w = textRenderer.getWidth(label) + 16;
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + 18;
        Render2D.round(ctx, x, y, w, 18, on ? 0x334C8DFF : hov ? Theme.CARD_HI : Theme.CARD);
        if (on) Render2D.outline(ctx, x, y, w, 18, Theme.ACCENT);
        ctx.drawText(textRenderer, label, x + 8, y + 5, on ? Theme.TEXT : Theme.TEXT_DIM, false);
        hits.add(new Hit(x, y, w, 18, action));
        return w;
    }

    private boolean hasError() {
        String status = FunTimeEvents.status();
        return !status.isEmpty() && !"Ивентов сейчас нет".equals(status);
    }

    private static String timeText(Event event) {
        if ("RUNNING".equals(event.phase)) return "ИДЁТ";
        if ("ACTIVATING".equals(event.phase) || "STARTING".equals(event.phase)) return "СТАРТ";
        return FunTimeEvents.formatTime(event.secondsLeftNow());
    }

    private static int phaseColor(Event event) {
        switch (event.phase) {
            case "RUNNING":
            case "LOOTING": return 0xFF55FF55;
            case "ACTIVATING":
            case "STARTING": return 0xFFFFD23F;
            case "OPENED": return 0xFF64C8FF;
            case "STOPPING": return 0xFFFF7070;
            default: return Theme.ACCENT;
        }
    }

    private static Item icon(Event event) {
        switch (event.id) {
            case "deathchest": return Items.CHEST;
            case "mystic": return Items.ENDER_EYE;
            case "beacon": return Items.BEACON;
            case "meteor_rain": return Items.FIRE_CHARGE;
            case "hellm": return Items.NETHERITE_HELMET;
            case "helm": return Items.DIAMOND_HELMET;
            case "altar": return Items.ENCHANTING_TABLE;
            case "altarundead": return Items.WITHER_SKELETON_SKULL;
            case "express": return Items.MINECART;
            case "santa": return Items.CAKE;
            case "vulkan": return Items.MAGMA_BLOCK;
            case "airdrop": return Items.FIREWORK_ROCKET;
            case "myst_beacon": return Items.BEACON;
            default: break;
        }
        if ("system".equalsIgnoreCase(event.type)) return Items.CLOCK;
        return Items.NETHER_STAR;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            for (Hit hit : hits) {
                if (hit.in(mx, my)) {
                    hit.action.run();
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (mx >= listX && mx < listX + listW && my >= listY && my < listY + listH) {
            scroll = Math.max(0, Math.min(maxScroll, scroll - vertical * ROW));
            return true;
        }
        return super.mouseScrolled(mx, my, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_R) {
            FunTimeEvents.refresh();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }
}
