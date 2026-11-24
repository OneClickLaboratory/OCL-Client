package dev.ocl.client.module;

import dev.ocl.client.module.hud.ArmorHud;
import dev.ocl.client.module.hud.CoordinatesHud;
import dev.ocl.client.module.hud.CpsHud;
import dev.ocl.client.module.hud.FpsPingHud;
import dev.ocl.client.module.hud.HealthBar;
import dev.ocl.client.module.hud.ItemCounterHud;
import dev.ocl.client.module.hud.PotionHud;
import dev.ocl.client.module.hud.WatermarkHud;
import dev.ocl.client.module.render.FreeLookModule;
import dev.ocl.client.module.render.NoRenderModule;
import dev.ocl.client.module.render.ViewModelModule;
import dev.ocl.client.module.render.WorldEnvModule;
import dev.ocl.client.module.util.BindsModule;
import dev.ocl.client.module.util.MusicModule;
import dev.ocl.client.module.util.WaypointsModule;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import dev.ocl.client.module.render.ZoomModule;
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
        register(new CpsHud());
        register(new ArmorHud());
        register(new ItemCounterHud());
        register(new PotionHud());
        register(new ViewModelModule());
        register(new ZoomModule());
        register(new WorldEnvModule());
        register(new NoRenderModule());
        register(new FreeLookModule());
        register(new WaypointsModule());
        register(new MusicModule());
        register(new BindsModule());
        register(new HealthBar());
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

    public static void frame() {
        for (Module m : MODULES) if (m.isEnabled()) m.onFrame();
    }

    public static void renderWorld(WorldRenderContext ctx) {
        for (Module m : MODULES) if (m.isEnabled()) m.renderWorld(ctx);
    }

    public static void renderHud(DrawContext ctx) {
        for (Module m : MODULES) {
            if (!m.isEnabled()) continue;
            if (m.isMovable()) {
                ctx.getMatrices().push();
                ctx.getMatrices().translate((float) m.hudOffX(), (float) m.hudOffY(), 0f);
                m.renderHud(ctx);
                ctx.getMatrices().pop();
            } else {
                m.renderHud(ctx);
            }
        }
    }
}
