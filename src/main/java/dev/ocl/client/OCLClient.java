package dev.ocl.client;

import dev.ocl.client.config.ConfigManager;
import dev.ocl.client.gui.ClickGuiScreen;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.module.render.ColorFilterModule;
import dev.ocl.client.module.render.NoRenderModule;
import dev.ocl.client.module.render.ZoomModule;
import dev.ocl.client.util.Alerts;
import dev.ocl.client.util.CombatTracker;
import dev.ocl.client.util.PackFolderHook;
import dev.ocl.client.util.Toasts;
import net.fabricmc.api.ClientModInitializer;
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
        CombatTracker.init();
        PackFolderHook.init();
        ModuleManager.init();
        WaypointManager.load();
        ConfigManager.load();

        openGui = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.oclclient.gui", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, "category.oclclient"));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (openGui.wasPressed()) client.setScreen(new ClickGuiScreen());
            if (client.player != null) {
                CombatTracker.tick();
                ModuleManager.tick();
            }
        });

        HudRenderCallback.EVENT.register((ctx, tickCounter) -> {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.options.hudHidden || mc.currentScreen instanceof ClickGuiScreen) return;
            if (ZoomModule.INSTANCE != null) ZoomModule.INSTANCE.renderOverlay(ctx);
            ModuleManager.renderHud(ctx);
            Alerts.render(ctx);
            Toasts.render(ctx);
        });

        WorldRenderEvents.START.register(c -> ModuleManager.frame());
        WorldRenderEvents.AFTER_TRANSLUCENT.register(ModuleManager::renderWorld);
        WorldRenderEvents.END.register(c -> { if (ColorFilterModule.INSTANCE != null) ColorFilterModule.INSTANCE.apply(); });

        ClientLifecycleEvents.CLIENT_STOPPING.register(c -> {
            if (ZoomModule.INSTANCE != null) ZoomModule.INSTANCE.restoreSens();
            if (NoRenderModule.INSTANCE != null) NoRenderModule.INSTANCE.restoreOptions();
            ConfigManager.save();
        });
    }
}
