package dev.ocl.client.cosmetics;

import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;

/** [1.21.11] Бандана: открытая сзади повязка (перед + две боковины, без узла), чуть больше шлема — видна при надетом шлеме. */
public class BandanaFeatureRenderer extends FeatureRenderer<PlayerEntityRenderState, PlayerEntityModel> {
    private final ModelPart model;

    public BandanaFeatureRenderer(FeatureRendererContext<PlayerEntityRenderState, PlayerEntityModel> context) {
        super(context);
        ModelData data = new ModelData();
        ModelPartData root = data.getRoot();
        root.addChild("front", ModelPartBuilder.create().uv(0, 0).cuboid(-5.5f, -7.75f, -5.5f, 11f, 2.5f, 1f), ModelTransform.NONE);
        root.addChild("right", ModelPartBuilder.create().uv(0, 4).cuboid(4.5f, -7.75f, -4.5f, 1f, 2.5f, 5.5f), ModelTransform.NONE);
        root.addChild("left", ModelPartBuilder.create().uv(14, 4).cuboid(-5.5f, -7.75f, -4.5f, 1f, 2.5f, 5.5f), ModelTransform.NONE);
        this.model = TexturedModelData.of(data, 32, 32).createModel();
    }

    @Override
    public void render(MatrixStack matrices, OrderedRenderCommandQueue queue, int light,
                       PlayerEntityRenderState state, float limbAngle, float limbDistance) {
        if (state.invisible) return;
        if (!(((Object) state) instanceof LocalFlag lf)) return;
        Cosmetics.Item it = lf.oclIsLocal() ? Cosmetics.bandana() : Cosmetics.remoteBandana(lf.oclUuid());
        if (it == null) return;
        matrices.push();
        getContextModel().head.applyTransform(matrices); // 1.21.11: ModelPart.rotate(MatrixStack) переименован в applyTransform
        queue.submitModelPart(model, matrices, RenderLayers.entityCutoutNoCull(Cosmetics.textureFor(it)), light, OverlayTexture.DEFAULT_UV, null);
        matrices.pop();
    }
}
