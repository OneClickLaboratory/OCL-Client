package dev.ocl.client.module.render;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Hud;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

/** Свой прицел вместо ванильного. */
public class CrosshairModule extends Module {
    public static CrosshairModule INSTANCE;

    private final ModeSetting style = add(new ModeSetting("Стиль", "Крест", "Крест", "Крест с точкой", "Точка", "Квадрат", "Maker"));
    private final ModeSetting colorMode = add(new ModeSetting("Цвет", "Белый", "Белый", "Красный", "Зелёный", "Голубой", "Акцент", "Радуга"));
    private final NumberSetting size = add(new NumberSetting("Размер", 5, 1, 20, 1));
    private final NumberSetting gap = add(new NumberSetting("Зазор", 3, 0, 15, 1));
    private final NumberSetting thick = add(new NumberSetting("Толщина", 1, 1, 4, 1));
    private final BoolSetting outline = add(new BoolSetting("Обводка", true));
    private final BoolSetting onTarget = add(new BoolSetting("Красный на цели", true));

    public CrosshairModule() {
        super("Прицел", "Настраиваемый прицел", Category.RENDER);
        INSTANCE = this;
    }

    /** Нужно ли скрыть ванильный прицел (вызывается из миксина). */
    public static boolean hidesVanilla() {
        CrosshairModule c = INSTANCE;
        return c != null && c.isEnabled();
    }

    /** Для движка Maker: включена ли функция «Красный на цели». */
    public static boolean targetEnabled() {
        CrosshairModule c = INSTANCE;
        return c != null && c.onTarget.get();
    }

    /** Для движка Maker: цвет, которым «Красный на цели» красит прицел. */
    public static int targetColor() { return 0xFFFF4040; }

    /** Для движка Maker: цвет из настройки «Цвет» (без учёта цели). */
    public static int baseColor() {
        CrosshairModule c = INSTANCE;
        return c == null ? 0xFFFFFFFF : c.baseColorImpl();
    }

    /** Включает модуль и переключает стиль на прицел из Maker. */
    public static void useMaker() {
        CrosshairModule c = INSTANCE;
        if (c == null) return;
        c.style.set("Maker");
        if (!c.isEnabled()) c.setEnabled(true);
    }

    private int color() {
        if (onTarget.get() && mc.crosshairPickEntity != null) return 0xFFFF4040;
        return baseColorImpl();
    }

    private int baseColorImpl() {
        return switch (colorMode.get()) {
            case "Красный" -> 0xFFFF4040;
            case "Зелёный" -> 0xFF55FF55;
            case "Голубой" -> 0xFF55DDFF;
            case "Акцент" -> 0xFF4C8DFF;
            case "Радуга" -> 0xFF000000 | Mth.hsvToRgb((System.currentTimeMillis() % 4000) / 4000f, 0.8f, 1f);
            default -> 0xFFFFFFFF;
        };
    }

    private void rect(GuiGraphicsExtractor ctx, int x1, int y1, int x2, int y2, int c) {
        if (outline.get()) ctx.fill(x1 - 1, y1 - 1, x2 + 1, y2 + 1, 0xFF000000);
        ctx.fill(x1, y1, x2, y2, c);
    }

    @Override
    public void renderHud(GuiGraphicsExtractor ctx) {
        if (mc.player == null || Mc26.screen() != null) return;
        if (!mc.options.getCameraType().isFirstPerson()) return;
        if (style.get().equals("Maker") && dev.ocl.client.maker.CrosshairEngine.drawActive(ctx, Hud.sw(), Hud.sh())) return;
        int cx = Hud.sw() / 2, cy = Hud.sh() / 2;
        int c = color(), s = size.getInt(), g = gap.getInt(), t = thick.getInt();
        int h1 = t / 2, h2 = t - h1;
        String st = style.get();
        if (st.equals("Точка") || st.equals("Крест с точкой")) rect(ctx, cx - h1, cy - h1, cx + h2, cy + h2, c);
        if (st.equals("Крест") || st.equals("Крест с точкой")) {
            rect(ctx, cx - h1, cy - g - s, cx + h2, cy - g, c);
            rect(ctx, cx - h1, cy + g, cx + h2, cy + g + s, c);
            rect(ctx, cx - g - s, cy - h1, cx - g, cy + h2, c);
            rect(ctx, cx + g, cy - h1, cx + g + s, cy + h2, c);
        }
        if (st.equals("Квадрат")) {
            int r = g + s;
            rect(ctx, cx - r, cy - r, cx + r, cy - r + t, c);
            rect(ctx, cx - r, cy + r - t, cx + r, cy + r, c);
            rect(ctx, cx - r, cy - r + t, cx - r + t, cy + r - t, c);
            rect(ctx, cx + r - t, cy - r + t, cx + r, cy + r - t, c);
        }
    }
}
