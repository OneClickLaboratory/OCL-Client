package dev.ocl.client.ui;

import dev.ocl.client.anim.AnimEngine;
import dev.ocl.client.gui.ClickGuiScreen;
import dev.ocl.client.script.ScriptManager;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.util.Compat;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;

import java.util.List;

/** Действия кнопок интерфейса. */
public final class UiActions {
    private UiActions() {}

    public static void run(String action, Screen cur) {
        if (action == null) return;
        String a = action.trim();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (a.isEmpty()) return;
        if (a.equals("close")) {
            if (cur != null) cur.close(); else mc.setScreen(null);
        } else if (a.equals("back")) {
            if (cur instanceof UiHostScreen h) h.back(); else if (cur != null) cur.close();
        } else if (a.equals("ocl_menu") || a.equals("classic_menu")) {
            mc.setScreen(ClickGuiScreen.create(null));
        } else if (a.startsWith("cmd:")) {
            String c = a.substring(4).trim();
            if (mc.player == null || c.isEmpty()) return;
            if (c.startsWith("/")) mc.player.networkHandler.sendChatCommand(c.substring(1));
            else mc.player.networkHandler.sendChatMessage(c);
        } else if (a.startsWith("module:")) {
            String name = a.substring(7).trim();
            for (Module m : ModuleManager.all()) if (m.name.equalsIgnoreCase(name)) { m.toggle(); return; }
        } else if (a.startsWith("event:") || a.startsWith("graph:")) {
            // логика кнопки собирается в графе: блок «Кнопка интерфейса» с этим именем
            String name = a.substring(a.indexOf(':') + 1).trim();
            if (!name.isEmpty()) {
                ScriptManager.onUiEvent(name, "action");
                AnimEngine.fire("ui:action:" + name);
            }
        } else if (a.startsWith("set:")) {
            // set:имя=число — запомнить значение, по нему блоки показываются условием («имя == 2»)
            String body = a.substring(4);
            int eq = body.indexOf('=');
            if (eq > 0) {
                try { UiState.set(body.substring(0, eq).trim(), Double.parseDouble(body.substring(eq + 1).trim())); } catch (NumberFormatException ignored) {}
            }
        } else if (a.startsWith("toggle:")) {
            String name = a.substring(7).trim();
            if (!name.isEmpty()) UiState.set(name, UiState.get(name) == 0 ? 1 : 0);
        } else if (a.startsWith("anim:")) {
            AnimEngine.playByName(a.substring(5).trim(), 1);
        } else if (a.startsWith("animstop:")) {
            AnimEngine.stop(a.substring(9).trim());
        } else if (a.startsWith("widget:")) {
            if (cur == null) return;
            ClickableWidget w = findWidget(Screens.getButtons(cur), a.substring(7).trim());
            if (w != null) press(w);
        }
    }

    /** Кнопка игры по тексту («Настройки») или по номеру («#2»). */
    public static ClickableWidget findWidget(List<ClickableWidget> ws, String bind) {
        if (bind == null || bind.isBlank()) return null;
        String b = bind.trim();
        if (b.startsWith("#")) {
            try {
                int i = Integer.parseInt(b.substring(1));
                return i >= 0 && i < ws.size() ? ws.get(i) : null;
            } catch (NumberFormatException e) {
                return null;
            }
        }
        String low = b.toLowerCase();
        for (ClickableWidget w : ws) {
            if (w.getMessage().getString().toLowerCase().contains(low)) return w;
        }
        return null;
    }

    /**
     * Нажать кнопку игры, даже если мы её скрыли. ВЕРСИЯ ДЛЯ БАЗОВОЙ СБОРКИ: для 1.21.11 (Click) нужна замена
     * в overlay, как у Compat.
     */
    public static void press(ClickableWidget w) {
        boolean vis = w.visible;
        w.visible = true;
        double x = w.getX() + 1, y = w.getY() + 1;
        Compat.widgetClick(w, x, y, 0);
        w.visible = vis;
    }
}
