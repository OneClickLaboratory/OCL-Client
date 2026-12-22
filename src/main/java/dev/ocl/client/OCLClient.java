package dev.ocl.client;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;

import dev.ocl.client.config.ConfigManager;
import dev.ocl.client.gui.ClickGuiScreen;
import dev.ocl.client.gui.HudEditorScreen;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.gui.KeybindProfilesScreen;
import dev.ocl.client.module.misc.AutoSortModule;
import dev.ocl.client.module.misc.DiscordRpcModule;
import dev.ocl.client.module.misc.ItemScrollerModule;
import dev.ocl.client.util.SortButtons;
import dev.ocl.client.module.misc.ReplayModModule;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import dev.ocl.client.module.render.ColorFilterModule;
import dev.ocl.client.module.render.MotionBlurModule;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.screen.option.KeybindsScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import dev.ocl.client.module.render.NoRenderModule;
import dev.ocl.client.module.render.ZoomModule;
import dev.ocl.client.util.Alerts;
import dev.ocl.client.util.CombatTracker;
import dev.ocl.client.util.PackFolderHook;
import dev.ocl.client.util.Toasts;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import dev.ocl.client.cosmetics.BackToolsFeatureRenderer;
import dev.ocl.client.cosmetics.BandanaFeatureRenderer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import dev.ocl.client.waypoint.WaypointManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public class OCLClient implements ClientModInitializer {
    public static final String NAME = "OCL-Client";
    private static KeyBinding openGui;

    @Override
    public void onInitializeClient() {
        dev.ocl.universal.api.FeatureRegistry.logSummary();
        CombatTracker.init();
        PackFolderHook.init();
        ModuleManager.init();
        dev.ocl.client.multi.MultiInstanceManager.init();
        WaypointManager.load();
        dev.ocl.client.script.ScriptManager.init();
        ConfigManager.load();
        dev.ocl.client.cloud.OclCloud.init();

        // Offline-аккаунты: при запуске возвращаем последний выбранный ник.
        ClientLifecycleEvents.CLIENT_STARTED.register(client ->
                dev.ocl.client.account.AccountManager.restoreOnStart());

        openGui = KeyBindingHelper.registerKeyBinding(
                Compat.newKey("key.oclclient.gui", GLFW.GLFW_KEY_RIGHT_SHIFT, "category.oclclient"));

        // Косметика: бандана рисуется слоем на модели игрока
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((entityType, renderer, helper, ctx) -> {
            if (renderer instanceof PlayerEntityRenderer per) {
                helper.register(new BandanaFeatureRenderer(per));
                helper.register(new BackToolsFeatureRenderer(per));
            }
        });

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            dev.ocl.client.multi.MultiInstanceManager.tick(client);
            if (client.player != null) ModuleManager.preTick();
        });

        // Скины интерфейса (Game engine → Интерфейс)
        dev.ocl.client.ui.UiManager.init();

        // Фоны главного меню: превью готовятся в фоне, чтобы меню открывалось без рывка
        dev.ocl.client.gui.title.TitleBackgrounds.preload();

        // Кнопка «Профили биндов» в Настройки → Управление → Клавиши
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            // Главное меню: подменяем ванильный экран своим, если он включён.
            if (screen.getClass() == net.minecraft.client.gui.screen.TitleScreen.class) {
                if (dev.ocl.client.gui.title.TitleMenuConfig.custom()) {
                    client.setScreen(new dev.ocl.client.gui.title.OclTitleScreen());
                    return;
                }
                dev.ocl.client.gui.title.OclTitleScreen.addSwitchButton(client, screen);
            }
            if (screen instanceof HandledScreen<?> hs && ItemScrollerModule.INSTANCE != null) {
                ItemScrollerModule.INSTANCE.reset();
                ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> {
                    if (ItemScrollerModule.INSTANCE != null) ItemScrollerModule.INSTANCE.process(hs);
                });
            }
            if (screen instanceof HandledScreen<?> hs2) SortButtons.attach(hs2);
            if (screen instanceof KeybindsScreen) {
                Screens.getButtons(screen).add(ButtonWidget.builder(Text.literal("Профили биндов"),
                        b -> client.setScreen(new KeybindProfilesScreen(screen))).dimensions(w - 126, 6, 120, 20).build());
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openGui.wasPressed()) client.setScreen(dev.ocl.client.ui.UiManager.openClientGui());
            if (client.player != null) {
                CombatTracker.tick();
                ModuleManager.tick();
            }
            dev.ocl.client.cloud.OclCloud.tick(client);
        });

        HudRenderCallback.EVENT.register((ctx, tickCounter) -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            boolean hidden = mc.options.hudHidden || mc.currentScreen instanceof ClickGuiScreen;
            boolean hudEditor = mc.currentScreen instanceof HudEditorScreen;
            if (!hidden) {
                if (ZoomModule.INSTANCE != null) ZoomModule.INSTANCE.renderOverlay(ctx);
                // В редакторе HUD элементы рисуются самим экраном поверх затемнения, чтобы не темнеть.
                if (!hudEditor) ModuleManager.renderHud(ctx);
            }
            if (ReplayModModule.INSTANCE != null) ReplayModModule.INSTANCE.captureHud(ctx);
            if (hidden) return;
            Alerts.render(ctx);
            Toasts.render(ctx);
            if (ReplayModModule.INSTANCE != null) ReplayModModule.INSTANCE.renderIndicator(ctx);
        });

        WorldCompat.registerWorldEvents();

        // Автоконфиг: у каждого сервера свой конфиг; автовход — пароль этого сервера
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
                client.execute(() -> {
                    dev.ocl.client.config.AutoConfig.onJoin();
                    dev.ocl.client.module.misc.AutoLoginModule.onJoinEvent();
                }));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            dev.ocl.client.config.AutoConfig.onLeave();
            dev.ocl.client.module.misc.AutoLoginModule.onLeaveEvent();
            dev.ocl.client.module.misc.AutoCaptchaModule.onLeaveEvent();
            dev.ocl.client.cloud.OclCloud.onDisconnect();
        });

        ClientLifecycleEvents.CLIENT_STOPPING.register(c -> {
            if (ZoomModule.INSTANCE != null) ZoomModule.INSTANCE.restoreSens();
            if (NoRenderModule.INSTANCE != null) NoRenderModule.INSTANCE.restoreOptions();
            if (dev.ocl.client.module.render.FullbrightModule.INSTANCE != null) dev.ocl.client.module.render.FullbrightModule.INSTANCE.shutdown();
            dev.ocl.client.maker.CursorEngine.shutdown();
            dev.ocl.client.gui.title.TitleBackgrounds.shutdown();
            if (ReplayModModule.INSTANCE != null) ReplayModModule.INSTANCE.shutdown();
            DiscordRpcModule rpc = dev.ocl.client.module.ModuleManager.get(DiscordRpcModule.class);
            if (rpc != null) rpc.shutdown();
            dev.ocl.client.module.misc.AutoCaptchaModule captcha = dev.ocl.client.module.ModuleManager.get(dev.ocl.client.module.misc.AutoCaptchaModule.class);
            if (captcha != null) captcha.shutdown();
            dev.ocl.client.script.ScriptManager.shutdown();
            dev.ocl.client.multi.MultiInstanceManager.shutdown();
            dev.ocl.client.cloud.OclCloud.shutdown();
            ConfigManager.save();
        });
    }
}
