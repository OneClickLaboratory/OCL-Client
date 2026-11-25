package dev.ocl.client.gui;

import dev.ocl.client.config.ConfigManager;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.setting.Setting;
import dev.ocl.client.util.Render2D;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Главное меню OCL-Client: сайдбар с категориями слева, карточки модулей справа. */
public class ClickGuiScreen extends Screen {
    private static final int W = 520, H = 300, SIDE = 112;
    private static final int HEADER = 20, ROW = 22, GAP = 6;

    private record Hit(int x, int y, int w, int h, Module module, Setting setting) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private static Category lastCategory = Category.HUD;

    private Category current = lastCategory;
    private String search = "";
    private boolean searching;
    private double scroll;
    private Module expanded;
    private NumberSetting dragging;
    private ColorSetting draggingColor;
    private KeybindSetting listeningBind;

    private record CfgHit(int x, int y, int w, int h, boolean clip, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
    private final List<CfgHit> cfgHits = new ArrayList<>();
    private String cfgName = "", cfgMsg = "";
    private boolean naming;
    private int listTop;
    private int dragX, dragW;
    private final List<Hit> hits = new ArrayList<>();

    private int x0, y0, cx, cy, cw, ch;

    public ClickGuiScreen() { super(Text.literal("OCL-Client")); }

    @Override public boolean shouldPause() { return false; }

    @Override
    public void removed() { ConfigManager.save(); }

    private List<Module> visibleModules() {
        if (!search.isEmpty()) {
            String q = search.toLowerCase(Locale.ROOT);
            List<Module> r = new ArrayList<>();
            for (Module m : ModuleManager.all()) if (m.name.toLowerCase(Locale.ROOT).contains(q)) r.add(m);
            return r;
        }
        return ModuleManager.byCategory(current);
    }

    private int cardHeight(Module m) {
        return HEADER + (m == expanded ? m.getVisibleSettings().size() * ROW + 2 : 0);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        x0 = (width - W) / 2;
        y0 = (height - H) / 2;
        cx = x0 + SIDE + 10;
        cy = y0 + 30;
        cw = W - SIDE - 20;
        ch = H - 40;

        ctx.fill(0, 0, width, height, 0x80000000);
        Render2D.round(ctx, x0, y0, W, H, Theme.BG);
        ctx.fill(x0 + 1, y0 + 1, x0 + SIDE, y0 + H - 1, Theme.SIDEBAR);

        // Логотип
        ctx.drawText(textRenderer, Text.literal("OCL-CLIENT").formatted(Formatting.BOLD), x0 + 12, y0 + 12, Theme.TEXT, false);
        ctx.drawText(textRenderer, "main", x0 + 12, y0 + 30, Theme.TEXT_DIM, false);

        // Категории
        Category[] cats = Category.values();
        for (int i = 0; i < cats.length; i++) {
            int ry = catY(i);
            boolean sel = cats[i] == current && search.isEmpty();
            boolean hov = mouseX >= x0 && mouseX < x0 + SIDE && mouseY >= ry && mouseY < ry + 18;
            if (sel) {
                Render2D.round(ctx, x0 + 6, ry, SIDE - 12, 18, Theme.CARD_HI);
                ctx.fill(x0 + 6, ry + 3, x0 + 8, ry + 15, Theme.ACCENT);
            }
            ctx.drawText(textRenderer, cats[i].title, x0 + 16, ry + 5, sel || hov ? Theme.TEXT : Theme.TEXT_DIM, false);
        }

        // Поиск
        int sy = y0 + H - 28;
        Render2D.round(ctx, x0 + 8, sy, SIDE - 16, 16, searching ? Theme.CARD_HI : Theme.CARD);
        String st = search.isEmpty() && !searching ? "Поиск" : search + (searching && (System.currentTimeMillis() / 500) % 2 == 0 ? "_" : "");
        ctx.drawText(textRenderer, st, x0 + 14, sy + 4, search.isEmpty() ? Theme.TEXT_DIM : Theme.TEXT, false);

        // Кнопка редактора HUD
        int hy = y0 + H - 50;
        boolean hovHud = mouseX >= x0 + 8 && mouseX < x0 + SIDE - 8 && mouseY >= hy && mouseY < hy + 16;
        Render2D.round(ctx, x0 + 8, hy, SIDE - 16, 16, hovHud ? Theme.ACCENT : Theme.CARD_HI);
        String hl = "Редактор HUD";
        ctx.drawText(textRenderer, hl, x0 + 8 + (SIDE - 16 - textRenderer.getWidth(hl)) / 2, hy + 4, Theme.TEXT, false);

        // Заголовок
        String title = search.isEmpty() ? current.title : "Поиск: " + search;
        ctx.drawText(textRenderer, Text.literal(title).formatted(Formatting.BOLD), cx, y0 + 12, Theme.TEXT, false);

        // Модули
        hits.clear();
        cfgHits.clear();
        if (current == Category.CONFIGS && search.isEmpty()) {
            renderConfigs(ctx, mouseX, mouseY);
            return;
        }
        List<Module> list = visibleModules();
        int colW = (cw - 8) / 2;
        int[] heights = {0, 0};

        ctx.enableScissor(cx, cy, cx + cw, cy + ch);
        for (Module m : list) {
            int col = heights[0] <= heights[1] ? 0 : 1;
            int x = cx + col * (colW + 8);
            int y = cy + heights[col] - (int) scroll;
            int h = cardHeight(m);
            drawCard(ctx, m, x, y, colW, h, mouseX, mouseY);
            heights[col] += h + GAP;
        }
        if (list.isEmpty()) {
            ctx.drawText(textRenderer, "Модули появятся на следующих этапах", cx + 4, cy + 8, Theme.TEXT_DIM, false);
        }
        ctx.disableScissor();

        double maxScroll = Math.max(0, Math.max(heights[0], heights[1]) - ch);
        scroll = Math.max(0, Math.min(maxScroll, scroll));
    }

    private void drawBtn(DrawContext ctx, int x, int y, int w, int h, String t, int mx, int my) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        Render2D.round(ctx, x, y, w, h, hov ? Theme.ACCENT : Theme.CARD_HI);
        ctx.drawText(textRenderer, t, x + (w - textRenderer.getWidth(t)) / 2, y + (h - 8) / 2, Theme.TEXT, false);
    }

    private void saveNewConfig() {
        String n = ConfigManager.sanitize(cfgName);
        if (n.isEmpty()) { cfgMsg = "Введи название конфига"; return; }
        ConfigManager.saveProfile(n);
        cfgMsg = "Сохранено: " + n;
        cfgName = "";
        naming = false;
    }

    private void renderConfigs(DrawContext ctx, int mx, int my) {
        int x = cx, y = cy;
        int iw = cw - 100;
        Render2D.round(ctx, x, y, iw, 18, naming ? Theme.CARD_HI : Theme.CARD);
        boolean blink = (System.currentTimeMillis() / 500) % 2 == 0;
        String t = cfgName.isEmpty() && !naming ? "Название нового конфига" : cfgName + (naming && blink ? "_" : "");
        ctx.drawText(textRenderer, t, x + 6, y + 5, cfgName.isEmpty() ? Theme.TEXT_DIM : Theme.TEXT, false);
        cfgHits.add(new CfgHit(x, y, iw, 18, false, () -> naming = true));
        drawBtn(ctx, x + iw + 6, y, cw - iw - 6, 18, "Сохранить", mx, my);
        cfgHits.add(new CfgHit(x + iw + 6, y, cw - iw - 6, 18, false, this::saveNewConfig));

        y += 24;
        if (!cfgMsg.isEmpty()) ctx.drawText(textRenderer, cfgMsg, x, y, Theme.ACCENT, false);
        y += 14;
        listTop = y;

        List<String> names = ConfigManager.listProfiles();
        double maxScroll = Math.max(0, names.size() * 26 - (cy + ch - y));
        scroll = Math.max(0, Math.min(maxScroll, scroll));

        ctx.enableScissor(cx, y, cx + cw, cy + ch);
        if (names.isEmpty()) {
            ctx.drawText(textRenderer, "Конфигов пока нет. Введи название и нажми «Сохранить».", x + 2, y + 4, Theme.TEXT_DIM, false);
        }
        int ry = y - (int) scroll;
        for (String n : names) {
            final String name = n;
            Render2D.round(ctx, x, ry, cw, 22, Theme.CARD);
            ctx.drawText(textRenderer, name, x + 8, ry + 7, Theme.TEXT, false);
            int bx = x + cw - 6 - 22;
            drawBtn(ctx, bx, ry + 3, 22, 16, "X", mx, my);
            cfgHits.add(new CfgHit(bx, ry + 3, 22, 16, true, () -> {
                ConfigManager.deleteProfile(name);
                cfgMsg = "Удалено: " + name;
            }));
            bx -= 4 + 62;
            drawBtn(ctx, bx, ry + 3, 62, 16, "Перезапись", mx, my);
            cfgHits.add(new CfgHit(bx, ry + 3, 62, 16, true, () -> {
                ConfigManager.saveProfile(name);
                cfgMsg = "Перезаписано: " + name;
            }));
            bx -= 4 + 62;
            drawBtn(ctx, bx, ry + 3, 62, 16, "Загрузить", mx, my);
            cfgHits.add(new CfgHit(bx, ry + 3, 62, 16, true, () -> {
                cfgMsg = ConfigManager.loadProfile(name) ? "Загружен: " + name : "Не удалось загрузить: " + name;
            }));
            ry += 26;
        }
        ctx.disableScissor();
    }

    private int catY(int i) { return y0 + 46 + i * 20; }

    private void drawCard(DrawContext ctx, Module m, int x, int y, int w, int h, int mx, int my) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + HEADER && my >= cy && my < cy + ch;
        Render2D.round(ctx, x, y, w, h, hov ? Theme.CARD_HI : Theme.CARD);
        ctx.drawText(textRenderer, m.name, x + 7, y + 6, m.isEnabled() ? Theme.TEXT : Theme.TEXT_DIM, false);
        drawToggle(ctx, x + w - 25, y + 6, m.isEnabled());
        hits.add(new Hit(x, y, w, HEADER, m, null));

        if (m == expanded) {
            int sy = y + HEADER;
            for (Setting s : m.getVisibleSettings()) {
                drawSetting(ctx, s, x, sy, w);
                hits.add(new Hit(x, sy, w, ROW, m, s));
                sy += ROW;
            }
        }
    }

    private void drawToggle(DrawContext ctx, int x, int y, boolean on) {
        Render2D.round(ctx, x, y, 18, 9, on ? Theme.ACCENT : Theme.OFF);
        int kx = on ? x + 10 : x + 1;
        ctx.fill(kx, y + 1, kx + 7, y + 8, Theme.TEXT);
    }

    private void drawSetting(DrawContext ctx, Setting s, int x, int y, int w) {
        if (s instanceof BoolSetting b) {
            int maxW = w - 40;
            if (textRenderer.getWidth(s.name) <= maxW) {
                ctx.drawText(textRenderer, s.name, x + 7, y + 7, Theme.TEXT_DIM, false);
            } else {
                // длинное название — в две строки
                List<net.minecraft.text.OrderedText> lines = textRenderer.wrapLines(Text.literal(s.name), maxW);
                for (int i = 0; i < Math.min(2, lines.size()); i++) {
                    ctx.drawText(textRenderer, lines.get(i), x + 7, y + 3 + i * 9, Theme.TEXT_DIM, false);
                }
            }
            drawToggle(ctx, x + w - 25, y + 6, b.get());
        } else if (s instanceof NumberSetting n) {
            ctx.drawText(textRenderer, s.name, x + 7, y + 3, Theme.TEXT_DIM, false);
            String v = n.step >= 1 ? String.valueOf(n.getInt()) : String.format(Locale.ROOT, n.step >= 0.1 ? "%.1f" : "%.2f", n.get());
            ctx.drawText(textRenderer, v, x + w - 7 - textRenderer.getWidth(v), y + 3, Theme.TEXT, false);
            int bx = x + 7, bw = w - 14, by = y + 15;
            ctx.fill(bx, by, bx + bw, by + 3, Theme.OFF);
            int fill = (int) (bw * (n.get() - n.min) / (n.max - n.min));
            ctx.fill(bx, by, bx + fill, by + 3, Theme.ACCENT);
            ctx.fill(bx + fill - 1, by - 1, bx + fill + 1, by + 4, Theme.TEXT);
        } else if (s instanceof ButtonSetting) {
            Render2D.round(ctx, x + 7, y + 3, w - 14, 16, Theme.CARD_HI);
            ctx.drawText(textRenderer, s.name, x + (w - textRenderer.getWidth(s.name)) / 2, y + 7, Theme.TEXT, false);
        } else if (s instanceof KeybindSetting kb) {
            ctx.drawText(textRenderer, s.name, x + 7, y + 7, Theme.TEXT_DIM, false);
            String v = "[" + kb.displayName() + "]";
            ctx.drawText(textRenderer, v, x + w - 7 - textRenderer.getWidth(v), y + 7, kb.listening ? Theme.TEXT : Theme.ACCENT, false);
        } else if (s instanceof ModeSetting md) {
            ctx.drawText(textRenderer, s.name, x + 7, y + 7, Theme.TEXT_DIM, false);
            ctx.drawText(textRenderer, md.get(), x + w - 7 - textRenderer.getWidth(md.get()), y + 7, Theme.ACCENT, false);
        } else if (s instanceof ColorSetting cs) {
            ctx.drawText(textRenderer, s.name, x + 7, y + 3, Theme.TEXT_DIM, false);
            ctx.fill(x + w - 7 - 18, y + 2, x + w - 7, y + 11, 0xFF000000);
            ctx.fill(x + w - 7 - 17, y + 3, x + w - 8, y + 10, 0xFF000000 | cs.get());
            int bx = x + 7, bw = w - 14, by = y + 14;
            for (int i = 0; i < bw; i++) {
                ctx.fill(bx + i, by, bx + i + 1, by + 5, 0xFF000000 | ColorSetting.barColor(i / (float) Math.max(1, bw - 1)));
            }
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        searching = false;
        naming = false;
        if (listeningBind != null) {
            if (button >= 2) {
                listeningBind.set(KeybindSetting.MOUSE_BASE + button);
                listeningBind.listening = false;
                listeningBind = null;
                return true;
            }
            listeningBind.listening = false;
            listeningBind = null;
        }

        // Категории
        Category[] cats = Category.values();
        for (int i = 0; i < cats.length; i++) {
            int ry = catY(i);
            if (mx >= x0 && mx < x0 + SIDE && my >= ry && my < ry + 18) {
                current = cats[i];
                lastCategory = current;
                search = "";
                scroll = 0;
                expanded = null;
                return true;
            }
        }

        // Редактор HUD
        int hy = y0 + H - 50;
        if (mx >= x0 + 8 && mx < x0 + SIDE - 8 && my >= hy && my < hy + 16) {
            client.setScreen(new HudEditorScreen());
            return true;
        }

        // Поиск
        int sy = y0 + H - 28;
        if (mx >= x0 + 8 && mx < x0 + SIDE - 8 && my >= sy && my < sy + 16) {
            searching = true;
            return true;
        }

        // Конфиги
        if (current == Category.CONFIGS && search.isEmpty()) {
            for (CfgHit h : cfgHits) {
                if (!h.in(mx, my)) continue;
                if (h.clip() && (my < listTop || my >= cy + ch)) continue;
                h.action().run();
                return true;
            }
        }

        // Модули и настройки
        if (mx >= cx && mx < cx + cw && my >= cy && my < cy + ch) {
            for (Hit h : hits) {
                if (!h.in(mx, my)) continue;
                if (h.setting == null) {
                    if (button == 0) h.module.toggle();
                    else if (button == 1 && !h.module.getVisibleSettings().isEmpty()) {
                        expanded = expanded == h.module ? null : h.module;
                    }
                } else if (h.setting instanceof BoolSetting b) {
                    b.toggle();
                } else if (h.setting instanceof KeybindSetting kb) {
                    kb.listening = true;
                    listeningBind = kb;
                } else if (h.setting instanceof ButtonSetting bt) {
                    bt.action.run();
                } else if (h.setting instanceof ModeSetting md) {
                    md.cycle();
                } else if (h.setting instanceof ColorSetting cs) {
                    draggingColor = cs;
                    dragX = h.x + 7;
                    dragW = h.w - 14;
                    updateSlider(mx);
                } else if (h.setting instanceof NumberSetting n) {
                    dragging = n;
                    dragX = h.x + 7;
                    dragW = h.w - 14;
                    updateSlider(mx);
                }
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    private void updateSlider(double mx) {
        if (draggingColor != null) {
            draggingColor.setFromBar((float) Math.max(0, Math.min(1, (mx - dragX) / dragW)));
            return;
        }
        if (dragging == null) return;
        double t = Math.max(0, Math.min(1, (mx - dragX) / dragW));
        dragging.set(dragging.min + t * (dragging.max - dragging.min));
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging != null || draggingColor != null) { updateSlider(mx); return true; }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = null;
        draggingColor = null;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        scroll -= vertical * 20;
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (listeningBind != null) {
            if (keyCode == GLFW.GLFW_KEY_BACKSPACE || keyCode == GLFW.GLFW_KEY_DELETE) listeningBind.set(KeybindSetting.NONE);
            else if (keyCode != GLFW.GLFW_KEY_ESCAPE) listeningBind.set(keyCode);
            listeningBind.listening = false;
            listeningBind = null;
            return true;
        }
        if (naming) {
            if (keyCode == GLFW.GLFW_KEY_BACKSPACE && !cfgName.isEmpty()) cfgName = cfgName.substring(0, cfgName.length() - 1);
            else if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) saveNewConfig();
            else if (keyCode == GLFW.GLFW_KEY_ESCAPE) naming = false;
            return true;
        }
        if (searching) {
            if (keyCode == GLFW.GLFW_KEY_BACKSPACE && !search.isEmpty()) {
                search = search.substring(0, search.length() - 1);
                scroll = 0;
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_ENTER) {
                searching = false;
                return true;
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (naming && chr >= 32 && cfgName.length() < 24) {
            cfgName += chr;
            return true;
        }
        if (searching && chr >= 32 && search.length() < 20) {
            search += chr;
            scroll = 0;
            return true;
        }
        return super.charTyped(chr, modifiers);
    }
}
