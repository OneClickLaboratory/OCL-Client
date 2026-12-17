package dev.ocl.client.module.hud;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.NumberSetting;

/**
 * Прозрачность интерфейса: непрозрачность фона меню/окон клиента и фона HUD-блоков.
 * Цвета берутся через Theme.bg() / Theme.sidebar() / Theme.hudBg(), которые спрашивают этот модуль.
 * Значения по умолчанию совпадают с прежним видом, так что включённый модуль ничего не меняет, пока не двинешь ползунок.
 * Кроме интерфейса клиента, настраивается и ванильный Minecraft: затемнение фона за экранами (инвентарь, меню паузы и т. д.),
 * окно инвентаря/контейнеров и кнопки с виджетами. Это делают миксины ScreenDimMixin, ClickableWidgetAlphaMixin и HandledScreenFadeMixin.
 */
public class InterfaceOpacityModule extends Module {
    public static InterfaceOpacityModule INSTANCE;

    private final NumberSetting menu = add(new NumberSetting("Непрозрачность фона меню и окон (%)", 94, 10, 100, 1));
    private final NumberSetting hud = add(new NumberSetting("Непрозрачность фона HUD (%)", 69, 0, 100, 1));

    private final NumberSetting vanillaDim = add(new NumberSetting("Minecraft: затемнение фона за экранами (%)", 100, 0, 100, 5));
    private final NumberSetting vanillaWindow = add(new NumberSetting("Minecraft: непрозрачность окна инвентаря и контейнеров (%)", 100, 10, 100, 5));
    private final NumberSetting vanillaWidgets = add(new NumberSetting("Minecraft: непрозрачность кнопок и виджетов (%)", 100, 10, 100, 5));

    public InterfaceOpacityModule() {
        super("Прозрачность интерфейса", "Насколько прозрачен фон меню, окон клиента и HUD-блоков", Category.HUD);
        INSTANCE = this;
        setEnabled(true);
    }

    private static int withAlpha(int argb, double percent) {
        int a = (int) Math.round(255 * Math.max(0, Math.min(100, percent)) / 100.0);
        return (a << 24) | (argb & 0xFFFFFF);
    }

    /** Фон меню и окон. */
    public static int menu(int argb) {
        InterfaceOpacityModule m = INSTANCE;
        return m == null || !m.isEnabled() ? argb : withAlpha(argb, m.menu.get());
    }

    /** Фон HUD-блоков. */
    public static int hud(int argb) {
        InterfaceOpacityModule m = INSTANCE;
        return m == null || !m.isEnabled() ? argb : withAlpha(argb, m.hud.get());
    }

    /** Множитель непрозрачности фона HUD (0..1), учитывается стилем каждого HUD-элемента. */
    public static float hudFactor() {
        InterfaceOpacityModule m = INSTANCE;
        if (m == null || !m.isEnabled()) return 1f;
        return (float) (Math.max(0, Math.min(100, m.hud.get())) / 100.0);
    }

    private static float factor(NumberSetting s) {
        InterfaceOpacityModule m = INSTANCE;
        return m == null || !m.isEnabled() ? 1f : (float) (s.get() / 100.0);
    }

    /** Множитель затемнения фона ванильных экранов (1 — как в игре). */
    public static float dim() { return INSTANCE == null ? 1f : factor(INSTANCE.vanillaDim); }

    /** Непрозрачность окна инвентаря / контейнеров. */
    public static float window() { return INSTANCE == null ? 1f : factor(INSTANCE.vanillaWindow); }

    /** Непрозрачность кнопок и виджетов ванильных экранов. */
    public static float widgets() { return INSTANCE == null ? 1f : factor(INSTANCE.vanillaWidgets); }
}
