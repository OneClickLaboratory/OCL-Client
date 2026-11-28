package dev.ocl.client.module.hud;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.NumberSetting;

/**
 * Прозрачность интерфейса: непрозрачность фона меню/окон клиента и фона HUD-блоков.
 * Цвета берутся через Theme.bg() / Theme.sidebar() / Theme.hudBg(), которые спрашивают этот модуль.
 * Значения по умолчанию совпадают с прежним видом, так что включённый модуль ничего не меняет, пока не двинешь ползунок.
 */
public class InterfaceOpacityModule extends Module {
    public static InterfaceOpacityModule INSTANCE;

    private final NumberSetting menu = add(new NumberSetting("Непрозрачность фона меню и окон (%)", 94, 10, 100, 1));
    private final NumberSetting hud = add(new NumberSetting("Непрозрачность фона HUD (%)", 69, 0, 100, 1));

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
}
