package dev.ocl.client.util;

import net.minecraft.client.render.VertexConsumerProvider;

/** Провайдер буферов-обёртка: даёт исходный провайдер (нужен коду, которому важен именно Immediate). */
public interface Wrapped {
    VertexConsumerProvider inner();
}
