package dev.ocl.client;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;

import dev.ocl.client.config.ConfigManager;
import dev.ocl.client.gui.ClickGuiScreen;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.gui.KeybindProfilesScreen;
import dev.ocl.client.module.misc.AutoSortModule;
import dev.ocl.client.module.misc.DiscordRpcModule;
import dev.ocl.client.module.misc.ItemScrollerModule;
import dev.ocl.client.util.SortButtons;
import dev.ocl.client.module.misc.ReplayModModule;
import dev.ocl.client.module.render.ColorFilterModule;
import dev.ocl.client.module.render.MotionBlurModule;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.network.chat.Component;
import dev.ocl.client.module.pvp.DeathRecapModule;
import dev.ocl.client.module.render.NoRenderModule;
import dev.ocl.client.module.render.ZoomModule;
import dev.ocl.client.util.Alerts;
import dev.ocl.client.util.CombatTracker;
import dev.ocl.client.util.PackFolderHook;
import dev.ocl.client.util.Toasts;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import dev.ocl.client.waypoint.WaypointManager;
import dev.ocl.client.util.GLFW;

public class OCLClient implements ClientModInitializer {
    public static final String NAME = "OCL-Client";
    private static KeyMapping openGui;

    @Override
    public void onInitializeClient() {
        dev.ocl.universal.api.FeatureRegistry.logSummary();
        CombatTracker.init();
        PackFolderHook.init();
        ModuleManager.init();
        WaypointManager.load();
        dev.ocl.client.script.ScriptManager.init();
        ConfigManager.load();

        openGui = KeyMappingHelper.registerKeyMapping(
                Compat.newKey("key.oclclient.gui", GLFW.GLFW_KEY_RIGHT_SHIFT, "category.oclclient"));

        // Косметика: бандана рисуется слоем на модели игрока

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (client.player != null) ModuleManager.preTick();
        });

        // Кнопка «Профили биндов» в Настройки → Управление → Клавиши
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen instanceof AbstractContainerScreen<?> hs && ItemScrollerModule.INSTANCE != null) {
                ItemScrollerModule.INSTANCE.reset();
                ScreenEvents.afterExtract(screen).register((s, ctx, mx, my, delta) -> {
                    if (ItemScrollerModule.INSTANCE != null) ItemScrollerModule.INSTANCE.process(hs);
                });
            }
            if (screen instanceof AbstractContainerScreen<?> hs2) SortButtons.attach(hs2);
            if (screen instanceof DeathScreen) {
                ScreenEvents.afterExtract(screen).register((s, ctx, mx, my, delta) -> {
                    if (DeathRecapModule.INSTANCE != null) DeathRecapModule.INSTANCE.drawOnDeathScreen(ctx);
                });
            }
            if (screen instanceof KeyBindsScreen) {
                Screens.getButtons(screen).add(Button.builder(Component.literal("Профили биндов"),
                        b -> Mc26.setScreen(new KeybindProfilesScreen(screen))).bounds(w - 126, 6, 120, 20).build());
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openGui.consumeClick()) Mc26.setScreen(new ClickGuiScreen());
            if (client.player != null) {
                CombatTracker.tick();
                ModuleManager.tick();
            }
        });

        Mc26.hud((ctx, tickCounter) -> {
            Minecraft mc = Minecraft.getInstance();
            boolean hidden = Mc26.hideGui() || Mc26.screen() instanceof ClickGuiScreen;
            if (!hidden) {
                if (ZoomModule.INSTANCE != null) ZoomModule.INSTANCE.renderOverlay(ctx);
                ModuleManager.renderHud(ctx);
            }
            if (ReplayModModule.INSTANCE != null) ReplayModModule.INSTANCE.captureHud(ctx);
            if (hidden) return;
            Alerts.render(ctx);
            Toasts.render(ctx);
            if (ReplayModModule.INSTANCE != null) ReplayModModule.INSTANCE.renderIndicator(ctx);
        });

        WorldCompat.registerWorldEvents();

        // Автоконфиг: у каждого сервера свой конфиг
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.JOIN.register((handler, sender, client) ->
                client.execute(dev.ocl.client.config.AutoConfig::onJoin));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                dev.ocl.client.config.AutoConfig.onLeave());

        ClientLifecycleEvents.CLIENT_STOPPING.register(c -> {
            if (ZoomModule.INSTANCE != null) ZoomModule.INSTANCE.restoreSens();
            if (NoRenderModule.INSTANCE != null) NoRenderModule.INSTANCE.restoreOptions();
            if (dev.ocl.client.module.render.FullbrightModule.INSTANCE != null) dev.ocl.client.module.render.FullbrightModule.INSTANCE.shutdown();
            if (ReplayModModule.INSTANCE != null) ReplayModModule.INSTANCE.shutdown();
            DiscordRpcModule rpc = dev.ocl.client.module.ModuleManager.get(DiscordRpcModule.class);
            if (rpc != null) rpc.shutdown();
            dev.ocl.client.script.ScriptManager.shutdown();
            ConfigManager.save();
        });
    }
}
