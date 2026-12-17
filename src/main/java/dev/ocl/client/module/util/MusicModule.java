package dev.ocl.client.module.util;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.module.HudStyleRuntime;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Hud;
import dev.ocl.client.util.MusicPlayer;
import dev.ocl.client.util.Render2D;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

/** Плеер: кладёшь mp3/wav в папку ocl-music внутри папки игры. */
public class MusicModule extends HudModule {
    private final MusicPlayer player = new MusicPlayer();
    private final Path dir = FabricLoader.getInstance().getGameDir().resolve("ocl-music");
    private final List<Path> tracks = new ArrayList<>();
    private final Random random = new Random();
    private int index = -1;

    private final NumberSetting volume;
    private final BoolSetting repeat, shuffle, showHud;
    private final KeybindSetting playKey, nextKey;

    public MusicModule() {
        super("Музыка", "Плеер mp3/wav из папки ocl-music в папке игры", Category.UTIL);
        add(new ButtonSetting("▶ / ❚❚  Играть / Пауза", this::playPause));
        add(new ButtonSetting("Следующий трек", this::next));
        add(new ButtonSetting("Предыдущий трек", this::prev));
        add(new ButtonSetting("Обновить список", this::refresh));
        volume = add(new NumberSetting("Громкость", 50, 0, 100, 1));
        repeat = add(new BoolSetting("Повтор плейлиста", true));
        shuffle = add(new BoolSetting("Перемешивать", false));
        showHud = add(new BoolSetting("Показывать плашку", true));
        playKey = add(new KeybindSetting("Клавиша: играть/пауза", KeybindSetting.NONE));
        nextKey = add(new KeybindSetting("Клавиша: следующий", KeybindSetting.NONE));
        player.setOnEnd(() -> mc.execute(this::autoNext));
        try { Files.createDirectories(dir); } catch (Exception ignored) {}
    }

    @Override public void onDisable() { player.stop(); }

    private void refresh() {
        tracks.clear();
        try (Stream<Path> s = Files.list(dir)) {
            s.filter(p -> {
                String n = p.getFileName().toString().toLowerCase();
                return n.endsWith(".mp3") || n.endsWith(".wav");
            }).sorted().forEach(tracks::add);
        } catch (Exception ignored) {}
        if (index >= tracks.size()) index = -1;
    }

    private boolean ensureTracks() {
        if (tracks.isEmpty()) refresh();
        if (tracks.isEmpty()) {
            if (mc.player != null) mc.player.sendMessage(Text.literal("Нет треков. Положи mp3/wav в: " + dir), false);
            return false;
        }
        return true;
    }

    private void start(int i) {
        if (!ensureTracks()) return;
        index = ((i % tracks.size()) + tracks.size()) % tracks.size();
        player.volume = (float) (volume.get() / 100.0);
        player.play(tracks.get(index));
    }

    private void playPause() {
        if (player.isActive()) player.setPaused(!player.isPaused());
        else start(Math.max(0, index));
    }

    private void next() {
        if (!ensureTracks()) return;
        if (shuffle.get() && tracks.size() > 1) {
            int n;
            do { n = random.nextInt(tracks.size()); } while (n == index);
            start(n);
        } else start(index + 1);
    }

    private void prev() { if (ensureTracks()) start(index - 1); }

    private void autoNext() {
        if (!isEnabled()) return;
        if (!repeat.get() && !shuffle.get() && index >= tracks.size() - 1) return;
        next();
    }

    @Override
    public void onTick() {
        player.volume = (float) (volume.get() / 100.0);
        long win = mc.getWindow().getHandle();
        boolean free = mc.currentScreen == null;
        if (playKey.consumePress(win, free)) playPause();
        if (nextKey.consumePress(win, free)) next();
    }

    private static String time(long ms) {
        long s = ms / 1000;
        return String.format("%d:%02d", s / 60, s % 60);
    }

    private String title() {
        if (index < 0 || index >= tracks.size()) return "";
        String name = tracks.get(index).getFileName().toString();
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        if (name.length() > 34) name = name.substring(0, 33) + "\u2026";
        return (player.isPaused() ? "\u275A\u275A " : "\u266A ") + name;
    }

    private String posText() {
        return time(player.getPosMs()) + (player.getLenMs() > 0 ? " / " + time(player.getLenMs()) : "");
    }

    private static final String PREVIEW_TITLE = "\u266A Название трека";
    private static final String PREVIEW_POS = "0:42 / 3:15";

    private int boxWidth() {
        if (HudStyleRuntime.editorPreview()) {
            return Math.max(150, Math.max(mc.textRenderer.getWidth(PREVIEW_TITLE), mc.textRenderer.getWidth(PREVIEW_POS)) + 16);
        }
        if (!player.isActive() || index < 0 || index >= tracks.size()) return 150;
        return Math.max(150, Math.max(mc.textRenderer.getWidth(title()), mc.textRenderer.getWidth(posText())) + 16);
    }

    @Override
    public int[] hudBounds() {
        int w = boxWidth();
        return new int[]{(mc.getWindow().getScaledWidth() - w) / 2, 6, w, 26};
    }

    @Override
    public void render(DrawContext ctx) {
        if (HudStyleRuntime.editorPreview()) {
            int w = boxWidth();
            int x = (mc.getWindow().getScaledWidth() - w) / 2, y = 6;
            Hud.bg(ctx, x, y, w, 26);
            Hud.accentBar(ctx, x, y, 2, 26);
            ctx.drawText(mc.textRenderer, PREVIEW_TITLE, x + 8, y + 4, Theme.TEXT, true);
            ctx.drawText(mc.textRenderer, PREVIEW_POS, x + 8, y + 15, Theme.TEXT_DIM, true);
            int bw = w - 16;
            ctx.fill(x + 8, y + 23, x + 8 + bw, y + 24, Theme.OFF);
            ctx.fill(x + 8, y + 23, x + 8 + (int) (bw * 0.3), y + 24, Theme.ACCENT);
            return;
        }
        if (!showHud.get() || !player.isActive() || index < 0 || index >= tracks.size()) return;
        String t = title();
        String pos = posText();
        int w = boxWidth();
        int x = (mc.getWindow().getScaledWidth() - w) / 2, y = 6;
        Hud.bg(ctx, x, y, w, 26);
        Hud.accentBar(ctx, x, y, 2, 26);
        ctx.drawText(mc.textRenderer, t, x + 8, y + 4, Theme.TEXT, true);
        ctx.drawText(mc.textRenderer, pos, x + 8, y + 15, Theme.TEXT_DIM, true);
        if (player.getLenMs() > 0) {
            int bw = w - 16;
            ctx.fill(x + 8, y + 23, x + 8 + bw, y + 24, Theme.OFF);
            ctx.fill(x + 8, y + 23, x + 8 + (int) (bw * Math.min(1.0, player.getPosMs() / (double) player.getLenMs())), y + 24, Theme.ACCENT);
        }
    }
}
