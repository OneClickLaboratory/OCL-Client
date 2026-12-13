package dev.ocl.client.util;

import dev.ocl.client.module.misc.StreamerModeModule;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.MessageIndicator;
import net.minecraft.text.OrderedText;
import org.joml.Matrix3x2f;

import java.util.function.Consumer;

/**
 * Гауссово размытие чата (1.21.11). Чат рисуется не один раз, а сеткой 5x5 копий: каждая сдвинута на доли пикселя
 * и имеет прозрачность по весу гауссова ядра. Сумма таких копий — это свёртка текста с гауссианом, то есть настоящий
 * гауссов блюр самих букв, а не замена символов. Фон и значки рисуются только один раз, без наложения.
 */
public final class ChatBlur {
    private ChatBlur() {}

    private static boolean busy;

    private static final int R = 2;            // сетка (2R+1) x (2R+1)
    private static final double SIGMA = 1.0;   // в шагах сетки; шаг в пикселях задаёт настройка «Сила размытия»
    private static final double GAIN = 0.55;   // общая яркость размытого текста

    /** @return true, если чат уже нарисован размытым и оригинальный render надо пропустить. */
    public static boolean render(ChatHud.Backend real, Consumer<ChatHud.Backend> draw) {
        if (busy || !StreamerModeModule.gaussActive()) return false;
        busy = true;
        try {
            float step = StreamerModeModule.gaussSpread();
            // центр первым: именно он рисует фон
            draw.accept(new Pass(real, 0f, 0f, alpha(0, 0), true));
            for (int iy = -R; iy <= R; iy++) {
                for (int ix = -R; ix <= R; ix++) {
                    if (ix == 0 && iy == 0) continue;
                    float a = alpha(ix, iy);
                    if (a < 0.03f) continue;
                    draw.accept(new Pass(real, ix * step, iy * step, a, false));
                }
            }
        } finally {
            busy = false;
        }
        return true;
    }

    private static float alpha(int ix, int iy) {
        double w = Math.exp(-(ix * ix + iy * iy) / (2.0 * SIGMA * SIGMA));
        return (float) Math.min(1.0, w * GAIN);
    }

    /** Один проход: сдвиг + прозрачность текста; фон, значки и индикаторы — только в первом проходе. */
    private static final class Pass implements ChatHud.Backend {
        private final ChatHud.Backend d;
        private final float dx, dy, a;
        private final boolean first;

        Pass(ChatHud.Backend d, float dx, float dy, float a, boolean first) {
            this.d = d; this.dx = dx; this.dy = dy; this.a = a; this.first = first;
        }

        @Override
        public boolean text(int y, float opacity, OrderedText line) {
            return d.text(y, opacity * a, line);
        }

        @Override
        public void indicator(int x1, int y1, int x2, int y2, float opacity, MessageIndicator indicator) {
            if (first) d.indicator(x1, y1, x2, y2, opacity, indicator);
        }

        @Override
        public void fill(int x1, int y1, int x2, int y2, int color) {
            if (first) d.fill(x1, y1, x2, y2, color);
        }

        @Override
        public void indicatorIcon(int x, int y, boolean hovered, MessageIndicator indicator, MessageIndicator.Icon icon) {
            if (first) d.indicatorIcon(x, y, hovered, indicator, icon);
        }

        @Override
        public void updatePose(Consumer<Matrix3x2f> pose) {
            d.updatePose(m -> { pose.accept(m); m.translate(dx, dy); });
        }
    }
}
