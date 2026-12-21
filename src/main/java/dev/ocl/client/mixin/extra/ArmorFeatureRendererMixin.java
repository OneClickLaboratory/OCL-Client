package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.ArmorDamageModule;
import dev.ocl.client.module.render.ArmorVisibilityModule;
import dev.ocl.client.module.render.PulseTrimsModule;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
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

/** Броня игроков: скрыть слой брони целиком или включить режим прозрачности на время его отрисовки. */
@Mixin(ArmorFeatureRenderer.class)
public class ArmorFeatureRendererMixin {
    private static final float OCL_PX = 1f / 16f;
    private static final float OCL_TEXT_Z_OFFSET = 0.02f;
    private static final float OCL_TEXT_SCALE = 0.017f;
    private static final int OCL_TEXT_FILL = 0xFFFFFFFF;
    private static final int OCL_TEXT_OUTLINE = 0xFF1B1B1B;

    private Object ocl$state;

    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void ocl$armorHead(MatrixStack matrices, VertexConsumerProvider vcp, int light, @Coerce Object state,
                               float limbAngle, float limbDistance, CallbackInfo ci) {
        if (ArmorVisibilityModule.hides(state)) {
            ci.cancel();
            return;
        }
        ocl$state = state;
        ArmorVisibilityModule.translucent = ArmorVisibilityModule.fades(state);
        dev.ocl.client.module.render.ArmorColorModule.begin(state);
        PulseTrimsModule.active = PulseTrimsModule.applies(state);
        dev.ocl.client.module.render.FakeTrimModule.local = state instanceof dev.ocl.client.cosmetics.LocalFlag lf && lf.oclIsLocal();
    }

    @Inject(method = "render", at = @At("RETURN"), require = 0)
    private void ocl$armorTail(MatrixStack matrices, VertexConsumerProvider vcp, int light, @Coerce Object state,
                               float limbAngle, float limbDistance, CallbackInfo ci) {
        ocl$state = null;
        ArmorVisibilityModule.translucent = false;
        dev.ocl.client.module.render.ArmorColorModule.active = false;
        PulseTrimsModule.active = false;
        dev.ocl.client.module.render.FakeTrimModule.local = false;
    }

    /**
     * 3D-текст прочности на надетой броне (как счётчик на яблоке в AppleCounter):
     * рисуем в матрице части модели игрока, поэтому число привязано к броне и повторяет её повороты.
     */
    @Inject(method = "renderArmor", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/entity/equipment/EquipmentRenderer;render(Lnet/minecraft/client/render/entity/equipment/EquipmentModel$LayerType;Lnet/minecraft/registry/RegistryKey;Lnet/minecraft/client/model/Model;Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;I)V",
            shift = At.Shift.AFTER))
    private void ocl$armorText(MatrixStack matrices, VertexConsumerProvider vcp, ItemStack stack,
                               EquipmentSlot slot, int light, @Coerce Object model, CallbackInfo ci) {
        if (!(ocl$state instanceof PlayerEntityRenderState)) return;
        String txt = ArmorDamageModule.onArmorText(stack);
        if (txt == null) return;
        Object ctxModel = ((ArmorFeatureRenderer<?, ?, ?>) (Object) this).getContextModel();
        if (!(ctxModel instanceof BipedEntityModel<?> pm)) return;

        if (slot == EquipmentSlot.HEAD) {
            ocl$drawArmorText(matrices, vcp, light, pm.head, 0f, -6f * OCL_PX,
                    -5f * OCL_PX - OCL_TEXT_Z_OFFSET, 0.34f, txt);
        } else if (slot == EquipmentSlot.CHEST) {
            ocl$drawArmorText(matrices, vcp, light, pm.body, 0f, 5.5f * OCL_PX,
                    -3f * OCL_PX - OCL_TEXT_Z_OFFSET, 0.34f, txt);
        } else if (slot == EquipmentSlot.LEGS) {
            // Штаны: две одинаковые цифры на бёдрах, чуть разведены наружу, чтобы не слипались.
            float y = 4.5f * OCL_PX;
            float z = -2.5f * OCL_PX - OCL_TEXT_Z_OFFSET;
            ocl$drawArmorText(matrices, vcp, light, pm.rightLeg, -0.45f * OCL_PX, y, z, 0.24f, txt);
            ocl$drawArmorText(matrices, vcp, light, pm.leftLeg, 0.45f * OCL_PX, y, z, 0.24f, txt);
        } else if (slot == EquipmentSlot.FEET) {
            // Сапоги: на обеих голенях, как на референсе.
            float y = 9.5f * OCL_PX;
            float z = -3f * OCL_PX - OCL_TEXT_Z_OFFSET;
            ocl$drawArmorText(matrices, vcp, light, pm.rightLeg, -0.45f * OCL_PX, y, z, 0.24f, txt);
            ocl$drawArmorText(matrices, vcp, light, pm.leftLeg, 0.45f * OCL_PX, y, z, 0.24f, txt);
        }
    }

    private void ocl$drawArmorText(MatrixStack matrices, VertexConsumerProvider vcp, int light, ModelPart part,
                                   float ax, float ay, float az, float maxWidth, String txt) {
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        int tw = Math.max(1, font.getWidth(txt));
        float ts = Math.min(OCL_TEXT_SCALE, maxWidth / tw);
        OrderedText ot = Text.of(txt).asOrderedText();

        matrices.push();
        part.rotate(matrices);
        matrices.translate(ax, ay, az);
        matrices.scale(ts, ts, -ts);
        Matrix4f textMatrix = new Matrix4f(matrices.peek().getPositionMatrix());
        matrices.pop();

        font.drawWithOutline(ot, -tw / 2f, -4f, OCL_TEXT_FILL, OCL_TEXT_OUTLINE, textMatrix, vcp, light);
    }
}
