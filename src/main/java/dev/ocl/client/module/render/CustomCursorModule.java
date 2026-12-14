package dev.ocl.client.module.render;

import dev.ocl.client.gui.maker.MakerScreen;
import dev.ocl.client.maker.CursorDef;
import dev.ocl.client.maker.CursorEngine;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;

/**
 * Свой курсор мыши вместо системного. Готовые формы рисуются кодом, «Maker» берёт
 * активный проект из вкладки Maker → Курсоры. Курсор ставится системным (GLFW),
 * поэтому точка клика совпадает с картинкой.
 */
public class CustomCursorModule extends Module {
    public static CustomCursorModule INSTANCE;
    private static final String SYSTEM = "Системный";
    private static final String MAKER = "Maker";

    private final ModeSetting style = add(new ModeSetting("Курсор", SYSTEM,
            SYSTEM, "Стрелка", "Крест", "Точка", "Кольцо", "Прицел", MAKER));
    private final NumberSetting size = add(new NumberSetting("Размер", 1, 1, 4, 1));
    private final ButtonSetting open = add(new ButtonSetting("Открыть Maker (курсоры)", this::openMaker));
    private final ButtonSetting refresh = add(new ButtonSetting("Обновить рисунок", CursorEngine::reload));

    public CustomCursorModule() {
        super("Курсор", "Свой курсор мыши: готовые варианты или рисунок из Maker с настраиваемой точкой клика", Category.RENDER);
        INSTANCE = this;
        ClientTickEvents.END_CLIENT_TICK.register(client -> CursorEngine.tick());
    }

    @Override public void onEnable() { CursorEngine.reload(); }
    @Override public void onDisable() { CursorEngine.reload(); }

    /** Курсор, который нужно поставить сейчас; null — обычный системный. */
    public CursorDef cursorDef() {
        if (!isEnabled() || style.is(SYSTEM)) return null;
        if (style.is(MAKER)) {
            CursorDef d = CursorEngine.activeDef();
            return d == null ? null : d;
        }
        String id = switch (style.get()) {
            case "Стрелка" -> "arrow";
            case "Крест" -> "cross";
            case "Точка" -> "dot";
            case "Кольцо" -> "ring";
            case "Прицел" -> "target";
            default -> null;
        };
        return id == null ? null : CursorDef.preset(id);
    }

    /** Ключ состояния: по нему движок понимает, что курсор надо пересобрать. */
    public String cursorKey() {
        return (isEnabled() ? "1" : "0") + "|" + style.get() + "|" + size.getInt() + "|"
                + CursorEngine.activeName() + "|" + CursorEngine.revision();
    }

    public int scaleFactor() { return size.getInt(); }

    /** Включить курсор из Maker (вызывается со страницы проектов и из редактора). */
    public static void useMaker() {
        CustomCursorModule c = INSTANCE;
        if (c == null) return;
        c.style.set(MAKER);
        if (!c.isEnabled()) c.setEnabled(true);
        else CursorEngine.reload();
    }

    /** Вернуть обычный системный курсор. */
    public static void useSystem() {
        CustomCursorModule c = INSTANCE;
        if (c == null) return;
        c.style.set(SYSTEM);
        CursorEngine.reload();
    }

    private void openMaker() {
        MinecraftClient mc = MinecraftClient.getInstance();
        String active = CursorEngine.activeName();
        mc.setScreen(new MakerScreen(mc.currentScreen, MakerScreen.Mode.CURSOR, active.isEmpty() ? null : active));
    }
}
