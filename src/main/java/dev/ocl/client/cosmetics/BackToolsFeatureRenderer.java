package dev.ocl.client.cosmetics;

import dev.ocl.client.module.render.BackToolsModule;
import dev.ocl.client.util.BackItems;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;

/** Рисует инструменты за спиной игрока (данные кладёт BackToolsModule.capture). */
public class BackToolsFeatureRenderer extends FeatureRenderer<PlayerEntityRenderState, PlayerEntityModel> {
    /** x (в блоках), y от плеч (в блоках), наклон (градусы). Заготовки "/" смотрятся вертикально при 45°. */
    private static final float[][] SLOTS = {
            {-0.05f, 0.36f, 30f},
            {0.05f, 0.36f, 60f},
            {0.00f, 0.36f, 45f},
            {0.00f, 0.36f, 15f},
    };

    public BackToolsFeatureRenderer(FeatureRendererContext<PlayerEntityRenderState, PlayerEntityModel> context) {
        super(context);
    }

    @Override
    public void render(MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light,
                       PlayerEntityRenderState state, float limbAngle, float limbDistance) {
        if (state.invisible) return;
        if (!(((Object) state) instanceof BackItems holder)) return;
        BackToolsModule m = BackToolsModule.INSTANCE;
        if (m == null || !m.isEnabled()) return;
        int n = Math.min(holder.oclBackCount(), SLOTS.length);
        ItemRenderState[] states = holder.oclBackStates();
        if (n <= 0 || states == null) return;
        float sc = m.scale();

        for (int i = 0; i < n; i++) {
            ItemRenderState rs = states[i];
            if (rs == null) continue;
            float[] p = SLOTS[i];
            matrices.push();
            getContextModel().body.rotate(matrices);                 // система координат торса (учитывает наклон при приседании)
            matrices.translate(p[0], p[1], holder.oclBackZ() + i * 0.012f); // +z — спина
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(180f + p[2])); // модель рисуется перевёрнутой — разворачиваем
            matrices.scale(sc, sc, sc);
            rs.render(matrices, vertexConsumers, light, OverlayTexture.DEFAULT_UV);
            matrices.pop();
        }
    }
}
