package dev.ocl.client.module.render;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.OrderedText;
import net.minecraft.text.StringVisitable;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Сообщения из чата облачками над головой игрока. Отправитель определяется по тексту строки чата
 * («&lt;Ник&gt; текст», «Ник: текст», «[Ранг] Ник » текст» — ник игрока из мира, затем разделитель : » &gt; › →),
 * поэтому работает и на серверах с плагинами чата. Строки без такого разделителя (вход/выход, смерти, личные) облачка не создают.
 * Вызывается из ChatHudMixin для каждого сообщения, попавшего в чат.
 */
public class ChatBubblesModule extends Module {
    public static ChatBubblesModule INSTANCE;

    private final NumberSetting seconds = add(new NumberSetting("Время показа (сек)", 6, 2, 20, 1));
    private final NumberSetting width = add(new NumberSetting("Ширина облачка (px)", 120, 60, 240, 10));
    private final NumberSetting maxLines = add(new NumberSetting("Макс. строк", 4, 1, 8, 1));
    private final NumberSetting size = add(new NumberSetting("Размер", 1.0, 0.5, 2.5, 0.1));
    private final NumberSetting height = add(new NumberSetting("Высота над головой", 0.9, 0.3, 2.0, 0.1));
    private final NumberSetting range = add(new NumberSetting("Дистанция", 32, 8, 64, 2));
    private final ModeSetting style = add(new ModeSetting("Стиль", "Светлое", "Светлое", "Тёмное"));
    private final BoolSetting mine = add(new BoolSetting("Показывать над собой (от 3-го лица)", true));
    private final BoolSetting throughWalls = add(new BoolSetting("Видно сквозь блоки", false));

    private static final long VIS_TTL_MS = 250;

    private static final class Bubble {
        String text;
        long until, born;
        long visUntil;
        boolean visible;
        List<OrderedText> lines;
        int wrapWidth = -1;
    }
    private final Map<UUID, Bubble> bubbles = new HashMap<>();

    public ChatBubblesModule() {
        super("Облачка чата", "Сообщения из чата облачками над головой игроков", Category.RENDER);
        INSTANCE = this;
    }

    @Override public void onDisable() { bubbles.clear(); }

    // ------------------------------------------------------------------ разбор сообщения

    private static boolean wordChar(char c) { return Character.isLetterOrDigit(c) || c == '_'; }

    private static int indexOfWord(String s, String w) {
        int from = 0;
        while (from <= s.length() - w.length()) {
            int i = s.indexOf(w, from);
            if (i < 0) return -1;
            boolean l = i == 0 || !wordChar(s.charAt(i - 1));
            int e = i + w.length();
            boolean r = e >= s.length() || !wordChar(s.charAt(e));
            if (l && r) return i;
            from = i + 1;
        }
        return -1;
    }

    public static void onMessage(String raw) {
        ChatBubblesModule m = INSTANCE;
        if (m == null || !m.isEnabled() || raw == null || m.mc.world == null) return;
        String s = raw.trim();
        if (s.isEmpty()) return;

        AbstractClientPlayerEntity best = null;
        int bestIdx = Integer.MAX_VALUE;
        for (AbstractClientPlayerEntity p : m.mc.world.getPlayers()) {
            String name = p.getName().getString();
            if (name.isEmpty()) continue;
            int i = indexOfWord(s, name);
            if (i < 0 || i > 48) continue;
            if (i < bestIdx || (i == bestIdx && best != null && name.length() > best.getName().getString().length())) {
                best = p;
                bestIdx = i;
            }
        }
        if (best == null) return;

        int after = bestIdx + best.getName().getString().length();
        int sep = -1;
        for (int i = after; i < Math.min(s.length(), after + 14); i++) {
            char c = s.charAt(i);
            if (c == ':' || c == '»' || c == '>' || c == '›' || c == '→') { sep = i; break; }
        }
        if (sep < 0) return;
        String msg = s.substring(sep + 1).trim();
        if (msg.isEmpty()) return;
        if (msg.length() > 200) msg = msg.substring(0, 200) + "…";

        Bubble b = new Bubble();
        b.text = msg;
        b.born = System.currentTimeMillis();
        b.until = b.born + (long) (m.seconds.get() * 1000);
        m.bubbles.put(best.getUuid(), b);
    }

    // ------------------------------------------------------------------ отрисовка

    @Override
    public void renderWorld(WorldRenderContext c) {
        if (bubbles.isEmpty() || mc.world == null || mc.player == null) return;
        MatrixStack m = WorldCompat.matrices(c);
        VertexConsumerProvider vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Camera cam = WorldCompat.camera(c);
        Vec3d cp = Compat.cameraPos(cam);
        TextRenderer tr = mc.textRenderer;
        long now = System.currentTimeMillis();
        bubbles.values().removeIf(b -> b.until < now);
        float td = Compat.tickDelta(mc);
        double r2 = range.get() * range.get();
        boolean light = style.is("Светлое");
        int textRgb = light ? 0x1A1A1A : 0xFFFFFF;
        int bgRgb = light ? 0xFFFFFF : 0x101010;
        boolean firstPerson = mc.options.getPerspective().isFirstPerson();

        for (AbstractClientPlayerEntity p : mc.world.getPlayers()) {
            Bubble b = bubbles.get(p.getUuid());
            if (b == null) continue;
            if (p == mc.player && (!mine.get() || firstPerson)) continue;
            if (p.isInvisible() || p.squaredDistanceTo(mc.player) > r2) continue;
            if (!throughWalls.get() && p != mc.player) {
                // canSee делает рейкаст по блокам; кэшируем результат на четверть секунды
                if (now >= b.visUntil) {
                    b.visible = mc.player.canSee(p);
                    b.visUntil = now + VIS_TTL_MS;
                }
                if (!b.visible) continue;
            }

            long left = b.until - now, age = now - b.born;
            float fade = Math.min(1f, Math.min(left / 400f, age / 150f));
            int a = (int) (255 * Math.max(0f, fade));
            if (a < 12) continue;

            int wrapWidth = width.getInt();
            if (b.lines == null || b.wrapWidth != wrapWidth) {
                b.lines = tr.wrapLines(StringVisitable.plain(b.text), wrapWidth);
                b.wrapWidth = wrapWidth;
            }
            List<OrderedText> lines = b.lines;
            int n = Math.min(lines.size(), maxLines.getInt());
            if (n == 0) continue;

            Vec3d pos = p.getLerpedPos(td);
            double dx = pos.x - cp.x;
            double dy = pos.y + p.getHeight() + height.get() - cp.y;
            double dz = pos.z - cp.z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);

            m.push();
            m.translate(dx, dy, dz);
            m.multiply(cam.getRotation());
            float k = (float) (Math.max(1.0, dist / 10.0) * 0.022 * size.get());
            m.scale(k, -k, k);
            Matrix4f mat = m.peek().getPositionMatrix();
            int bgA = (int) (a * 0.88f);
            int textColor = (a << 24) | textRgb;
            int bgColor = (bgA << 24) | bgRgb;
            int lineH = 10;
            float y = -n * lineH;
            for (int i = 0; i < n; i++) {
                OrderedText line = lines.get(i);
                float x = -tr.getWidth(line) / 2f;
                tr.draw(line, x, y + i * lineH, textColor, false, mat, vcp,
                        TextRenderer.TextLayerType.SEE_THROUGH, bgColor, 0xF000F0);
            }
            // хвостик облачка
            String tail = "▾";
            tr.draw(tail, -tr.getWidth(tail) / 2f, 0, (bgA << 24) | bgRgb, false, mat, vcp,
                    TextRenderer.TextLayerType.SEE_THROUGH, 0, 0xF000F0);
            m.pop();
        }
    }
}
