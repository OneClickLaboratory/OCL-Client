package dev.ocl.client.module.misc;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.gui.BindKeyboardScreen;
import dev.ocl.client.gui.BindScreen;
import dev.ocl.client.gui.BindWheelScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.BindManager;
import dev.ocl.client.util.Toasts;
import dev.ocl.client.util.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Биндер: команды и предметы хотбара на клавиши + радиальное колесо. */
public class BinderModule extends Module {
    public static BinderModule INSTANCE;

    public final KeybindSetting wheelKey = add(new KeybindSetting("Клавиша: колесо", GLFW.GLFW_KEY_V));
    private final KeybindSetting menuKey = add(new KeybindSetting("Клавиша: меню биндов", GLFW.GLFW_KEY_K));
    private final BoolSetting fromInv = add(new BoolSetting("Брать из инвентаря, если нет в хотбаре", false));
    public final NumberSetting radius = add(new NumberSetting("Размер колеса", 80, 50, 140, 5));

    private final Map<Integer, Boolean> prev = new HashMap<>();
    private boolean wheelPrev;

    public BinderModule() {
        super("Биндер", "Команды и предметы на клавиши, колесо выбора", Category.UTIL);
        INSTANCE = this;
        setEnabled(true);
        add(new ButtonSetting("Открыть клавиатуру биндов", () -> Mc26.setScreen(new BindKeyboardScreen(Mc26.screen()))));
        add(new ButtonSetting("Открыть список биндов", () -> Mc26.setScreen(new BindScreen(Mc26.screen()))));
        add(new ButtonSetting("Открыть колесо", this::openWheel));
    }

    public void openWheel() {
        List<BindManager.Bind> entries = new ArrayList<>();
        for (BindManager.Bind b : BindManager.all()) {
            if (b.wheel && b.value != null && !b.value.isBlank()) entries.add(b);
            if (entries.size() >= 16) break;
        }
        if (entries.isEmpty()) {
            Toasts.push("Колесо пустое — добавь бинды в меню (" + BindManager.keyName(menuKey.get()) + ")");
            return;
        }
        Mc26.setScreen(new BindWheelScreen(entries, wheelKey));
    }

    @Override
    public void onTick() {
        if (mc.player == null) return;
        BindManager.fromInventory = fromInv.get();
        long win = mc.getWindow().handle();
        boolean free = Mc26.screen() == null;

        boolean wd = wheelKey.isDown(win);
        if (wd && !wheelPrev && free && System.currentTimeMillis() - BindWheelScreen.lastClosed > 250) openWheel();
        wheelPrev = wd;

        if (menuKey.consumePress(win, free)) Mc26.setScreen(new BindKeyboardScreen(null));

        Map<Integer, Boolean> before = new HashMap<>(prev);
        for (BindManager.Bind b : BindManager.all()) {
            if (b.key < 0 || b.value == null || b.value.isBlank()) continue;
            boolean down = BindManager.isDown(win, b.key);
            prev.put(b.key, down);
            if (down && !before.getOrDefault(b.key, false) && free && b.key != wheelKey.get()) BindManager.run(b);
        }
    }
}
