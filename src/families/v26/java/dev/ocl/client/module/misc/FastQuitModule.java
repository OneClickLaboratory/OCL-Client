package dev.ocl.client.module.misc;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import dev.ocl.client.gui.ClickGuiScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.KeybindSetting;

/**
 * FastQuit: по клавише сразу выходит с сервера или из одиночного мира — без меню паузы,
 * без подтверждений и без экрана жалоб. Работает откуда угодно: из игры, инвентаря, паузы.
 * Не срабатывает только пока ты печатаешь текст (чат, поле поиска, наковальня, табличка).
 */
public class FastQuitModule extends Module {
    private final KeybindSetting key = add(new KeybindSetting("Клавиша выхода", KeybindSetting.NONE));

    public FastQuitModule() {
        super("FastQuit", "Мгновенный выход с сервера / из мира по одной клавише, без предупреждений", Category.UTIL);
        setEnabled(true);
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) return;
        if (!key.consumePress(mc.getWindow().handle(), canTrigger(Mc26.screen()))) return;
        quit();
    }

    /** Нельзя срабатывать, пока игрок вводит текст или настраивает бинды. */
    private static boolean canTrigger(Screen s) {
        if (s == null) return true;
        if (s instanceof ChatScreen || s instanceof ClickGuiScreen) return false;
        return !(s.getFocused() instanceof EditBox);
    }

    /** Та же последовательность, что у кнопки «Выйти» в меню паузы, но без подтверждений. */
    public void quit() {
        boolean singleplayer = mc.isLocalServer();
        Compat.disconnect(mc, singleplayer);

        TitleScreen title = new TitleScreen();
        Mc26.setScreen(singleplayer ? title : new JoinMultiplayerScreen(title));
    }
}
