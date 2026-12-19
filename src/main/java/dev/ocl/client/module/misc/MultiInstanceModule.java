package dev.ocl.client.module.misc;

import dev.ocl.client.gui.BindWheelScreen;
import dev.ocl.client.gui.MultiInstanceScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.multi.MultiInstanceManager;
import dev.ocl.client.multi.MultiProtocol;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Мульти-инстанс: меню запущенных инстансов OCL с предпросмотром, запуск через PrismLauncher,
 * выбор инстанса для биндов Биндера и кликов ЛКМ/ПКМ из радиального меню, выход из сервера.
 */
public class MultiInstanceModule extends Module {
    public static MultiInstanceModule INSTANCE;

    private final KeybindSetting menuKey = add(new KeybindSetting("Клавиша: меню мульти-инстанса", KeybindSetting.NONE));
    private final KeybindSetting wheelKey = add(new KeybindSetting("Клавиша: колесо мульти-инстанса", KeybindSetting.NONE));
    private final NumberSetting previewFps = add(new NumberSetting("Предпросмотр: кадров в секунду", 8, 5, 10, 1));

    private boolean wheelWasDown;

    public MultiInstanceModule() {
        super("Мульти-инстанс",
                "Запуск и предпросмотр нескольких инстансов OCL, выбор инстанса для биндов Биндера и кнопок ЛКМ/ПКМ из радиального меню и выход из сервера",
                Category.PLAYER);
        INSTANCE = this;
        add(new ButtonSetting("Открыть меню мульти-инстанса", () -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc != null) mc.setScreen(new MultiInstanceScreen());
        }));
        add(new ButtonSetting("Обновить список инстансов", () -> MultiInstanceManager.get().refreshNow()));
        setEnabled(true);
    }

    public KeybindSetting menuKey() { return menuKey; }
    public KeybindSetting wheelKey() { return wheelKey; }
    public NumberSetting previewFpsSetting() { return previewFps; }

    @Override
    public void onPreTick() {
        MultiInstanceManager.setPreviewFps(previewFps.getInt());
        MinecraftClient client = mc != null ? mc : MinecraftClient.getInstance();
        if (client == null || client.getWindow() == null) return;
        long win = client.getWindow().getHandle();
        boolean noScreen = client.currentScreen == null;
        if (noScreen && menuKey.consumePress(win, true)) {
            client.setScreen(new MultiInstanceScreen());
            return;
        }
        boolean down = noScreen && wheelKey.isDown(win);
        if (down && !wheelWasDown && System.currentTimeMillis() - BindWheelScreen.lastClosed > 250) {
            openWheel(client);
        }
        wheelWasDown = down;
    }

    private void openWheel(MinecraftClient client) {
        MultiInstanceManager mgr = MultiInstanceManager.get();
        mgr.refreshNow();
        List<BindWheelScreen.Entry> entries = new ArrayList<>();
        entries.add(new BindWheelScreen.Entry("ЛКМ", ItemStack.EMPTY,
                () -> mgr.clickActionTarget(MultiProtocol.CLICK_LEFT, "ЛКМ")));
        entries.add(new BindWheelScreen.Entry("ПКМ", ItemStack.EMPTY,
                () -> mgr.clickActionTarget(MultiProtocol.CLICK_RIGHT, "ПКМ")));
        client.setScreen(BindWheelScreen.custom(entries, wheelKey, "Мульти-инстанс"));
    }
}
