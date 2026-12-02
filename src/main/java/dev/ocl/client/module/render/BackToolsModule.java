package dev.ocl.client.module.render;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.BackItems;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.ModelTransformationMode;
import net.minecraft.registry.tag.ItemTags;

/**
 * Инструменты и оружие из инвентаря висят у тебя за спиной (видно в виде от третьего лица).
 * По одному предмету каждого вида: меч, кирка, топор, лопата, мотыга, лук/арбалет, трезубец/булава.
 * Клиент знает инвентарь только своего игрока, поэтому на других игроках это не работает.
 */
public class BackToolsModule extends Module {
    public static BackToolsModule INSTANCE;

    private enum Kind { BOW, SWORD, PICKAXE, AXE, SHOVEL, HOE, HEAVY }

    private final ModeSetting source = add(new ModeSetting("Откуда брать", "Весь инвентарь", "Хотбар", "Весь инвентарь"));
    private final NumberSetting max = add(new NumberSetting("Макс. предметов", 3, 1, 4, 1));
    private final NumberSetting size = add(new NumberSetting("Размер (%)", 60, 30, 120, 5));
    private final BoolSetting hideHeld = add(new BoolSetting("Не рисовать предмет, который в руке", true));
    private final BoolSetting bows = add(new BoolSetting("Луки и арбалеты", true));
    private final BoolSetting swords = add(new BoolSetting("Мечи", true));
    private final BoolSetting pickaxes = add(new BoolSetting("Кирки", true));
    private final BoolSetting axes = add(new BoolSetting("Топоры", true));
    private final BoolSetting shovels = add(new BoolSetting("Лопаты", true));
    private final BoolSetting hoes = add(new BoolSetting("Мотыги", false));
    private final BoolSetting heavy = add(new BoolSetting("Трезубец и булава", true));

    private static final ItemRenderState[] POOL = new ItemRenderState[4];

    public BackToolsModule() {
        super("Инструменты на спине", "Инструменты и оружие из инвентаря висят за спиной (вид от третьего лица)", Category.RENDER);
        INSTANCE = this;
    }

    public float scale() { return (float) (size.get() / 100.0); }

    private Kind kind(ItemStack s) {
        if (s.isEmpty()) return null;
        if (bows.get() && (s.isOf(Items.BOW) || s.isOf(Items.CROSSBOW))) return Kind.BOW;
        if (swords.get() && s.isIn(ItemTags.SWORDS)) return Kind.SWORD;
        if (pickaxes.get() && s.isIn(ItemTags.PICKAXES)) return Kind.PICKAXE;
        if (axes.get() && s.isIn(ItemTags.AXES)) return Kind.AXE;
        if (shovels.get() && s.isIn(ItemTags.SHOVELS)) return Kind.SHOVEL;
        if (hoes.get() && s.isIn(ItemTags.HOES)) return Kind.HOE;
        if (heavy.get() && (s.isOf(Items.TRIDENT) || s.isOf(Items.MACE))) return Kind.HEAVY;
        return null;
    }

    /** Вызывается из PlayerEntityRendererMixin при обновлении состояния рендера игрока. */
    public static void capture(PlayerEntityRenderState state, AbstractClientPlayerEntity player) {
        if (!(((Object) state) instanceof BackItems holder)) return;
        BackToolsModule m = INSTANCE;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (m == null || !m.isEnabled() || player != mc.player || player.isSpectator() || mc.world == null) {
            holder.oclSetBack(POOL, 0, 0f);
            return;
        }

        int limit = m.max.getInt();
        int slots = m.source.is("Хотбар") ? 9 : 36;
        ItemStack[] byKind = new ItemStack[Kind.values().length];
        ItemStack held = player.getMainHandStack();
        ItemStack off = player.getOffHandStack();
        for (int i = 0; i < slots; i++) {
            ItemStack s = player.getInventory().getStack(i);
            if (m.hideHeld.get() && (s == held || s == off)) continue;
            Kind k = m.kind(s);
            if (k != null && byKind[k.ordinal()] == null) byKind[k.ordinal()] = s;
        }

        int n = 0;
        for (Kind k : Kind.values()) {
            ItemStack s = byKind[k.ordinal()];
            if (s == null) continue;
            if (n >= limit) break;
            if (POOL[n] == null) POOL[n] = new ItemRenderState();
            mc.getItemModelManager().update(POOL[n], s, ModelTransformationMode.NONE, false, mc.world, player, player.getId() + n);
            n++;
        }

        // на сколько отодвинуть предметы от спины: броня, элитры и плащ уже торчат назад
        float z = 0.17f;
        ItemStack chest = player.getEquippedStack(EquipmentSlot.CHEST);
        if (chest.isOf(Items.ELYTRA)) z += 0.09f;
        else if (!chest.isEmpty()) z += 0.04f;
        try {
            if (player.getSkinTextures().capeTexture() != null) z += 0.04f;
        } catch (Throwable ignored) {}
        holder.oclSetBack(POOL, n, z);
    }
}
