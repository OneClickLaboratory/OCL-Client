package dev.ocl.client.module;

import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.Locale;

/**
 * Применяет выбранный в редакторе HUD стиль (шрифт, начертание, цвет, тень, регистр, прозрачность, фон)
 * во время отрисовки конкретного HUD-элемента.
 */
public final class HudStyleRuntime {
    private static final ThreadLocal<Module> CURRENT = new ThreadLocal<>();

    private HudStyleRuntime() {}

    public static void push(Module m) { CURRENT.set(m); }
    public static void pop() { CURRENT.remove(); }
    public static Module current() { return CURRENT.get(); }

    /** Реальные шрифты из ресурсов клиента и ванильного Minecraft. */
    public static Identifier fontId(String mode) {
        if (mode == null) return null;
        return switch (mode) {
            case "Inter" -> Identifier.of("oclclient", "inter");
            case "Roboto" -> Identifier.of("oclclient", "roboto");
            case "Unicode" -> Identifier.of("minecraft", "uniform");
            case "Галактический" -> Identifier.of("minecraft", "alt");
            case "Иллигеральт" -> Identifier.of("minecraft", "illageralt");
            default -> null;
        };
    }

    public static Text styleText(Text text, Module m) {
        if (text == null) return null;
        boolean customColor = m.hudTextColorEnabled();
        boolean upper = m.hudUppercase();
        Text out;
        if (customColor) {
            // Свой цвет текста должен перекрывать и цвета отдельных частей Text,
            // поэтому склеиваем строку и сбрасываем цветовой стиль.
            String s = upper ? text.getString().toUpperCase(Locale.ROOT) : text.getString();
            out = Text.literal(s);
        } else if (upper) {
            out = Text.literal(text.getString().toUpperCase(Locale.ROOT)).setStyle(text.getStyle());
        } else {
            out = text;
        }
        Identifier font = fontId(m.hudFontMode());
        boolean bold = m.hudBold();
        boolean italic = m.hudItalic();
        boolean underline = m.hudUnderline();
        if (font != null || bold || italic || underline) {
            final Identifier f = font;
            out = out.copy().styled(style -> {
                if (f != null) style = style.withFont(f);
                if (bold) style = style.withBold(true);
                if (italic) style = style.withItalic(true);
                if (underline) style = style.withUnderline(true);
                return style;
            });
        }
        return out;
    }

    public static int applyColor(int original, Module m) {
        int alpha = (original >>> 24) & 0xFF;
        int rgb = m.hudTextColorEnabled() ? m.hudTextColorRgb() : (original & 0xFFFFFF);
        int pct = m.hudTextOpacityPercent();
        if (pct < 100) alpha = Math.round(alpha * (pct / 100f));
        alpha = Math.max(0, Math.min(255, alpha));
        return (alpha << 24) | (rgb & 0xFFFFFF);
    }

    public static boolean applyShadow(boolean original, Module m) {
        String mode = m.hudTextShadowMode();
        if ("Включена".equals(mode)) return true;
        if ("Выключена".equals(mode)) return false;
        return original;
    }

    /** Подменяет цвет/прозрачность фона HUD-элемента (вызывается из Theme.hudBg()). */
    public static int applyBackground(int base) {
        Module m = current();
        if (m == null) return base;
        String mode = m.hudBgMode();
        if ("Без фона".equals(mode)) return 0;
        int pct = Math.max(0, Math.min(100, m.hudBgOpacityPercent()));
        if ("Свой цвет".equals(mode)) {
            int alpha = Math.round(255 * pct / 100f);
            return (alpha << 24) | (m.hudBgColorRgb() & 0xFFFFFF);
        }
        // «Как в модуле»: при 100% не меняем исходный цвет, иначе пропорционально гасим альфу
        if (pct < 100) {
            int alpha = Math.round(((base >>> 24) & 0xFF) * (pct / 100f));
            return (alpha << 24) | (base & 0xFFFFFF);
        }
        return base;
    }

    public static boolean accentBarEnabled(Module m) {
        return m != null && m.hudAccentBarEnabled();
    }
}
