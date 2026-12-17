package dev.ocl.client.module.player;

import dev.ocl.client.friends.FriendsManager;
import dev.ocl.client.friends.FriendsManager.Friend;
import dev.ocl.client.friends.FriendsManager.Snapshot;
import dev.ocl.client.gui.BindWheelScreen;
import dev.ocl.client.gui.FriendsScreen;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ColorSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.setting.TextSetting;
import dev.ocl.client.module.misc.QuickReportModule;
import dev.ocl.client.util.BindManager;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.Hud;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.Toasts;
import dev.ocl.client.util.WorldCompat;
import dev.ocl.client.waypoint.WaypointManager;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Друзья: список и настройки живут в отдельном меню (кнопка в настройках функции).
 * Здесь: не бить друзей, зелёные nametag, цвет брони друзей, луч «всегда показывает, где друг», список на экране.
 */
public class FriendsModule extends Module {
    public static FriendsModule INSTANCE;

    private final BoolSetting noHit = add(new BoolSetting("Не бить друзей", true));
    private final BoolSetting greenTag = add(new BoolSetting("Nametag друзей цветной", true));
    private final ColorSetting tagColor = add(new ColorSetting("Цвет nametag друзей", 0x55FF55));
    private final BoolSetting tagMark = add(new BoolSetting("Метка [Друг] в nametag", true));
    private final BoolSetting hpFriends = add(new BoolSetting("Здоровье в nametag друзей", true));
    private final BoolSetting distFriends = add(new BoolSetting("Дистанция в nametag друзей", false));
    private final BoolSetting hpAll = add(new BoolSetting("Здоровье в nametag всех игроков", false));
    private final BoolSetting distAll = add(new BoolSetting("Дистанция в nametag всех игроков", false));
    private final BoolSetting armorMark = add(new BoolSetting("Красить броню друзей", true));
    private final ColorSetting armorColor = add(new ColorSetting("Цвет брони друзей", 0x55FF55));
    private final BoolSetting beams = add(new BoolSetting("Лучи к помеченным друзьям", true));
    private final BoolSetting beamLabel = add(new BoolSetting("Подпись у луча (ник, дистанция, здоровье)", true));
    private final NumberSetting maxDist = add(new NumberSetting("Макс. дистанция луча", 5000, 100, 30000, 100));
    private final BoolSetting hudList = add(new BoolSetting("Список друзей на экране", true));
    private final KeybindSetting menuKey = add(new KeybindSetting("Клавиша: меню друзей", KeybindSetting.NONE));
    private final KeybindSetting toggleKey = add(new KeybindSetting("Клавиша: добавить/убрать друга под прицелом", KeybindSetting.NONE));

    // ---- отправка координат друзьям ----
    private final KeybindSetting coordsKey = add(new KeybindSetting("Клавиша: отправить координаты друзьям", KeybindSetting.NONE));
    private final TextSetting coordsCmd = add(new TextSetting("Команда личного сообщения ({player}, {msg})", "/msg {player} {msg}", 64));
    private final TextSetting coordsText = add(new TextSetting("Текст ({x} {y} {z} {dim})", "Мои координаты: {x} {y} {z} ({dim})", 96));
    private final BoolSetting coordsOnline = add(new BoolSetting("Отправлять только друзьям онлайн", true));
    private final NumberSetting coordsDelay = add(new NumberSetting("Пауза между сообщениями (мс)", 1200, 300, 5000, 100));

    // ---- колесо взаимодействия ----
    private final KeybindSetting wheelKey = add(new KeybindSetting("Клавиша: колесо взаимодействия (на игроке)", KeybindSetting.NONE));
    private final NumberSetting wheelRange = add(new NumberSetting("Дальность выбора игрока (блоков)", 12, 4, 48, 2));
    private final TextSetting tradeCmd = add(new TextSetting("Команда обмена ({player})", "/trade {player}", 64));
    private final TextSetting friendCmd = add(new TextSetting("Команда «в друзья» на сервере ({player}; пусто — только список клиента)", "", 64));

    /** Игроки, которых клиент видит сейчас (обновляется каждый тик, ключ — ник в нижнем регистре). */
    private final Map<String, AbstractClientPlayerEntity> nearby = new HashMap<>();
    private int ticks;
    private final Deque<String> outbox = new ArrayDeque<>();
    private long lastSent;
    private boolean wheelPrev;

    private record Loc(double x, double y, double z, boolean live, long ageMs, float hp) {}

    public FriendsModule() {
        super("Друзья", "Друзья: координаты, здоровье, руки и броня, не бить друзей, цветные nametag, луч к другу. Список и настройки — в меню друзей", Category.PLAYER);
        INSTANCE = this;
        enableHudMove();
        setEnabled(true);
        // кнопки идут первыми в списке настроек
        // (add() кладёт в конец, поэтому порядок в меню: сначала переключатели, затем кнопки — так компактнее)
        add(new ButtonSetting("Открыть меню друзей", () -> mc.setScreen(new FriendsScreen())));
        add(new ButtonSetting("Обозначить всех друзей в мире (лучи)", () -> markAll(true)));
        add(new ButtonSetting("Снять все лучи", () -> markAll(false)));
    }

    private static void markAll(boolean on) {
        for (Friend f : FriendsManager.list()) f.beam = on;
        FriendsManager.save();
    }

    public static boolean isFriend(String name) { return FriendsManager.isFriend(name); }

    // ---------- «не бить друзей» ----------
    public static boolean blocksAttack(Object target) {
        FriendsModule m = INSTANCE;
        if (m == null || !m.isEnabled() || !m.noHit.get()) return false;
        return target instanceof PlayerEntity p && FriendsManager.isFriend(p.getName().getString());
    }

    // ---------- цвет брони друзей (RGB с флагом 0xFF000000; 0 — не красить) ----------
    public static int armorFor(String name) {
        FriendsModule m = INSTANCE;
        if (m == null || !m.isEnabled() || !m.armorMark.get()) return 0;
        Friend f = FriendsManager.get(name);
        if (f == null) return 0;
        return 0xFF000000 | ((f.armorColor >= 0 ? f.armorColor : m.armorColor.get()) & 0xFFFFFF);
    }

    // ---------- nametag ----------
    /** Новый текст nametag или null, если менять не нужно. */
    public static Text nametag(Text original, String name, float hp, float dist) {
        FriendsModule m = INSTANCE;
        if (m == null || !m.isEnabled() || original == null) return null;
        boolean friend = FriendsManager.isFriend(name);
        boolean showHp = friend ? m.hpFriends.get() : m.hpAll.get();
        boolean showDist = friend ? m.distFriends.get() : m.distAll.get();
        boolean recolor = friend && m.greenTag.get();
        boolean mark = friend && m.tagMark.get();
        if (!recolor && !mark && !showHp && !showDist) return null;

        int rgb = m.tagColor.get();
        MutableText out = Text.empty();
        if (mark) out.append(Text.literal("[Друг] ").setStyle(Style.EMPTY.withColor(rgb)));
        MutableText body = original.copy();
        if (recolor) body.setStyle(body.getStyle().withColor(rgb));
        out.append(body);
        if (showHp && hp >= 0) out.append(Text.literal(" ❤ " + fmt(hp)).setStyle(Style.EMPTY.withColor(0xFF5555)));
        if (showDist) out.append(Text.literal(" " + Math.round(dist) + " м").setStyle(Style.EMPTY.withColor(0xAAAAAA)));
        return out;
    }

    private static String fmt(float v) { return (Math.round(v * 10) / 10f) % 1 == 0 ? String.valueOf(Math.round(v)) : String.valueOf(Math.round(v * 10) / 10f); }

    // ---------- тик ----------
    @Override
    public void onTick() {
        if (mc.player == null || mc.world == null) { nearby.clear(); return; }
        long win = mc.getWindow().getHandle();
        boolean free = mc.currentScreen == null;
        if (menuKey.consumePress(win, free)) mc.setScreen(new FriendsScreen());
        if (toggleKey.consumePress(win, free)) toggleLooked();
        if (coordsKey.consumePress(win, free)) sendCoords();
        pumpOutbox();

        boolean wd = wheelKey.isDown(win);
        if (wd && !wheelPrev && free && System.currentTimeMillis() - BindWheelScreen.lastClosed > 400) openWheel();
        wheelPrev = wd;

        nearby.clear();
        String world = WaypointManager.worldId(), dim = WaypointManager.dimId();
        long now = System.currentTimeMillis();
        for (AbstractClientPlayerEntity p : mc.world.getPlayers()) {
            if (p == mc.player) continue;
            String n = p.getName().getString();
            nearby.put(n.toLowerCase(Locale.ROOT), p);
            Friend f = FriendsManager.get(n);
            if (f == null) continue;
            update(f, p, world, dim, now);
        }
        // «живой» снимок друзей, которых больше не видно
        for (Friend f : FriendsManager.list()) {
            if (!nearby.containsKey(f.name.toLowerCase(Locale.ROOT))) FriendsManager.live(f).loaded = false;
        }
        if (++ticks % 20 == 0) FriendsManager.flushIfNeeded();
    }

    private void update(Friend f, AbstractClientPlayerEntity p, String world, String dim, long now) {
        Snapshot s = FriendsManager.live(f);
        Vec3d pos = Compat.pos(p);
        s.x = pos.x; s.y = pos.y; s.z = pos.z; s.dim = dim;
        s.hp = p.getHealth(); s.maxHp = p.getMaxHealth(); s.absorption = p.getAbsorptionAmount();
        s.main = p.getMainHandStack(); s.off = p.getOffHandStack();
        s.armor[0] = p.getEquippedStack(EquipmentSlot.HEAD);
        s.armor[1] = p.getEquippedStack(EquipmentSlot.CHEST);
        s.armor[2] = p.getEquippedStack(EquipmentSlot.LEGS);
        s.armor[3] = p.getEquippedStack(EquipmentSlot.FEET);
        s.time = now;
        s.loaded = true;

        // последние известные данные (для сохранения на диск — не чаще, чем при заметном изменении)
        boolean moved = !world.equals(f.world) || !dim.equals(f.dim)
                || Math.abs(f.x - pos.x) > 2 || Math.abs(f.z - pos.z) > 2 || Math.abs(f.y - pos.y) > 4;
        if (moved || Math.abs(f.hp - s.hp) >= 1f) {
            f.world = world; f.dim = dim; f.x = pos.x; f.y = pos.y; f.z = pos.z; f.hp = s.hp; f.maxHp = s.maxHp;
            f.seen = now;
            FriendsManager.markDirty();
        }
    }

    // ---------- отправка координат ----------
    private static String dimName(String dim) {
        String d = dim == null ? "" : dim.toLowerCase(Locale.ROOT);
        if (d.contains("nether")) return "Незер";
        if (d.contains("end")) return "Энд";
        return "Верхний мир";
    }

    /** Отправляет свои координаты друзьям личным сообщением (по одному, с паузой, чтобы сервер не выгнал за спам). */
    private void sendCoords() {
        if (mc.player == null || mc.getNetworkHandler() == null) return;
        if (FriendsManager.list().isEmpty()) { Toasts.push("Друзья: список пуст — некому отправлять"); return; }
        String text = coordsText.get()
                .replace("{x}", String.valueOf((int) Math.floor(mc.player.getX())))
                .replace("{y}", String.valueOf((int) Math.floor(mc.player.getY())))
                .replace("{z}", String.valueOf((int) Math.floor(mc.player.getZ())))
                .replace("{dim}", dimName(WaypointManager.dimId()));
        int n = 0;
        outbox.clear();
        for (Friend f : FriendsManager.list()) {
            if (coordsOnline.get() && mc.getNetworkHandler().getPlayerListEntry(f.name) == null) continue;
            outbox.add(coordsCmd.get().replace("{player}", f.name).replace("{msg}", text));
            n++;
        }
        if (n == 0) Toasts.push("Друзья: никого из друзей нет онлайн");
        else Toasts.push("Друзья: координаты отправляются (" + n + ")");
    }

    private void pumpOutbox() {
        if (outbox.isEmpty() || mc.getNetworkHandler() == null) return;
        long now = System.currentTimeMillis();
        if (now - lastSent < coordsDelay.getInt()) return;
        lastSent = now;
        sendLine(outbox.poll());
    }

    private void sendLine(String line) {
        if (line == null || mc.getNetworkHandler() == null) return;
        String t = line.trim();
        if (t.isEmpty()) return;
        if (t.startsWith("/")) mc.getNetworkHandler().sendChatCommand(t.substring(1));
        else mc.getNetworkHandler().sendChatMessage(t);
    }

    // ---------- колесо взаимодействия ----------
    /** Игрок под прицелом: сначала обычная цель, иначе ближайший к линии взгляда в пределах дальности. */
    private PlayerEntity lookedPlayer() {
        if (mc.targetedEntity instanceof PlayerEntity p && p != mc.player) return p;
        if (mc.player == null || mc.world == null) return null;
        double range = wheelRange.get();
        Vec3d eye = mc.player.getEyePos();
        Vec3d end = eye.add(mc.player.getRotationVec(1f).multiply(range));
        PlayerEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (AbstractClientPlayerEntity p : mc.world.getPlayers()) {
            if (p == mc.player || p.isSpectator()) continue;
            Optional<Vec3d> hit = p.getBoundingBox().expand(0.3).raycast(eye, end);
            if (hit.isEmpty()) continue;
            double d = eye.squaredDistanceTo(hit.get());
            if (d < bestD) { bestD = d; best = p; }
        }
        return best;
    }

    private static BindManager.Bind act(String name, Runnable r) {
        BindManager.Bind b = new BindManager.Bind();
        b.name = name;
        b.action = r;
        return b;
    }

    private void openWheel() {
        PlayerEntity p = lookedPlayer();
        if (p == null) { Toasts.push("Колесо: наведи прицел на игрока"); return; }
        String nick = p.getName().getString();
        List<BindManager.Bind> entries = new ArrayList<>();
        entries.add(act("Репорт", () -> sendLine(QuickReportModule.reportCommand(nick))));
        if (FriendsManager.isFriend(nick)) {
            entries.add(act("Убрать из друзей", () -> {
                Friend f = FriendsManager.get(nick);
                if (f != null) { FriendsManager.remove(f); Toasts.push("Друзья: " + nick + " убран"); }
            }));
        } else {
            entries.add(act("Добавить в друзья", () -> {
                if (FriendsManager.add(nick) != null) Toasts.push("Друзья: " + nick + " добавлен");
                String cmd = friendCmd.get().trim();
                if (!cmd.isEmpty()) sendLine(cmd.replace("{player}", nick));
            }));
        }
        entries.add(act("Предложить обмен", () -> sendLine(tradeCmd.get().replace("{player}", nick))));
        mc.setScreen(new BindWheelScreen(entries, wheelKey, nick));
    }

    private void toggleLooked() {
        if (mc.targetedEntity instanceof PlayerEntity p && p != mc.player) {
            String n = p.getName().getString();
            Friend f = FriendsManager.get(n);
            if (f != null) { FriendsManager.remove(f); Toasts.push("Друзья: " + n + " убран"); }
            else if (FriendsManager.add(n) != null) Toasts.push("Друзья: " + n + " добавлен");
        }
    }

    /** Где сейчас друг: в зоне видимости — точная позиция, иначе данные канала OCL, иначе последняя известная. */
    private Loc locate(Friend f, String world, String dim, float td) {
        AbstractClientPlayerEntity p = nearby.get(f.name.toLowerCase(Locale.ROOT));
        if (p != null) {
            Vec3d v = p.getLerpedPos(td);
            return new Loc(v.x, v.y, v.z, true, 0, p.getHealth());
        }
        Snapshot s = FriendsManager.snapshot(f);
        if (s != null && !s.loaded && dim.equals(s.dim)) {
            return new Loc(s.x, s.y, s.z, false, Math.max(0, System.currentTimeMillis() - s.time), s.hp);
        }
        if (world.equals(f.world) && dim.equals(f.dim)) {
            return new Loc(f.x, f.y, f.z, false, Math.max(0, System.currentTimeMillis() - f.seen), f.hp);
        }
        return null;
    }

    // ---------- луч в мире ----------
    @Override
    public void renderWorld(WorldRenderContext c) {
        if (!beams.get() || mc.player == null || mc.world == null) return;
        MatrixStack m = WorldCompat.matrices(c);
        VertexConsumerProvider vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Camera cam = WorldCompat.camera(c);
        Vec3d cp = Compat.cameraPos(cam);
        float td = Compat.tickDelta(mc);
        String world = WaypointManager.worldId(), dim = WaypointManager.dimId();

        for (Friend f : FriendsManager.list()) {
            if (!f.beam) continue;
            Loc l = locate(f, world, dim, td);
            if (l == null) continue;
            double dx = l.x - cp.x, dy = l.y - cp.y, dz = l.z - cp.z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist > maxDist.get()) continue;
            float r = ((f.color >> 16) & 255) / 255f, g = ((f.color >> 8) & 255) / 255f, b = (f.color & 255) / 255f;
            float a = l.live ? 1f : 0.55f; // не в зоне видимости — луч бледнее: позиция устаревшая

            // столб на ±256 блоков по высоте — виден с любой высоты
            VertexConsumer lines = vcp.getBuffer(WorldCompat.lines());
            WorldCompat.drawBox(m, lines, new Box(dx - 0.08, dy - 256, dz - 0.08, dx + 0.08, dy + 256, dz + 0.08), r, g, b, a);
            WorldCompat.drawBox(m, lines, new Box(dx - 0.3, dy - 256, dz - 0.3, dx + 0.3, dy + 256, dz + 0.3), r, g, b, a * 0.35f);
            if (l.live) {
                // рамка вокруг самого друга
                WorldCompat.drawBox(m, lines, new Box(dx - 0.4, dy, dz - 0.4, dx + 0.4, dy + 1.9, dz + 0.4), r, g, b, 1f);
            }
            if (beamLabel.get()) drawLabel(m, vcp, cam, f, l, dx, dy + 2.4, dz, dist);
        }
    }

    private void drawLabel(MatrixStack m, VertexConsumerProvider vcp, Camera cam, Friend f, Loc l, double dx, double dy, double dz, double dist) {
        TextRenderer tr = mc.textRenderer;
        // далеко — подпись «подтягиваем» к камере, чтобы не пропадала за дальней плоскостью отсечения
        double k = dist > 100 ? 100 / dist : 1;
        m.push();
        m.translate(dx * k, dy * k, dz * k);
        m.multiply(cam.getRotation());
        float s = (float) Math.max(1.0, dist * k / 10.0) * 0.025f;
        m.scale(s, -s, s);
        Matrix4f mat = m.peek().getPositionMatrix();
        String top = f.name;
        String sub = (int) dist + " м" + (l.hp >= 0 ? "  ❤ " + fmt(l.hp) : "") + (l.live ? "" : "  (" + ago(l.ageMs) + " назад)");
        tr.draw(top, -tr.getWidth(top) / 2f, 0, 0xFF000000 | f.color, false, mat, vcp,
                TextRenderer.TextLayerType.SEE_THROUGH, 0x66000000, 0xF000F0);
        tr.draw(sub, -tr.getWidth(sub) / 2f, 10, 0xFFCCCCCC, false, mat, vcp,
                TextRenderer.TextLayerType.SEE_THROUGH, 0x66000000, 0xF000F0);
        m.pop();
    }

    public static String ago(long ms) {
        long s = ms / 1000;
        if (s < 60) return s + " с";
        if (s < 3600) return (s / 60) + " мин";
        return (s / 3600) + " ч";
    }

    // ---------- список на экране ----------
    private List<String> lines() {
        List<String> out = new ArrayList<>();
        if (HudStyleRuntime.editorPreview()) {
            out.add("Alex  \u276420  120 64 -30  \u2192 14 м");
            out.add("Steve  \u276418  -88 70 12  \u2196 32 м");
            return out;
        }
        if (mc.player == null) return out;
        String world = WaypointManager.worldId(), dim = WaypointManager.dimId();
        for (Friend f : FriendsManager.list()) {
            if (!f.hud) continue;
            Loc l = locate(f, world, dim, 0f);
            if (l == null) continue;
            double dx = l.x - mc.player.getX(), dz = l.z - mc.player.getZ();
            double rel = net.minecraft.util.math.MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(-dx, dz)) - mc.player.getYaw());
            String[] arrows = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
            String arrow = arrows[((int) Math.round(rel / 45.0) % 8 + 8) % 8];
            long dist = Math.round(Math.sqrt(dx * dx + dz * dz));
            out.add(f.name + (l.hp >= 0 ? "  ❤" + fmt(l.hp) : "") + "  " + Math.round(l.x) + " " + Math.round(l.y) + " " + Math.round(l.z)
                    + "  " + arrow + " " + dist + " м" + (l.live ? "" : "  (" + ago(l.ageMs) + ")"));
            if (out.size() >= 8) break;
        }
        return out;
    }

    @Override
    public int[] hudBounds() {
        if (!hudList.get()) return null;
        int n = Math.max(1, lines().size());
        int w = 120;
        for (String s : lines()) w = Math.max(w, mc.textRenderer.getWidth(s) + 12);
        return new int[]{6, 120, w, n * 11 + 6};
    }

    @Override
    public void renderHud(DrawContext ctx) {
        if (!hudList.get() || (mc.player == null && !HudStyleRuntime.editorPreview())) return;
        List<String> ls = lines();
        if (ls.isEmpty()) return;
        int w = 120;
        for (String s : ls) w = Math.max(w, mc.textRenderer.getWidth(s) + 12);
        int x = 6, y = 120;
        Hud.bg(ctx, x, y, w, ls.size() * 11 + 6);
        int i = 0;
        for (String s : ls) {
            ctx.drawText(mc.textRenderer, s, x + 6, y + 4 + i * 11, 0xFF000000 | tagColor.get(), false);
            i++;
        }
    }
}
