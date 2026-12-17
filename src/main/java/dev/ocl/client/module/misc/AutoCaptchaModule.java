package dev.ocl.client.module.misc;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Toasts;
import dev.ocl.client.util.captcha.CaptchaSolverManager;
import net.minecraft.block.MapColor;
import net.minecraft.component.type.MapIdComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.map.MapState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Авто-капча FunTime: находит доску из карт в рамках перед игроком,
 * склеивает карты в одну картинку (как FlayerCaptcha), отправляет локальному
 * YOLO-решателю (Flask /solve) и пишет распознанные цифры в чат.
 * Решатель запускается автоматически при включении модуля.
 */
public class AutoCaptchaModule extends Module {
    public static AutoCaptchaModule INSTANCE;

    private final BoolSetting notify = add(new BoolSetting("Уведомления в игре", true));
    private final NumberSetting maxDist = add(new NumberSetting("Макс. дистанция до рамок", 8, 2, 16, 1));
    private final NumberSetting answerDelay = add(new NumberSetting("Задержка перед ответом (мс)", 600, 0, 5000, 100));
    private final ButtonSetting restartBtn = add(new ButtonSetting("Перезапустить решатель", this::restartSolver));

    private final CaptchaSolverManager solver = new CaptchaSolverManager();

    private int scanTimer;
    private boolean solving;
    private String pendingHash;
    private long pendingSince;
    private byte[] pendingPng;
    private String lastSolvedHash;
    private long lastSolvedAt;
    private long retryAfter;
    private long answerCooldownUntil;

    private String queuedAnswer;
    private String queuedHash;
    private int queuedTicks;

    private static final class FrameInfo {
        final BlockPos pos;
        final Direction facing;
        final int rotation;
        final byte[] colors;
        final int mapId;

        FrameInfo(BlockPos pos, Direction facing, int rotation, byte[] colors, int mapId) {
            this.pos = pos;
            this.facing = facing;
            this.rotation = rotation;
            this.colors = colors;
            this.mapId = mapId;
        }
    }

    private static final class Cluster {
        final Direction facing;
        final List<FrameInfo> frames = new ArrayList<>();

        Cluster(Direction facing) {
            this.facing = facing;
        }
    }

    public AutoCaptchaModule() {
        super("Авто-капча",
                "Распознаёт капчу FunTime из карт в рамках перед игроком и отправляет ответ в чат (локальный YOLO-решатель стартует сам)",
                Category.UTIL);
        INSTANCE = this;
        solver.setListener(this::onSolverState);
        setEnabled(true);
    }

    @Override
    public void onEnable() {
        resetState();
        solver.start("");
    }

    @Override
    public void onDisable() {
        resetState();
        solver.stop();
    }

    /** Вызывается при закрытии игры. */
    public void shutdown() {
        solver.stop();
    }

    /** Вызывается при выходе с сервера, чтобы не отправить ответ в следующем мире. */
    public static void onLeaveEvent() {
        AutoCaptchaModule m = INSTANCE;
        if (m != null) m.resetState();
    }

    private void restartSolver() {
        resetState();
        if (notify.get()) Toasts.push("Авто-капча: перезапуск решателя…");
        Thread t = new Thread(() -> solver.restart(""), "OCL-AutoCaptcha-Restart");
        t.setDaemon(true);
        t.start();
    }

    private void onSolverState(CaptchaSolverManager.State state, String message) {
        mc.execute(() -> {
            if (!isEnabled() || !notify.get()) {
                // ошибку показываем, даже если уведомления выключены? нет — только по настройке
                return;
            }
            switch (state) {
                case PREPARING, STARTING -> {
                    if (message != null && !message.isBlank()) Toasts.push("Авто-капча: " + message);
                }
                case READY -> Toasts.push("Авто-капча: решатель готов");
                case ERROR -> {
                    if (message != null && !message.isBlank()) Toasts.push("Авто-капча: " + message);
                }
                default -> {}
            }
        });
    }

    private void resetState() {
        resetScan();
        solving = false;
        lastSolvedHash = null;
        lastSolvedAt = 0;
        retryAfter = 0;
        answerCooldownUntil = 0;
        queuedAnswer = null;
        queuedHash = null;
        queuedTicks = 0;
    }

    private void resetScan() {
        scanTimer = 0;
        pendingHash = null;
        pendingPng = null;
        pendingSince = 0;
    }

    @Override
    public void onTick() {
        long now = System.currentTimeMillis();
        if (queuedAnswer != null) {
            if (queuedTicks > 0) queuedTicks--;
            if (queuedTicks <= 0) {
                String ans = queuedAnswer;
                String hash = queuedHash;
                queuedAnswer = null;
                queuedHash = null;
                if (mc.player != null && mc.getNetworkHandler() != null && !ans.isEmpty()) {
                    mc.getNetworkHandler().sendChatMessage(ans);
                    lastSolvedHash = hash;
                    lastSolvedAt = now;
                    answerCooldownUntil = now + 3000L;
                    if (notify.get()) Toasts.push("Авто-капча: ответ " + ans);
                }
            }
        }
        if (mc.world == null || mc.player == null) {
            resetScan();
            return;
        }
        if (solving || queuedAnswer != null || now < answerCooldownUntil || now < retryAfter) return;
        if (!solver.isReady()) return;
        if (++scanTimer < 4) return;
        scanTimer = 0;
        scanAndSolve(now);
    }

    private void scanAndSolve(long now) {
        double collectRadius = maxDist.get() + 8.0;
        List<FrameInfo> frames = new ArrayList<>();
        double px = mc.player.getX();
        double py = mc.player.getY();
        double pz = mc.player.getZ();

        for (Entity e : mc.world.getEntities()) {
            if (!(e instanceof ItemFrameEntity frame)) continue;
            if (!frame.containsMap()) continue;
            ItemStack stack = frame.getHeldItemStack();
            if (stack.isEmpty()) continue;
            MapIdComponent mapId = frame.getMapId(stack);
            if (mapId == null) continue;
            Direction facing = frame.getHorizontalFacing();
            if (facing.getAxis() == Direction.Axis.Y) continue;
            MapState state = mc.world.getMapState(mapId);
            if (state == null || state.colors == null || state.colors.length < 16384) continue;
            BlockPos pos = frame.getBlockPos();
            double dx = pos.getX() - px;
            double dy = pos.getY() - py;
            double dz = pos.getZ() - pz;
            if (Math.sqrt(dx * dx + dy * dy + dz * dz) > collectRadius) continue;
            frames.add(new FrameInfo(pos, facing, frame.getRotation(), state.colors, mapId.id()));
        }

        if (frames.isEmpty()) {
            pendingHash = null;
            pendingPng = null;
            return;
        }

        Direction playerFacing = mc.player.getHorizontalFacing();
        Cluster best = null;
        double bestDist = Double.MAX_VALUE;
        for (Cluster c : clusterFrames(frames)) {
            if (c.facing.getOpposite() != playerFacing) continue;
            double minDist = minDistance(c, px, py, pz);
            if (minDist > maxDist.get()) continue;
            if (!inFront(c, playerFacing, px, pz)) continue;
            if (minDist < bestDist) {
                bestDist = minDist;
                best = c;
            }
        }
        if (best == null) {
            pendingHash = null;
            pendingPng = null;
            return;
        }

        byte[] png;
        try {
            png = renderBoard(best);
        } catch (Throwable t) {
            pendingHash = null;
            pendingPng = null;
            return;
        }
        String hash = sha256(png);
        if (hash.equals(lastSolvedHash) && now - lastSolvedAt < 45_000L) return;

        if (!hash.equals(pendingHash)) {
            pendingHash = hash;
            pendingSince = now;
            pendingPng = png;
            return;
        }
        pendingPng = png;
        if (now - pendingSince < 450L) return;

        // Доска стабильна — отправляем на решение в фоновом потоке
        final byte[] image = png;
        final String finalHash = hash;
        solving = true;
        pendingHash = null;
        pendingPng = null;
        Thread t = new Thread(() -> {
            String result = null;
            String error = null;
            try {
                result = solver.solve(image);
            } catch (Throwable ex) {
                error = ex.getMessage() == null ? ex.toString() : ex.getMessage();
            }
            final String r = result;
            final String er = error;
            mc.execute(() -> onSolveResult(r, er, finalHash));
        }, "OCL-AutoCaptcha-Solve");
        t.setDaemon(true);
        t.start();
    }

    private void onSolveResult(String result, String error, String hash) {
        solving = false;
        if (!isEnabled() || mc.player == null || mc.world == null) return;
        long now = System.currentTimeMillis();
        if (error != null) {
            retryAfter = now + 2500L;
            if (notify.get()) Toasts.push("Авто-капча: ошибка решателя");
            return;
        }
        String ans = result == null ? "" : result.replaceAll("[^0-9]", "");
        if (ans.isEmpty()) {
            retryAfter = now + 2500L;
            if (notify.get()) Toasts.push("Авто-капча: не удалось распознать цифры");
            return;
        }
        queuedAnswer = ans;
        queuedHash = hash;
        queuedTicks = Math.max(0, (answerDelay.getInt() + 49) / 50);
    }

    // ------------------------------------------------------------------ поиск доски

    private static List<Cluster> clusterFrames(List<FrameInfo> frames) {
        List<Cluster> out = new ArrayList<>();
        boolean[] used = new boolean[frames.size()];
        for (int i = 0; i < frames.size(); i++) {
            if (used[i]) continue;
            FrameInfo start = frames.get(i);
            Cluster cluster = new Cluster(start.facing);
            ArrayDeque<Integer> queue = new ArrayDeque<>();
            used[i] = true;
            queue.add(i);
            while (!queue.isEmpty()) {
                FrameInfo cur = frames.get(queue.poll());
                cluster.frames.add(cur);
                for (int j = 0; j < frames.size(); j++) {
                    if (used[j]) continue;
                    FrameInfo other = frames.get(j);
                    if (other.facing == cur.facing && isNeighbor(cur, other)) {
                        used[j] = true;
                        queue.add(j);
                    }
                }
            }
            out.add(cluster);
        }
        return out;
    }

    private static boolean isNeighbor(FrameInfo a, FrameInfo b) {
        int dx = Math.abs(a.pos.getX() - b.pos.getX());
        int dy = Math.abs(a.pos.getY() - b.pos.getY());
        int dz = Math.abs(a.pos.getZ() - b.pos.getZ());
        if (dx + dy + dz != 1) return false;
        Direction.Axis axis = a.facing.getAxis();
        if (axis == Direction.Axis.Y) return dy == 0;
        if (axis == Direction.Axis.X) return dx == 0;
        return dz == 0;
    }

    private static double minDistance(Cluster c, double px, double py, double pz) {
        double min = Double.MAX_VALUE;
        for (FrameInfo f : c.frames) {
            double dx = f.pos.getX() - px;
            double dy = f.pos.getY() - py;
            double dz = f.pos.getZ() - pz;
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < min) min = d;
        }
        return min;
    }

    private static boolean inFront(Cluster c, Direction playerFacing, double px, double pz) {
        double cx = 0, cz = 0;
        for (FrameInfo f : c.frames) {
            cx += f.pos.getX();
            cz += f.pos.getZ();
        }
        cx = cx / c.frames.size() - px;
        cz = cz / c.frames.size() - pz;
        double dot = cx * playerFacing.getOffsetX() + cz * playerFacing.getOffsetZ();
        return dot > 0.0;
    }

    // ------------------------------------------------------------------ склейка картинки

    private static byte[] renderBoard(Cluster c) throws Exception {
        boolean upDown = c.facing == Direction.UP || c.facing == Direction.DOWN;
        int firstX = c.frames.get(0).pos.getX();
        boolean allXSame = true;
        for (FrameInfo f : c.frames) {
            if (f.pos.getX() != firstX) {
                allXSame = false;
                break;
            }
        }
        // Как в FlayerCaptcha ImageUtils: heightKey = z для up/down, иначе y;
        // widthKey = z, если heightKey == y и все x одинаковые, иначе x.
        boolean heightIsZ = upDown;
        boolean widthIsZ = !heightIsZ && allXSame;

        Comparator<Integer> widthOrder = (c.facing == Direction.SOUTH || c.facing == Direction.WEST)
                ? Comparator.naturalOrder()
                : Comparator.reverseOrder();
        TreeSet<Integer> widthVals = new TreeSet<>(widthOrder);
        TreeSet<Integer> heightVals = new TreeSet<>(Comparator.reverseOrder());
        for (FrameInfo f : c.frames) {
            widthVals.add(widthIsZ ? f.pos.getZ() : f.pos.getX());
            heightVals.add(heightIsZ ? f.pos.getZ() : f.pos.getY());
        }
        Map<Integer, Integer> widthMap = new HashMap<>();
        int idx = 0;
        for (int v : widthVals) widthMap.put(v, idx++);
        Map<Integer, Integer> heightMap = new HashMap<>();
        idx = 0;
        for (int v : heightVals) heightMap.put(v, idx++);

        int cols = widthVals.size();
        int rows = heightVals.size();
        int cw = cols * 128;
        int ch = rows * 128;
        int[] canvas = new int[cw * ch];

        for (FrameInfo f : c.frames) {
            int[] tile = renderTile(f);
            int left = widthMap.get(widthIsZ ? f.pos.getZ() : f.pos.getX()) * 128;
            int top = heightMap.get(heightIsZ ? f.pos.getZ() : f.pos.getY()) * 128;
            for (int y = 0; y < 128; y++) {
                System.arraycopy(tile, y * 128, canvas, (top + y) * cw + left, 128);
            }
        }

        BufferedImage img = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0, 0, cw, ch, canvas, 0, cw);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    /** Карта 128x128 из цветов MapState, повёрнутая по правилам FlayerCaptcha (sharp.rotate — по часовой). */
    private static int[] renderTile(FrameInfo f) {
        int[] src = new int[16384];
        for (int i = 0; i < 16384; i++) {
            int id = f.colors[i] & 0xFF;
            if (id < 4) {
                src[i] = 0;
            } else {
                int rgb = MapColor.getRenderColor(id);
                src[i] = 0xFF000000 | (rgb & 0xFFFFFF);
            }
        }
        int rot = f.rotation;
        if (f.facing == Direction.UP) rot -= 2;
        int turns = ((rot % 4) + 4) % 4;
        if (turns == 0) return src;

        int[] dst = new int[16384];
        for (int y = 0; y < 128; y++) {
            for (int x = 0; x < 128; x++) {
                int v = src[y * 128 + x];
                int dx, dy;
                switch (turns) {
                    case 1 -> { dx = 127 - y; dy = x; }          // 90° по часовой
                    case 2 -> { dx = 127 - x; dy = 127 - y; }    // 180°
                    default -> { dx = y; dy = 127 - x; }         // 270° по часовой
                }
                dst[dy * 128 + dx] = v;
            }
        }
        return dst;
    }

    private static String sha256(byte[] data) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(java.util.Arrays.hashCode(data));
        }
    }
}
