package dev.ocl.client.cosmetics;

import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;

/**
 * Бандана: открытая сзади повязка на лбу — передняя планка и две боковые, без задней перемычки и узла.
 * Внешний размер чуть больше шлема (броня рендерится с дилатацией 1.0 → полуширина 5.0), поэтому бандана видна и при надетом шлеме.
 * UV: 32×32 (PNG 256×256): передняя планка (0,0), правая боковина (0,4), левая боковина (14,4).
 */
public class BandanaFeatureRenderer extends FeatureRenderer<PlayerEntityRenderState, PlayerEntityModel> {
    private final ModelPart model;

    public BandanaFeatureRenderer(FeatureRendererContext<PlayerEntityRenderState, PlayerEntityModel> context) {
        super(context);
        ModelData data = new ModelData();
        ModelPartData root = data.getRoot();
        // Голова: x −4..4, y −8..0, z −4..4 (перед — минус z). Лента на уровне лба, сзади открыта (боковины до z=+1).
        root.addChild("front", ModelPartBuilder.create().uv(0, 0).cuboid(-5.5f, -7.75f, -5.5f, 11f, 2.5f, 1f), ModelTransform.NONE);
        root.addChild("right", ModelPartBuilder.create().uv(0, 4).cuboid(4.5f, -7.75f, -4.5f, 1f, 2.5f, 5.5f), ModelTransform.NONE);
        root.addChild("left", ModelPartBuilder.create().uv(14, 4).cuboid(-5.5f, -7.75f, -4.5f, 1f, 2.5f, 5.5f), ModelTransform.NONE);
        this.model = TexturedModelData.of(data, 32, 32).createModel();
    }

    @Override
    public void render(MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light,
                       PlayerEntityRenderState state, float limbAngle, float limbDistance) {
        if (state.invisible) return;
        if (!(((Object) state) instanceof LocalFlag lf)) return;
        Cosmetics.Item it = lf.oclIsLocal() ? Cosmetics.bandana() : Cosmetics.remoteBandana(lf.oclUuid());
        if (it == null) return;
        matrices.push();
        getContextModel().head.rotate(matrices);
        model.render(matrices, vertexConsumers.getBuffer(RenderLayer.getEntityCutoutNoCull(Cosmetics.textureFor(it))), light, OverlayTexture.DEFAULT_UV);
        matrices.pop();
    }
}
