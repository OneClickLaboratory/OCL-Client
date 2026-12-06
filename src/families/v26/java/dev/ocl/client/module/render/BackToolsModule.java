package dev.ocl.client.module.render;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.BackItems;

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

    private static final ItemStackRenderState[] POOL = new ItemStackRenderState[4];

    public BackToolsModule() {
        super("Инструменты на спине", "Инструменты и оружие из инвентаря висят за спиной (вид от третьего лица)", Category.RENDER);
        INSTANCE = this;
    }

    public float scale() { return (float) (size.get() / 100.0); }

    private Kind kind(ItemStack s) {
        if (s.isEmpty()) return null;
        if (bows.get() && (s.is(Items.BOW) || s.is(Items.CROSSBOW))) return Kind.BOW;
        if (swords.get() && s.is(ItemTags.SWORDS)) return Kind.SWORD;
        if (pickaxes.get() && s.is(ItemTags.PICKAXES)) return Kind.PICKAXE;
        if (axes.get() && s.is(ItemTags.AXES)) return Kind.AXE;
        if (shovels.get() && s.is(ItemTags.SHOVELS)) return Kind.SHOVEL;
        if (hoes.get() && s.is(ItemTags.HOES)) return Kind.HOE;
        if (heavy.get() && (s.is(Items.TRIDENT) || s.is(Items.MACE))) return Kind.HEAVY;
        return null;
    }

    /** Вызывается из PlayerEntityRendererMixin при обновлении состояния рендера игрока. */
    public static void capture(AvatarRenderState state, AbstractClientPlayer player) {
        if (!(((Object) state) instanceof BackItems holder)) return;
        BackToolsModule m = INSTANCE;
        Minecraft mc = Minecraft.getInstance();
        if (m == null || !m.isEnabled() || player != mc.player || player.isSpectator() || mc.level == null) {
            holder.oclSetBack(POOL, 0, 0f);
            return;
        }

        int limit = m.max.getInt();
        int slots = m.source.is("Хотбар") ? 9 : 36;
        ItemStack[] byKind = new ItemStack[Kind.values().length];
        ItemStack held = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        for (int i = 0; i < slots; i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (m.hideHeld.get() && (s == held || s == off)) continue;
            Kind k = m.kind(s);
            if (k != null && byKind[k.ordinal()] == null) byKind[k.ordinal()] = s;
        }

        int n = 0;
        for (Kind k : Kind.values()) {
            ItemStack s = byKind[k.ordinal()];
            if (s == null) continue;
            if (n >= limit) break;
            if (POOL[n] == null) POOL[n] = new ItemStackRenderState();
            WorldCompat.updateItem(mc, POOL[n], s, player, player.getId() + n);
            n++;
        }

        // на сколько отодвинуть предметы от спины: броня, элитры и плащ уже торчат назад
        float z = 0.17f;
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (chest.is(Items.ELYTRA)) z += 0.09f;
        else if (!chest.isEmpty()) z += 0.04f;
        try {
            if (Compat.hasCape(player)) z += 0.04f;
        } catch (Throwable ignored) {}
        holder.oclSetBack(POOL, n, z);
    }
}
