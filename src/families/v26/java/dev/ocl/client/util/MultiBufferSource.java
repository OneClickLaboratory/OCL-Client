package dev.ocl.client.util;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.rendertype.RenderType;

/**
 * 26.x: в игре нет net.minecraft.client.renderer.MultiBufferSource, а 3D-модули ссылаются на него в сигнатурах.
 * Минимальная подмена с тем же контрактом (getBuffer / BufferSource.endBatch); реальный рендер на 26.3 не ведётся.
 * RenderType/VertexConsumer — из игры: если их пакеты в 26.3 другие, поправь импорты здесь.
 */
public interface MultiBufferSource {
    VertexConsumer getBuffer(RenderType type);

    interface BufferSource extends MultiBufferSource {
        void endBatch();
    }
}
