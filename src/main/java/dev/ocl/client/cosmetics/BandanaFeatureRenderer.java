package dev.ocl.client.cosmetics;

import net.minecraft.client.model.Dilation;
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
 * Бандана: повязка вокруг головы на уровне лба, узел сзади и два хвостика.
 * Модель маленькая и простая: коробка вокруг головы (с зазором над слоем шапки) + узел + хвосты.
 */
public class BandanaFeatureRenderer extends FeatureRenderer<PlayerEntityRenderState, PlayerEntityModel> {
    private final ModelPart model;

    public BandanaFeatureRenderer(FeatureRendererContext<PlayerEntityRenderState, PlayerEntityModel> context) {
        super(context);
        ModelData data = new ModelData();
        ModelPartData root = data.getRoot();
        // голова: x −4..4, y −8..0, z −4..4 (перед — минус z). Лента на высоте лба.
        root.addChild("band", ModelPartBuilder.create().uv(0, 0).cuboid(-4f, -7f, -4f, 8f, 2f, 8f, new Dilation(0.6f)), ModelTransform.NONE);
        root.addChild("knot", ModelPartBuilder.create().uv(0, 12).cuboid(-1.5f, -7f, 4.7f, 3f, 3f, 2f), ModelTransform.NONE);
        root.addChild("tail_l", ModelPartBuilder.create().uv(12, 12).cuboid(-2f, 0f, 0f, 2f, 5f, 1f),
                ModelTransform.of(0f, -4.2f, 5.6f, 0.25f, 0f, 0.18f));
        root.addChild("tail_r", ModelPartBuilder.create().uv(12, 12).cuboid(0f, 0f, 0f, 2f, 5f, 1f),
                ModelTransform.of(0f, -4.2f, 5.6f, 0.25f, 0f, -0.18f));
        this.model = TexturedModelData.of(data, 32, 32).createModel();
    }

    @Override
    public void render(MatrixStack matrices, VertexConsumerProvider vertexConsumers, int light,
                       PlayerEntityRenderState state, float limbAngle, float limbDistance) {
        if (state.invisible) return;
        if (!(((Object) state) instanceof LocalFlag lf) || !lf.oclIsLocal()) return;
        Cosmetics.Item it = Cosmetics.bandana();
        if (it == null) return;
        matrices.push();
        getContextModel().head.rotate(matrices);
        model.render(matrices, vertexConsumers.getBuffer(RenderLayer.getEntityCutoutNoCull(it.texture())), light, OverlayTexture.DEFAULT_UV);
        matrices.pop();
    }
}
