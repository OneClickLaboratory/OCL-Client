package dev.ocl.client.module.render;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.player.FriendsModule;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.setting.Setting;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * FT Helper (порт Pulse): предпросмотр зоны действия донат-предметов в руке.
 * Трапка, пласт, кольца дезориентации/явной пыли и таймер действия трапки.
 */
public class FtHelperModule extends Module {
    public static FtHelperModule INSTANCE;

    private final BoolSetting trapka = add(new BoolSetting("Трапка", true));
    private final BoolSetting kelp = add(new BoolSetting("Пласт", true));
    private final BoolSetting disorientation = add(new BoolSetting("Дезориентация", true));
    private final BoolSetting explicitDust = add(new BoolSetting("Явная пыль", true));
    private final BoolSetting snowball = add(new BoolSetting("Снежок заморозки", true));
    private final BoolSetting actionTimer = add(new BoolSetting("Таймер действия", true));
    private final BoolSetting dragonZone = add(new BoolSetting("Зона драконьей трапки", false));
    private final NumberSetting lineWidth = add(new NumberSetting("Жирность линии", 2.5, 0.5, 10.0, 0.5));
    private final BoolSetting clientColor = add(new BoolSetting("Цвет клиента", true));
    private final ColorSetting customColor = add(new ColorSetting("Кастомный цвет", 0xFFFFFF));

    /** Состояние таймера трапки. */
    private boolean active;
    private long startedAt;
    private int scrapCount;
    private long dragonSoundAt;
    private boolean dragonMode;
    private boolean wasCooling;

    public FtHelperModule() {
        super("FT Helper", "Предпросмотр зоны действия донат-предметов", Category.UTIL);
        INSTANCE = this;
    }

    @Override
    public List<Setting> getVisibleSettings() {
        List<Setting> result = new ArrayList<>();
        for (Setting s : getSettings()) {
            if (s.hidden) continue;
            if (s == customColor && clientColor.get()) continue;
            result.add(s);
        }
        return result;
    }

    /** Из миксина на пакет звука (главный поток). */
    public static void onSound(String soundId) {
        FtHelperModule m = INSTANCE;
        if (m == null || !m.isEnabled()) return;
        if ("entity.ender_dragon.growl".equals(soundId)) {
            m.dragonSoundAt = System.currentTimeMillis();
        }
    }

    @Override
    public void onTick() {
        if (mc.world == null || mc.player == null) return;
        if (!actionTimer.get()) return;

        int scraps = countScraps();
        boolean cooling = mc.player.getItemCooldownManager()
                .isCoolingDown(Items.NETHERITE_SCRAP.getDefaultStack());
        if (cooling && !wasCooling) {
            long now = System.currentTimeMillis();
            dragonMode = now - dragonSoundAt < 500L;
            active = true;
            startedAt = now;
        }
        wasCooling = cooling;
        scrapCount = scraps;

        if (active) showTimer();
    }

    /** Суммарное количество осколков незерита в инвентаре (как в Pulse). */
    private int countScraps() {
        int total = 0;
        for (int i = 0; i < mc.player.getInventory().size(); i++) {
            ItemStack stack = mc.player.getInventory().getStack(i);
            if (stack.getItem() == Items.NETHERITE_SCRAP) total += stack.getCount();
        }
        return total;
    }

    private void showTimer() {
        long duration = dragonMode ? 30000L : 15000L;
        long elapsed = System.currentTimeMillis() - startedAt;
        if (elapsed >= duration) {
            active = false;
            dragonMode = false;
            return;
        }
        double remaining = (duration - elapsed) / 1000.0;
        String name = dragonMode ? "Драконья трапка" : "Трапка";
        String text = String.format(Locale.ROOT, "%s закончится через §b%.1f§f сек.", name, remaining);
        mc.inGameHud.setOverlayMessage(Text.literal(text), false);
    }

    @Override
    public void renderWorld(WorldRenderContext c) {
        if (mc.world == null || mc.player == null) return;
        MatrixStack matrices = WorldCompat.matrices(c);
        if (matrices == null) return;
        float tickDelta = Compat.tickDelta(mc);
        Item main = mc.player.getMainHandStack().getItem();
        Item off = mc.player.getOffHandStack().getItem();

        if (trapka.get() && (main == Items.NETHERITE_SCRAP || off == Items.NETHERITE_SCRAP)) {
            renderTrapka(matrices);
        }
        if (kelp.get() && (main == Items.DRIED_KELP || off == Items.DRIED_KELP)) {
            renderKelp(matrices);
        }
        if (disorientation.get() && (main == Items.ENDER_EYE || off == Items.ENDER_EYE)) {
            renderRing(matrices, tickDelta);
        }
        if (explicitDust.get() && (main == Items.SUGAR || off == Items.SUGAR)) {
            renderRing(matrices, tickDelta);
        }
        // «Снежок заморозки» в Pulse пока не имеет отрисовки (пустой метод).
        if (snowball.get() && (main == Items.SNOWBALL || off == Items.SNOWBALL)) {
            // заглушка для совместимости с настройкой
        }
    }

    /** Цвет построений: цвет клиента, иначе кастомный цвет. */
    private int color() {
        if (clientColor.get()) return Theme.ACCENT;
        return 0xFF000000 | (customColor.get() & 0xFFFFFF);
    }

    private void renderTrapka(MatrixStack matrices) {
        BlockPos base = mc.player.getBlockPos();
        int x = base.getX(), y = base.getY(), z = base.getZ();
        Box inner;
        Box render;
        if (dragonZone.get()) {
            inner = new Box(x - 3, y, z - 3, x + 4, y + 6, z + 4);
            render = new Box(x - 2.99, y + 0.01, z - 2.99, x + 3.99, y + 5.99, z + 3.99);
        } else {
            inner = new Box(x - 2, y, z - 2, x + 3, y + 4, z + 3);
            render = new Box(x - 1.99, y + 0.01, z - 1.99, x + 2.99, y + 3.99, z + 2.99);
        }
        int rgb = color();
        if (hasEnemyInBox(inner)) rgb = 0xFF00FF00;
        WorldCompat.fillBox(matrices, render, rgb);
    }

    private void renderKelp(MatrixStack matrices) {
        BlockPos origin = mc.player.getBlockPos();
        float yaw = mc.player.getYaw();
        float pitch = mc.player.getPitch();
        int baseColor = color();
        boolean zone = dragonZone.get();

        if (Math.abs(pitch) > 45.0F) {
            Box inner;
            Box render;
            if (pitch < -45.0F) {
                if (zone) {
                    inner = rel(origin, -3, 3, -3, 4, 7, 4);
                    render = rel(origin, -2.99, 3.01, -2.99, 3.99, 6.99, 3.99);
                } else {
                    inner = rel(origin, -2, 3, -2, 3, 5, 3);
                    render = rel(origin, -1.99, 3.01, -1.99, 2.99, 4.99, 2.99);
                }
            } else {
                if (zone) {
                    inner = rel(origin, -3, -3, -3, 4, -1, 4);
                    render = rel(origin, -2.99, -2.99, -2.99, 3.99, -1.01, 3.99);
                } else {
                    inner = rel(origin, -2, -3, -2, 3, -1, 3);
                    render = rel(origin, -1.99, -2.99, -1.99, 2.99, -1.01, 2.99);
                }
            }
            int rgb = hasEnemyInBox(inner) ? 0xFF00FF00 : baseColor;
            WorldCompat.fillBox(matrices, render, rgb);
            return;
        }

        float yawNorm = ((yaw % 360.0F) + 360.0F) % 360.0F;
        final float tol = 22.0F;
        boolean near45 = Math.abs(yawNorm - 45.0F) < tol;
        boolean near135 = Math.abs(yawNorm - 135.0F) < tol;
        boolean near225 = Math.abs(yawNorm - 225.0F) < tol;
        boolean near315 = Math.abs(yawNorm - 315.0F) < tol;

        if (near45 || near135 || near225 || near315) {
            int dx, dz;
            if (near45) { dx = -3; dz = 2; }
            else if (near135) { dx = -3; dz = -2; }
            else if (near225) { dx = 2; dz = -2; }
            else { dx = 2; dz = 2; }

            BlockPos base = origin.add(dx, -1, dz);
            int lo = zone ? -3 : -2;
            int hi = zone ? 3 : 2;
            int height = zone ? 7 : 5;
            boolean diagonalA = !near45 && !near225; // 135 или 315
            List<BlockPos> blocks = new ArrayList<>();
            for (int x = lo; x <= hi; x++) {
                for (int y = 0; y < height; y++) {
                    if (diagonalA) {
                        blocks.add(base.add(x, y, -x));
                        blocks.add(base.add(x + 1, y, -x));
                    }
                    blocks.add(base.add(x, y, x));
                    blocks.add(base.add(x + 1, y, x));
                }
            }
            int rgb = hasEnemyInBlocks(blocks) ? 0xFF00FF00 : baseColor;
            WorldCompat.fillBlockSet(matrices, blocks, rgb);
            return;
        }

        int offsetX, offsetZ, quadrant;
        if (yawNorm >= 315.0F || yawNorm < 45.0F) {
            offsetX = 0; offsetZ = 3; quadrant = 0;
        } else if (yawNorm >= 45.0F && yawNorm < 135.0F) {
            offsetX = -3; offsetZ = 0; quadrant = 90;
        } else if (yawNorm >= 135.0F && yawNorm < 225.0F) {
            offsetX = 0; offsetZ = -3; quadrant = 180;
        } else {
            offsetX = 3; offsetZ = 0; quadrant = 270;
        }
        BlockPos base = origin.add(offsetX, -1, offsetZ);
        Box inner;
        Box render;
        if (quadrant != 180) {
            if (zone) {
                inner = rel(base, -1, 0, -3, 1, 7, 4);
                render = rel(base, -0.99, 0.01, -2.99, 0.99, 6.99, 3.99);
            } else {
                inner = rel(base, -1, 0, -2, 1, 5, 3);
                render = rel(base, -0.99, 0.01, -1.99, 0.99, 4.99, 2.99);
            }
        } else {
            if (zone) {
                inner = rel(base, -3, 0, -1, 4, 7, 1);
                render = rel(base, -2.99, 0.01, -0.99, 3.99, 6.99, 0.99);
            } else {
                inner = rel(base, -2, 0, -1, 3, 5, 1);
                render = rel(base, -1.99, 0.01, -0.99, 2.99, 4.99, 0.99);
            }
        }
        int rgb = hasEnemyInBox(inner) ? 0xFF00FF00 : baseColor;
        WorldCompat.fillBox(matrices, render, rgb);
    }

    private static Box rel(BlockPos base, double x0, double y0, double z0,
                           double x1, double y1, double z1) {
        return new Box(base.getX() + x0, base.getY() + y0, base.getZ() + z0,
                base.getX() + x1, base.getY() + y1, base.getZ() + z1);
    }

    private void renderRing(MatrixStack matrices, float tickDelta) {
        Vec3d center = mc.player.getLerpedPos(tickDelta);
        int rgb = hasEnemyWithin(center, 10.0) ? 0xFF00FF00 : 0xFFFFFFFF;
        WorldCompat.drawRadiusRing(matrices, center, 10.0F, 64, rgb, 0.1F);
    }

    private boolean isEnemy(PlayerEntity player) {
        if (player == mc.player) return false;
        if (FriendsModule.isFriend(player.getName().getString())) return false;
        if (player.isInvisible()) {
            boolean armor = false;
            for (int i = 0; i < 4; i++) {
                if (!Compat.armorGet(player, i).isEmpty()) {
                    armor = true;
                    break;
                }
            }
            if (!armor) return false;
        }
        return true;
    }

    private boolean hasEnemyInBox(Box box) {
        for (PlayerEntity player : mc.world.getPlayers()) {
            if (!isEnemy(player)) continue;
            if (box.intersects(player.getBoundingBox())) return true;
        }
        return false;
    }

    private boolean hasEnemyWithin(Vec3d center, double radius) {
        double radiusSq = radius * radius;
        for (PlayerEntity player : mc.world.getPlayers()) {
            if (!isEnemy(player)) continue;
            if (player.squaredDistanceTo(center) <= radiusSq) return true;
        }
        return false;
    }

    private boolean hasEnemyInBlocks(List<BlockPos> blocks) {
        Set<BlockPos> set = new HashSet<>(blocks);
        for (PlayerEntity player : mc.world.getPlayers()) {
            if (player == mc.player) continue;
            if (FriendsModule.isFriend(player.getName().getString())) continue;
            if (set.contains(player.getBlockPos())) return true;
        }
        return false;
    }
}
