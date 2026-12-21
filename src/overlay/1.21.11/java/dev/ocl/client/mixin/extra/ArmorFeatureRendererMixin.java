package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.ArmorDamageModule;
import dev.ocl.client.module.render.ArmorVisibilityModule;
import dev.ocl.client.module.render.FakeTrimModule;
import dev.ocl.client.module.render.PulseTrimsModule;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.state.BipedEntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * [1.21.11] render(MatrixStack, OrderedRenderCommandQueue, int, S, float, float): броня не рисуется сразу, а отправляется в очередь.
 * Отправка идёт синхронно внутри этого метода, поэтому флаги ниже действуют ровно на время отправки слоёв брони.
 */
@Mixin(ArmorFeatureRenderer.class)
public class ArmorFeatureRendererMixin {
    private static final float OCL_PX = 1f / 16f;
    private static final float OCL_TEXT_Z_OFFSET = 0.02f;
    private static final float OCL_TEXT_SCALE = 0.017f;
    private static final int OCL_TEXT_FILL = 0xFFFFFFFF;
    private static final int OCL_TEXT_OUTLINE = 0xFF1B1B1B;

    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$armorHead(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, @Coerce Object state,
                               float limbAngle, float limbDistance, CallbackInfo ci) {
        if (ArmorVisibilityModule.hides(state)) {
            ci.cancel();
            return;
        }
        ArmorVisibilityModule.translucent = ArmorVisibilityModule.fades(state);
        dev.ocl.client.module.render.ArmorColorModule.begin(state);
        PulseTrimsModule.active = PulseTrimsModule.applies(state);
        FakeTrimModule.local = state instanceof dev.ocl.client.cosmetics.LocalFlag lf && lf.oclIsLocal();
    }

    @Inject(method = "render", at = @At("RETURN"), require = 0)
    private void ocl$armorTail(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, @Coerce Object state,
                               float limbAngle, float limbDistance, CallbackInfo ci) {
        ArmorVisibilityModule.translucent = false;
        dev.ocl.client.module.render.ArmorColorModule.active = false;
        PulseTrimsModule.active = false;
        FakeTrimModule.local = false;
    }

    /**
     * [1.21.11] 3D-текст прочности на надетой броне (как счётчик на яблоке в AppleCounter):
     * рисуем в матрице части модели игрока и отправляем в очередь как обычный текст.
     */
    @Inject(method = "renderArmor", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/entity/equipment/EquipmentRenderer;render(Lnet/minecraft/client/render/entity/equipment/EquipmentModel$LayerType;Lnet/minecraft/registry/RegistryKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;II)V",
            shift = At.Shift.AFTER))
    private void ocl$armorText(MatrixStack matrices, OrderedRenderCommandQueue queue, ItemStack stack,
                               EquipmentSlot slot, int light, BipedEntityRenderState state, CallbackInfo ci) {
        if (!(state instanceof PlayerEntityRenderState)) return;
        String txt = ArmorDamageModule.onArmorText(stack);
        if (txt == null) return;
        Object ctxModel = ((ArmorFeatureRenderer<?, ?, ?>) (Object) this).getContextModel();
        if (!(ctxModel instanceof BipedEntityModel<?> pm)) return;

        if (slot == EquipmentSlot.HEAD) {
            ocl$drawArmorText(matrices, queue, light, pm.head, 0f, -6f * OCL_PX,
                    -5f * OCL_PX - OCL_TEXT_Z_OFFSET, 0.34f, txt);
        } else if (slot == EquipmentSlot.CHEST) {
            ocl$drawArmorText(matrices, queue, light, pm.body, 0f, 5.5f * OCL_PX,
                    -3f * OCL_PX - OCL_TEXT_Z_OFFSET, 0.34f, txt);
        } else if (slot == EquipmentSlot.LEGS) {
            // Штаны: две одинаковые цифры на бёдрах, чуть разведены наружу, чтобы не слипались.
            float y = 4.5f * OCL_PX;
            float z = -2.5f * OCL_PX - OCL_TEXT_Z_OFFSET;
            ocl$drawArmorText(matrices, queue, light, pm.rightLeg, -0.45f * OCL_PX, y, z, 0.24f, txt);
            ocl$drawArmorText(matrices, queue, light, pm.leftLeg, 0.45f * OCL_PX, y, z, 0.24f, txt);
        } else if (slot == EquipmentSlot.FEET) {
            // Сапоги: на обеих голенях, как на референсе.
            float y = 9.5f * OCL_PX;
            float z = -3f * OCL_PX - OCL_TEXT_Z_OFFSET;
            ocl$drawArmorText(matrices, queue, light, pm.rightLeg, -0.45f * OCL_PX, y, z, 0.24f, txt);
            ocl$drawArmorText(matrices, queue, light, pm.leftLeg, 0.45f * OCL_PX, y, z, 0.24f, txt);
        }
    }

    private void ocl$drawArmorText(MatrixStack matrices, OrderedRenderCommandQueue queue, int light, ModelPart part,
                                   float ax, float ay, float az, float maxWidth, String txt) {
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        int tw = Math.max(1, font.getWidth(txt));
        float ts = Math.min(OCL_TEXT_SCALE, maxWidth / tw);
        OrderedText ot = Text.of(txt).asOrderedText();

        matrices.push();
        part.applyTransform(matrices);
        matrices.translate(ax, ay, az);
        matrices.scale(ts, ts, -ts);
        Matrix4f textMatrix = new Matrix4f(matrices.peek().getPositionMatrix());
        matrices.pop();

        matrices.push();
        matrices.loadIdentity();
        matrices.multiplyPositionMatrix(textMatrix);
        queue.submitText(matrices, -tw / 2f, -4f, ot, false,
                TextRenderer.TextLayerType.NORMAL, light, OCL_TEXT_FILL, 0, OCL_TEXT_OUTLINE);
        matrices.pop();
    }
}
