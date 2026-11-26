package dev.ocl.client.module.misc;

import dev.ocl.client.gui.AssetEditorScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.KeybindSetting;

/** Asset Editor: смешивание текстур из разных ресурспаков и сборка своего пака. */
public class AssetEditorModule extends Module {
    private final KeybindSetting key = add(new KeybindSetting("Клавиша", KeybindSetting.NONE));

    public AssetEditorModule() {
        super("Asset Editor", "Смешивай текстуры из своих ресурспаков и собирай из них новый пак", Category.UTIL);
        setEnabled(true);
        add(new ButtonSetting("Открыть Asset Editor", () -> mc.setScreen(new AssetEditorScreen(mc.currentScreen))));
    }

    @Override
    public void onTick() {
        if (mc.player == null) return;
        if (key.consumePress(mc.getWindow().getHandle(), mc.currentScreen == null)) mc.setScreen(new AssetEditorScreen(null));
    }
}
