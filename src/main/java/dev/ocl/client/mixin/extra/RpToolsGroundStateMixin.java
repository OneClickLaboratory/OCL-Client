package dev.ocl.client.mixin.extra;

import dev.ocl.client.util.RpToolsScaleState;
import net.minecraft.client.render.entity.state.ItemEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ItemEntityRenderState.class)
public class RpToolsGroundStateMixin implements RpToolsScaleState {
    @Unique private float ocl$rpScale = 1f;

    @Override public float ocl$rpScale() { return ocl$rpScale; }
    @Override public void ocl$rpScale(float scale) { ocl$rpScale = scale; }
}
