package dev.ocl.client.cosmetics;

import net.minecraft.client.model.Dilation;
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

/** [1.21.11] Бандана: FeatureRenderer.render теперь отправляет модель в OrderedRenderCommandQueue. */
public class BandanaFeatureRenderer extends FeatureRenderer<PlayerEntityRenderState, PlayerEntityModel> {
    private final ModelPart model;

    public BandanaFeatureRenderer(FeatureRendererContext<PlayerEntityRenderState, PlayerEntityModel> context) {
        super(context);
        ModelData data = new ModelData();
        ModelPartData root = data.getRoot();
        root.addChild("band", ModelPartBuilder.create().uv(0, 0).cuboid(-4f, -7f, -4f, 8f, 2f, 8f, new Dilation(0.6f)), ModelTransform.NONE);
        root.addChild("knot", ModelPartBuilder.create().uv(0, 12).cuboid(-1.5f, -7f, 4.7f, 3f, 3f, 2f), ModelTransform.NONE);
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
        queue.submitModelPart(model, matrices, RenderLayers.entityCutoutNoCull(it.texture()), light, OverlayTexture.DEFAULT_UV, null);
        matrices.pop();
    }
}
