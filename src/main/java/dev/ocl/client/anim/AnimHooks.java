package dev.ocl.client.anim;

import dev.ocl.client.gui.ClickGuiScreen;
import dev.ocl.client.ui.UiHostScreen;
import dev.ocl.client.util.Compat;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import net.minecraft.util.math.RotationAxis;

/**
 * Точки, где значения каналов движка попадают на экран: рука от первого лица (из HeldItemRendererMixin),
 * окна игры (события экрана Fabric), вспышка поверх экрана. Камеру и поле зрения читают миксины прямо из AnimEngine.
 * Всё только на клиенте.
 */
public final class AnimHooks {
    private AnimHooks() {}

    private static boolean installed;
    private static boolean handPushed;
    private static Screen pushedFor;
    private static Screen lastScreen;

    /** Подписка на открытие и закрытие окон (один раз, при первом включении модуля). */
    public static void install() {
        if (installed) return;
        installed = true;
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> onScreenInit(screen));
    }

    // ------------------------------------------------------------------ окна

    private static String kind(Screen s) {
        if (s instanceof dev.ocl.client.gui.AnimEditorScreen) return "anim_editor";
        if (s instanceof InventoryScreen) return "inventory";
        if (s instanceof HandledScreen<?>) return "container";
        if (s instanceof GameMenuScreen) return "pause";
        if (s instanceof ChatScreen) return "chat";
        if (s instanceof ClickGuiScreen || s instanceof UiHostScreen) return "client_menu";
        return "other";
    }

    private static String describe(Screen s) {
        String title = "";
        try { title = s.getTitle().getString(); } catch (Throwable ignored) {}
        return kind(s) + " | " + title;
    }

    private static void onScreenInit(Screen screen) {
        if (!AnimEngine.isRunning()) return;
        ScreenEvents.beforeRender(screen).register((s, ctx, mx, my, delta) -> screenBegin(s, ctx));
        ScreenEvents.afterRender(screen).register((s, ctx, mx, my, delta) -> screenEnd(s, ctx));
        ScreenEvents.remove(screen).register(s -> onScreenRemoved(s));
        if (screen == lastScreen) return;          // перерасчёт окна (смена размера) — не новое открытие
        lastScreen = screen;
        if (screen instanceof dev.ocl.client.gui.AnimEditorScreen) return;   // редактор не должен запускать анимации окон
        String ctx = describe(screen);
        switch (kind(screen)) {
            case "inventory": AnimEngine.fire("inv_open", 1, ctx); break;
            case "container": AnimEngine.fire("container_open", 1, ctx); break;
            case "pause": AnimEngine.fire("pause_open", 1, ctx); break;
            case "chat": AnimEngine.fire("chat_open", 1, ctx); break;
            case "client_menu": AnimEngine.fire("client_menu_open", 1, ctx); break;
            default: break;
        }
        AnimEngine.fire("gui_open", 1, ctx);
    }

    private static void onScreenRemoved(Screen s) {
        if (s != lastScreen) return;
        lastScreen = null;
        if (AnimEngine.isRunning()) AnimEngine.fire("gui_close", 1, describe(s));
    }

    private static void screenBegin(Screen s, DrawContext ctx) {
        pushedFor = null;
        if (!AnimEngine.anyActive() || s instanceof dev.ocl.client.gui.AnimEditorScreen) return;
        float sx = AnimEngine.screenX(), sy = AnimEngine.screenY(), sc = AnimEngine.screenScale();
        if (Math.abs(sx) < 0.01f && Math.abs(sy) < 0.01f && Math.abs(sc - 1f) < 0.0005f) return;
        float cx = s.width / 2f, cy = s.height / 2f;
        Compat.push(ctx);
        Compat.translate(ctx, cx + sx, cy + sy, 0);
        Compat.scale(ctx, sc, sc, 1);
        Compat.translate(ctx, -cx, -cy, 0);
        pushedFor = s;
    }

    private static void screenEnd(Screen s, DrawContext ctx) {
        if (pushedFor == s) {
            Compat.pop(ctx);
            pushedFor = null;
        }
        drawFlash(ctx, s.width, s.height);
    }

    /** Вспышка цветом поверх всего экрана (в игре — из renderHud модуля, в окнах — после отрисовки окна). */
    public static void drawFlash(DrawContext ctx, int w, int h) {
        int c = AnimEngine.flashArgb();
        if (c != 0) Compat.fillOverlay(ctx, 0, 0, w, h, c);
    }

    // ------------------------------------------------------------------ рука от первого лица

    /** Из HeldItemRendererMixin: до отрисовки предмета (после ViewModel и осмотра). */
    public static void handBegin(Hand hand, AbstractClientPlayerEntity player, ItemStack item, MatrixStack m) {
        handPushed = false;
        if (!AnimEngine.anyActive()) return;
        String p = hand == Hand.MAIN_HAND ? "hand" : "off";
        double x = AnimEngine.value(p + ".x"), y = AnimEngine.value(p + ".y"), z = AnimEngine.value(p + ".z");
        double rx = AnimEngine.value(p + ".rx"), ry = AnimEngine.value(p + ".ry"), rz = AnimEngine.value(p + ".rz");
        double s = AnimEngine.value(p + ".s");
        double sx = AnimEngine.value(p + ".sx"), sy = AnimEngine.value(p + ".sy"), sz = AnimEngine.value(p + ".sz");
        double cx = AnimEngine.value(p + ".px"), cy = AnimEngine.value(p + ".py"), cz = AnimEngine.value(p + ".pz");
        if (x == 0 && y == 0 && z == 0 && rx == 0 && ry == 0 && rz == 0 && s == 0 && sx == 0 && sy == 0 && sz == 0) return;

        boolean right = (hand == Hand.MAIN_HAND) == (player.getMainArm() == Arm.RIGHT);
        float side = right ? 1f : -1f;
        // примерно там, где рука держит предмет: вокруг этой точки вращаем; канал «центр вращения» сдвигает её
        float px = 0.56f * side + (float) (cx * 0.01 * side), py = -0.45f + (float) (cy * 0.01), pz = -0.75f - (float) (cz * 0.01);

        m.push();
        handPushed = true;
        m.translate((float) (x * 0.01), (float) (y * 0.01), (float) (-z * 0.01));
        m.translate(px, py, pz);
        if (rx != 0) m.multiply(RotationAxis.POSITIVE_X.rotationDegrees((float) rx));
        if (ry != 0) m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees((float) ry));
        if (rz != 0) m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees((float) rz));
        if (s != 0 || sx != 0 || sy != 0 || sz != 0) {
            float k = (float) Math.max(0.05, 1 + s / 100.0);
            m.scale(k * (float) Math.max(0.05, 1 + sx / 100.0), k * (float) Math.max(0.05, 1 + sy / 100.0), k * (float) Math.max(0.05, 1 + sz / 100.0));
        }
        m.translate(-px, -py, -pz);
    }

    /** Из HeldItemRendererMixin: после отрисовки (до конца осмотра и ViewModel). */
    public static void handEnd(MatrixStack m) {
        if (handPushed) {
            m.pop();
            handPushed = false;
        }
    }
}
