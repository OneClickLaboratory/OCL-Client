package dev.ocl.client.util;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.MessageScreen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.Fog;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.session.Session;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.entity.Entity;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Слой совместимости между версиями Minecraft.
 * ЭТО ВЕРСИЯ ДЛЯ БАЗОВОЙ СБОРКИ (src/main). Для 1.21.11 файл подменяется
 * src/overlay/1.21.11/java/dev/ocl/client/util/Compat.java — сигнатуры должны совпадать.
 */
public final class Compat {
    private Compat() {}

    // ---------- 2D: матрицы GUI ----------
    public static void push(DrawContext ctx) { ctx.getMatrices().push(); }
    public static void pop(DrawContext ctx) { ctx.getMatrices().pop(); }
    public static void translate(DrawContext ctx, double x, double y, double z) { ctx.getMatrices().translate(x, y, z); }
    public static void scale(DrawContext ctx, double x, double y, double z) { ctx.getMatrices().scale((float) x, (float) y, (float) z); }

    // ---------- 2D: текстуры ----------
    public static void tex(DrawContext ctx, Identifier id, int x, int y, float u, float v, int w, int h, int tw, int th) {
        ctx.drawTexture(RenderLayer::getGuiTextured, id, x, y, u, v, w, h, tw, th);
    }
    public static void tex(DrawContext ctx, Identifier id, int x, int y, float u, float v, int w, int h, int tw, int th, int color) {
        ctx.drawTexture(RenderLayer::getGuiTextured, id, x, y, u, v, w, h, tw, th, color);
    }
    /** Вся текстура (tw×th) масштабируется в прямоугольник w×h. */
    public static void texScaled(DrawContext ctx, Identifier id, int x, int y, int w, int h, int tw, int th) {
        if (w <= 0 || h <= 0 || tw <= 0 || th <= 0) return;
        ctx.drawTexture(RenderLayer::getGuiTextured, id, x, y, 0f, 0f, w, h, tw, th, tw, th);
    }
    public static void sprite(DrawContext ctx, Identifier id, int x, int y, int w, int h, int color) {
        ctx.drawGuiTexture(RenderLayer::getGuiTextured, id, x, y, w, h, color);
    }
    public static void effectIcon(DrawContext ctx, int x, int y, net.minecraft.registry.entry.RegistryEntry<net.minecraft.entity.effect.StatusEffect> effect, int size) {
        net.minecraft.client.texture.Sprite sprite = MinecraftClient.getInstance().getStatusEffectSpriteManager().getSprite(effect);
        ctx.drawSpriteStretched(RenderLayer::getGuiTextured, sprite, x, y, size, size);
    }
    public static void crosshairTex(DrawContext ctx, boolean invert, Identifier id, int x, int y, float u, float v, int w, int h, int tw, int th, int argb) {
        if (invert) ctx.drawTexture(RenderLayer::getCrosshair, id, x, y, u, v, w, h, tw, th, argb);
        else ctx.drawTexture(RenderLayer::getGuiTextured, id, x, y, u, v, w, h, tw, th, argb);
    }
    public static void fillOverlay(DrawContext ctx, int x1, int y1, int x2, int y2, int color) {
        ctx.fill(RenderLayer.getGuiOverlay(), x1, y1, x2, y2, color);
    }

    public static NativeImageBackedTexture nativeTex(NativeImage img, boolean linear) {
        NativeImageBackedTexture t = new NativeImageBackedTexture(img);
        t.setFilter(linear, false);
        return t;
    }

    /** Инверсия мыши по вертикали (в 1.21.11 настройка называется иначе). */
    public static boolean invertY(MinecraftClient mc) {
        return mc.options.getInvertYMouse().getValue();
    }

    // ---------- Ввод ----------
    public static boolean shiftDown() { return Screen.hasShiftDown(); }
    public static boolean ctrlDown() { return Screen.hasControlDown(); }
    public static boolean keyDown(int glfwKey) {
        return net.minecraft.client.util.InputUtil.isKeyPressed(MinecraftClient.getInstance().getWindow().getHandle(), glfwKey);
    }
    public static boolean widgetClick(ClickableWidget w, double mx, double my, int button) { return w.mouseClicked(mx, my, button); }
    public static boolean widgetKey(TextFieldWidget w, int key, int scan, int mods) { return w.keyPressed(key, scan, mods); }
    public static boolean widgetChar(TextFieldWidget w, char c, int mods) { return w.charTyped(c, mods); }
    /** Скрытие символов поля (пароль): в 1.21.11 Formatter вместо RenderTextProvider. */
    public static void fieldFormatter(TextFieldWidget w, BiFunction<String, Integer, OrderedText> fn) { w.setRenderTextProvider(fn); }
    public static Style withFont(Style style, Identifier id) { return style.withFont(id); }
    public static Session makeOfflineSession(String name, UUID uuid) {
        return new Session(name, uuid, "0", Optional.empty(), Optional.empty(), Session.AccountType.LEGACY);
    }
    public static Matrix4f projectionMatrix(MinecraftClient mc) { return RenderSystem.getProjectionMatrix(); }
    public static boolean fogColor(float[] out) {
        Fog fog = RenderSystem.getShaderFog();
        if (fog == null || fog.alpha() <= 0.01f) return false;
        out[0] = fog.red(); out[1] = fog.green(); out[2] = fog.blue();
        return true;
    }

    public interface MouseClickFilter { boolean allow(Screen s, double mx, double my, int button); }
    public interface KeyPressFilter { boolean allow(Screen s, int key, int scan, int mods); }
    public static void allowMouseClick(Screen s, MouseClickFilter f) {
        ScreenMouseEvents.allowMouseClick(s).register(f::allow);
    }
    public static void allowKeyPress(Screen s, KeyPressFilter f) {
        ScreenKeyboardEvents.allowKeyPress(s).register(f::allow);
    }

    /** Перерисовать/пересоздать виджеты экрана (после изменения размеров или списка клавиш). */
    public static void reinit(Screen s, MinecraftClient mc, int w, int h) { s.init(mc, w, h); }

    // ---------- Клавиши ----------
    public static String keyId(net.minecraft.client.option.KeyBinding kb) { return kb.getTranslationKey(); }
    public static String keyCategory(net.minecraft.client.option.KeyBinding kb) { return kb.getCategory(); }
    public static net.minecraft.client.option.KeyBinding newKey(String id, int code, String category) {
        return new net.minecraft.client.option.KeyBinding(id, net.minecraft.client.util.InputUtil.Type.KEYSYM, code, category);
    }

    // ---------- Текст ----------
    public static ClickEvent runCommand(String cmd) { return new ClickEvent(ClickEvent.Action.RUN_COMMAND, cmd); }
    public static ClickEvent copyToClipboard(String v) { return new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, v); }
    public static HoverEvent showText(Text t) { return new HoverEvent(HoverEvent.Action.SHOW_TEXT, t); }
    /** Значение COPY_TO_CLIPBOARD из стиля или null. */
    public static String copyValue(Style s) {
        if (s == null || s.getClickEvent() == null) return null;
        ClickEvent ce = s.getClickEvent();
        if (ce.getAction() != ClickEvent.Action.COPY_TO_CLIPBOARD) return null;
        return ce.getValue();
    }

    // ---------- Звук ----------
    public static PositionedSoundInstance uiSound(SoundEvent ev, float pitch, float volume) {
        return PositionedSoundInstance.master(ev, pitch, volume);
    }

    // ---------- Сущности / мир ----------
    public static Vec3d pos(Entity e) { return e.getPos(); }
    public static World world(Entity e) { return e.getWorld(); }
    public static float tickDelta(MinecraftClient mc) { return mc.getRenderTickCounter().getTickDelta(false); }
    public static Vec3d cameraPos(Camera c) { return c.getPos(); }
    public static void addPrevYaw(Entity e, float d) { e.prevYaw += d; }
    public static net.minecraft.item.ItemStack armorGet(net.minecraft.entity.player.PlayerEntity p, int i) { return p.getInventory().armor.get(i); }
    public static void armorSet(net.minecraft.entity.player.PlayerEntity p, int i, net.minecraft.item.ItemStack s) { p.getInventory().armor.set(i, s); }
    public static String gameModeId(net.minecraft.world.GameMode gm) { return gm.name().toLowerCase(java.util.Locale.ROOT); }

    // ---------- Выход из мира ----------
    public static void disconnect(MinecraftClient mc, boolean singleplayer) {
        if (mc.world != null) mc.world.disconnect();
        if (singleplayer) mc.disconnect(new MessageScreen(Text.translatable("menu.savingLevel")));
        else mc.disconnect();
    }

    // ---------- Скриншот ----------
    public static void screenshot(MinecraftClient mc, Consumer<NativeImage> out) {
        out.accept(ScreenshotRecorder.takeScreenshot(mc.getFramebuffer()));
    }

    // ---------- Разное ----------
    public static void flush(DrawContext ctx) { ctx.draw(); }
    public static void addParticle(World w, net.minecraft.particle.ParticleEffect p, double x, double y, double z, double vx, double vy, double vz) {
        w.addParticle(p, x, y, z, vx, vy, vz);
    }
    public static void playSound(World w, double x, double y, double z, SoundEvent ev, net.minecraft.sound.SoundCategory cat, float vol, float pitch, boolean dist) {
        w.playSound(x, y, z, ev, cat, vol, pitch, dist);
    }
    public static boolean bedWorks(World w) { return w.getDimension().bedWorks(); }
    public static boolean anchorWorks(World w) { return w.getDimension().respawnAnchorWorks(); }
    public static boolean hasCape(net.minecraft.entity.player.PlayerEntity p) {
        return p instanceof net.minecraft.client.network.AbstractClientPlayerEntity a && a.getSkinTextures().capeTexture() != null;
    }
}
