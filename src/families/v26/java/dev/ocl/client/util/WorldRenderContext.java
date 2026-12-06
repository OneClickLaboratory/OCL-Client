package dev.ocl.client.util;

/**
 * 26.x: заглушка вместо Fabric WorldRenderContext. 3D-оверлеи (HitBox, TntTimer и т.п.) на 26.3 пока не
 * рисуются (см. versions/26.3.unsupported, feature render.world_overlays): WorldCompat ничего не регистрирует,
 * поэтому renderWorld(...) не вызывается. Тип нужен, чтобы общий код компилировался без изменений.
 */
public final class WorldRenderContext {
    private WorldRenderContext() {}
}
