package dev.ocl.client.util;

import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import dev.ocl.client.util.GLFW;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Слой совместимости — ВЕРСИЯ ДЛЯ 1.21.11 (подменяет src/main/.../util/Compat.java).
 * Сигнатуры публичных методов должны совпадать с базовой версией.
 */
public final class Compat {
    private Compat() {}

    // ---------- 2D: матрицы GUI (1.21.6+: Matrix3x2fStack, Z больше нет — порядок задаёт очередь отрисовки) ----------
    public static void push(GuiGraphicsExtractor ctx) { ctx.pose().pushMatrix(); }
    public static void pop(GuiGraphicsExtractor ctx) { ctx.pose().popMatrix(); }
    public static void translate(GuiGraphicsExtractor ctx, double x, double y, double z) { ctx.pose().translate((float) x, (float) y); }
    public static void scale(GuiGraphicsExtractor ctx, double x, double y, double z) { ctx.pose().scale((float) x, (float) y); }

    // ---------- 2D: текстуры (вместо Function<Identifier,RenderLayer> теперь RenderPipeline) ----------
    public static void tex(GuiGraphicsExtractor ctx, Identifier id, int x, int y, float u, float v, int w, int h, int tw, int th) {
        ctx.blit(RenderPipelines.GUI_TEXTURED, id, x, y, u, v, w, h, tw, th);
    }
    public static void tex(GuiGraphicsExtractor ctx, Identifier id, int x, int y, float u, float v, int w, int h, int tw, int th, int color) {
        ctx.blit(RenderPipelines.GUI_TEXTURED, id, x, y, u, v, w, h, tw, th, color);
    }
    public static void sprite(GuiGraphicsExtractor ctx, Identifier id, int x, int y, int w, int h, int color) {
        ctx.blitSprite(RenderPipelines.GUI_TEXTURED, id, x, y, w, h, color);
    }
    public static void crosshairTex(GuiGraphicsExtractor ctx, boolean invert, Identifier id, int x, int y, float u, float v, int w, int h, int tw, int th, int argb) {
        ctx.blit(invert ? RenderPipelines.CROSSHAIR : RenderPipelines.GUI_TEXTURED, id, x, y, u, v, w, h, tw, th, argb);
    }
    public static void fillOverlay(GuiGraphicsExtractor ctx, int x1, int y1, int x2, int y2, int color) {
        ctx.fill(x1, y1, x2, y2, color);
    }

    /** NativeImageBackedTexture(NativeImage) удалён: нужен «label». setFilter(...) тоже удалён (фильтр теперь у сэмплера). */
    public static DynamicTexture nativeTex(NativeImage img, boolean linear) {
        return new DynamicTexture(() -> "oclclient", img);
    }

    // ---------- Ввод (1.21.9+: Click / KeyInput / CharInput) ----------
    public static boolean shiftDown() { return keyDown(GLFW.GLFW_KEY_LEFT_SHIFT) || keyDown(GLFW.GLFW_KEY_RIGHT_SHIFT); }
    public static boolean ctrlDown() { return keyDown(GLFW.GLFW_KEY_LEFT_CONTROL) || keyDown(GLFW.GLFW_KEY_RIGHT_CONTROL); }
    public static boolean keyDown(int glfwKey) {
        return InputConstants.isKeyDown(glfwKey);
    }
    public static boolean widgetClick(AbstractWidget w, double mx, double my, int button) {
        return w.mouseClicked(new MouseButtonEvent(mx, my, new MouseButtonInfo(button, 0)), false);
    }
    public static boolean widgetKey(EditBox w, int key, int scan, int mods) {
        return w.keyPressed(new KeyEvent(key, scan, mods));
    }
    public static boolean widgetChar(EditBox w, char c, int mods) {
        return w.charTyped(new CharacterEvent((int) c));
    }

    public interface MouseClickFilter { boolean allow(Screen s, double mx, double my, int button); }
    public interface KeyPressFilter { boolean allow(Screen s, int key, int scan, int mods); }
    public static void allowMouseClick(Screen s, MouseClickFilter f) {
        ScreenMouseEvents.allowMouseClick(s).register((screen, click) -> f.allow(screen, click.x(), click.y(), click.button()));
    }
    public static void allowKeyPress(Screen s, KeyPressFilter f) {
        ScreenKeyboardEvents.allowKeyPress(s).register((screen, key) -> f.allow(screen, key.key(), 0, key.modifiers()));
    }

    /** В 1.21.11 Screen.init(MinecraftClient,int,int) удалён; setScreen() и так делает init — отдельный вызов не нужен. */
    public static void reinit(Screen s, Minecraft mc, int w, int h) { }

    // ---------- Клавиши (1.21.9+: KeyBinding.Category, getTranslationKey -> getId) ----------
    private static net.minecraft.client.KeyMapping.Category CAT;
    public static String keyId(net.minecraft.client.KeyMapping kb) { return kb.getName(); }
    /** Возвращает «ключ категории» в старом формате, чтобы работала логика KeyConflicts. */
    public static String keyCategory(net.minecraft.client.KeyMapping kb) {
        Identifier id = kb.getCategory().id();
        if (id.getNamespace().equals("minecraft")) return "key.categories." + id.getPath();
        if (id.getNamespace().equals("oclclient")) return "category.oclclient";
        return kb.getCategory().label().getString();
    }
    public static net.minecraft.client.KeyMapping newKey(String id, int code, String category) {
        if (CAT == null) CAT = net.minecraft.client.KeyMapping.Category.register(Identifier.fromNamespaceAndPath("oclclient", "main"));
        return new net.minecraft.client.KeyMapping(id, InputConstants.Type.KEYSYM, code, CAT);
    }

    // ---------- Текст (1.21.5+: ClickEvent/HoverEvent — sealed-интерфейсы с записями) ----------
    public static ClickEvent runCommand(String cmd) { return new ClickEvent.RunCommand(cmd); }
    public static ClickEvent copyToClipboard(String v) { return new ClickEvent.CopyToClipboard(v); }
    public static HoverEvent showText(Component t) { return new HoverEvent.ShowText(t); }
    public static String copyValue(Style s) {
        if (s == null) return null;
        return s.getClickEvent() instanceof ClickEvent.CopyToClipboard c ? c.value() : null;
    }

    // ---------- Звук ----------
    public static SimpleSoundInstance uiSound(SoundEvent ev, float pitch, float volume) {
        return SimpleSoundInstance.forUI(ev, pitch, volume);
    }

    // ---------- Сущности / мир ----------
    public static Vec3 pos(Entity e) { return e.position(); }
    public static Level world(Entity e) { return e.level(); }
    public static float tickDelta(Minecraft mc) { return mc.getDeltaTracker().getGameTimeDeltaPartialTick(false); }
    public static Vec3 cameraPos(Camera c) { return c.position(); }
    /** prevYaw в 1.21.11 переименован/убран; без него лишь пропадает коррекция интерполяции при быстром развороте. */
    public static void addPrevYaw(Entity e, float d) { }
    public static net.minecraft.world.item.ItemStack armorGet(net.minecraft.world.entity.player.Player p, int i) { return p.getInventory().getItem(36 + i); }
    public static void armorSet(net.minecraft.world.entity.player.Player p, int i, net.minecraft.world.item.ItemStack s) { p.getInventory().setItem(36 + i, s); }
    public static String gameModeId(net.minecraft.world.level.GameType gm) { return gm.name().toLowerCase(Locale.ROOT); }

    // ---------- Выход из мира ----------
    public static void disconnect(Minecraft mc, boolean singleplayer) {
        if (mc.level != null) mc.level.disconnect(Component.translatable("multiplayer.status.quitting"));
        if (singleplayer) mc.disconnectWithSavingScreen();
        else mc.disconnectWithProgressScreen();
    }

    // ---------- Скриншот (1.21.5+: асинхронный) ----------
    public static void screenshot(Minecraft mc, Consumer<NativeImage> out) {
        Screenshot.takeScreenshot(mc.getMainRenderTarget(), out);
    }

    // ---------- Разное ----------
    /** DrawContext.draw() убран: GUI теперь собирается в дерево и рисуется целиком в конце кадра. */
    public static void flush(GuiGraphicsExtractor ctx) { }
    public static void addParticle(Level w, net.minecraft.core.particles.ParticleOptions p, double x, double y, double z, double vx, double vy, double vz) {
        w.addParticle(p, x, y, z, vx, vy, vz);
    }
    public static void playSound(Level w, double x, double y, double z, SoundEvent ev, net.minecraft.sounds.SoundSource cat, float vol, float pitch, boolean dist) {
        w.playLocalSound(x, y, z, ev, cat, vol, pitch, dist);
    }
    /** DimensionType.bedWorks()/respawnAnchorWorks() убраны (environment attributes) — приближение по измерению. */
    public static boolean bedWorks(Level w) { return w.dimension() == Level.OVERWORLD; }
    public static boolean anchorWorks(Level w) { return w.dimension() == Level.NETHER; }
    /** Модель скина/плаща изменилась (PlayerSkin) — на 1.21.11 считаем, что плаща нет. */
    public static boolean hasCape(net.minecraft.world.entity.player.Player p) { return false; }
}
