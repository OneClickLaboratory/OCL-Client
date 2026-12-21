package dev.ocl.client.module;

import dev.ocl.client.util.Compat;

import dev.ocl.client.module.hud.ArmorHud;
import dev.ocl.client.module.pvp.PotionHelperModule;
import dev.ocl.client.module.hud.InterfaceOpacityModule;
import dev.ocl.client.module.render.ArmorVisibilityModule;
import dev.ocl.client.module.render.ArmorColorModule;
import dev.ocl.client.module.render.BackToolsModule;
import dev.ocl.client.module.render.ChatBubblesModule;
import dev.ocl.client.module.render.SkyShaderModule;
import dev.ocl.client.module.render.FakeTrimModule;
import dev.ocl.client.module.render.EmissiveOresModule;
import dev.ocl.client.module.render.GlowItemsModule;
import dev.ocl.client.module.render.PulseTrimsModule;
import dev.ocl.client.module.render.EnchantGlintModule;
import dev.ocl.client.module.misc.ActionSoundsModule;
import dev.ocl.client.module.misc.AnimationsModule;
import dev.ocl.client.module.misc.EnchantInfoHud;
import dev.ocl.client.module.misc.KeySoundsModule;
import dev.ocl.client.module.misc.SoundMixerModule;
import dev.ocl.client.module.hud.CoordinatesHud;
import dev.ocl.client.module.hud.ConsumablesHud;
import dev.ocl.client.module.hud.CpsHud;
import dev.ocl.client.module.hud.FpsPingHud;
import dev.ocl.client.module.hud.HealthPointHud;
import dev.ocl.client.module.hud.ItemCounterHud;
import dev.ocl.client.module.hud.PotionHud;
import dev.ocl.client.module.hud.WatermarkHud;
import dev.ocl.client.module.misc.AssetEditorModule;
import dev.ocl.client.module.misc.AutoSethomeModule;
import dev.ocl.client.module.misc.AutoLoginModule;
import dev.ocl.client.module.misc.AutoCaptchaModule;
import dev.ocl.client.module.misc.QuickReportModule;
import dev.ocl.client.module.pvp.TrapAlertModule;
import dev.ocl.client.module.pvp.HitShiftModule;
import dev.ocl.client.module.pvp.PvpSafeModule;
import dev.ocl.client.module.render.OptimizationModule;
import dev.ocl.client.module.misc.AutoSortModule;
import dev.ocl.client.module.misc.CreativeHelperModule;
import dev.ocl.client.module.misc.EnchantHelperModule;
import dev.ocl.client.module.misc.DiscordRpcModule;
import dev.ocl.client.module.player.AutoRefillModule;
import dev.ocl.client.module.player.AutoToolsModule;
import dev.ocl.client.module.player.DropGuardModule;
import dev.ocl.client.module.player.JunkDropModule;
import dev.ocl.client.module.misc.BinderModule;
import dev.ocl.client.module.misc.SwapArrowModule;
import dev.ocl.client.module.misc.ItemScrollerModule;
import dev.ocl.client.module.misc.MenuSoundsModule;
import dev.ocl.client.module.misc.ReplayModModule;
import dev.ocl.client.module.misc.MultiInstanceModule;
import dev.ocl.client.module.player.AppleSkinModule;
import dev.ocl.client.module.movement.QuickTurnModule;
import dev.ocl.client.module.movement.SnapTapModule;
import dev.ocl.client.module.pvp.AppleAlertModule;
import dev.ocl.client.module.pvp.AppleCounterModule;
import dev.ocl.client.module.pvp.ArmorForecastHud;
import dev.ocl.client.module.pvp.ExplosionPredictorModule;
import dev.ocl.client.module.pvp.ServerGhostModule;
import dev.ocl.client.module.pvp.ShieldStatusHud;
import dev.ocl.client.module.pvp.TntTimerModule;
import dev.ocl.client.module.redstone.RedstoneInspectorModule;
import dev.ocl.client.module.render.ArmorDamageModule;
import dev.ocl.client.module.render.CustomFovModule;
import dev.ocl.client.module.render.FrameSyncModule;
import dev.ocl.client.module.render.MotionBlurModule;
import dev.ocl.client.module.misc.ChatToolsModule;
import dev.ocl.client.module.misc.ChatCorrectorModule;
import dev.ocl.client.module.misc.ChestSearchModule;
import dev.ocl.client.module.misc.ContainerPreviewModule;
import dev.ocl.client.module.misc.NotesModule;
import dev.ocl.client.module.misc.QuickSettingsModule;
import dev.ocl.client.module.misc.StreamerModeModule;
import dev.ocl.client.module.movement.AutoSprintModule;
import dev.ocl.client.module.movement.KeepSneakModule;
import dev.ocl.client.module.movement.WindHopModule;
import dev.ocl.client.module.player.AlertsModule;
import dev.ocl.client.module.player.AutoClickerModule;
import dev.ocl.client.module.pvp.KillEffectModule;
import dev.ocl.client.module.pvp.PearlHelperModule;
import dev.ocl.client.module.render.ColorFilterModule;
import dev.ocl.client.module.render.HitBoxModule;
import dev.ocl.client.module.render.FtHelperModule;
import dev.ocl.client.module.render.HitColorModule;
import dev.ocl.client.module.render.HitRadiusModule;
import dev.ocl.client.module.render.RpToolsModule;
import dev.ocl.client.module.render.StretchModule;
import dev.ocl.client.module.player.PickupLogHud;
import dev.ocl.client.module.player.SpeedHud;
import dev.ocl.client.module.player.ToolDurabilityModule;
import dev.ocl.client.module.pvp.ArmorWarningModule;
import dev.ocl.client.module.pvp.ComboReachHud;
import dev.ocl.client.module.pvp.CooldownsHud;
import dev.ocl.client.module.pvp.DamageNumbersModule;
import dev.ocl.client.module.pvp.HealthBarModule;
import dev.ocl.client.module.pvp.TargetHud;
import dev.ocl.client.module.pvp.TotemPopsHud;
import dev.ocl.client.module.render.CrosshairModule;
import dev.ocl.client.module.render.CustomCursorModule;
import dev.ocl.client.module.render.FullbrightModule;
import dev.ocl.client.module.render.LightLevelModule;
import dev.ocl.client.module.render.FreeLookModule;
import dev.ocl.client.module.render.NoRenderModule;
import dev.ocl.client.module.render.ViewModelModule;
import dev.ocl.client.module.render.WorldEnvModule;
import dev.ocl.client.module.util.MusicModule;
import dev.ocl.client.module.util.WaypointsModule;
import dev.ocl.client.module.player.FriendsModule;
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
        register(new HealthPointHud());
        register(new CoordinatesHud());
        register(new CpsHud());
        register(new ArmorHud());
        register(new ItemCounterHud());
        register(new ConsumablesHud());
        register(new PotionHud());
        register(new ViewModelModule());
        register(new ZoomModule());
        register(new WorldEnvModule());
        register(new NoRenderModule());
        register(new FreeLookModule());
        register(new WaypointsModule());
        register(new FriendsModule());
        register(new MusicModule());
        // PvP
        register(new TargetHud());
        register(new HealthBarModule());
        register(new ComboReachHud());
        register(new TotemPopsHud());
        register(new CooldownsHud());
        register(new ArmorWarningModule());
        register(new DamageNumbersModule());
        register(new KillEffectModule());
        register(new PearlHelperModule());
        // Визуал
        register(new CrosshairModule());
        register(new CustomCursorModule());
        register(new LightLevelModule());
        register(new FullbrightModule());
        register(new HitBoxModule());
        register(new HitRadiusModule());
        register(new HitColorModule());
        register(new RpToolsModule());
        register(new ColorFilterModule());
        register(new StretchModule());
        // Игрок / движение
        register(new ToolDurabilityModule());
        register(new AlertsModule());
        register(new SpeedHud());
        register(new AutoSprintModule());
        register(new KeepSneakModule());
        register(new WindHopModule());
        register(new AutoClickerModule());
        register(new PickupLogHud());
        // Утилиты
        register(new ContainerPreviewModule());
        register(new ChestSearchModule());
        register(new ChatToolsModule());
        register(new ChatCorrectorModule());
        register(new StreamerModeModule());
        register(new NotesModule());
        register(new QuickSettingsModule());
        register(new BinderModule());
        register(new SwapArrowModule());
        register(new ItemScrollerModule());
        register(new AssetEditorModule());
        // Редстоун
        register(new RedstoneInspectorModule());
        // Новые
        register(new MotionBlurModule());
        register(new CustomFovModule());
        register(new ArmorDamageModule());
        register(new ArmorVisibilityModule());
        register(new ArmorColorModule());
        register(new PotionHelperModule());
        register(new InterfaceOpacityModule());
        register(new ShieldStatusHud());
        register(new TntTimerModule());
        register(new AppleAlertModule());
        register(new AppleCounterModule());
        register(new SnapTapModule());
        register(new QuickTurnModule());
        register(new ExplosionPredictorModule());
        register(new ArmorForecastHud());
        register(new ServerGhostModule());
        register(new ReplayModModule());
        register(new MultiInstanceModule());
        register(new AppleSkinModule());
        register(new MenuSoundsModule());
        register(new SoundMixerModule());
        register(new ActionSoundsModule());
        register(new AnimationsModule());
        register(new KeySoundsModule());
        register(new EnchantGlintModule());
        register(new PulseTrimsModule());
        register(new GlowItemsModule());
        register(new BackToolsModule());
        register(new ChatBubblesModule());
        register(new EmissiveOresModule());
        register(new SkyShaderModule());
        register(new FakeTrimModule());
        register(new EnchantInfoHud());
        register(new DropGuardModule());
        register(new dev.ocl.client.module.player.DropAmountModule());
        register(new JunkDropModule());
        register(new AutoSortModule());
        register(new EnchantHelperModule());
        register(new CreativeHelperModule());
        register(new DiscordRpcModule());
        register(new OptimizationModule());
        register(new FrameSyncModule());
        register(new dev.ocl.client.module.render.AutoPerformanceModule());
        register(new HitShiftModule());
        register(new PvpSafeModule());
        register(new AutoSethomeModule());
        register(new AutoLoginModule());
        register(new AutoCaptchaModule());
        register(new QuickReportModule());
        register(new TrapAlertModule());
        register(new FtHelperModule());
        register(new dev.ocl.client.module.misc.MultiHotbarModule());
        register(new dev.ocl.client.module.misc.HotbarDragModule());
        register(new dev.ocl.client.module.misc.FastXpModule());
        register(new dev.ocl.client.module.player.FastPlaceModule());
        register(new AutoRefillModule());
        register(new AutoToolsModule());
        register(new dev.ocl.client.module.misc.DeathSorterModule());
        register(new dev.ocl.client.module.misc.HighlighterModule());
    }

    public static void register(Module m) { MODULES.add(m); }

    public static void unregister(Module m) { MODULES.remove(m); }


    /** Модуль по классу или null. */
    public static <T extends Module> T get(Class<T> type) {
        for (Module m : MODULES) if (type.isInstance(m)) return type.cast(m);
        return null;
    }
    public static List<Module> all() { return MODULES; }

    public static List<Module> byCategory(Category c) {
        return MODULES.stream().filter(m -> m.category == c).collect(Collectors.toList());
    }

    public static void preTick() {
        for (Module m : MODULES) if (m.isEnabled()) m.onPreTick();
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

    // ---- предпросмотр элемента в редакторе HUD (временно переносится вправо по центру) ----
    private static Module hudPreviewModule;
    private static int hudPreviewX, hudPreviewY;

    public static void setHudPreview(Module m, int x, int y) {
        hudPreviewModule = m;
        hudPreviewX = x;
        hudPreviewY = y;
    }

    public static void clearHudPreview(Module m) {
        if (m == null || hudPreviewModule == m) hudPreviewModule = null;
    }

    public static int[] hudPreviewOrigin(Module m) {
        return m != null && m == hudPreviewModule ? new int[]{hudPreviewX, hudPreviewY} : null;
    }

    public static void renderHud(DrawContext ctx) {
        for (Module m : MODULES) {
            if (!m.isEnabled()) continue;
            if (m.isMovable()) {
                // Элемент, открытый в настройках, рисуется отдельно поверх экрана редактора
                // (см. renderHudPreview), иначе он попадает под затемнение интерфейса.
                if (hudPreviewOrigin(m) != null) continue;
                renderMovable(ctx, m);
            } else {
                m.renderHud(ctx);
            }
        }
    }

    /** Рисует все включённые перемещаемые HUD-элементы поверх затемнения редактора (без предпросмотра). */
    public static void renderEditorHud(DrawContext ctx) {
        for (Module m : MODULES) {
            if (!m.isEnabled() || !m.isMovable()) continue;
            if (hudPreviewOrigin(m) != null) continue;
            renderMovable(ctx, m);
        }
    }

    private static void renderMovable(DrawContext ctx, Module m) {
        Compat.push(ctx);
        HudStyleRuntime.push(m);
        try {
            float scale = m.hudScaleFactor();
            int[] b = m.hudBounds();
            int offX = m.hudOffX(), offY = m.hudOffY();
            if (scale != 1f && b != null) {
                Compat.translate(ctx, offX + b[0] * (1f - scale), offY + b[1] * (1f - scale), 0f);
                Compat.scale(ctx, scale, scale, 1.0);
            } else {
                Compat.translate(ctx, offX, offY, 0f);
            }
            m.renderHud(ctx);
        } finally {
            HudStyleRuntime.pop();
            Compat.pop(ctx);
        }
    }

    /** Рисует предпросмотр HUD-элемента в редакторе: поверх затемнения и с отдельным масштабом. */
    public static void renderHudPreview(DrawContext ctx, Module m, int x, int y, float extraScale) {
        if (m == null || !m.isEnabled()) return;
        Compat.push(ctx);
        HudStyleRuntime.push(m);
        try {
            int[] b = m.hudBounds();
            if (b == null) return;
            float scale = m.hudScaleFactor() * extraScale;
            Compat.translate(ctx, x - b[0] * scale, y - b[1] * scale, 0f);
            if (scale != 1f) Compat.scale(ctx, scale, scale, 1.0);
            m.renderHud(ctx);
        } finally {
            HudStyleRuntime.pop();
            Compat.pop(ctx);
        }
    }
}
