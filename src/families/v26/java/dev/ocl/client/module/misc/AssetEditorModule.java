package dev.ocl.client.module.misc;

import dev.ocl.client.util.Mc26;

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
        add(new ButtonSetting("Открыть Asset Editor", () -> Mc26.setScreen(new AssetEditorScreen(Mc26.screen()))));
    }

    @Override
    public void onTick() {
        if (mc.player == null) return;
        if (key.consumePress(mc.getWindow().handle(), Mc26.screen() == null)) Mc26.setScreen(new AssetEditorScreen(null));
    }
}
