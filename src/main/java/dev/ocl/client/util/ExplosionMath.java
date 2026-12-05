package dev.ocl.client.util;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

/** Расчёт урона от взрыва по формулам ванили: дистанция, видимость (exposure), броня, сопротивление, чары, сложность. */
public final class ExplosionMath {
    private ExplosionMath() {}

    /** Доля тела, открытая взрыву (0..1), как в Explosion.getExposure. */
    public static float exposure(World world, Vec3d source, Entity e) {
        Box box = e.getBoundingBox();
        double d = 1.0 / ((box.maxX - box.minX) * 2.0 + 1.0);
        double f = 1.0 / ((box.maxY - box.minY) * 2.0 + 1.0);
        double g = 1.0 / ((box.maxZ - box.minZ) * 2.0 + 1.0);
        double h = (1.0 - Math.floor(1.0 / d) * d) / 2.0;
        double k = (1.0 - Math.floor(1.0 / g) * g) / 2.0;
        if (d < 0 || f < 0 || g < 0) return 0f;
        int hit = 0, total = 0;
        for (double a = 0; a <= 1.0; a += d) {
            for (double b = 0; b <= 1.0; b += f) {
                for (double c = 0; c <= 1.0; c += g) {
                    double x = MathHelper.lerp(a, box.minX, box.maxX) + h;
                    double y = MathHelper.lerp(b, box.minY, box.maxY);
                    double z = MathHelper.lerp(c, box.minZ, box.maxZ) + k;
                    Vec3d p = new Vec3d(x, y, z);
                    if (world.raycast(new RaycastContext(p, source, RaycastContext.ShapeType.COLLIDER,
                            RaycastContext.FluidHandling.NONE, e)).getType() == HitResult.Type.MISS) hit++;
                    total++;
                }
            }
        }
        return total == 0 ? 0f : (float) hit / total;
    }

    /** Итоговый урон здоровью игрока от взрыва мощности power в точке center (в единицах здоровья, 2 = сердце). */
    public static float damage(PlayerEntity p, Vec3d center, float power) {
        float diameter = power * 2.0f;
        double dist = Math.sqrt(p.squaredDistanceTo(center)) / diameter;
        if (dist > 1.0) return 0f;
        double impact = (1.0 - dist) * exposure(Compat.world(p), center, p);
        float dmg = (int) ((impact * impact + impact) / 2.0 * 7.0 * diameter + 1.0);

        Difficulty diff = Compat.world(p).getDifficulty();
        if (diff == Difficulty.PEACEFUL) return 0f;
        if (diff == Difficulty.EASY) dmg = Math.min(dmg / 2f + 1f, dmg);
        else if (diff == Difficulty.HARD) dmg = dmg * 3f / 2f;

        // броня
        float armor = p.getArmor();
        float tough = (float) p.getAttributeValue(net.minecraft.entity.attribute.EntityAttributes.ARMOR_TOUGHNESS);
        float f = 2.0f + tough / 4.0f;
        float g = MathHelper.clamp(armor - dmg / f, armor * 0.2f, 20.0f);
        dmg *= 1.0f - g / 25.0f;

        // сопротивление
        StatusEffectInstance res = p.getStatusEffect(StatusEffects.RESISTANCE);
        if (res != null) dmg *= Math.max(0f, 1f - 0.2f * (res.getAmplifier() + 1));

        // чары: защита (1 на уровень) и защита от взрывов (2 на уровень)
        int epf = 0;
        for (EquipmentSlot s : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack st = p.getEquippedStack(s);
            epf += EnchantUtil.level(st, "protection") + 2 * EnchantUtil.level(st, "blast_protection");
        }
        dmg *= 1.0f - Math.min(20, epf) / 25.0f;
        return Math.max(0f, dmg);
    }
}
