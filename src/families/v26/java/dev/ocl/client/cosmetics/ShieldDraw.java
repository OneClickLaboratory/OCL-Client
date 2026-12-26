package dev.ocl.client.cosmetics;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.object.equipment.ShieldModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;

/** [1.21.11] Рисует щит своей текстурой через очередь команд (модель создаётся отдельно, без доступа к приватным полям рендерера). */
public final class ShieldDraw {
    private static ShieldModel model;

    private ShieldDraw() {}

    private static ShieldModel model() {
        if (model == null) model = new ShieldModel(ShieldModel.createLayer().bakeRoot());
        return model;
    }

    public static void draw(Cosmetics.Item it, PoseStack matrices, SubmitNodeCollector queue, int light, int overlay, boolean glint) {
        ShieldModel m = model();
        RenderType layer = RenderTypes.entityCutoutNoCull(Cosmetics.textureFor(it));
        matrices.pushPose();
        matrices.scale(1f, -1f, -1f);
        queue.submitModelPart(m.handle(), matrices, layer, light, overlay, null, false, glint);
        queue.submitModelPart(m.plate(), matrices, layer, light, overlay, null, false, glint);
        matrices.popPose();
    }
}
