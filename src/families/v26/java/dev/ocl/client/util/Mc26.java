package dev.ocl.client.util;

import java.awt.Desktop;
import java.io.File;
import java.net.URI;
import java.util.concurrent.atomic.AtomicInteger;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

/**
 * Единственное место, где v26-код обращается к тем частям Minecraft 26.3, которые отличаются от 1.21.11.
 * Файлы слоя v26 вызывают эти методы вместо прямого API (их правит tools/fix_v26.py).
 * Строки с пометкой FIXME(26.3) — догадки; их уточняют по api-dump-26.3.txt
 * (python build_and_install.py dump26).
 */
public final class Mc26 {
    private Mc26() {}

    private static Minecraft mc() { return Minecraft.getInstance(); }

    // ---------- экраны ----------
    /** FIXME(26.3): Minecraft.screen / setScreen в 26.3 не найдены. */
    public static Screen screen() { return mc().gui.screen(); }
    public static void setScreen(Screen s) { mc().gui.setScreen(s); }

    // ---------- сообщения ----------
    /** Подтверждено портами 26.1: displayClientMessage(msg, true) -> sendOverlayMessage(msg). */
    public static void overlay(Component c) {
        if (mc().player != null) mc().player.sendOverlayMessage(c);
    }
    /** FIXME(26.3): mc.gui.getChat().addMessage не найден; sendSystemMessage — предположение. */
    public static void chat(Component c) {
        if (mc().player != null) mc().player.sendSystemMessage(c);
    }

    // ---------- предметы ----------
    /** 26.x: Item.getName() требует ItemStack. */
    public static Component itemName(Item item) { return item.getName(item.getDefaultInstance()); }

    // ---------- перевод ----------
    /** FIXME(26.3): I18n.exists убран; Language.has — предположение. */
    public static boolean i18nExists(String key) { return net.minecraft.locale.Language.getInstance().has(key); }

    // ---------- ввод ----------
    /** FIXME(26.3): по ошибке компиляции isKeyDown теперь принимает только int. */
    public static boolean keyDown(int key) { return key >= 0 && InputConstants.isKeyDown(key); }
    /** FIXME(26.3): опрос кнопок мыши через MouseHandler (боковые кнопки пока не поддержаны). */
    public static boolean mouseDown(int button) {
        var mh = mc().mouseHandler;
        return switch (button) {
            case 0 -> mh.isLeftPressed();
            case 1 -> mh.isRightPressed();
            case 2 -> mh.isMiddlePressed();
            default -> false;
        };
    }

    // ---------- камера / рендер ----------
    /** Позиция камеры: берём глаза камерной сущности (в 26.x GameRenderer.getMainCamera() убран). */
    public static net.minecraft.world.phys.Vec3 cameraPos() {
        var e = mc().getCameraEntity();
        if (e != null) return e.getEyePosition();
        return mc().player != null ? mc().player.getEyePosition() : net.minecraft.world.phys.Vec3.ZERO;
    }
    /** 3D-текст/блоки в мире на 26.3 не рисуются (feature render.world_overlays): вызовы ничего не делают. */
    public static int drawInBatch(Object font, Object... args) { return 0; }
    public static void noop(Object... args) { }

    // ---------- игрок / настройки ----------
    /** FIXME(26.3): options.hideGui в 26.3 не найден; hideGui() — предположение. */
    public static boolean hideGui() { return mc().options.hideGui(); }
    /** FIXME(26.3): LocalPlayer.swinging убран; swingTime > 0 — предположение. */
    public static boolean swinging(net.minecraft.client.player.LocalPlayer p) { return p.swingTime > 0; }

    // ---------- HUD ----------
    private static final AtomicInteger HUD_ID = new AtomicInteger();
    /** Fabric API 26.1: HudRenderCallback заменён на HudElementRegistry. */
    public static void hud(HudElement element) {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("oclclient", "hud_" + HUD_ID.incrementAndGet()), element);
    }

    // ---------- ОС ----------
    /** FIXME(26.3): Util.getPlatform().openUri/openFile убраны; своя реализация без API игры. */
    public static void openUri(URI uri) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) { Desktop.getDesktop().browse(uri); return; }
        } catch (Throwable ignored) { }
        exec(uri.toString());
    }
    public static void openFile(File file) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) { Desktop.getDesktop().open(file); return; }
        } catch (Throwable ignored) { }
        exec(file.getAbsolutePath());
    }
    private static void exec(String target) {
        try {
            String os = System.getProperty("os.name", "").toLowerCase();
            if (os.contains("win")) new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", target).start();
            else if (os.contains("mac")) new ProcessBuilder("open", target).start();
            else new ProcessBuilder("xdg-open", target).start();
        } catch (Throwable ignored) { }
    }
}
