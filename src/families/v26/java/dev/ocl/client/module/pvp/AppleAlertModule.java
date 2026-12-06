package dev.ocl.client.module.pvp;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Gradient;
import dev.ocl.client.util.WorldRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.AbstractClientPlayer;
import dev.ocl.client.util.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.Locale;

/**
 * Apple Alert: над игроком, у которого в руке яблоко, показывается иконка яблока.
 * Пока он его ест — яблоко трясётся и уменьшается, снизу идёт полоска и таймер до конца поедания.
 */
public class AppleAlertModule extends Module {
    private static final int LIGHT = 0xF000F0;

    private final ModeSetting who = add(new ModeSetting("Показывать у", "Всех", "Всех", "Только у других", "Только у меня"));
    private final BoolSetting apple = add(new BoolSetting("Яблоко", true));
    private final BoolSetting gapple = add(new BoolSetting("Золотое яблоко", true));
    private final BoolSetting egapple = add(new BoolSetting("Зачарованное яблоко", true));
    private final BoolSetting anim = add(new BoolSetting("Анимация (покачивание, поедание)", true));
    private final BoolSetting timer = add(new BoolSetting("Полоска и таймер при поедании", true));
    private final NumberSetting size = add(new NumberSetting("Размер", 1.0, 0.3, 4.0, 0.1));
    private final NumberSetting height = add(new NumberSetting("Высота над головой", 0.6, -1.0, 3.0, 0.05));
    private final NumberSetting offX = add(new NumberSetting("Смещение по горизонтали", 0.0, -2.0, 2.0, 0.05));
    private final NumberSetting range = add(new NumberSetting("Дистанция", 48, 8, 128, 2));

    public AppleAlertModule() {
        super("AppleAlert", "Иконка яблока над игроком, у которого оно в руке, с анимацией поедания", Category.PVP);
        setEnabled(true);
    }

    private boolean accepts(ItemStack s) {
        if (s.isEmpty()) return false;
        return (apple.get() && s.is(Items.APPLE))
                || (gapple.get() && s.is(Items.GOLDEN_APPLE))
                || (egapple.get() && s.is(Items.ENCHANTED_GOLDEN_APPLE));
    }

    private static boolean isApple(ItemStack s) {
        return s.is(Items.APPLE) || s.is(Items.GOLDEN_APPLE) || s.is(Items.ENCHANTED_GOLDEN_APPLE);
    }

    /** Какое яблоко показывать у игрока (то, что ест, иначе — из основной или второй руки). */
    private ItemStack appleOf(AbstractClientPlayer p) {
        if (p.isUsingItem() && accepts(p.getUseItem())) return p.getUseItem();
        if (accepts(p.getMainHandItem())) return p.getMainHandItem();
        if (accepts(p.getOffhandItem())) return p.getOffhandItem();
        return ItemStack.EMPTY;
    }

    @Override
    public void renderWorld(WorldRenderContext c) {
        if (mc.level == null || mc.player == null) return;
        PoseStack m = WorldCompat.matrices(c);
        MultiBufferSource vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Camera cam = WorldCompat.camera(c);
        Vec3 cp = Compat.cameraPos(cam);
        float td = Compat.tickDelta(mc);
        float t = mc.level.getGameTime() + td;
        double r2 = range.get() * range.get();
        boolean drew = false;

        for (AbstractClientPlayer p : mc.level.players()) {
            if (p.isSpectator() || !p.isAlive()) continue;
            boolean self = p == mc.player;
            if (self && (who.is("Только у других") || mc.options.getCameraType().isFirstPerson())) continue;
            if (!self && who.is("Только у меня")) continue;
            if (!self && p.isInvisibleTo(mc.player)) continue;
            if (p.distanceToSqr(mc.player) > r2) continue;

            ItemStack stack = appleOf(p);
            if (stack.isEmpty()) continue;

            double x = Mth.lerp(td, p.xOld, p.getX());
            double y = Mth.lerp(td, p.yOld, p.getY());
            double z = Mth.lerp(td, p.zOld, p.getZ());
            double dx = x - cp.x, dy = y + p.getBbHeight() + height.get() - cp.y, dz = z - cp.z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            float k = (float) (0.45 * size.get() * Math.max(1.0, dist / 10.0));

            boolean eating = p.isUsingItem() && isApple(p.getUseItem());
            float progress = 0f;
            int left = 0;
            if (eating) {
                left = p.getUseItemRemainingTicks();
                int done = p.getTicksUsingItem();
                progress = Mth.clamp(done / (float) Math.max(1, done + left), 0f, 1f);
            }

            // ----- иконка -----
            m.pushPose();
            m.translate(dx, dy, dz);
            m.mulPose(new org.joml.Matrix4f().rotation(cam.rotation()));
            m.translate(offX.get() * k, 0, 0);
            float scale = k;
            if (anim.get()) {
                if (eating) {
                    float bite = Math.abs(Mth.sin(t * (float) Math.PI / 5f));      // укус каждые 5 тиков
                    m.translate(Mth.sin(t * 2.4f) * 0.06f * k, 0, 0);
                    m.mulPose(new org.joml.Matrix4f().rotation(Axis.ZP.rotationDegrees(Mth.sin(t * 2.4f) * 10f)));
                    scale = k * (1f - 0.4f * progress) * (1f + 0.08f * bite);
                } else {
                    m.translate(0, Mth.sin(t * 0.12f) * 0.05f * k, 0);
                }
            }
            m.scale(scale, scale, scale);
            WorldCompat.renderItemGui(mc, stack, LIGHT, m, vcp);
            m.popPose();
            drew = true;

            // ----- полоска и таймер -----
            if (eating && timer.get()) drawTimer(m, vcp, cam, dx, dy, dz, k, progress, left);
        }
        if (drew && vcp instanceof MultiBufferSource.BufferSource imm) imm.endBatch();
    }

    private void drawTimer(PoseStack m, MultiBufferSource vcp, Camera cam, double dx, double dy, double dz,
                           float k, float progress, int left) {
        Font tr = mc.font;
        int total = 10;
        int filled = Math.round(progress * total);
        String bar = "█".repeat(filled);
        String rest = "█".repeat(total - filled);
        String time = String.format(Locale.ROOT, "%.1fс", Math.max(0, left) / 20f);
        int col = 0xFF000000 | Gradient.durability(1f - progress);

        m.pushPose();
        m.translate(dx, dy - 0.38 * k, dz);
        m.mulPose(new org.joml.Matrix4f().rotation(cam.rotation()));
        m.translate(offX.get() * k, 0, 0);
        float s = k * 0.05f;
        m.scale(s, -s, s);
        Matrix4f mat = m.last().pose();
        float w = tr.width("█".repeat(total));
        Mc26.drawInBatch(tr, bar, -w / 2f, 0, col, false, mat, vcp, Font.DisplayMode.SEE_THROUGH, 0, LIGHT);
        Mc26.drawInBatch(tr, rest, -w / 2f + tr.width(bar), 0, 0xFF3A3A44, false, mat, vcp, Font.DisplayMode.SEE_THROUGH, 0, LIGHT);
        Mc26.drawInBatch(tr, time, -tr.width(time) / 2f, 10, 0xFFFFFFFF, true, mat, vcp, Font.DisplayMode.SEE_THROUGH, 0x50000000, LIGHT);
        m.popPose();
    }
}
