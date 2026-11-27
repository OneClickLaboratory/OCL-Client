package dev.ocl.client.module.misc;

import dev.ocl.client.gui.ClickGuiScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.KeybindSetting;
import net.minecraft.client.gui.screen.MessageScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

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
        if (mc.player == null || mc.world == null) return;
        if (!key.consumePress(mc.getWindow().getHandle(), canTrigger(mc.currentScreen))) return;
        quit();
    }

    /** Нельзя срабатывать, пока игрок вводит текст или настраивает бинды. */
    private static boolean canTrigger(Screen s) {
        if (s == null) return true;
        if (s instanceof ChatScreen || s instanceof ClickGuiScreen) return false;
        return !(s.getFocused() instanceof TextFieldWidget);
    }

    /** Та же последовательность, что у кнопки «Выйти» в меню паузы, но без подтверждений. */
    public void quit() {
        boolean singleplayer = mc.isInSingleplayer();
        boolean realms = mc.isConnectedToRealms();
        if (mc.world != null) mc.world.disconnect();
        if (singleplayer) mc.disconnect(new MessageScreen(Text.translatable("menu.savingLevel")));
        else mc.disconnect();

        TitleScreen title = new TitleScreen();
        if (singleplayer || realms) mc.setScreen(title);
        else mc.setScreen(new MultiplayerScreen(title));
    }
}
