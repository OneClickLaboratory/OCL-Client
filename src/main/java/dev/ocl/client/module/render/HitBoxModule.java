package dev.ocl.client.module.render;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;

import dev.ocl.client.gui.HitBoxScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.setting.Setting;
import dev.ocl.client.util.Lines;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexRendering;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ExperienceOrbEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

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
        add(new ButtonSetting("Открыть настройки", () -> mc.setScreen(new HitBoxScreen(mc.currentScreen))));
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
        if (mc.world == null || mc.player == null) return;
        MatrixStack m = WorldCompat.matrices(c);
        VertexConsumerProvider vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Vec3d cp = Compat.cameraPos(WorldCompat.camera(c));
        float td = Compat.tickDelta(mc);
        Entity aimed = null;
        if (mc.crosshairTarget != null && mc.crosshairTarget.getType() == HitResult.Type.ENTITY) {
            aimed = ((EntityHitResult) mc.crosshairTarget).getEntity();
        }
        VertexConsumer lines = vcp.getBuffer(WorldCompat.lines());
        double r2 = range.get() * range.get();
        float a = (float) opacity.get();
        int ai = Math.round(a * 255f);

        for (Entity e : mc.world.getEntities()) {
            if (e == mc.player && (!self.get() || mc.options.getPerspective().isFirstPerson())) continue;
            if (e.squaredDistanceTo(mc.player) > r2) continue;
            ColorSetting base = classify(e);
            if (base == null) continue;

            int rgb;
            if (e instanceof LivingEntity le && le.hurtTime > 0) rgb = cHit.get();
            else if (e == aimed) rgb = cHover.get();
            else rgb = base.get();

            Vec3d lp = e.getLerpedPos(td);
            Box box = e.getBoundingBox().offset(lp.x - e.getX(), lp.y - e.getY(), lp.z - e.getZ());
            if (margin.get()) box = box.expand(e.getTargetingMargin());
            box = box.offset(-cp.x, -cp.y, -cp.z);
            WorldCompat.drawBox(m, lines, box, ((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f, a);

            if (eyeLine.get() && e instanceof LivingEntity le) {
                Vec3d eye = new Vec3d(lp.x, lp.y + le.getStandingEyeHeight(), lp.z);
                Vec3d look = le.getRotationVec(td).multiply(2.0);
                Lines.line(m, lines, eye.x - cp.x, eye.y - cp.y, eye.z - cp.z,
                        eye.x + look.x - cp.x, eye.y + look.y - cp.y, eye.z + look.z - cp.z, 0xFF2020, ai);
            }
        }
    }

    private ColorSetting classify(Entity e) {
        if (e instanceof PlayerEntity) return players.get() ? cPlayer : null;
        if (e instanceof Monster) return hostile.get() ? cHostile : null;
        if (e instanceof MobEntity) return passive.get() ? cPassive : null;
        if (e instanceof ItemEntity || e instanceof ExperienceOrbEntity) return items.get() ? cOther : null;
        return other.get() ? cOther : null;
    }
}
