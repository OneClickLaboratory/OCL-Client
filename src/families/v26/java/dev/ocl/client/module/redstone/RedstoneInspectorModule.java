package dev.ocl.client.module.redstone;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Hud;
import dev.ocl.client.util.Lines;
import dev.ocl.client.util.WorldRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import dev.ocl.client.util.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.ObserverBlock;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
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
                || b instanceof ObserverBlock || b instanceof PistonBaseBlock || b instanceof HopperBlock
                || b instanceof DispenserBlock || s.isSignalSource()
                || s.hasProperty(BlockStateProperties.POWERED) || s.hasProperty(BlockStateProperties.POWER)
                || s.hasProperty(BlockStateProperties.TRIGGERED) || s.hasProperty(BlockStateProperties.EXTENDED);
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
        r.add("Получает сигнал: " + mc.level.getBestNeighborSignal(pos));
        if (s.hasProperty(BlockStateProperties.POWER)) r.add("Сила сигнала: " + s.getValue(BlockStateProperties.POWER));
        if (s.hasProperty(BlockStateProperties.DELAY)) {
            int d = s.getValue(BlockStateProperties.DELAY);
            r.add("Задержка: " + d + " " + (d == 1 ? "тик" : "тика") + " редстоуна (" + d * 2 + " игровых)");
        }
        if (s.hasProperty(BlockStateProperties.MODE_COMPARATOR)) {
            String mode = s.getValue(BlockStateProperties.MODE_COMPARATOR).getSerializedName();
            r.add("Режим: " + (mode.equals("subtract") ? "вычитание" : "сравнение"));
            BlockEntity be = mc.level.getBlockEntity(pos);
            if (be instanceof ComparatorBlockEntity cb) r.add("Выход: " + cb.getOutputSignal());
        }
        if (s.hasProperty(BlockStateProperties.POWERED)) r.add("Включён: " + yn(s.getValue(BlockStateProperties.POWERED)));
        if (s.hasProperty(BlockStateProperties.LIT)) r.add("Горит: " + yn(s.getValue(BlockStateProperties.LIT)));
        if (s.hasProperty(BlockStateProperties.LOCKED)) r.add("Заблокирован: " + yn(s.getValue(BlockStateProperties.LOCKED)));
        if (s.hasProperty(BlockStateProperties.EXTENDED)) r.add("Выдвинут: " + yn(s.getValue(BlockStateProperties.EXTENDED)));
        if (s.hasProperty(BlockStateProperties.TRIGGERED)) r.add("Сработал: " + yn(s.getValue(BlockStateProperties.TRIGGERED)));
        if (s.hasProperty(BlockStateProperties.ENABLED)) r.add("Включена: " + yn(s.getValue(BlockStateProperties.ENABLED)));
        if (s.hasProperty(BlockStateProperties.INVERTED)) r.add("Инвертирован: " + yn(s.getValue(BlockStateProperties.INVERTED)));
        if (s.hasProperty(BlockStateProperties.NOTE)) r.add("Нота: " + s.getValue(BlockStateProperties.NOTE));
        Direction out = outputDirection(s);
        if (out != null) r.add("Выдаёт сигнал: " + dir(out));
        else if (s.hasProperty(BlockStateProperties.FACING)) r.add("Направление: " + dir(s.getValue(BlockStateProperties.FACING)));
        return r;
    }

    @Override
    public void renderHud(GuiGraphicsExtractor ctx) {
        if (!panel.get() || mc.level == null || mc.player == null) return;
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        BlockPos pos = hit.getBlockPos();
        BlockState s = mc.level.getBlockState(pos);
        if (!isRedstone(s)) return;

        List<String> lines = describe(pos, s);
        Font tr = mc.font;
        int w = 0;
        for (String l : lines) w = Math.max(w, tr.width(l));
        w += 14;
        int h = 8 + lines.size() * 10;
        lastW = w;
        lastH = h;

        int[] b = hudBounds();
        Hud.panel(ctx, b[0], b[1], w, h);
        int y = b[1] + 5;
        for (int i = 0; i < lines.size(); i++) {
            ctx.text(tr, lines.get(i), b[0] + 7, y, i == 0 ? Theme.TEXT : Theme.TEXT_DIM, i == 0);
            y += 10;
        }
    }

    // ---------------------------------------------------------------- мир: числа и стрелки

    /** Куда блок «выдаёт» сигнал или действие. null — стрелка не нужна. */
    private static Direction outputDirection(BlockState s) {
        Block b = s.getBlock();
        if (b instanceof RepeaterBlock || b instanceof ComparatorBlock) {
            return s.getValue(BlockStateProperties.HORIZONTAL_FACING).getOpposite();
        }
        if (b instanceof ObserverBlock) return s.getValue(BlockStateProperties.FACING).getOpposite();
        if (b instanceof PistonBaseBlock || b instanceof DispenserBlock) return s.getValue(BlockStateProperties.FACING);
        if (b instanceof HopperBlock) return s.getValue(BlockStateProperties.FACING_HOPPER);
        return null;
    }

    @Override
    public void renderWorld(WorldRenderContext c) {
        if (mc.level == null || mc.player == null || (!dust.get() && !arrows.get())) return;
        PoseStack m = WorldCompat.matrices(c);
        MultiBufferSource vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Camera cam = WorldCompat.camera(c);
        Vec3 cp = Compat.cameraPos(cam);
        Font tr = mc.font;
        VertexConsumer lines = vcp.getBuffer(WorldCompat.lines());

        int r = radius.getInt();
        BlockPos center = mc.player.blockPosition();
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        int r2 = r * r;
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r2) continue;
                    mp.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    BlockState s = mc.level.getBlockState(mp);
                    if (s.isAir()) continue;
                    Block b = s.getBlock();
                    if (dust.get() && b instanceof RedstoneWireBlock) {
                        drawPower(m, vcp, tr, cam, cp, mp, s.getValue(BlockStateProperties.POWER));
                    } else if (arrows.get()) {
                        Direction d = outputDirection(s);
                        if (d != null) drawArrow(m, lines, cp, mp, d, b instanceof RepeaterBlock || b instanceof ComparatorBlock);
                    }
                }
            }
        }
    }

    private void drawPower(PoseStack m, MultiBufferSource vcp, Font tr, Camera cam, Vec3 cp,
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
        m.pushPose();
        m.translate(pos.getX() + 0.5 - cp.x, pos.getY() + 0.35 - cp.y, pos.getZ() + 0.5 - cp.z);
        m.mulPose(new org.joml.Matrix4f().rotation(cam.rotation()));
        float k = (float) (0.02 * size.get());
        m.scale(k, -k, k);
        Matrix4f mat = m.last().pose();
        Mc26.drawInBatch(tr, text, -tr.width(text) / 2f, -4, col, true, mat, vcp,
                through.get() ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.NORMAL,
                0x40000000, 0xF000F0);
        m.popPose();
    }

    private void drawArrow(PoseStack m, VertexConsumer vc, Vec3 cp, BlockPos pos, Direction d, boolean low) {
        double cx = pos.getX() + 0.5 - cp.x;
        double cy = pos.getY() + (low ? 0.2 : 0.5) - cp.y;
        double cz = pos.getZ() + 0.5 - cp.z;
        double dx = d.getStepX(), dy = d.getStepY(), dz = d.getStepZ();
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
