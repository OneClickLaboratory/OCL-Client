package dev.ocl.client.module.render;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ocl.client.gui.HitBoxScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.setting.Setting;
import dev.ocl.client.util.Lines;
import dev.ocl.client.util.WorldRenderContext;
import dev.ocl.client.util.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Хитбоксы существ с цветами: обычный по типу, при наведении, при ударе. */
public class HitBoxModule extends Module {
    public final BoolSetting players = add(new BoolSetting("Игроки", true));
    public final BoolSetting hostile = add(new BoolSetting("Враждебные мобы", true));
    public final BoolSetting passive = add(new BoolSetting("Мирные мобы", true));
    public final BoolSetting items = add(new BoolSetting("Предметы и опыт", false));
    public final BoolSetting other = add(new BoolSetting("Прочее (стойки, снаряды…)", false));
    public final BoolSetting self = add(new BoolSetting("Я (в 3-м лице)", false));

    public final ColorSetting cPlayer = add(new ColorSetting("Цвет: игроки", 0xFFFFFF));
    public final ColorSetting cHostile = add(new ColorSetting("Цвет: враждебные", 0xFF5050));
    public final ColorSetting cPassive = add(new ColorSetting("Цвет: мирные", 0x50FF80));
    public final ColorSetting cOther = add(new ColorSetting("Цвет: прочее", 0xFFD040));
    public final ColorSetting cHover = add(new ColorSetting("Цвет при наведении", 0x2CD8FF));
    public final ColorSetting cHit = add(new ColorSetting("Цвет при ударе", 0xFF1E1E));

    public final BoolSetting margin = add(new BoolSetting("Учитывать запас прицела", false));
    public final BoolSetting eyeLine = add(new BoolSetting("Линия взгляда", false));
    public final NumberSetting opacity = add(new NumberSetting("Непрозрачность", 1.0, 0.2, 1.0, 0.05));
    public final NumberSetting range = add(new NumberSetting("Дистанция", 48, 8, 128, 4));

    public HitBoxModule() {
        super("HitBox", "Хитбоксы существ: кнопка открывает удобное меню настроек с предпросмотром", Category.RENDER);
        // все настройки живут в окне; здесь остаётся одна кнопка (значения по-прежнему сохраняются в конфиг)
        for (Setting st : getSettings()) st.hidden = true;
        add(new ButtonSetting("Открыть настройки", () -> Mc26.setScreen(new HitBoxScreen(Mc26.screen()))));
    }

    public void resetColors() {
        cPlayer.set(0xFFFFFF);
        cHostile.set(0xFF5050);
        cPassive.set(0x50FF80);
        cOther.set(0xFFD040);
        cHover.set(0x2CD8FF);
        cHit.set(0xFF1E1E);
    }

    @Override
    public void renderWorld(WorldRenderContext c) {
        if (mc.level == null || mc.player == null) return;
        PoseStack m = WorldCompat.matrices(c);
        MultiBufferSource vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Vec3 cp = Compat.cameraPos(WorldCompat.camera(c));
        float td = Compat.tickDelta(mc);
        Entity aimed = null;
        if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.ENTITY) {
            aimed = ((EntityHitResult) mc.hitResult).getEntity();
        }
        VertexConsumer lines = vcp.getBuffer(WorldCompat.lines());
        double r2 = range.get() * range.get();
        float a = (float) opacity.get();
        int ai = Math.round(a * 255f);

        for (Entity e : mc.level.entitiesForRendering()) {
            if (e == mc.player && (!self.get() || mc.options.getCameraType().isFirstPerson())) continue;
            if (e.distanceToSqr(mc.player) > r2) continue;
            ColorSetting base = classify(e);
            if (base == null) continue;

            int rgb;
            if (e instanceof LivingEntity le && le.hurtTime > 0) rgb = cHit.get();
            else if (e == aimed) rgb = cHover.get();
            else rgb = base.get();

            Vec3 lp = e.getPosition(td);
            AABB box = e.getBoundingBox().move(lp.x - e.getX(), lp.y - e.getY(), lp.z - e.getZ());
            if (margin.get()) box = box.inflate(e.getPickRadius());
            box = box.move(-cp.x, -cp.y, -cp.z);
            WorldCompat.drawBox(m, lines, box, ((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f, a);

            if (eyeLine.get() && e instanceof LivingEntity le) {
                Vec3 eye = new Vec3(lp.x, lp.y + le.getEyeHeight(), lp.z);
                Vec3 look = le.getViewVector(td).scale(2.0);
                Lines.line(m, lines, eye.x - cp.x, eye.y - cp.y, eye.z - cp.z,
                        eye.x + look.x - cp.x, eye.y + look.y - cp.y, eye.z + look.z - cp.z, 0xFF2020, ai);
            }
        }
    }

    private ColorSetting classify(Entity e) {
        if (e instanceof Player) return players.get() ? cPlayer : null;
        if (e instanceof Enemy) return hostile.get() ? cHostile : null;
        if (e instanceof Mob) return passive.get() ? cPassive : null;
        if (e instanceof ItemEntity || e instanceof ExperienceOrb) return items.get() ? cOther : null;
        return other.get() ? cOther : null;
    }
}
