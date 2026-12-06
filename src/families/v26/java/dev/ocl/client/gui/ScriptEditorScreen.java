package dev.ocl.client.gui;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.script.ScriptInstance;
import dev.ocl.client.script.ScriptManager;
import dev.ocl.client.script.js.Interp;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import dev.ocl.client.util.GLFW;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Встроенный редактор скриптов: подсветка, проверка синтаксиса на лету, сохранение с мгновенной перезагрузкой. */
public class ScriptEditorScreen extends OclScreen {
    private static final int GUTTER = 30, LINE_H = 11, SIDE = 138, TOP = 30, CONSOLE_H = 78;
    private static final int C_KW = 0xFF7AA2F7, C_STR = 0xFF9ECE6A, C_NUM = 0xFFFF9E64, C_COM = 0xFF616978, C_API = 0xFF5CCFE6, C_TXT = 0xFFD8D8DE;
    private static final Set<String> KEYWORDS = Set.of("let", "const", "var", "function", "return", "if", "else", "for", "while", "do", "break",
            "continue", "switch", "case", "default", "try", "catch", "finally", "throw", "new", "typeof", "in", "of", "true", "false", "null",
            "undefined", "this", "delete", "instanceof", "void");
    private static final Set<String> API = Set.of("module", "on", "command", "me", "world", "inventory", "entities", "block", "print", "toast",
            "alert", "sound", "chat", "storage", "settings", "setTimeout", "setInterval", "clearTimeout", "clearInterval", "console", "Math", "JSON",
            "Map", "Set", "Date", "Object", "Array", "String", "Number", "color", "hsv", "ticks");
    private static final Pattern LINE_NO = Pattern.compile("строка (\\d+)");
    private static final String TEMPLATE = """
            module({
              name: "Новый модуль",
              description: "Что он делает",
              settings: {
                // enabled: { type: "bool", label: "Подпись", default: true }
              }
            });

            on("tick", () => {
              const p = me();
              if (!p) return;
            });
            """;

    private final Screen parent;
    private final List<String> files = new ArrayList<>();
    private String file;
    private List<String> lines = new ArrayList<>(List.of(""));
    private int row, col, selRow = -1, selCol;
    private double scrollY, scrollX;
    private boolean dirty, closeArmed;
    private String error = "";
    private int errorLine = -1;
    private long lastEdit, checkAt;
    private boolean dragging;
    private double fileScroll;
    private boolean[] blockComment = new boolean[0];

    private record Snap(List<String> lines, int row, int col) {}
    private final Deque<Snap> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private long lastSnap;

    private record Btn(int x, int y, int w, int h, String label, Runnable action) {
        boolean in(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
    private final List<Btn> btns = new ArrayList<>();
    private final List<Btn> fileBtns = new ArrayList<>();

    public ScriptEditorScreen(Screen parent, String initial) {
        super(Component.literal("Редактор кода"));
        this.parent = parent;
        refreshFiles();
        if (initial != null && files.contains(initial)) open(initial);
        else if (!files.isEmpty()) open(files.stream().filter(f -> f.endsWith(".js")).findFirst().orElse(files.get(0)));
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void onClose() { Mc26.setScreen(parent); }

    // ---------------- файлы ----------------
    private void refreshFiles() {
        files.clear();
        try (Stream<Path> s = Files.list(ScriptManager.dir())) {
            s.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".js") || n.equals("README.txt")).sorted().forEach(files::add);
        } catch (IOException ignored) {}
    }

    private void open(String name) {
        try {
            String text = Files.readString(ScriptManager.dir().resolve(name), StandardCharsets.UTF_8).replace("\r\n", "\n").replace('\t', ' ');
            lines = new ArrayList<>(Arrays.asList(text.split("\n", -1)));
            file = name;
            row = col = 0;
            selRow = -1;
            scrollX = scrollY = 0;
            dirty = false;
            closeArmed = false;
            undo.clear();
            redo.clear();
            recheck(true);
        } catch (IOException e) {
            Toasts.push("Не удалось открыть " + name);
        }
    }

    private void save() {
        if (file == null) return;
        try {
            Files.writeString(ScriptManager.dir().resolve(file), String.join("\n", lines), StandardCharsets.UTF_8);
            dirty = false;
            closeArmed = false;
            if (file.endsWith(".js")) {
                ScriptManager.scan(false);
                ScriptInstance si = ScriptManager.get(file);
                if (si != null && si.error != null) Toasts.push("Сохранено, но скрипт с ошибкой");
                else Toasts.push("Сохранено и перезагружено");
            } else Toasts.push("Сохранено");
        } catch (IOException e) {
            Toasts.push("Не удалось сохранить: " + e.getMessage());
        }
    }

    private void newFile() {
        if (dirty) { Toasts.push("Сначала сохрани файл (Ctrl+S)"); return; }
        int n = 1;
        while (Files.exists(ScriptManager.dir().resolve("script_" + n + ".js"))) n++;
        String name = "script_" + n + ".js";
        try {
            Files.writeString(ScriptManager.dir().resolve(name), TEMPLATE, StandardCharsets.UTF_8);
        } catch (IOException e) {
            Toasts.push("Не удалось создать файл");
            return;
        }
        ScriptManager.scan(false);
        refreshFiles();
        open(name);
    }

    // ---------------- проверка ----------------
    private void recheck(boolean now) {
        if (!now) { checkAt = System.currentTimeMillis() + 450; return; }
        checkAt = 0;
        // блочные комментарии
        blockComment = new boolean[lines.size()];
        boolean in = false;
        for (int i = 0; i < lines.size(); i++) {
            blockComment[i] = in;
            String l = lines.get(i);
            int p = 0;
            while (p < l.length()) {
                if (in) {
                    int e = l.indexOf("*/", p);
                    if (e < 0) break;
                    in = false;
                    p = e + 2;
                } else {
                    int s = l.indexOf("/*", p);
                    int c = l.indexOf("//", p);
                    if (s < 0 || (c >= 0 && c < s)) break;
                    in = true;
                    p = s + 2;
                }
            }
        }
        if (file == null || !file.endsWith(".js")) { error = ""; errorLine = -1; return; }
        String e = Interp.check(String.join("\n", lines));
        error = e == null ? "" : e;
        errorLine = -1;
        if (e != null) {
            Matcher m = LINE_NO.matcher(e);
            if (m.find()) errorLine = Integer.parseInt(m.group(1)) - 1;
        }
    }

    // ---------------- правка ----------------
    private void pushUndo(boolean merge) {
        long now = System.currentTimeMillis();
        if (merge && now - lastSnap < 700 && !undo.isEmpty()) { lastSnap = now; return; }
        lastSnap = now;
        undo.push(new Snap(new ArrayList<>(lines), row, col));
        while (undo.size() > 150) undo.removeLast();
        redo.clear();
    }

    private void touch() {
        dirty = true;
        closeArmed = false;
        lastEdit = System.currentTimeMillis();
        recheck(false);
        ensureVisible();
    }

    private boolean hasSel() { return selRow >= 0 && (selRow != row || selCol != col); }

    private int[] selRange() {
        boolean fwd = selRow < row || (selRow == row && selCol <= col);
        return fwd ? new int[]{selRow, selCol, row, col} : new int[]{row, col, selRow, selCol};
    }

    private String selectedText() {
        if (!hasSel()) return "";
        int[] r = selRange();
        if (r[0] == r[2]) return lines.get(r[0]).substring(r[1], r[3]);
        StringBuilder sb = new StringBuilder(lines.get(r[0]).substring(r[1]));
        for (int i = r[0] + 1; i < r[2]; i++) sb.append('\n').append(lines.get(i));
        return sb.append('\n').append(lines.get(r[2]).substring(0, r[3])).toString();
    }

    private void deleteSelection() {
        if (!hasSel()) { selRow = -1; return; }
        int[] r = selRange();
        String head = lines.get(r[0]).substring(0, r[1]), tail = lines.get(r[2]).substring(r[3]);
        for (int i = r[2]; i > r[0]; i--) lines.remove(i);
        lines.set(r[0], head + tail);
        row = r[0];
        col = r[1];
        selRow = -1;
    }

    private void insert(String text) {
        text = text.replace("\r\n", "\n").replace('\t', ' ');
        if (hasSel()) deleteSelection();
        selRow = -1;
        String[] parts = text.split("\n", -1);
        String line = lines.get(row);
        String head = line.substring(0, col), tail = line.substring(col);
        if (parts.length == 1) {
            lines.set(row, head + parts[0] + tail);
            col += parts[0].length();
        } else {
            lines.set(row, head + parts[0]);
            for (int i = 1; i < parts.length; i++) lines.add(row + i, i == parts.length - 1 ? parts[i] + tail : parts[i]);
            row += parts.length - 1;
            col = parts[parts.length - 1].length();
        }
    }

    private void newline() {
        pushUndo(false);
        String line = lines.get(row);
        int ind = 0;
        while (ind < line.length() && line.charAt(ind) == ' ') ind++;
        String before = line.substring(0, col).stripTrailing();
        boolean open = before.endsWith("{") || before.endsWith("(") || before.endsWith("[");
        if (hasSel()) deleteSelection();
        line = lines.get(row);
        String tail = line.substring(col);
        lines.set(row, line.substring(0, col));
        String pad = " ".repeat(ind + (open ? 2 : 0));
        if (open && (tail.startsWith("}") || tail.startsWith(")") || tail.startsWith("]"))) {
            lines.add(row + 1, pad);
            lines.add(row + 2, " ".repeat(ind) + tail);
        } else lines.add(row + 1, pad + tail);
        row++;
        col = pad.length();
        touch();
    }

    private void ensureVisible() {
        int viewH = editorH();
        double y = row * LINE_H;
        if (y < scrollY) scrollY = y;
        if (y + LINE_H > scrollY + viewH) scrollY = y + LINE_H - viewH;
        int viewW = editorW();
        int cx = font.width(lines.get(row).substring(0, Math.min(col, lines.get(row).length())));
        if (cx < scrollX) scrollX = Math.max(0, cx - 20);
        if (cx > scrollX + viewW - 12) scrollX = cx - viewW + 24;
    }

    private int editorX() { return 10 + SIDE + 8; }
    private int editorY() { return TOP + 8; }
    private int editorW() { return width - editorX() - 10 - GUTTER; }
    private int editorH() { return height - editorY() - CONSOLE_H - 18; }

    // ---------------- ввод ----------------
    @Override
    public boolean charTyped(net.minecraft.client.input.CharacterEvent oclChar) { char c = (char) oclChar.codepoint(); int mods = 0;
        if (file == null || c < 32 || c == 127) return false;
        pushUndo(true);
        // автозакрытие скобок и кавычек
        String closer = switch (c) { case '(' -> ")"; case '[' -> "]"; case '{' -> "}"; default -> null; };
        if (!hasSel() && col < lines.get(row).length() && lines.get(row).charAt(col) == c && (c == ')' || c == ']' || c == '}')) { col++; touch(); return true; }
        if (hasSel() && closer != null) {
            String s = selectedText();
            deleteSelection();
            insert(c + s + closer);
            col -= 1;
        } else {
            insert(String.valueOf(c));
            if (closer != null) { insert(closer); col--; }
        }
        touch();
        return true;
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent oclKey) { int key = oclKey.key(); int scan = 0; int mods = oclKey.modifiers();
        boolean ctrl = (mods & GLFW.GLFW_MOD_CONTROL) != 0, shift = (mods & GLFW.GLFW_MOD_SHIFT) != 0;
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (dirty && !closeArmed) { closeArmed = true; Toasts.push("Есть несохранённые изменения. Esc ещё раз — выйти без сохранения"); return true; }
            onClose();
            return true;
        }
        if (file == null) return super.keyPressed(oclKey);
        if (ctrl) {
            switch (key) {
                case GLFW.GLFW_KEY_S: save(); return true;
                case GLFW.GLFW_KEY_A: selRow = 0; selCol = 0; row = lines.size() - 1; col = lines.get(row).length(); return true;
                case GLFW.GLFW_KEY_C: if (hasSel()) minecraft.keyboardHandler.setClipboard(selectedText()); return true;
                case GLFW.GLFW_KEY_X:
                    if (hasSel()) { minecraft.keyboardHandler.setClipboard(selectedText()); pushUndo(false); deleteSelection(); touch(); }
                    return true;
                case GLFW.GLFW_KEY_V: {
                    String cb = minecraft.keyboardHandler.getClipboard();
                    if (cb != null && !cb.isEmpty()) { pushUndo(false); insert(cb); touch(); }
                    return true;
                }
                case GLFW.GLFW_KEY_Z: doUndo(undo, redo); return true;
                case GLFW.GLFW_KEY_Y: doUndo(redo, undo); return true;
                case GLFW.GLFW_KEY_D: {
                    pushUndo(false);
                    lines.add(row + 1, lines.get(row));
                    row++;
                    touch();
                    return true;
                }
                case GLFW.GLFW_KEY_SLASH: toggleComment(); return true;
                default: return true;
            }
        }
        switch (key) {
            case GLFW.GLFW_KEY_ENTER: case GLFW.GLFW_KEY_KP_ENTER: newline(); return true;
            case GLFW.GLFW_KEY_TAB: pushUndo(false); insert("  "); touch(); return true;
            case GLFW.GLFW_KEY_BACKSPACE: {
                pushUndo(true);
                if (hasSel()) deleteSelection();
                else if (col > 0) {
                    String l = lines.get(row);
                    // два пробела отступа удаляем разом
                    int n = (col >= 2 && l.substring(0, col).isBlank() && col % 2 == 0) ? 2 : 1;
                    lines.set(row, l.substring(0, col - n) + l.substring(col));
                    col -= n;
                } else if (row > 0) {
                    int len = lines.get(row - 1).length();
                    lines.set(row - 1, lines.get(row - 1) + lines.get(row));
                    lines.remove(row);
                    row--;
                    col = len;
                }
                touch();
                return true;
            }
            case GLFW.GLFW_KEY_DELETE: {
                pushUndo(true);
                if (hasSel()) deleteSelection();
                else if (col < lines.get(row).length()) lines.set(row, lines.get(row).substring(0, col) + lines.get(row).substring(col + 1));
                else if (row + 1 < lines.size()) { lines.set(row, lines.get(row) + lines.get(row + 1)); lines.remove(row + 1); }
                touch();
                return true;
            }
            case GLFW.GLFW_KEY_LEFT: case GLFW.GLFW_KEY_RIGHT: case GLFW.GLFW_KEY_UP: case GLFW.GLFW_KEY_DOWN:
            case GLFW.GLFW_KEY_HOME: case GLFW.GLFW_KEY_END: case GLFW.GLFW_KEY_PAGE_UP: case GLFW.GLFW_KEY_PAGE_DOWN:
                move(key, shift);
                return true;
            default:
                return super.keyPressed(oclKey);
        }
    }

    private void move(int key, boolean shift) {
        if (shift && selRow < 0) { selRow = row; selCol = col; }
        if (!shift) {
            if (hasSel() && (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT)) {
                int[] r = selRange();
                if (key == GLFW.GLFW_KEY_LEFT) { row = r[0]; col = r[1]; } else { row = r[2]; col = r[3]; }
                selRow = -1;
                ensureVisible();
                return;
            }
            selRow = -1;
        }
        int page = Math.max(1, editorH() / LINE_H - 1);
        switch (key) {
            case GLFW.GLFW_KEY_LEFT:
                if (col > 0) col--; else if (row > 0) { row--; col = lines.get(row).length(); }
                break;
            case GLFW.GLFW_KEY_RIGHT:
                if (col < lines.get(row).length()) col++; else if (row + 1 < lines.size()) { row++; col = 0; }
                break;
            case GLFW.GLFW_KEY_UP: if (row > 0) row--; break;
            case GLFW.GLFW_KEY_DOWN: if (row + 1 < lines.size()) row++; break;
            case GLFW.GLFW_KEY_PAGE_UP: row = Math.max(0, row - page); break;
            case GLFW.GLFW_KEY_PAGE_DOWN: row = Math.min(lines.size() - 1, row + page); break;
            case GLFW.GLFW_KEY_HOME: {
                String l = lines.get(row);
                int first = 0;
                while (first < l.length() && l.charAt(first) == ' ') first++;
                col = col == first ? 0 : first;
                break;
            }
            default: col = lines.get(row).length();
        }
        col = Math.min(col, lines.get(row).length());
        ensureVisible();
    }

    private void doUndo(Deque<Snap> from, Deque<Snap> to) {
        if (from.isEmpty()) return;
        to.push(new Snap(new ArrayList<>(lines), row, col));
        Snap s = from.pop();
        lines = new ArrayList<>(s.lines);
        row = Math.min(s.row, lines.size() - 1);
        col = Math.min(s.col, lines.get(row).length());
        selRow = -1;
        touch();
    }

    private void toggleComment() {
        pushUndo(false);
        int a = row, b = row;
        if (hasSel()) { int[] r = selRange(); a = r[0]; b = r[2]; }
        boolean allCommented = true;
        for (int i = a; i <= b; i++) if (!lines.get(i).stripLeading().startsWith("//") && !lines.get(i).isBlank()) allCommented = false;
        for (int i = a; i <= b; i++) {
            String l = lines.get(i);
            int ind = 0;
            while (ind < l.length() && l.charAt(ind) == ' ') ind++;
            if (allCommented) {
                String rest = l.substring(ind);
                if (rest.startsWith("// ")) rest = rest.substring(3); else if (rest.startsWith("//")) rest = rest.substring(2);
                lines.set(i, l.substring(0, ind) + rest);
            } else if (!l.isBlank()) lines.set(i, l.substring(0, ind) + "// " + l.substring(ind));
        }
        col = Math.min(col, lines.get(row).length());
        touch();
    }

    // ---------------- мышь ----------------
    private int[] posAt(double mx, double my) {
        int r = (int) ((my - editorY() + scrollY) / LINE_H);
        r = Math.max(0, Math.min(lines.size() - 1, r));
        String l = lines.get(r);
        double x = mx - editorX() - GUTTER + scrollX;
        int c = 0;
        while (c < l.length() && font.width(l.substring(0, c + 1)) - font.width(l.substring(c, c + 1)) / 2.0 < x) c++;
        return new int[]{r, c};
    }

    private boolean inEditor(double mx, double my) {
        return mx >= editorX() && mx < editorX() + editorW() + GUTTER && my >= editorY() && my < editorY() + editorH();
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent oclClick, boolean oclDbl) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        for (Btn b : btns) if (b.in(mx, my)) { b.action.run(); return true; }
        for (Btn b : fileBtns) if (b.in(mx, my)) { b.action.run(); return true; }
        if (button == 0 && file != null && inEditor(mx, my)) {
            int[] p = posAt(mx, my);
            row = p[0];
            col = p[1];
            if ((GLFW.glfwGetKey(minecraft.getWindow().handle(), GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS)) { if (selRow < 0) { selRow = row; selCol = col; } }
            else { selRow = row; selCol = col; }
            dragging = true;
            return true;
        }
        return super.mouseClicked(oclClick, oclDbl);
    }

    @Override
    public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent oclClick, double oclDx, double oclDy) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button(); double dx = oclDx; double dy = oclDy;
        if (dragging && file != null) {
            int[] p = posAt(mx, my);
            row = p[0];
            col = p[1];
            ensureVisible();
            return true;
        }
        return super.mouseDragged(oclClick, oclDx, oclDy);
    }

    @Override
    public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent oclClick) { double mx = oclClick.x(); double my = oclClick.y(); int button = oclClick.button();
        if (dragging && selRow == row && selCol == col) selRow = -1;
        dragging = false;
        return super.mouseReleased(oclClick);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (mx < 10 + SIDE) { fileScroll = Math.max(0, fileScroll - v * 14); return true; }
        if ((GLFW.glfwGetKey(minecraft.getWindow().handle(), GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS)) scrollX = Math.max(0, scrollX - v * 40);
        else scrollY = Math.max(0, Math.min(Math.max(0, lines.size() * LINE_H - editorH() + LINE_H * 2), scrollY - v * LINE_H * 3));
        return true;
    }

    // ---------------- отрисовка ----------------
    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
        if (checkAt > 0 && System.currentTimeMillis() >= checkAt) recheck(true);
        Font tr = font;
        ctx.fill(0, 0, width, height, 0xE00B0B0E);
        Render2D.round(ctx, 6, 6, width - 12, height - 12, Theme.bg());
        btns.clear();
        fileBtns.clear();

        // верхняя полоса
        ctx.text(tr, "Редактор кода", 16, 14, Theme.TEXT, false);
        String st = file == null ? "" : (dirty ? "● изменён" : "сохранён");
        int x = width - 16;
        x = topButton(ctx, tr, mx, my, x, "Справка", () -> { if (files.contains("README.txt")) { if (dirty) Toasts.push("Сначала сохрани файл"); else open("README.txt"); } });
        x = topButton(ctx, tr, mx, my, x, "Папка", () -> { try { Mc26.openFile(ScriptManager.dir().toFile()); } catch (Throwable ignored) {} });
        x = topButton(ctx, tr, mx, my, x, "Редактор нод", () -> { if (dirty) Toasts.push("Сначала сохрани файл"); else Mc26.setScreen(new NodeEditorScreen(this, null)); });
        x = topButton(ctx, tr, mx, my, x, "Новый", this::newFile);
        x = topButton(ctx, tr, mx, my, x, "Сохранить  Ctrl+S", this::save);
        if (!st.isEmpty()) ctx.text(tr, st, x - tr.width(st) - 4, 14, dirty ? 0xFFFFC840 : Theme.TEXT_DIM, false);

        // список файлов
        int sx = 10, sy = TOP + 8, sh = height - sy - 14;
        Render2D.round(ctx, sx, sy, SIDE, sh, Theme.sidebar());
        ctx.enableScissor(sx, sy, sx + SIDE, sy + sh);
        int fy = (int) (sy + 4 - fileScroll);
        for (String f : files) {
            ScriptInstance si = ScriptManager.get(f);
            boolean sel = f.equals(file);
            boolean hov = mx >= sx && mx < sx + SIDE && my >= fy && my < fy + 14 && my >= sy && my < sy + sh;
            if (sel) ctx.fill(sx + 2, fy, sx + SIDE - 2, fy + 14, Theme.CARD_HI);
            else if (hov) ctx.fill(sx + 2, fy, sx + SIDE - 2, fy + 14, Theme.CARD);
            int dot = si == null ? Theme.OFF : si.error != null ? 0xFFFF5555 : si.module != null && si.module.isEnabled() ? 0xFF55DD77 : Theme.OFF;
            ctx.fill(sx + 7, fy + 5, sx + 11, fy + 9, dot);
            String label = tr.plainSubstrByWidth(f, SIDE - 26);
            ctx.text(tr, label, sx + 16, fy + 3, sel ? Theme.TEXT : Theme.TEXT_DIM, false);
            String fn = f;
            fileBtns.add(new Btn(sx, Math.max(fy, sy), SIDE, 14, f, () -> {
                if (fn.equals(file)) return;
                if (dirty) { Toasts.push("Сначала сохрани файл (Ctrl+S)"); return; }
                open(fn);
            }));
            fy += 15;
        }
        ctx.disableScissor();

        // редактор
        int ex = editorX(), ey = editorY(), ew = editorW() + GUTTER, eh = editorH();
        Render2D.round(ctx, ex, ey, ew, eh, 0xFF101015);
        if (file == null) {
            ctx.text(tr, "Нет файлов. Нажми «Новый».", ex + 12, ey + 12, Theme.TEXT_DIM, false);
        } else {
            ctx.enableScissor(ex, ey, ex + ew, ey + eh);
            int first = (int) (scrollY / LINE_H), last = Math.min(lines.size() - 1, first + eh / LINE_H + 1);
            ctx.fill(ex, ey, ex + GUTTER - 4, ey + eh, 0xFF0C0C10);
            for (int i = first; i <= last; i++) {
                int ly = (int) (ey + i * LINE_H - scrollY) + 1;
                boolean cur = i == row;
                if (i == errorLine) ctx.fill(ex, ly - 1, ex + ew, ly + LINE_H - 1, 0x30FF4040);
                else if (cur && !hasSel()) ctx.fill(ex + GUTTER - 4, ly - 1, ex + ew, ly + LINE_H - 1, 0x14FFFFFF);
                String num = Integer.toString(i + 1);
                ctx.text(tr, num, ex + GUTTER - 10 - tr.width(num), ly, i == errorLine ? 0xFFFF6060 : cur ? Theme.TEXT_DIM : 0xFF4A4A54, false);
            }
            ctx.enableScissor(ex + GUTTER - 2, ey, ex + ew, ey + eh);
            for (int i = first; i <= last; i++) {
                int ly = (int) (ey + i * LINE_H - scrollY) + 1;
                int lx = ex + GUTTER - (int) scrollX;
                // выделение
                if (hasSel()) {
                    int[] r = selRange();
                    if (i >= r[0] && i <= r[2]) {
                        String l = lines.get(i);
                        int a = i == r[0] ? r[1] : 0, b = i == r[2] ? r[3] : l.length();
                        int x1 = lx + tr.width(l.substring(0, Math.min(a, l.length()))), x2 = lx + tr.width(l.substring(0, Math.min(b, l.length()))) + (i < r[2] ? 4 : 0);
                        ctx.fill(x1, ly - 1, Math.max(x2, x1 + 1), ly + LINE_H - 1, 0x663D6FD8);
                    }
                }
                drawLine(ctx, tr, lines.get(i), lx, ly, blockComment.length > i && blockComment[i]);
            }
            // курсор
            if ((System.currentTimeMillis() / 500) % 2 == 0) {
                int cx = ex + GUTTER - (int) scrollX + tr.width(lines.get(row).substring(0, Math.min(col, lines.get(row).length())));
                int cy = (int) (ey + row * LINE_H - scrollY);
                ctx.fill(cx, cy, cx + 1, cy + LINE_H, Theme.TEXT);
            }
            ctx.disableScissor();
            ctx.disableScissor();
        }

        // консоль
        int cy0 = ey + eh + 8, ch = CONSOLE_H;
        Render2D.round(ctx, ex, cy0, ew, ch, 0xFF0E0E12);
        ctx.enableScissor(ex, cy0, ex + ew, cy0 + ch);
        List<String> out = new ArrayList<>();
        ScriptInstance si = file == null ? null : ScriptManager.get(file);
        if (!error.isEmpty()) out.add("§c✖ Синтаксис: " + error);
        else if (si != null && si.error != null) out.add("§c✖ " + si.error);
        else if (file != null && file.endsWith(".js")) out.add("§a✔ Ошибок нет" + (si != null && si.module != null ? (si.module.isEnabled() ? " · модуль включён" : " · модуль выключен (включи в меню Graphs → Модули)") : ""));
        if (si != null) {
            List<String> log = si.logLines();
            for (int i = Math.max(0, log.size() - 5); i < log.size(); i++) out.add("§7" + log.get(i));
        }
        int oy = cy0 + 5;
        for (String s : out) {
            ctx.text(tr, tr.plainSubstrByWidth(s, ew - 12), ex + 6, oy, 0xFFCFCFD6, false);
            oy += 11;
            if (oy > cy0 + ch - 10) break;
        }
        ctx.disableScissor();
        super.extractRenderState(ctx, mx, my, delta);
    }

    private int topButton(GuiGraphicsExtractor ctx, Font tr, int mx, int my, int right, String label, Runnable action) {
        int w = tr.width(label) + 14, x = right - w, y = 9;
        Btn b = new Btn(x, y, w, 15, label, action);
        btns.add(b);
        Render2D.round(ctx, x, y, w, 15, b.in(mx, my) ? Theme.CARD_HI : Theme.CARD);
        ctx.text(tr, label, x + 7, y + 4, Theme.TEXT, false);
        return x - 6;
    }

    private void drawLine(GuiGraphicsExtractor ctx, Font tr, String l, int x, int y, boolean inBlock) {
        int i = 0, n = l.length();
        boolean blk = inBlock;
        while (i < n) {
            int start = i, color;
            char c = l.charAt(i);
            if (blk) {
                int e = l.indexOf("*/", i);
                i = e < 0 ? n : e + 2;
                if (e >= 0) blk = false;
                color = C_COM;
            } else if (c == '/' && i + 1 < n && l.charAt(i + 1) == '/') { i = n; color = C_COM; }
            else if (c == '/' && i + 1 < n && l.charAt(i + 1) == '*') {
                blk = true;
                i += 2;
                int e = l.indexOf("*/", i);
                if (e >= 0) { i = e + 2; blk = false; } else i = n;
                color = C_COM;
            }
            else if (c == '"' || c == '\'' || c == '`') {
                i++;
                while (i < n && l.charAt(i) != c) { if (l.charAt(i) == '\\') i++; i++; }
                i = Math.min(n, i + 1);
                color = C_STR;
            } else if (Character.isDigit(c)) {
                while (i < n && (Character.isLetterOrDigit(l.charAt(i)) || l.charAt(i) == '.')) i++;
                color = C_NUM;
            } else if (Character.isLetter(c) || c == '_' || c == '$') {
                while (i < n && (Character.isLetterOrDigit(l.charAt(i)) || l.charAt(i) == '_' || l.charAt(i) == '$')) i++;
                String w = l.substring(start, i);
                color = KEYWORDS.contains(w) ? C_KW : API.contains(w) ? C_API : C_TXT;
            } else {
                i++;
                color = C_TXT;
            }
            String seg = l.substring(start, i);
            if (x + tr.width(seg) >= 0) ctx.text(tr, seg, x, y, color, false);
            x += tr.width(seg);
        }
    }
}
