package dev.ocl.client.gui;

public final class Theme {
    private Theme() {}

    public static final int ACCENT   = 0xFF4C8DFF;
    public static final int BG       = 0xF0141418;
    public static final int SIDEBAR  = 0xF00E0E11;
    public static final int CARD     = 0xFF1D1D23;
    public static final int CARD_HI  = 0xFF26262E;
    public static final int TEXT     = 0xFFFFFFFF;
    public static final int TEXT_DIM = 0xFF8A8A94;
    public static final int OFF      = 0xFF3A3A44;
    public static final int HUD_BG   = 0xB0101014;

    // Фоны с учётом модуля «Прозрачность интерфейса». Рисовать нужно через них, а не через константы выше.
    public static int bg()      { return dev.ocl.client.module.hud.InterfaceOpacityModule.menu(BG); }
    public static int sidebar() { return dev.ocl.client.module.hud.InterfaceOpacityModule.menu(SIDEBAR); }
    public static int hudBg()   {
        // Внутри HUD-элемента стиль сам учитывает общую непрозрачность интерфейса.
        if (dev.ocl.client.module.HudStyleRuntime.current() == null) {
            return dev.ocl.client.module.hud.InterfaceOpacityModule.hud(HUD_BG);
        }
        return dev.ocl.client.module.HudStyleRuntime.applyBackground(HUD_BG);
    }
}
