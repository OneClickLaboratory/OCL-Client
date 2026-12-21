package dev.ocl.client.util;

import dev.ocl.client.mixin.extra.GameRendererAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Проекция точки мира в координаты HUD (масштабированные пиксели DrawContext).
 * Работает одинаково в 1.21.4 и 1.21.11: камера + матрица проекции текущего кадра.
 */
public final class WorldProjector {
    private final Vec3d camPos;
    private final Quaternionf invRot;
    private final Matrix4f proj;
    private final float width;
    private final float height;

    public WorldProjector(MinecraftClient mc) {
        Camera cam = mc.gameRenderer.getCamera();
        this.camPos = Compat.cameraPos(cam);
        this.invRot = new Quaternionf(cam.getRotation()).conjugate();
        float td = Compat.tickDelta(mc);
        float fov;
        try {
            fov = ((GameRendererAccessor) (Object) mc.gameRenderer).ocl$getFov(cam, td, true);
        } catch (Throwable ignored) {
            fov = mc.options.getFov().getValue().floatValue();
        }
        this.proj = new Matrix4f(mc.gameRenderer.getBasicProjectionMatrix(fov));
        this.width = mc.getWindow().getScaledWidth();
        this.height = mc.getWindow().getScaledHeight();
    }

    /**
     * Возвращает {screenX, screenY, distance} или null, если точка позади камеры/за пределами экрана.
     */
    public float[] project(double x, double y, double z) {
        Vector3f rel = new Vector3f((float) (x - camPos.x), (float) (y - camPos.y), (float) (z - camPos.z));
        invRot.transform(rel);
        float dist = rel.length();
        Vector4f clip = new Vector4f(rel.x, rel.y, rel.z, 1f);
        proj.transform(clip);
        if (clip.w <= 0.001f) return null;
        float invW = 1f / clip.w;
        float ndcX = clip.x * invW;
        float ndcY = clip.y * invW;
        float ndcZ = clip.z * invW;
        if (ndcZ < -1f || ndcZ > 1f) return null;
        if (ndcX < -1.25f || ndcX > 1.25f || ndcY < -1.25f || ndcY > 1.25f) return null;
        float sx = (ndcX * 0.5f + 0.5f) * width;
        float sy = (0.5f - ndcY * 0.5f) * height;
        return new float[]{sx, sy, dist};
    }

    /** Ширина HUD в масштабированных пикселях. */
    public float width() { return width; }
    /** Высота HUD в масштабированных пикселях. */
    public float height() { return height; }
}
