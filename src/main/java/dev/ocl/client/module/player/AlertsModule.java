package dev.ocl.client.module.player;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Alerts;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

/** Предупреждения о ситуациях: голод, здоровье, воздух, лава, пустота, падение, крипер, игрок рядом. */
public class AlertsModule extends Module {
    private final BoolSetting hunger = add(new BoolSetting("Голод", true));
    private final NumberSetting hungerAt = add(new NumberSetting("Голод ≤", 6, 1, 19, 1));
    private final BoolSetting health = add(new BoolSetting("Низкое здоровье", true));
    private final NumberSetting healthAt = add(new NumberSetting("Здоровье ≤ (HP)", 6, 1, 19, 1));
    private final BoolSetting air = add(new BoolSetting("Кончается воздух", true));
    private final BoolSetting lava = add(new BoolSetting("Лава рядом", true));
    private final BoolSetting voidAlert = add(new BoolSetting("Пустота под ногами", true));
    private final BoolSetting fall = add(new BoolSetting("Опасное падение", true));
    private final BoolSetting creeper = add(new BoolSetting("Крипер рядом", true));
    private final BoolSetting players = add(new BoolSetting("Игрок рядом", false));
    private final NumberSetting playerRange = add(new NumberSetting("Дистанция игрока", 20, 5, 64, 1));
    private final BoolSetting sound = add(new BoolSetting("Звук", true));

    private int t;

    public AlertsModule() {
        super("Алерты", "Предупреждения о голоде, лаве, падении и др.", Category.PLAYER);
        setEnabled(true);
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.world == null || mc.player.isDead()) return;
        if (++t % 5 != 0) return;
        boolean snd = sound.get();
        boolean creative = mc.player.isCreative() || mc.player.isSpectator();

        if (hunger.get() && !creative && mc.player.getHungerManager().getFoodLevel() <= hungerAt.getInt()) {
            Alerts.raise("hunger", "Голод!", 0xFFFFAA00, snd, 20000);
        }
        if (health.get() && !creative && mc.player.getHealth() <= healthAt.get()) {
            Alerts.raise("health", "Низкое здоровье: " + (int) Math.ceil(mc.player.getHealth()), 0xFFFF5555, snd, 8000);
        }
        if (air.get() && mc.player.isSubmergedInWater() && mc.player.getAir() < mc.player.getMaxAir() * 0.3) {
            Alerts.raise("air", "Кончается воздух!", 0xFF55DDFF, snd, 5000);
        }
        if (lava.get() && !creative && nearLava()) {
            Alerts.raise("lava", "Лава рядом!", 0xFFFF7722, snd, 6000);
        }
        if (voidAlert.get() && !creative && mc.player.getY() < mc.world.getBottomY() + 6) {
            Alerts.raise("void", "Пустота!", 0xFFFF5555, snd, 4000);
        }
        if (fall.get() && !creative && !mc.player.isGliding() && mc.player.fallDistance > 10
                && !mc.player.isTouchingWater()) {
            Alerts.raise("fall", "Опасное падение!", 0xFFFF5555, snd, 3000);
        }
        if (creeper.get() && !creative) {
            Box box = mc.player.getBoundingBox().expand(6);
            if (!mc.world.getEntitiesByClass(CreeperEntity.class, box, c -> true).isEmpty()) {
                Alerts.raise("creeper", "Крипер рядом!", 0xFF55FF55, snd, 4000);
            }
        }
        if (players.get()) {
            double r = playerRange.get();
            for (PlayerEntity p : mc.world.getPlayers()) {
                if (p == mc.player || p.isSpectator()) continue;
                if (p.squaredDistanceTo(mc.player) <= r * r) {
                    Alerts.raise("player_" + p.getUuid(), "Игрок рядом: " + p.getName().getString(), 0xFFFFDD55, snd, 15000);
                    break;
                }
            }
        }
    }

    private boolean nearLava() {
        BlockPos pp = mc.player.getBlockPos();
        BlockPos.Mutable p = new BlockPos.Mutable();
        for (int dx = -2; dx <= 2; dx++)
            for (int dy = -2; dy <= 1; dy++)
                for (int dz = -2; dz <= 2; dz++) {
                    p.set(pp.getX() + dx, pp.getY() + dy, pp.getZ() + dz);
                    if (mc.world.getFluidState(p).isIn(FluidTags.LAVA)) return true;
                }
        return false;
    }
}
