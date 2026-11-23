package dev.ocl.client.module;

import dev.ocl.client.module.hud.CoordinatesHud;
import dev.ocl.client.module.hud.FpsPingHud;
import dev.ocl.client.module.hud.WatermarkHud;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public final class ModuleManager {
    private static final List<Module> MODULES = new ArrayList<>();

    private ModuleManager() {}

    public static void init() {
        register(new WatermarkHud());
        register(new FpsPingHud());
        register(new CoordinatesHud());
        // Следующие этапы: визуал (атмосфера мира, China Hat), PvP-инфо, выживание, оптимизация.
    }

    public static void register(Module m) { MODULES.add(m); }
    public static List<Module> all() { return MODULES; }

    public static List<Module> byCategory(Category c) {
        return MODULES.stream().filter(m -> m.category == c).collect(Collectors.toList());
    }

    public static void tick() {
        for (Module m : MODULES) if (m.isEnabled()) m.onTick();
    }

    public static void renderHud(DrawContext ctx) {
        for (Module m : MODULES) {
            if (m.isEnabled() && m instanceof HudModule h) h.render(ctx);
        }
    }
}
