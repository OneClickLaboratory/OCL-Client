package dev.ocl.client.module.render;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.DynLight;
import dev.ocl.client.util.GlowConsumer;
import dev.ocl.client.util.Wrapped;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Предмет-источник света (факел, фонарь, светокамень, лава...) в ТВОЕЙ руке от первого лица светится так, будто ты его
 * поставил: модель рисуется с подсветкой, равной силе света блока (у факела 14). Без пульсации.
 * Работает через провайдер буферов в HeldItemGlintMixin (тот же приём, что у блеска зачарований).
 * Подсвечивается только модель в руке (и рука вместе с ней), мир вокруг не освещается.
 */
public class GlowItemsModule extends Module {
    public static GlowItemsModule INSTANCE;

    private final BoolSetting around = add(new BoolSetting("Освещать всё вокруг (как поставленный факел)", true));
    private final BoolSetting model = add(new BoolSetting("Подсвечивать модель в руке", true));
    private final NumberSetting minSource = add(new NumberSetting("Мин. свет источника (уровень)", 7, 1, 15, 1));
    private final BoolSetting extra = add(new BoolSetting("Не-блоки: лава, огненный шар, светящаяся пыль и т.п.", true));

    private static final Map<Item, Integer> CACHE = new IdentityHashMap<>();
    private static Map<Item, Integer> extras;

    /** Уровень света предмета в руке, пока он рисуется (0 — не светится). */
    private static int heldLevel;

    public GlowItemsModule() {
        super("Свечение источников света",
                "Факел, фонарь и другие источники света в руке освещают всё вокруг, как будто ты их поставил (только у тебя)",
                Category.RENDER);
        INSTANCE = this;
    }

    private static Map<Item, Integer> extras() {
        if (extras == null) {
            Map<Item, Integer> m = new HashMap<>();
            m.put(Items.LAVA_BUCKET, 15);
            m.put(Items.BLAZE_ROD, 12);
            m.put(Items.BLAZE_POWDER, 10);
            m.put(Items.GLOWSTONE_DUST, 12);
            m.put(Items.GLOW_BERRIES, 8);
            m.put(Items.NETHER_STAR, 12);
            m.put(Items.FIRE_CHARGE, 10);
            m.put(Items.MAGMA_CREAM, 8);
            m.put(Items.GLOW_INK_SAC, 7);
            extras = m;
        }
        return extras;
    }

    /** Базовая сила света предмета (0 — не светит). Используется и меню Game engine → Light. */
    public static int luminance(Item item) {
        Integer c = CACHE.get(item);
        if (c == null) {
            int v = 0;
            try {
                if (item instanceof BlockItem bi) v = bi.getBlock().getDefaultState().getLuminance();
            } catch (Throwable ignored) {}
            if (v == 0) v = extras().getOrDefault(item, 0);
            c = v;
            CACHE.put(item, c);
        }
        return c;
    }

    /** Сила света предмета с учётом настроек (0 — не светит). */
    private int levelOf(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        Item it = stack.getItem();
        int lum = luminance(it);
        if (!dev.ocl.client.util.LightConfig.enabled(it)) return 0;
        if (lum <= 0 || lum < minSource.getInt()) return 0;
        if (!(it instanceof BlockItem) && !extra.get()) return 0;
        return lum;
    }

    /** Свет вокруг игрока и в мире (рука, инвентарь, выброшенные предметы, рамки) делает LightRuntime по настройкам Game engine → Light. */
    @Override
    public void onTick() {
        if (mc.player == null) return;
        if (around.get()) dev.ocl.client.util.LightRuntime.tick(mc);
        else dev.ocl.client.util.LightRuntime.clear();
    }

    @Override
    public void renderHud(net.minecraft.client.gui.DrawContext ctx) {
        dev.ocl.client.util.LightRuntime.renderHud(ctx);
    }

    @Override
    public void renderWorld(net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext c) {
        dev.ocl.client.util.ColoredLight.render(c);
    }

    @Override
    public void onDisable() {
        dev.ocl.client.util.LightRuntime.clear();
        heldLevel = 0;
    }

    // ---- вызывается из HeldItemGlintMixin ----

    public static void heldBegin(ItemStack stack) {
        GlowItemsModule m = INSTANCE;
        heldLevel = 0;
        if (m == null || !m.isEnabled() || !m.model.get()) return;
        heldLevel = m.levelOf(stack);
    }

    public static void heldEnd() { heldLevel = 0; }

    private static final class Held implements VertexConsumerProvider, Wrapped {
        private final VertexConsumerProvider inner;
        Held(VertexConsumerProvider inner) { this.inner = inner; }
        @Override public VertexConsumerProvider inner() { return inner; }
        @Override public VertexConsumer getBuffer(RenderLayer layer) {
            VertexConsumer vc = inner.getBuffer(layer);
            int lvl = heldLevel;
            return lvl > 0 ? new GlowConsumer(vc, 1f, false, lvl) : vc;
        }
    }

    public static VertexConsumerProvider wrapHeld(VertexConsumerProvider p) {
        GlowItemsModule m = INSTANCE;
        if (m == null || !m.isEnabled() || p == null || p instanceof Held) return p;
        return new Held(p);
    }
}
