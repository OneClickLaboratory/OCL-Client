package dev.ocl.client.module.redstone;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Hud;
import dev.ocl.client.util.Lines;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ComparatorBlock;
import net.minecraft.block.DispenserBlock;
import net.minecraft.block.HopperBlock;
import net.minecraft.block.ObserverBlock;
import net.minecraft.block.PistonBlock;
import net.minecraft.block.RedstoneWireBlock;
import net.minecraft.block.RepeaterBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.ComparatorBlockEntity;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.state.property.Properties;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Redstone Inspector: панель у прицела с состоянием редстоун-блока (сила сигнала, задержка, режим…),
 * числа силы сигнала над пылью и стрелки направления на наблюдателях, поршнях, воронках и т.д.
 */
public class RedstoneInspectorModule extends Module {
    public static RedstoneInspectorModule INSTANCE;

    private final BoolSetting panel = add(new BoolSetting("Панель у прицела", true));
    private final BoolSetting dust = add(new BoolSetting("Числа над пылью", true));
    private final BoolSetting arrows = add(new BoolSetting("Стрелки направления", true));
    private final NumberSetting radius = add(new NumberSetting("Радиус показа", 8, 3, 12, 1));
    private final NumberSetting size = add(new NumberSetting("Размер чисел", 1.0, 0.5, 2.0, 0.1));
    private final BoolSetting through = add(new BoolSetting("Видно сквозь блоки", false));

    private int lastW = 130, lastH = 48;

    public RedstoneInspectorModule() {
        super("Redstone Inspector", "Состояние редстоун-блоков: сила сигнала, задержка, направление", Category.REDSTONE);
        INSTANCE = this;
        enableHudMove();
    }

    // ---------------------------------------------------------------- панель у прицела

    @Override
    public int[] hudBounds() {
        return new int[]{Hud.sw() / 2 + 14, Hud.sh() / 2 + 8, lastW, lastH};
    }

    private static boolean isRedstone(BlockState s) {
        Block b = s.getBlock();
        return b instanceof RedstoneWireBlock || b instanceof RepeaterBlock || b instanceof ComparatorBlock
                || b instanceof ObserverBlock || b instanceof PistonBlock || b instanceof HopperBlock
                || b instanceof DispenserBlock || s.emitsRedstonePower()
                || s.contains(Properties.POWERED) || s.contains(Properties.POWER)
                || s.contains(Properties.TRIGGERED) || s.contains(Properties.EXTENDED);
    }

    private static String yn(boolean v) { return v ? "да" : "нет"; }

    private static String dir(Direction d) {
        return switch (d) {
            case NORTH -> "север";
            case SOUTH -> "юг";
            case EAST -> "восток";
            case WEST -> "запад";
            case UP -> "вверх";
            case DOWN -> "вниз";
        };
    }

    /** Строки панели для блока: пары «название: значение». */
    private List<String> describe(BlockPos pos, BlockState s) {
        List<String> r = new ArrayList<>();
        r.add(s.getBlock().getName().getString());
        r.add("Получает сигнал: " + mc.world.getReceivedRedstonePower(pos));
        if (s.contains(Properties.POWER)) r.add("Сила сигнала: " + s.get(Properties.POWER));
        if (s.contains(Properties.DELAY)) {
            int d = s.get(Properties.DELAY);
            r.add("Задержка: " + d + " " + (d == 1 ? "тик" : "тика") + " редстоуна (" + d * 2 + " игровых)");
        }
        if (s.contains(Properties.COMPARATOR_MODE)) {
            String mode = s.get(Properties.COMPARATOR_MODE).asString();
            r.add("Режим: " + (mode.equals("subtract") ? "вычитание" : "сравнение"));
            BlockEntity be = mc.world.getBlockEntity(pos);
            if (be instanceof ComparatorBlockEntity cb) r.add("Выход: " + cb.getOutputSignal());
        }
        if (s.contains(Properties.POWERED)) r.add("Включён: " + yn(s.get(Properties.POWERED)));
        if (s.contains(Properties.LIT)) r.add("Горит: " + yn(s.get(Properties.LIT)));
        if (s.contains(Properties.LOCKED)) r.add("Заблокирован: " + yn(s.get(Properties.LOCKED)));
        if (s.contains(Properties.EXTENDED)) r.add("Выдвинут: " + yn(s.get(Properties.EXTENDED)));
        if (s.contains(Properties.TRIGGERED)) r.add("Сработал: " + yn(s.get(Properties.TRIGGERED)));
        if (s.contains(Properties.ENABLED)) r.add("Включена: " + yn(s.get(Properties.ENABLED)));
        if (s.contains(Properties.INVERTED)) r.add("Инвертирован: " + yn(s.get(Properties.INVERTED)));
        if (s.contains(Properties.NOTE)) r.add("Нота: " + s.get(Properties.NOTE));
        Direction out = outputDirection(s);
        if (out != null) r.add("Выдаёт сигнал: " + dir(out));
        else if (s.contains(Properties.FACING)) r.add("Направление: " + dir(s.get(Properties.FACING)));
        return r;
    }

    @Override
    public void renderHud(DrawContext ctx) {
        if (HudStyleRuntime.editorPreview()) {
            List<String> lines = List.of("Повторитель", "Получает сигнал: 15", "Задержка: 2 тика редстоуна (4 игровых)",
                    "Включён: да", "Выдаёт сигнал: восток");
            TextRenderer tr = mc.textRenderer;
            int w = 0;
            for (String l : lines) w = Math.max(w, tr.getWidth(l));
            w += 14;
            int h = 8 + lines.size() * 10;
            lastW = w;
            lastH = h;
            int[] b = hudBounds();
            Hud.panel(ctx, b[0], b[1], w, h);
            int y = b[1] + 5;
            for (int i = 0; i < lines.size(); i++) {
                ctx.drawText(tr, lines.get(i), b[0] + 7, y, i == 0 ? Theme.TEXT : Theme.TEXT_DIM, i == 0);
                y += 10;
            }
            return;
        }
        if (!panel.get() || mc.world == null || mc.player == null) return;
        if (!(mc.crosshairTarget instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        BlockPos pos = hit.getBlockPos();
        BlockState s = mc.world.getBlockState(pos);
        if (!isRedstone(s)) return;

        List<String> lines = describe(pos, s);
        TextRenderer tr = mc.textRenderer;
        int w = 0;
        for (String l : lines) w = Math.max(w, tr.getWidth(l));
        w += 14;
        int h = 8 + lines.size() * 10;
        lastW = w;
        lastH = h;

        int[] b = hudBounds();
        Hud.panel(ctx, b[0], b[1], w, h);
        int y = b[1] + 5;
        for (int i = 0; i < lines.size(); i++) {
            ctx.drawText(tr, lines.get(i), b[0] + 7, y, i == 0 ? Theme.TEXT : Theme.TEXT_DIM, i == 0);
            y += 10;
        }
    }

    // ---------------------------------------------------------------- мир: числа и стрелки

    /** Куда блок «выдаёт» сигнал или действие. null — стрелка не нужна. */
    private static Direction outputDirection(BlockState s) {
        Block b = s.getBlock();
        if (b instanceof RepeaterBlock || b instanceof ComparatorBlock) {
            return s.get(Properties.HORIZONTAL_FACING).getOpposite();
        }
        if (b instanceof ObserverBlock) return s.get(Properties.FACING).getOpposite();
        if (b instanceof PistonBlock || b instanceof DispenserBlock) return s.get(Properties.FACING);
        if (b instanceof HopperBlock) return s.get(Properties.HOPPER_FACING);
        return null;
    }

    @Override
    public void renderWorld(WorldRenderContext c) {
        if (mc.world == null || mc.player == null || (!dust.get() && !arrows.get())) return;
        MatrixStack m = WorldCompat.matrices(c);
        VertexConsumerProvider vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Camera cam = WorldCompat.camera(c);
        Vec3d cp = Compat.cameraPos(cam);
        TextRenderer tr = mc.textRenderer;
        VertexConsumer lines = vcp.getBuffer(WorldCompat.lines());

        int r = radius.getInt();
        BlockPos center = mc.player.getBlockPos();
        BlockPos.Mutable mp = new BlockPos.Mutable();
        int r2 = r * r;
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r2) continue;
                    mp.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    BlockState s = mc.world.getBlockState(mp);
                    if (s.isAir()) continue;
                    Block b = s.getBlock();
                    if (dust.get() && b instanceof RedstoneWireBlock) {
                        drawPower(m, vcp, tr, cam, cp, mp, s.get(Properties.POWER));
                    } else if (arrows.get()) {
                        Direction d = outputDirection(s);
                        if (d != null) drawArrow(m, lines, cp, mp, d, b instanceof RepeaterBlock || b instanceof ComparatorBlock);
                    }
                }
            }
        }
    }

    private void drawPower(MatrixStack m, VertexConsumerProvider vcp, TextRenderer tr, Camera cam, Vec3d cp,
                           BlockPos pos, int power) {
        String text = String.valueOf(power);
        int col;
        if (power == 0) {
            col = 0xFF8A8A94;
        } else {
            float t = power / 15f;
            int red = 150 + Math.round(105 * t);
            int green = Math.round(60 * (1f - t));
            col = 0xFF000000 | (red << 16) | (green << 8) | green;
        }
        m.push();
        m.translate(pos.getX() + 0.5 - cp.x, pos.getY() + 0.35 - cp.y, pos.getZ() + 0.5 - cp.z);
        m.multiply(cam.getRotation());
        float k = (float) (0.02 * size.get());
        m.scale(k, -k, k);
        Matrix4f mat = m.peek().getPositionMatrix();
        tr.draw(text, -tr.getWidth(text) / 2f, -4, col, true, mat, vcp,
                through.get() ? TextRenderer.TextLayerType.SEE_THROUGH : TextRenderer.TextLayerType.NORMAL,
                0x40000000, 0xF000F0);
        m.pop();
    }

    private void drawArrow(MatrixStack m, VertexConsumer vc, Vec3d cp, BlockPos pos, Direction d, boolean low) {
        double cx = pos.getX() + 0.5 - cp.x;
        double cy = pos.getY() + (low ? 0.2 : 0.5) - cp.y;
        double cz = pos.getZ() + 0.5 - cp.z;
        double dx = d.getOffsetX(), dy = d.getOffsetY(), dz = d.getOffsetZ();
        double len = 0.42;
        double tx = cx + dx * len, ty = cy + dy * len, tz = cz + dz * len;
        int rgb = 0x2CD8FF;
        Lines.line(m, vc, cx - dx * 0.3, cy - dy * 0.3, cz - dz * 0.3, tx, ty, tz, rgb, 255);

        // оперение: две перпендикулярные оси
        double ax = 0, ay = 1, az = 0;
        if (d.getAxis() == Direction.Axis.Y) { ax = 1; ay = 0; }
        double bx = dy * az - dz * ay, by = dz * ax - dx * az, bz = dx * ay - dy * ax;
        double back = 0.16, wing = 0.11;
        double hx = tx - dx * back, hy = ty - dy * back, hz = tz - dz * back;
        Lines.line(m, vc, tx, ty, tz, hx + ax * wing, hy + ay * wing, hz + az * wing, rgb, 255);
        Lines.line(m, vc, tx, ty, tz, hx - ax * wing, hy - ay * wing, hz - az * wing, rgb, 255);
        Lines.line(m, vc, tx, ty, tz, hx + bx * wing, hy + by * wing, hz + bz * wing, rgb, 255);
        Lines.line(m, vc, tx, ty, tz, hx - bx * wing, hy - by * wing, hz - bz * wing, rgb, 255);
    }
}
