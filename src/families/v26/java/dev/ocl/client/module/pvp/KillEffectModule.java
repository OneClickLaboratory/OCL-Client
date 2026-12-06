package dev.ocl.client.module.pvp;

import dev.ocl.client.util.Compat;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.CombatTracker;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.Set;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;

/** Эффект после убийства цели: молния, души, тотем, фейерверк, сердца, кровь, спираль. Только визуально, у тебя на экране. */
public class KillEffectModule extends Module {
    private static final String[] EFFECTS = {"Молния", "Души", "Тотем", "Фейерверк", "Сердца", "Кровь", "Спираль"};

    private static final class Spiral {
        double x, y, z, h; int age;
    }

    private final ModeSetting effect = add(new ModeSetting("Эффект", "Молния", "Молния", "Души", "Тотем", "Фейерверк", "Сердца", "Кровь", "Спираль", "Случайный"));
    private final BoolSetting onlyPlayers = add(new BoolSetting("Только игроки", false));
    private final BoolSetting sound = add(new BoolSetting("Звук", true));
    private final NumberSetting amount = add(new NumberSetting("Количество частиц (×)", 1.0, 0.5, 3.0, 0.5));

    private final Set<Integer> done = new HashSet<>();
    private final List<Spiral> spirals = new ArrayList<>();
    private final Random rnd = new Random();
    private Object lastWorld;

    public KillEffectModule() {
        super("KillEffect", "Эффект при убийстве цели", Category.PVP);
    }

    @Override public void onDisable() { done.clear(); spirals.clear(); }

    @Override
    public void onTick() {
        if (mc.level == null || mc.player == null) return;
        if (lastWorld != mc.level) { lastWorld = mc.level; done.clear(); spirals.clear(); }
        if (done.size() > 64) done.clear();

        LivingEntity t = CombatTracker.target;
        if (t != null && t != mc.player && System.currentTimeMillis() - CombatTracker.targetTime < 8000) {
            boolean dead = t.isDeadOrDying() || t.getHealth() <= 0f || t.deathTime > 0;
            if (dead && (!onlyPlayers.get() || t instanceof Player) && done.add(t.getId())) {
                trigger(t);
            }
        }

        for (Iterator<Spiral> it = spirals.iterator(); it.hasNext(); ) {
            Spiral s = it.next();
            double a = s.age * 0.55;
            double prog = s.age / 32.0;
            double r = 0.9 * (1.0 - prog * 0.5);
            for (int arm = 0; arm < 2; arm++) {
                double ang = a + arm * Math.PI;
                Compat.addParticle(mc.level, ParticleTypes.END_ROD, s.x + Math.cos(ang) * r, s.y + prog * (s.h + 0.8), s.z + Math.sin(ang) * r, 0, 0.01, 0);
            }
            if (++s.age > 32) it.remove();
        }
    }

    private void trigger(LivingEntity e) {
        String name = effect.get();
        if (name.equals("Случайный")) name = EFFECTS[rnd.nextInt(EFFECTS.length)];
        double x = e.getX(), y = e.getY(), z = e.getZ(), h = Math.max(0.5, e.getBbHeight());
        int n = Math.max(4, (int) Math.round(18 * amount.get()));
        try {
            switch (name) {
                case "Молния" -> {
                    LightningBolt l = EntityType.LIGHTNING_BOLT.create(mc.level, EntitySpawnReason.EVENT);
                    if (l != null) {
                        l.snapTo(x, y, z);
                        l.setVisualOnly(true);
                        mc.level.addEntity(l);
                    }
                }
                case "Души" -> burst(ParticleTypes.SOUL, x, y, z, h, n * 2, 0.02, 0.09, true);
                case "Тотем" -> burst(ParticleTypes.TOTEM_OF_UNDYING, x, y, z, h, n * 3, 0.35, 0.2, false);
                case "Фейерверк" -> burst(ParticleTypes.FIREWORK, x, y, z, h, n * 3, 0.3, 0.15, false);
                case "Сердца" -> burst(ParticleTypes.HEART, x, y, z, h, Math.max(5, n / 2), 0.02, 0.05, true);
                case "Кровь" -> burst(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState()),
                        x, y, z, h, n * 3, 0.25, 0.1, false);
                case "Спираль" -> {
                    Spiral s = new Spiral();
                    s.x = x; s.y = y; s.z = z; s.h = h;
                    spirals.add(s);
                }
                default -> {}
            }
            if (sound.get() && !name.equals("Молния")) {
                Compat.playSound(mc.level, x, y, z, SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.2f, false);
            }
        } catch (Throwable t) {
            t.printStackTrace();
        }
    }

    private void burst(ParticleOptions p, double x, double y, double z, double h, int n, double spread, double up, boolean rise) {
        for (int i = 0; i < n; i++) {
            double vx = (rnd.nextDouble() - 0.5) * spread * 2;
            double vz = (rnd.nextDouble() - 0.5) * spread * 2;
            double vy = rise ? up * (0.5 + rnd.nextDouble()) : (rnd.nextDouble() - 0.2) * up * 2;
            Compat.addParticle(mc.level, p, x + (rnd.nextDouble() - 0.5) * 0.6, y + rnd.nextDouble() * h, z + (rnd.nextDouble() - 0.5) * 0.6, vx, vy, vz);
        }
    }
}
