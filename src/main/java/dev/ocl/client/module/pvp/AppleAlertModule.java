package dev.ocl.client.module.pvp;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Gradient;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.ModelTransformationMode;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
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
        return (apple.get() && s.isOf(Items.APPLE))
                || (gapple.get() && s.isOf(Items.GOLDEN_APPLE))
                || (egapple.get() && s.isOf(Items.ENCHANTED_GOLDEN_APPLE));
    }

    private static boolean isApple(ItemStack s) {
        return s.isOf(Items.APPLE) || s.isOf(Items.GOLDEN_APPLE) || s.isOf(Items.ENCHANTED_GOLDEN_APPLE);
    }

    /** Какое яблоко показывать у игрока (то, что ест, иначе — из основной или второй руки). */
    private ItemStack appleOf(AbstractClientPlayerEntity p) {
        if (p.isUsingItem() && accepts(p.getActiveItem())) return p.getActiveItem();
        if (accepts(p.getMainHandStack())) return p.getMainHandStack();
        if (accepts(p.getOffHandStack())) return p.getOffHandStack();
        return ItemStack.EMPTY;
    }

    @Override
    public void renderWorld(WorldRenderContext c) {
        if (mc.world == null || mc.player == null) return;
        MatrixStack m = c.matrixStack();
        VertexConsumerProvider vcp = c.consumers();
        if (m == null || vcp == null) return;
        Camera cam = c.camera();
        Vec3d cp = cam.getPos();
        float td = mc.getRenderTickCounter().getTickDelta(false);
        float t = mc.world.getTime() + td;
        double r2 = range.get() * range.get();
        boolean drew = false;

        for (AbstractClientPlayerEntity p : mc.world.getPlayers()) {
            if (p.isSpectator() || !p.isAlive()) continue;
            boolean self = p == mc.player;
            if (self && (who.is("Только у других") || mc.options.getPerspective().isFirstPerson())) continue;
            if (!self && who.is("Только у меня")) continue;
            if (!self && p.isInvisibleTo(mc.player)) continue;
            if (p.squaredDistanceTo(mc.player) > r2) continue;

            ItemStack stack = appleOf(p);
            if (stack.isEmpty()) continue;

            double x = MathHelper.lerp(td, p.lastRenderX, p.getX());
            double y = MathHelper.lerp(td, p.lastRenderY, p.getY());
            double z = MathHelper.lerp(td, p.lastRenderZ, p.getZ());
            double dx = x - cp.x, dy = y + p.getHeight() + height.get() - cp.y, dz = z - cp.z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            float k = (float) (0.45 * size.get() * Math.max(1.0, dist / 10.0));

            boolean eating = p.isUsingItem() && isApple(p.getActiveItem());
            float progress = 0f;
            int left = 0;
            if (eating) {
                left = p.getItemUseTimeLeft();
                int done = p.getItemUseTime();
                progress = MathHelper.clamp(done / (float) Math.max(1, done + left), 0f, 1f);
            }

            // ----- иконка -----
            m.push();
            m.translate(dx, dy, dz);
            m.multiply(cam.getRotation());
            m.translate(offX.get() * k, 0, 0);
            float scale = k;
            if (anim.get()) {
                if (eating) {
                    float bite = Math.abs(MathHelper.sin(t * (float) Math.PI / 5f));      // укус каждые 5 тиков
                    m.translate(MathHelper.sin(t * 2.4f) * 0.06f * k, 0, 0);
                    m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(MathHelper.sin(t * 2.4f) * 10f));
                    scale = k * (1f - 0.4f * progress) * (1f + 0.08f * bite);
                } else {
                    m.translate(0, MathHelper.sin(t * 0.12f) * 0.05f * k, 0);
                }
            }
            m.scale(scale, scale, scale);
            mc.getItemRenderer().renderItem(stack, ModelTransformationMode.GUI, LIGHT, OverlayTexture.DEFAULT_UV, m, vcp, mc.world, 0);
            m.pop();
            drew = true;

            // ----- полоска и таймер -----
            if (eating && timer.get()) drawTimer(m, vcp, cam, dx, dy, dz, k, progress, left);
        }
        if (drew && vcp instanceof VertexConsumerProvider.Immediate imm) imm.draw();
    }

    private void drawTimer(MatrixStack m, VertexConsumerProvider vcp, Camera cam, double dx, double dy, double dz,
                           float k, float progress, int left) {
        TextRenderer tr = mc.textRenderer;
        int total = 10;
        int filled = Math.round(progress * total);
        String bar = "█".repeat(filled);
        String rest = "█".repeat(total - filled);
        String time = String.format(Locale.ROOT, "%.1fс", Math.max(0, left) / 20f);
        int col = 0xFF000000 | Gradient.durability(1f - progress);

        m.push();
        m.translate(dx, dy - 0.38 * k, dz);
        m.multiply(cam.getRotation());
        m.translate(offX.get() * k, 0, 0);
        float s = k * 0.05f;
        m.scale(s, -s, s);
        Matrix4f mat = m.peek().getPositionMatrix();
        float w = tr.getWidth("█".repeat(total));
        tr.draw(bar, -w / 2f, 0, col, false, mat, vcp, TextRenderer.TextLayerType.SEE_THROUGH, 0, LIGHT);
        tr.draw(rest, -w / 2f + tr.getWidth(bar), 0, 0xFF3A3A44, false, mat, vcp, TextRenderer.TextLayerType.SEE_THROUGH, 0, LIGHT);
        tr.draw(time, -tr.getWidth(time) / 2f, 10, 0xFFFFFFFF, true, mat, vcp, TextRenderer.TextLayerType.SEE_THROUGH, 0x50000000, LIGHT);
        m.pop();
    }
}
