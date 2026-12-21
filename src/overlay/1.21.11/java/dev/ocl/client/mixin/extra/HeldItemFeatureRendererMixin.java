package dev.ocl.client.mixin.extra;

import dev.ocl.client.cosmetics.LocalFlag;
import dev.ocl.client.module.pvp.AppleCounterModule;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.feature.HeldItemFeatureRenderer;
import net.minecraft.client.render.entity.state.ArmedEntityRenderState;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.client.render.model.json.Transformation;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Arm;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** [1.21.11] Привязывает яблоко в руке к кисти и рисует количество на его лицевой стороне. */
@Mixin(HeldItemFeatureRenderer.class)
public class HeldItemFeatureRendererMixin {
    private static final float DEG = 0.017453292f;
    private static final float OCL_FACE_FORWARD_DEG = 72f;
    private static final float OCL_TILT_UP_DEG = 12f;
    private static final float OCL_ROLL_DEG = -8f;
    private static final float OCL_TEXT_Z = 0.055f;
    private static final float OCL_HAND_OFFSET = 0.15f;
    private static final float OCL_TEXT_Y = -2f;
    private static final int OCL_TEXT_FILL = 0xFF15100A;
    private static final int OCL_TEXT_OUTLINE = 0xFFFFF4CC;

    private boolean oclAppleShown;
    private Matrix4f oclTextBase;

    @Inject(method = "renderItem", require = 0,
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/render/item/ItemRenderState;render(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;III)V",
                    shift = At.Shift.BEFORE))
    private void ocl$appleBefore(ArmedEntityRenderState state, ItemRenderState itemState, ItemStack stack, Arm arm,
                                 MatrixStack matrices, OrderedRenderCommandQueue queue, int light, CallbackInfo ci) {
        oclAppleShown = false;
        oclTextBase = null;
        if (oclHeldApple(state, stack) == null) return;
        ItemRenderState.LayerRenderState[] layers = ((ItemRenderStateAccessor) (Object) itemState).oclLayers();
        if (layers == null || layers.length == 0 || layers[0] == null) return;
        Transformation tr = ((LayerRenderStateAccessor) (Object) layers[0]).oclTransform();
        if (tr == null) tr = Transformation.IDENTITY;

        boolean left = arm == Arm.LEFT;
        Vector3f tc = new Vector3f(left ? -tr.translation().x() : tr.translation().x(), tr.translation().y(), tr.translation().z());
        Quaternionf rdisp = new Quaternionf().rotationXYZ(
                tr.rotation().x() * DEG,
                (left ? -tr.rotation().y() : tr.rotation().y()) * DEG,
                (left ? -tr.rotation().z() : tr.rotation().z()) * DEG);

        Matrix4f base = new Matrix4f(matrices.peek().getPositionMatrix());
        // Центр яблока ближе к кисти: уменьшаем ванильный сдвиг предмета от руки.
        Vector3f off = new Vector3f(tc.x * OCL_HAND_OFFSET, tc.y * OCL_HAND_OFFSET, tc.z * OCL_HAND_OFFSET);
        Vector3f center = base.transformPosition(off, new Vector3f());
        // Ориентация привязана к кисти: яблоко всегда смотрит относительно руки и крутится вместе с ней.
        // Лицевая сторона направлена вперёд (как в эталоне) и чуть приподнята вверх.
        Quaternionf target = new Quaternionf().setFromNormalized(base)
                .mul(rdisp)
                .rotateY(180f * DEG)
                .rotateX(-(OCL_FACE_FORWARD_DEG + OCL_TILT_UP_DEG) * DEG)
                .rotateZ(OCL_ROLL_DEG * DEG);

        Matrix4f extra = new Matrix4f(base).invert()
                .translate(center.x, center.y, center.z)
                .rotate(target)
                .rotate(rdisp.conjugate())
                .translate(-tc.x, -tc.y, -tc.z);
        matrices.push();
        matrices.multiplyPositionMatrix(extra);

        oclTextBase = new Matrix4f()
                .translation(center.x, center.y, center.z)
                .rotate(target)
                .scale(tr.scale().x(), tr.scale().y(), tr.scale().z());
        oclAppleShown = true;
    }

    @Inject(method = "renderItem", require = 0,
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/render/item/ItemRenderState;render(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;III)V",
                    shift = At.Shift.AFTER))
    private void ocl$appleAfter(ArmedEntityRenderState state, ItemRenderState itemState, ItemStack stack, Arm arm,
                                MatrixStack matrices, OrderedRenderCommandQueue queue, int light, CallbackInfo ci) {
        if (!oclAppleShown) return;
        try {
            if (oclHeldApple(state, stack) == null || oclTextBase == null) return;
            AppleCounterModule m = AppleCounterModule.INSTANCE;
            TextRenderer font = MinecraftClient.getInstance().textRenderer;
            String txt = Integer.toString(stack.getCount());
            int tw = Math.max(1, font.getWidth(txt));
            float ts = Math.min(0.055f * m.sizeFactor(), 0.55f / tw);
            OrderedText ot = Text.of(txt).asOrderedText();

            Matrix4f textMatrix = new Matrix4f(oclTextBase)
                    .translate(0f, 0f, OCL_TEXT_Z)
                    .scale(ts, -ts, ts);
            matrices.push();
            matrices.loadIdentity();
            matrices.multiplyPositionMatrix(textMatrix);
            queue.submitText(matrices, -tw / 2f, OCL_TEXT_Y, ot, false,
                    TextRenderer.TextLayerType.NORMAL, light, OCL_TEXT_FILL, 0, OCL_TEXT_OUTLINE);
            matrices.pop();
        } finally {
            oclAppleShown = false;
            oclTextBase = null;
            matrices.pop();
        }
    }

    private static ItemStack oclHeldApple(ArmedEntityRenderState state, ItemStack stack) {
        AppleCounterModule m = AppleCounterModule.INSTANCE;
        if (m == null || !m.isEnabled() || !m.showCount()) return null;
        if (!(state instanceof LocalFlag lf)) return null;
        if (stack == null || stack.isEmpty() || !m.accepts(stack)) return null;
        if (!m.shouldShow(lf.oclIsLocal(), state.squaredDistanceToCamera)) return null;
        return stack;
    }
}
