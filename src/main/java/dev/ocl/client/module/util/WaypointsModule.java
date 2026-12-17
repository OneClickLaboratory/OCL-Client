package dev.ocl.client.module.util;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.WaypointScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Hud;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.waypoint.Waypoint;
import dev.ocl.client.waypoint.WaypointManager;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexRendering;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

/** Метки: рамка на блоке, луч, подпись с расстоянием, радар и список. */
public class WaypointsModule extends Module {
    public static WaypointsModule INSTANCE;

    private final KeybindSetting addKey, listKey;
    private final BoolSetting inWorld, box, beam, label, radar, deathMark;
    private final NumberSetting maxDist, beamHeight, radarRange;
    private boolean wasDead;

    public WaypointsModule() {
        super("Метки", "Метки на блоках в мире, радар и список координат", Category.UTIL);
        INSTANCE = this;
        enableHudMove();
        setEnabled(true);
        add(new ButtonSetting("Открыть список меток", () -> mc.setScreen(new WaypointScreen())));
        add(new ButtonSetting("Добавить метку здесь", () -> addHere("")));
        addKey = add(new KeybindSetting("Клавиша: новая метка", GLFW.GLFW_KEY_B));
        listKey = add(new KeybindSetting("Клавиша: список меток", GLFW.GLFW_KEY_N));
        inWorld = add(new BoolSetting("Показывать в мире", true));
        box = add(new BoolSetting("Рамка вокруг блока", true));
        beam = add(new BoolSetting("Вертикальный луч", true));
        label = add(new BoolSetting("Подпись и расстояние", true));
        maxDist = add(new NumberSetting("Макс. дистанция", 2000, 50, 10000, 50));
        beamHeight = add(new NumberSetting("Высота луча", 40, 5, 200, 5));
        radar = add(new BoolSetting("Радар меток", true));
        radarRange = add(new NumberSetting("Радиус радара", 150, 30, 1000, 10));
        deathMark = add(new BoolSetting("Метка места смерти", true));
    }

    public void addHere(String name) {
        Waypoint w = WaypointManager.addHere(name);
        if (w != null && mc.player != null) {
            mc.player.sendMessage(Text.literal("Метка «" + w.name + "» добавлена: " + w.x + " " + w.y + " " + w.z), true);
        }
    }

    @Override
    public void onTick() {
        if (mc.player == null) return;
        long win = mc.getWindow().getHandle();
        boolean free = mc.currentScreen == null;
        if (addKey.consumePress(win, free)) addHere("");
        if (listKey.consumePress(win, free)) mc.setScreen(new WaypointScreen());

        boolean dead = mc.player.isDead();
        if (dead && !wasDead && deathMark.get()) {
            String world = WaypointManager.worldId();
            WaypointManager.current().stream().filter(w -> "Смерть".equals(w.name) && world.equals(w.world))
                    .toList().forEach(WaypointManager::remove);
            WaypointManager.add("Смерть", mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ(), 0xFFFF5555);
        }
        wasDead = dead;
    }

    // ---------- метки на блоках в мире ----------
    @Override
    public void renderWorld(WorldRenderContext c) {
        if (!inWorld.get() || mc.player == null || mc.world == null) return;
        MatrixStack m = WorldCompat.matrices(c);
        VertexConsumerProvider vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;

        Camera cam = WorldCompat.camera(c);
        Vec3d cp = Compat.cameraPos(cam);
        String dim = WaypointManager.dimId();

        for (Waypoint w : WaypointManager.current()) {
            if (!w.visible || !dim.equals(w.dim)) continue;
            double dx = w.x + 0.5 - cp.x, dy = w.y + 0.5 - cp.y, dz = w.z + 0.5 - cp.z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist > maxDist.get()) continue;

            float r = ((w.color >> 16) & 255) / 255f, g = ((w.color >> 8) & 255) / 255f, b = (w.color & 255) / 255f;

            if (box.get()) {
                VertexConsumer lines = vcp.getBuffer(WorldCompat.lines());
                WorldCompat.drawBox(m, lines,
                        new Box(w.x - cp.x, w.y - cp.y, w.z - cp.z, w.x + 1 - cp.x, w.y + 1 - cp.y, w.z + 1 - cp.z),
                        r, g, b, 1f);
            }
            if (beam.get()) {
                VertexConsumer lines = vcp.getBuffer(WorldCompat.lines());
                WorldCompat.drawBox(m, lines,
                        new Box(w.x + 0.4 - cp.x, w.y + 1 - cp.y, w.z + 0.4 - cp.z,
                                w.x + 0.6 - cp.x, w.y + 1 + beamHeight.get() - cp.y, w.z + 0.6 - cp.z),
                        r, g, b, 0.8f);
            }
            if (label.get()) drawLabel(m, vcp, cam, w, cp, dist);
        }
    }

    private void drawLabel(MatrixStack m, VertexConsumerProvider vcp, Camera cam, Waypoint w, Vec3d cp, double dist) {
        TextRenderer tr = mc.textRenderer;
        m.push();
        m.translate(w.x + 0.5 - cp.x, w.y + 1.6 - cp.y, w.z + 0.5 - cp.z);
        m.multiply(cam.getRotation());
        float k = (float) Math.max(1.0, dist / 10.0) * 0.025f; // постоянный угловой размер на расстоянии
        m.scale(k, -k, k);
        Matrix4f mat = m.peek().getPositionMatrix();
        String name = w.name;
        String d = (int) dist + " м";
        tr.draw(name, -tr.getWidth(name) / 2f, 0, w.color, false, mat, vcp,
                TextRenderer.TextLayerType.SEE_THROUGH, 0x66000000, 0xF000F0);
        tr.draw(d, -tr.getWidth(d) / 2f, 10, 0xFFCCCCCC, false, mat, vcp,
                TextRenderer.TextLayerType.SEE_THROUGH, 0x66000000, 0xF000F0);
        m.pop();
    }

    // ---------- радар ----------
    @Override
    public int[] hudBounds() {
        if (!radar.get()) return null;
        return new int[]{mc.getWindow().getScaledWidth() - 82, 6, 76, 76};
    }

    @Override
    public void renderHud(DrawContext ctx) {
        boolean preview = HudStyleRuntime.editorPreview();
        if (!radar.get() || (mc.player == null && !preview)) return;
        int size = 76;
        int x0 = mc.getWindow().getScaledWidth() - size - 6, y0 = 6;
        Hud.bg(ctx, x0, y0, size, size);
        int cx = x0 + size / 2, cy = y0 + size / 2;
        ctx.fill(x0 + size / 2, y0 + 2, x0 + size / 2 + 1, y0 + size - 2, 0x30FFFFFF);
        ctx.fill(x0 + 2, y0 + size / 2, x0 + size - 2, y0 + size / 2 + 1, 0x30FFFFFF);

        if (preview) {
            int[][] pts = {{cx + 14, cy - 10, 0xFF55FF55}, {cx - 16, cy + 12, 0xFFFF5555}};
            for (int[] p : pts) {
                ctx.fill(p[0] - 2, p[1] - 2, p[0] + 2, p[1] + 2, 0xFF000000);
                ctx.fill(p[0] - 1, p[1] - 1, p[0] + 1, p[1] + 1, p[2]);
            }
            ctx.fill(cx - 1, cy - 1, cx + 2, cy + 2, Theme.TEXT);
            return;
        }

        double yaw = Math.toRadians(mc.player.getYaw());
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        double rx = -Math.cos(yaw), rz = -Math.sin(yaw);
        double range = radarRange.get(), half = size / 2.0 - 4;
        String dim = WaypointManager.dimId();

        for (Waypoint w : WaypointManager.current()) {
            if (!w.visible || !dim.equals(w.dim)) continue;
            double dx = w.x + 0.5 - mc.player.getX(), dz = w.z + 0.5 - mc.player.getZ();
            double right = dx * rx + dz * rz, up = dx * fx + dz * fz;
            double d = Math.hypot(right, up);
            double k = d > range ? range / d : 1.0;
            int px = (int) (cx + right * k * half / range);
            int py = (int) (cy - up * k * half / range);
            ctx.fill(px - 2, py - 2, px + 2, py + 2, 0xFF000000);
            ctx.fill(px - 1, py - 1, px + 1, py + 1, w.color);
        }
        ctx.fill(cx - 1, cy - 1, cx + 2, cy + 2, Theme.TEXT);
    }
}
