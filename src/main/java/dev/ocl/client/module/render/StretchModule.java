package dev.ocl.client.module.render;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Toasts;
import org.joml.Matrix4f;

/**
 * «Растяг» — растягивание картинки по X/Y, как в CS (4:3 на широком мониторе и т.п.).
 * Матрица проекции домножается на масштаб; применяется из миксина GameRenderer.
 */
public class StretchModule extends Module {
    public static StretchModule INSTANCE;

    private final NumberSetting x = add(new NumberSetting("Растяг X", 1.0, 0.5, 2.0, 0.01));
    private final NumberSetting y = add(new NumberSetting("Растяг Y", 1.0, 0.5, 2.0, 0.01));

    public StretchModule() {
        super("Растяг", "Растягивание картинки по X/Y (шаблоны 4:3, 16:9, 16:10)", Category.RENDER);
        INSTANCE = this;
        add(new ButtonSetting("Шаблон 4:3", () -> template(4, 3)));
        add(new ButtonSetting("Шаблон 16:10", () -> template(16, 10)));
        add(new ButtonSetting("Шаблон 16:9", () -> template(16, 9)));
        add(new ButtonSetting("Сбросить", () -> { x.set(1.0); y.set(1.0); }));
    }

    /** Картинка рендерится как будто окно имеет пропорции a:b, а потом растягивается на всё окно. */
    private void template(int a, int b) {
        double win = (double) mc.getWindow().getFramebufferWidth() / Math.max(1, mc.getWindow().getFramebufferHeight());
        double target = (double) a / b;
        double sx = win / target;
        x.set(sx);
        y.set(1.0);
        Toasts.push("Растяг " + a + ":" + b + " (X=" + String.format(java.util.Locale.ROOT, "%.2f", x.get()) + ")");
        if (!isEnabled()) setEnabled(true);
    }

    /** Применить к матрице проекции (вызывается из GameRenderer.getBasicProjectionMatrix). */
    public Matrix4f modify(Matrix4f m) {
        if (!isEnabled()) return m;
        float sx = (float) x.get(), sy = (float) y.get();
        if (Math.abs(sx - 1f) < 0.001f && Math.abs(sy - 1f) < 0.001f) return m;
        return m.scale(sx, sy, 1f);
    }
}
