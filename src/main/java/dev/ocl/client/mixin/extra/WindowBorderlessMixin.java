package dev.ocl.client.mixin.extra;

import net.minecraft.client.util.Monitor;
import net.minecraft.client.util.MonitorTracker;
import net.minecraft.client.util.VideoMode;
import net.minecraft.client.util.Window;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.Platform;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Полноэкранный режим без рамки.
 *
 * <p>Ванильный F11 переводит монитор в выбранный видеорежим и делает окно
 * «настоящим» полноэкранным. На Windows такая поверхность обходит DWM, и
 * программы захвата экрана (ShareX, OBS и т.п.) вместо живого кадра получают
 * устаревший кадр рабочего стола — у OCL это заставка, которая была видна при
 * запуске игры.</p>
 *
 * <p>Здесь вместо этого окно остаётся обычным окном (monitor = NULL), но
 * растягивается на весь монитор и теряет рамку. Для игры
 * {@link Window#isFullscreen()} по-прежнему возвращает true, поэтому F11,
 * настройки видео и восстановление оконного размера работают как раньше,
 * а для системы и ShareX это композитируемое окно, которое захватывается
 * без чёрного экрана и старых кадров.</p>
 */
@Mixin(Window.class)
public abstract class WindowBorderlessMixin {
    @Shadow @Final private long handle;
    @Shadow @Final private MonitorTracker monitorTracker;
    @Shadow private boolean fullscreen;
    @Shadow private int x;
    @Shadow private int y;
    @Shadow private int width;
    @Shadow private int height;
    @Shadow private int windowedX;
    @Shadow private int windowedY;
    @Shadow private int windowedWidth;
    @Shadow private int windowedHeight;

    /** Активен ли сейчас безрамочный режим (окно создано без привязки к монитору). */
    @Unique private boolean ocl$borderless;

    @Inject(method = "updateWindowRegion", at = @At("HEAD"), cancellable = true)
    private void ocl$useBorderlessFullscreen(CallbackInfo ci) {
        // На других ОС ванильный полноэкранный режим не мешает захвату экрана,
        // а безрамочные окна могут конфликтовать с панелями задач/доком.
        if (Platform.get() != Platform.WINDOWS) return;

        if (!fullscreen) {
            if (ocl$borderless) {
                ocl$borderless = false;
                GLFW.glfwSetWindowAttrib(handle, GLFW.GLFW_DECORATED, GLFW.GLFW_TRUE);
            }
            // Дальше ванильный код сам вернёт сохранённые оконные координаты.
            return;
        }

        Monitor monitor = monitorTracker.getMonitor((Window) (Object) this);
        if (monitor == null) return; // нет монитора — пусть ванильный код попробует сам

        VideoMode mode = monitor.getCurrentVideoMode();
        int monitorX = monitor.getViewportX();
        int monitorY = monitor.getViewportY();
        int monitorWidth = mode.getWidth();
        int monitorHeight = mode.getHeight();

        if (!ocl$borderless) {
            // Запоминаем настоящий оконный прямоугольник: ванильный код в этот
            // момент не выполнится и сам его не сохранит.
            windowedX = x;
            windowedY = y;
            windowedWidth = width;
            windowedHeight = height;
        }

        GLFW.glfwSetWindowAttrib(handle, GLFW.GLFW_DECORATED, GLFW.GLFW_FALSE);
        GLFW.glfwSetWindowMonitor(handle, 0L, monitorX, monitorY,
                monitorWidth, monitorHeight, GLFW.GLFW_DONT_CARE);

        x = monitorX;
        y = monitorY;
        width = monitorWidth;
        height = monitorHeight;
        ocl$borderless = true;
        ci.cancel();
    }
}
