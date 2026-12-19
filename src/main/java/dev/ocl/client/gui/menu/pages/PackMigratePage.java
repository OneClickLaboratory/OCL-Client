package dev.ocl.client.gui.menu.pages;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.gui.menu.MenuModel;
import dev.ocl.client.gui.menu.PageContext;
import dev.ocl.client.gui.menu.SmoothScroll;
import dev.ocl.client.maker.MakerPack;
import dev.ocl.client.maker.MakerStore;
import dev.ocl.client.maker.PackMigrator;
import dev.ocl.client.util.PackFolders;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Maker → Ресурспаки → «Перенос под версию».
 * Берёшь пак (перетащил в окно / выбрал из списка / вписал путь), выбираешь версию, жмёшь «Перенести» —
 * получаешь «Имя-версия.zip» и кнопку «Скачать», которая кладёт готовый пак в папку resourcepacks.
 */
public final class PackMigratePage extends MenuModel.Page {
    private record Hit(int x, int y, int w, int h, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private static final int GREEN = 0xFF55CC77, RED = 0xFFE05555, AMBER = 0xFFE0B040;
    private static final int MAX_FOUND = 8;

    private final List<Hit> hits = new ArrayList<>();

    // выбор пака
    private String path = "";
    private boolean typing;
    private Path selected;
    private String selName = "";
    private int selFormat = -1;
    private PackMigrator.Target target;

    // найденные паки
    private volatile List<Path> found = List.of();
    private volatile boolean scanning;
    private long scanAt;

    // перенос
    private volatile boolean running;
    private volatile float progress;
    private volatile String status = "";
    private volatile PackMigrator.Result result;
    private volatile String error;
    private boolean downloaded;

    private final SmoothScroll scroll = new SmoothScroll();
    private int contentH;
    private int viewTop, viewBottom;

    // ------------------------------------------------------------------ отрисовка

    @Override
    public void render(PageContext c, int mx, int my) {
        DrawContext ctx = c.ctx();
        TextRenderer tr = c.tr();
        hits.clear();
        viewTop = c.y();
        viewBottom = c.y() + c.h();

        long now = System.currentTimeMillis();
        if (!scanning && !running && now >= scanAt) rescan();

        int x = c.x(), w = c.w();
        int offset = (int) scroll.update(Math.max(0, contentH - c.h()));
        int y = c.y() - offset;
        int startY = y;

        ctx.enableScissor(x, viewTop, x + w, viewBottom);

        ctx.drawText(tr, "Перенос ресурспака на любую версию (новее или старше)", x + 2, y + 2, Theme.TEXT, true);
        ctx.drawText(tr, tr.trimToWidth("Меняет pack.mcmeta и названия текстур, которые Mojang переименовала.", w - 6), x + 2, y + 14, Theme.TEXT_DIM, false);
        y += 30;

        // ---- 1. пак
        ctx.drawText(tr, "1. Ресурспак", x + 2, y, Theme.TEXT, false);
        y += 12;
        int btnW = 62;
        int fieldW = w - btnW - 4;
        drawField(ctx, tr, x, y, fieldW, 16, mx, my);
        button(ctx, tr, x + fieldW + 4, y, btnW, 16, "Выбрать", mx, my, true, true, () -> selectFromText());
        y += 22;

        if (selected != null) {
            String line = "Выбран: " + selName + " — " + (selFormat >= 0 ? PackMigrator.labelOf(selFormat) : "формат не определён");
            ctx.drawText(tr, tr.trimToWidth(line, w - 6), x + 2, y, GREEN, false);
        } else {
            ctx.drawText(tr, "Перетащи .zip или папку пака в окно, выбери ниже или впиши путь.", x + 2, y, Theme.TEXT_DIM, false);
        }
        y += 16;

        List<Path> list = found;
        ctx.drawText(tr, "Найденные паки (resourcepacks и Загрузки):", x + 2, y, Theme.TEXT_DIM, false);
        button(ctx, tr, x + w - 62, y - 3, 62, 13, "Обновить", mx, my, false, true, () -> scanAt = 0);
        y += 13;
        if (list.isEmpty()) {
            ctx.drawText(tr, scanning ? "Ищу…" : "Ничего не найдено.", x + 2, y + 2, Theme.TEXT_DIM, false);
            y += 16;
        } else {
            for (Path p : list) {
                boolean cur = p.equals(selected);
                boolean hov = mx >= x && mx < x + w && my >= y && my < y + 16 && my >= viewTop && my < viewBottom;
                ctx.fill(x, y, x + w, y + 16, cur ? 0xFF2A3350 : hov ? Theme.CARD_HI : Theme.CARD);
                if (cur) ctx.fill(x, y + 2, x + 2, y + 14, Theme.ACCENT);
                String n = p.getFileName().toString();
                String where = parentLabel(p);
                int whereW = tr.getWidth(where);
                ctx.drawText(tr, tr.trimToWidth(n, w - whereW - 24), x + 6, y + 4, Theme.TEXT, false);
                ctx.drawText(tr, where, x + w - whereW - 6, y + 4, Theme.TEXT_DIM, false);
                addHit(x, y, w, 16, () -> choose(p));
                y += 17;
            }
        }
        y += 8;

        // ---- 2. версия
        ctx.drawText(tr, "2. Версия, на которую перенести", x + 2, y, Theme.TEXT, false);
        y += 12;
        int cx = x;
        for (PackMigrator.Target t : PackMigrator.TARGETS) {
            int cw = tr.getWidth(t.label()) + 12;
            if (cx + cw > x + w) { cx = x; y += 19; }
            boolean ok = selFormat < 0 || t.format() != selFormat;
            boolean on = t.equals(target);
            boolean hov = ok && mx >= cx && mx < cx + cw && my >= y && my < y + 15 && my >= viewTop && my < viewBottom;
            int bg = on ? Theme.ACCENT : !ok ? 0xFF18181D : hov ? Theme.CARD_HI : Theme.CARD;
            ctx.fill(cx, y, cx + cw, y + 15, bg);
            ctx.drawText(tr, t.label(), cx + 6, y + 4, ok ? Theme.TEXT : 0xFF55555E, false);
            if (ok) addHit(cx, y, cw, 15, () -> { target = t; resetOutput(); });
            cx += cw + 4;
        }
        y += 26;

        // ---- 3. перенос
        ctx.drawText(tr, "3. Перенос", x + 2, y, Theme.TEXT, false);
        y += 12;
        if (running) {
            int bw = w;
            ctx.fill(x, y, x + bw, y + 14, Theme.CARD);
            ctx.fill(x, y, x + (int) (bw * Math.max(0.02f, Math.min(1f, progress))), y + 14, Theme.ACCENT);
            String st = status + "  " + (int) (progress * 100) + "%";
            ctx.drawText(tr, tr.trimToWidth(st, bw - 8), x + 5, y + 3, Theme.TEXT, false);
            y += 20;
        } else {
            boolean ready = selected != null && target != null;
            String label = target == null ? "Перенести" : "Перенести на " + target.label();
            int bw = Math.max(110, tr.getWidth(label) + 20);
            button(ctx, tr, x, y, bw, 18, label, mx, my, ready, ready, this::start);
            if (!ready) {
                ctx.drawText(tr, selected == null ? "выбери пак" : "выбери версию", x + bw + 8, y + 5, Theme.TEXT_DIM, false);
            }
            y += 26;
        }

        // ---- результат
        PackMigrator.Result r = result;
        if (r != null) {
            ctx.drawText(tr, tr.trimToWidth("Готово: " + r.fileName(), w - 6), x + 2, y, GREEN, false);
            y += 13;
            ctx.drawText(tr, "Переименовано файлов: " + r.renamedFiles() + "   Исправлено ссылок в моделях: " + r.fixedRefs()
                    + "   Формат: " + r.sourceFormat() + " → " + r.targetFormat(), x + 2, y, Theme.TEXT_DIM, false);
            y += 15;
            button(ctx, tr, x, y, 96, 18, downloaded ? "Скачать ещё раз" : "Скачать", mx, my, true, true, this::download);
            if (downloaded) ctx.drawText(tr, "✔ лежит в папке resourcepacks", x + 104, y + 5, GREEN, false);
            else ctx.drawText(tr, "сохранится в resourcepacks", x + 104, y + 5, Theme.TEXT_DIM, false);
            y += 26;

            List<String> warns = r.warnings();
            if (!warns.isEmpty()) {
                ctx.drawText(tr, "Проверь вручную (" + warns.size() + "):", x + 2, y, AMBER, false);
                y += 13;
                for (String wmsg : warns) {
                    List<OrderedText> lines = tr.wrapLines(Text.literal("• " + wmsg), w - 12);
                    for (OrderedText l : lines) {
                        ctx.drawText(tr, l, x + 6, y, Theme.TEXT_DIM, false);
                        y += 10;
                    }
                    y += 2;
                }
            }
        }
        String err = error;
        if (err != null) {
            List<OrderedText> lines = tr.wrapLines(Text.literal("Ошибка: " + err), w - 8);
            for (OrderedText l : lines) {
                ctx.drawText(tr, l, x + 2, y, RED, false);
                y += 10;
            }
        }
        y += 8;

        ctx.disableScissor();
        contentH = y - startY;
    }

    private void drawField(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h, int mx, int my) {
        ctx.fill(x, y, x + w, y + h, typing ? 0xFF2C2C36 : Theme.CARD);
        ctx.fill(x, y + h - 1, x + w, y + h, typing ? Theme.ACCENT : Theme.OFF);
        String shown;
        if (path.isEmpty() && !typing) {
            ctx.drawText(tr, "Путь к .zip или папке пака (Ctrl+V — вставить)", x + 5, y + 4, Theme.TEXT_DIM, false);
        } else {
            shown = tr.trimToWidth(path, w - 14, true);
            boolean caret = typing && (System.currentTimeMillis() / 500) % 2 == 0;
            ctx.drawText(tr, shown + (caret ? "_" : ""), x + 5, y + 4, Theme.TEXT, false);
        }
        addHit(x, y, w, h, () -> typing = true);
    }

    private boolean button(DrawContext ctx, TextRenderer tr, int x, int y, int w, int h, String label,
                           int mx, int my, boolean accent, boolean enabled, Runnable r) {
        boolean hov = enabled && mx >= x && mx < x + w && my >= y && my < y + h && my >= viewTop && my < viewBottom;
        int bg;
        if (!enabled) bg = 0xFF22222A;
        else if (accent) bg = hov ? 0xFF6AA0FF : Theme.ACCENT;
        else bg = hov ? Theme.CARD_HI : Theme.CARD;
        ctx.fill(x, y, x + w, y + h, bg);
        String t = tr.getWidth(label) <= w - 4 ? label : tr.trimToWidth(label, w - 10) + "…";
        ctx.drawText(tr, t, x + (w - tr.getWidth(t)) / 2, y + (h - 8) / 2 + 1, enabled ? Theme.TEXT : 0xFF66666F, false);
        if (enabled) addHit(x, y, w, h, r);
        return hov;
    }

    private void addHit(int x, int y, int w, int h, Runnable r) {
        // за пределами видимой области (прокрутка) клики не принимаем
        if (y + h <= viewTop || y >= viewBottom) return;
        hits.add(new Hit(x, y, w, h, r));
    }

    private static String parentLabel(Path p) {
        Path par = p.getParent();
        if (par == null) return "";
        Path name = par.getFileName();
        return name == null ? "" : name.toString();
    }

    // ------------------------------------------------------------------ выбор пака

    private void rescan() {
        scanning = true;
        scanAt = System.currentTimeMillis() + 10_000;
        Path packs = PackFolders.root();
        Thread th = new Thread(() -> {
            List<Path> all = new ArrayList<>();
            try {
                collect(packs, all);
                String home = System.getProperty("user.home");
                if (home != null) collect(Path.of(home, "Downloads"), all);
            } catch (Throwable ignored) {
            } finally {
                all.sort(Comparator.comparingLong(PackMigratePage::modified).reversed());
                found = all.size() > MAX_FOUND ? List.copyOf(all.subList(0, MAX_FOUND)) : List.copyOf(all);
                scanning = false;
            }
        }, "ocl-pack-scan");
        th.setDaemon(true);
        th.start();
    }

    private static void collect(Path dir, List<Path> out) {
        if (dir == null || !Files.isDirectory(dir)) return;
        try (Stream<Path> s = Files.list(dir)) {
            for (Path p : s.toList()) {
                String n = p.getFileName().toString();
                if (n.equals(MakerPack.NAME) || n.endsWith(".tmp")) continue;
                if (PackMigrator.looksLikePack(p)) out.add(p);
            }
        } catch (IOException ignored) {}
    }

    private static long modified(Path p) {
        try { return Files.getLastModifiedTime(p).toMillis(); } catch (IOException e) { return 0; }
    }

    private void selectFromText() {
        String t = path.trim();
        if (t.length() >= 2 && (t.startsWith("\"") && t.endsWith("\"") || t.startsWith("'") && t.endsWith("'"))) {
            t = t.substring(1, t.length() - 1).trim();
        }
        if (t.isEmpty()) { error = "Впиши путь к ресурспаку"; return; }
        try {
            choose(Path.of(t));
        } catch (InvalidPathException e) {
            error = "Неверный путь";
        }
    }

    private void choose(Path p) {
        if (running) return;
        if (!Files.exists(p)) { error = "Не найдено: " + p; return; }
        if (!PackMigrator.looksLikePack(p)) { error = "Это не ресурспак (нужен .zip или папка с pack.mcmeta)"; return; }
        selected = p;
        String n = p.getFileName() == null ? p.toString() : p.getFileName().toString();
        selName = n;
        path = p.toString();
        selFormat = PackMigrator.detectFormat(p);
        if (target != null && selFormat >= 0 && target.format() == selFormat) target = null;
        typing = false;
        resetOutput();
    }

    private void resetOutput() {
        if (running) return;
        result = null;
        error = null;
        downloaded = false;
    }

    // ------------------------------------------------------------------ перенос и скачивание

    private void start() {
        if (running || selected == null || target == null) return;
        running = true;
        error = null;
        result = null;
        downloaded = false;
        progress = 0f;
        status = "Запуск…";
        final Path src = selected;
        final PackMigrator.Target t = target;
        Thread th = new Thread(() -> {
            try {
                result = PackMigrator.migrate(src, t, MakerStore.dir("migrated"), (f, s) -> { progress = f; status = s; });
            } catch (Throwable e) {
                String m = e.getMessage();
                error = m == null || m.isBlank() ? e.toString() : m;
            } finally {
                running = false;
            }
        }, "ocl-pack-migrate");
        th.setDaemon(true);
        th.start();
    }

    private void download() {
        PackMigrator.Result r = result;
        if (r == null) return;
        try {
            Path root = PackFolders.root();
            Files.createDirectories(root);
            Files.copy(r.file(), root.resolve(r.fileName()), StandardCopyOption.REPLACE_EXISTING);
            MinecraftClient.getInstance().getResourcePackManager().scanPacks();
            downloaded = true;
            error = null;
            scanAt = 0;
            Toasts.push("Ресурспак сохранён: " + r.fileName());
        } catch (IOException e) {
            error = "Не удалось сохранить: " + e.getMessage();
        }
    }

    // ------------------------------------------------------------------ ввод

    @Override
    public boolean mouseClicked(PageContext c, double mx, double my, int button) {
        if (button != 0) return false;
        boolean wasTyping = typing;
        typing = false;
        if (my < c.y() || my >= c.y() + c.h()) return wasTyping;
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit h = hits.get(i);
            if (h.in(mx, my)) {
                h.action().run();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!typing) return false;
        if (key == GLFW.GLFW_KEY_ESCAPE) { typing = false; return true; }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { typing = false; selectFromText(); return true; }
        if (key == GLFW.GLFW_KEY_BACKSPACE) {
            if (!path.isEmpty()) path = path.substring(0, path.length() - 1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_V && (mods & GLFW.GLFW_MOD_CONTROL) != 0) {
            String clip = MinecraftClient.getInstance().keyboard.getClipboard();
            if (clip != null) path = clip.replace("\r", "").replace("\n", "").trim();
            return true;
        }
        return true;
    }

    @Override
    public boolean charTyped(char chr, int mods) {
        if (typing && chr >= 32 && path.length() < 260) {
            path += chr;
            return true;
        }
        return false;
    }

    @Override
    public boolean scrolled(double amount) {
        scroll.scrollBy(-amount * 24);
        return true;
    }

    @Override
    public void filesDropped(List<Path> paths) {
        if (paths == null || paths.isEmpty()) return;
        choose(paths.get(0));
    }

    @Override
    public void blur() { typing = false; }
}
