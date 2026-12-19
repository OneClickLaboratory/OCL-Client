package dev.ocl.client.util;

import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.CharInput;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.input.MouseInput;
import net.minecraft.client.render.Camera;
import net.minecraft.client.session.Session;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.entity.Entity;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;
import net.minecraft.text.StyleSpriteSource;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * Слой совместимости — ВЕРСИЯ ДЛЯ 1.21.11 (подменяет src/main/.../util/Compat.java).
 * Сигнатуры публичных методов должны совпадать с базовой версией.
 */
public final class Compat {
    private Compat() {}

    // ---------- 2D: матрицы GUI (1.21.6+: Matrix3x2fStack, Z больше нет — порядок задаёт очередь отрисовки) ----------
    public static void push(DrawContext ctx) { ctx.getMatrices().pushMatrix(); }
    public static void pop(DrawContext ctx) { ctx.getMatrices().popMatrix(); }
    public static void translate(DrawContext ctx, double x, double y, double z) { ctx.getMatrices().translate((float) x, (float) y); }
    public static void scale(DrawContext ctx, double x, double y, double z) { ctx.getMatrices().scale((float) x, (float) y); }

    // ---------- 2D: текстуры (вместо Function<Identifier,RenderLayer> теперь RenderPipeline) ----------
    public static void tex(DrawContext ctx, Identifier id, int x, int y, float u, float v, int w, int h, int tw, int th) {
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, id, x, y, u, v, w, h, tw, th);
    }
    public static void tex(DrawContext ctx, Identifier id, int x, int y, float u, float v, int w, int h, int tw, int th, int color) {
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, id, x, y, u, v, w, h, tw, th, color);
    }
    /** Вся текстура (tw×th) масштабируется в прямоугольник w×h. */
    public static void texScaled(DrawContext ctx, Identifier id, int x, int y, int w, int h, int tw, int th) {
        if (w <= 0 || h <= 0 || tw <= 0 || th <= 0) return;
        ctx.drawTexture(RenderPipelines.GUI_TEXTURED, id, x, y, 0f, 0f, w, h, tw, th, tw, th);
    }
    public static void sprite(DrawContext ctx, Identifier id, int x, int y, int w, int h, int color) {
        ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, id, x, y, w, h, color);
    }
    public static void effectIcon(DrawContext ctx, int x, int y, net.minecraft.registry.entry.RegistryEntry<net.minecraft.entity.effect.StatusEffect> effect, int size) {
        Identifier id = net.minecraft.client.gui.hud.InGameHud.getEffectTexture(effect);
        ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, id, x, y, size, size);
    }
    public static void crosshairTex(DrawContext ctx, boolean invert, Identifier id, int x, int y, float u, float v, int w, int h, int tw, int th, int argb) {
        ctx.drawTexture(invert ? RenderPipelines.CROSSHAIR : RenderPipelines.GUI_TEXTURED, id, x, y, u, v, w, h, tw, th, argb);
    }
    public static void fillOverlay(DrawContext ctx, int x1, int y1, int x2, int y2, int color) {
        ctx.fill(x1, y1, x2, y2, color);
    }

    /** NativeImageBackedTexture(NativeImage) удалён: нужен «label». setFilter(...) тоже удалён (фильтр теперь у сэмплера). */
    public static NativeImageBackedTexture nativeTex(NativeImage img, boolean linear) {
        return new NativeImageBackedTexture(() -> "oclclient", img);
    }

    /** Инверсия мыши по вертикали (в 1.21.11 настройка называется иначе). */
    public static boolean invertY(MinecraftClient mc) {
        return mc.options.getInvertMouseY().getValue();
    }

    // ---------- Ввод (1.21.9+: Click / KeyInput / CharInput) ----------
    public static boolean shiftDown() { return keyDown(GLFW.GLFW_KEY_LEFT_SHIFT) || keyDown(GLFW.GLFW_KEY_RIGHT_SHIFT); }
    public static boolean ctrlDown() { return keyDown(GLFW.GLFW_KEY_LEFT_CONTROL) || keyDown(GLFW.GLFW_KEY_RIGHT_CONTROL); }
    public static boolean keyDown(int glfwKey) {
        return InputUtil.isKeyPressed(MinecraftClient.getInstance().getWindow(), glfwKey);
    }
    public static boolean widgetClick(ClickableWidget w, double mx, double my, int button) {
        return w.mouseClicked(new Click(mx, my, new MouseInput(button, 0)), false);
    }
    public static boolean widgetKey(TextFieldWidget w, int key, int scan, int mods) {
        return w.keyPressed(new KeyInput(key, scan, mods));
    }
    public static boolean widgetChar(TextFieldWidget w, char c, int mods) {
        return w.charTyped(new CharInput(c, mods));
    }
    /** Скрытие символов поля (пароль): в 1.21.11 Formatter вместо RenderTextProvider. */
    public static void fieldFormatter(TextFieldWidget w, BiFunction<String, Integer, OrderedText> fn) {
        w.addFormatter((s, i) -> fn.apply(s, i));
    }
    public static Style withFont(Style style, Identifier id) { return style.withFont(new StyleSpriteSource.Font(id)); }
    public static Session makeOfflineSession(String name, UUID uuid) {
        return new Session(name, uuid, "0", Optional.empty(), Optional.empty());
    }
    public static Matrix4f projectionMatrix(MinecraftClient mc) {
        return mc.gameRenderer.getBasicProjectionMatrix(mc.options.getFov().getValue());
    }
    /** В 1.21.11 туман рисуется через GPU-буфер, готового цвета в RenderSystem больше нет. */
    public static boolean fogColor(float[] out) { return false; }

    public interface MouseClickFilter { boolean allow(Screen s, double mx, double my, int button); }
    public interface KeyPressFilter { boolean allow(Screen s, int key, int scan, int mods); }
    public static void allowMouseClick(Screen s, MouseClickFilter f) {
        ScreenMouseEvents.allowMouseClick(s).register((screen, click) -> f.allow(screen, click.x(), click.y(), click.button()));
    }
    public static void allowKeyPress(Screen s, KeyPressFilter f) {
        ScreenKeyboardEvents.allowKeyPress(s).register((screen, key) -> f.allow(screen, key.key(), key.scancode(), key.modifiers()));
    }

    /** В 1.21.11 Screen.init(MinecraftClient,int,int) удалён; setScreen() и так делает init — отдельный вызов не нужен. */
    public static void reinit(Screen s, MinecraftClient mc, int w, int h) { }

    // ---------- Клавиши (1.21.9+: KeyBinding.Category, getTranslationKey -> getId) ----------
    private static net.minecraft.client.option.KeyBinding.Category CAT;
    public static String keyId(net.minecraft.client.option.KeyBinding kb) { return kb.getId(); }
    /** Возвращает «ключ категории» в старом формате, чтобы работала логика KeyConflicts. */
    public static String keyCategory(net.minecraft.client.option.KeyBinding kb) {
        Identifier id = kb.getCategory().id();
        if (id.getNamespace().equals("minecraft")) return "key.categories." + id.getPath();
        if (id.getNamespace().equals("oclclient")) return "category.oclclient";
        return kb.getCategory().getLabel().getString();
    }
    public static net.minecraft.client.option.KeyBinding newKey(String id, int code, String category) {
        if (CAT == null) CAT = net.minecraft.client.option.KeyBinding.Category.create(Identifier.of("oclclient", "main"));
        return new net.minecraft.client.option.KeyBinding(id, InputUtil.Type.KEYSYM, code, CAT);
    }

    // ---------- Текст (1.21.5+: ClickEvent/HoverEvent — sealed-интерфейсы с записями) ----------
    public static ClickEvent runCommand(String cmd) { return new ClickEvent.RunCommand(cmd); }
    public static ClickEvent copyToClipboard(String v) { return new ClickEvent.CopyToClipboard(v); }
    public static HoverEvent showText(Text t) { return new HoverEvent.ShowText(t); }
    public static String copyValue(Style s) {
        if (s == null) return null;
        return s.getClickEvent() instanceof ClickEvent.CopyToClipboard c ? c.value() : null;
    }

    // ---------- Звук ----------
    public static PositionedSoundInstance uiSound(SoundEvent ev, float pitch, float volume) {
        return PositionedSoundInstance.ui(ev, pitch, volume);
    }

    // ---------- Сущности / мир ----------
    public static Vec3d pos(Entity e) { return e.getEntityPos(); }
    public static World world(Entity e) { return e.getEntityWorld(); }
    public static float tickDelta(MinecraftClient mc) { return mc.getRenderTickCounter().getTickProgress(false); }
    public static Vec3d cameraPos(Camera c) { return c.getCameraPos(); }
    /** prevYaw в 1.21.11 переименован/убран; без него лишь пропадает коррекция интерполяции при быстром развороте. */
    public static void addPrevYaw(Entity e, float d) { }
    public static net.minecraft.item.ItemStack armorGet(net.minecraft.entity.player.PlayerEntity p, int i) { return p.getInventory().getStack(36 + i); }
    public static void armorSet(net.minecraft.entity.player.PlayerEntity p, int i, net.minecraft.item.ItemStack s) { p.getInventory().setStack(36 + i, s); }
    public static String gameModeId(net.minecraft.world.GameMode gm) { return gm.name().toLowerCase(Locale.ROOT); }

    // ---------- Выход из мира ----------
    public static void disconnect(MinecraftClient mc, boolean singleplayer) {
        if (mc.world != null) mc.world.disconnect(Text.translatable("multiplayer.status.quitting"));
        if (singleplayer) mc.disconnectWithSavingScreen();
        else mc.disconnectWithProgressScreen();
    }

    // ---------- Скриншот (1.21.5+: асинхронный) ----------
    public static void screenshot(MinecraftClient mc, Consumer<NativeImage> out) {
        ScreenshotRecorder.takeScreenshot(mc.getFramebuffer(), out);
    }

    // ---------- Разное ----------
    /** DrawContext.draw() убран: GUI теперь собирается в дерево и рисуется целиком в конце кадра. */
    public static void flush(DrawContext ctx) { }
    public static void addParticle(World w, net.minecraft.particle.ParticleEffect p, double x, double y, double z, double vx, double vy, double vz) {
        w.addParticleClient(p, x, y, z, vx, vy, vz);
    }
    public static void playSound(World w, double x, double y, double z, SoundEvent ev, net.minecraft.sound.SoundCategory cat, float vol, float pitch, boolean dist) {
        w.playSoundClient(x, y, z, ev, cat, vol, pitch, dist);
    }
    /** DimensionType.bedWorks()/respawnAnchorWorks() убраны (environment attributes) — приближение по измерению. */
    public static boolean bedWorks(World w) { return w.getRegistryKey() == World.OVERWORLD; }
    public static boolean anchorWorks(World w) { return w.getRegistryKey() == World.NETHER; }
    /** Модель скина/плаща изменилась (PlayerSkin) — на 1.21.11 считаем, что плаща нет. */
    public static boolean hasCape(net.minecraft.entity.player.PlayerEntity p) { return false; }
}
