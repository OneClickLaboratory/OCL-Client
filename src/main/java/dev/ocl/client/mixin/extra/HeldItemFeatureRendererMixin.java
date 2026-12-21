package dev.ocl.client.mixin.extra;

import dev.ocl.client.cosmetics.LocalFlag;
import dev.ocl.client.module.pvp.AppleCounterModule;
import dev.ocl.client.util.HeldAppleState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.VertexConsumerProvider;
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

/** [1.21.4] Поворачивает яблоко в руке к камере и рисует количество на его лицевой стороне. */
@Mixin(HeldItemFeatureRenderer.class)
public class HeldItemFeatureRendererMixin {
    private static final float DEG = 0.017453292f;
    private static final float OCL_ROLL_DEG = -15f;
    private static final float OCL_TEXT_Z = 0.055f;
    private static final int OCL_TEXT_FILL = 0xFF15100A;
    private static final int OCL_TEXT_OUTLINE = 0xFFFFF4CC;

    private boolean oclAppleShown;
    private Matrix4f oclTextBase;

    @Inject(method = "renderItem", require = 0,
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/render/item/ItemRenderState;render(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;II)V",
                    shift = At.Shift.BEFORE))
    private void ocl$appleBefore(ArmedEntityRenderState state, ItemRenderState itemState, Arm arm,
                                 MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light, CallbackInfo ci) {
        oclAppleShown = false;
        oclTextBase = null;
        if (oclHeldApple(state, arm) == null) return;

        boolean left = arm == Arm.LEFT;
        Transformation tr = itemState.getTransformation();
        Vector3f tc = new Vector3f(left ? -tr.translation.x : tr.translation.x, tr.translation.y, tr.translation.z);
        Quaternionf rdisp = new Quaternionf().rotationXYZ(
                tr.rotation.x * DEG,
                (left ? -tr.rotation.y : tr.rotation.y) * DEG,
                (left ? -tr.rotation.z : tr.rotation.z) * DEG);

        Matrix4f base = new Matrix4f(matrices.peek().getPositionMatrix());
        Vector3f center = base.transformPosition(tc, new Vector3f());
        Quaternionf target = new Quaternionf().rotationZ(OCL_ROLL_DEG * DEG);

        // Новый поворот модели вокруг её центра: локальный кадр предмета -> прямо к камере.
        Matrix4f extra = new Matrix4f(base).invert()
                .translate(center.x, center.y, center.z)
                .rotate(target)
                .rotate(rdisp.conjugate())
                .translate(-tc.x, -tc.y, -tc.z);
        matrices.push();
        matrices.multiplyPositionMatrix(extra);

        // Матрица для текста в том же центре и с той же ориентацией/масштабом, что и у яблока.
        oclTextBase = new Matrix4f()
                .translation(center.x, center.y, center.z)
                .rotate(target)
                .scale(tr.scale.x, tr.scale.y, tr.scale.z);
        oclAppleShown = true;
    }

    @Inject(method = "renderItem", require = 0,
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/render/item/ItemRenderState;render(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;II)V",
                    shift = At.Shift.AFTER))
    private void ocl$appleAfter(ArmedEntityRenderState state, ItemRenderState itemState, Arm arm,
                                MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light, CallbackInfo ci) {
        if (!oclAppleShown) return;
        try {
            ItemStack stack = oclHeldApple(state, arm);
            if (stack == null || oclTextBase == null) return;
            AppleCounterModule m = AppleCounterModule.INSTANCE;
            TextRenderer font = MinecraftClient.getInstance().textRenderer;
            String txt = Integer.toString(stack.getCount());
            int tw = Math.max(1, font.getWidth(txt));
            float ts = Math.min(0.055f * m.sizeFactor(), 0.55f / tw);
            OrderedText ot = Text.of(txt).asOrderedText();

            Matrix4f textMatrix = new Matrix4f(oclTextBase)
                    .translate(0f, 0f, OCL_TEXT_Z)
                    .scale(ts, -ts, ts);
            font.drawWithOutline(ot, -tw / 2f, -4f, OCL_TEXT_FILL, OCL_TEXT_OUTLINE,
                    textMatrix, vertexConsumers, light);
        } finally {
            oclAppleShown = false;
            oclTextBase = null;
            matrices.pop();
        }
    }

    private static ItemStack oclHeldApple(ArmedEntityRenderState state, Arm arm) {
        AppleCounterModule m = AppleCounterModule.INSTANCE;
        if (m == null || !m.isEnabled() || !m.showCount()) return null;
        if (!(state instanceof LocalFlag lf) || !(state instanceof HeldAppleState hs)) return null;
        ItemStack stack = arm == Arm.LEFT ? hs.oclLeftHeldItem() : hs.oclRightHeldItem();
        if (stack == null || stack.isEmpty() || !m.accepts(stack)) return null;
        if (!m.shouldShow(lf.oclIsLocal(), state.squaredDistanceToCamera)) return null;
        return stack;
    }
}
