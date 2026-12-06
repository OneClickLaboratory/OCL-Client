package dev.ocl.client.util;

import dev.ocl.client.util.MultiBufferSource;

/** Провайдер буферов-обёртка: даёт исходный провайдер (нужен коду, которому важен именно Immediate). */
public interface Wrapped {
    MultiBufferSource inner();
}
