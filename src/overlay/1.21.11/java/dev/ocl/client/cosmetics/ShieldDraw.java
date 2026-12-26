package dev.ocl.client.cosmetics;

import dev.ocl.client.module.render.RpToolsModule;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.model.ShieldEntityModel;
import net.minecraft.client.util.math.MatrixStack;

/** [1.21.11] Рисует щит своей текстурой через очередь команд (модель создаётся отдельно, без доступа к приватным полям рендерера). */
public final class ShieldDraw {
    private static ShieldEntityModel model;

    private ShieldDraw() {}

    private static ShieldEntityModel model() {
        if (model == null) model = new ShieldEntityModel(ShieldEntityModel.getTexturedModelData().createModel());
        return model;
    }

    public static void draw(Cosmetics.Item it, MatrixStack matrices, OrderedRenderCommandQueue queue, int light, int overlay, boolean glint) {
        ShieldEntityModel m = model();
        net.minecraft.util.Identifier tex = Cosmetics.textureFor(it);
        RenderLayer layer = RpToolsModule.shieldTranslucent()
                ? RenderLayers.entityTranslucent(tex, false)
                : RenderLayers.entityCutoutNoCull(tex);
        matrices.push();
        matrices.scale(1f, -1f, -1f);
        queue.submitModelPart(m.getHandle(), matrices, layer, light, overlay, null, false, glint);
        queue.submitModelPart(m.getPlate(), matrices, layer, light, overlay, null, false, glint);
        matrices.pop();
    }
}
