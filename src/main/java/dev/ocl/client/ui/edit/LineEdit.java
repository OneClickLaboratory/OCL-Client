package dev.ocl.client.ui.edit;

/** Однострочное поле ввода с курсором и выделением. Чистая Java: рисует и кормит его клавишами экран. */
public final class LineEdit {
    private final StringBuilder sb = new StringBuilder();
    private int caret, anchor;

    public LineEdit() {}
    public LineEdit(String s) { set(s); }

    public void set(String s) {
        sb.setLength(0);
        sb.append(s == null ? "" : s);
        caret = anchor = sb.length();
    }

    public String text() { return sb.toString(); }
    public int caret() { return caret; }
    public boolean hasSelection() { return caret != anchor; }
    public int selStart() { return Math.min(caret, anchor); }
    public int selEnd() { return Math.max(caret, anchor); }
    public String selected() { return sb.substring(selStart(), selEnd()); }
    public void selectAll() { anchor = 0; caret = sb.length(); }

    private void deleteSelection() {
        if (!hasSelection()) return;
        int a = selStart(), b = selEnd();
        sb.delete(a, b);
        caret = anchor = a;
    }

    public void insert(String s) {
        if (s == null || s.isEmpty()) return;
        deleteSelection();
        sb.insert(caret, s);
        caret = anchor = caret + s.length();
    }

    public void backspace() {
        if (hasSelection()) { deleteSelection(); return; }
        if (caret > 0) { sb.deleteCharAt(caret - 1); caret = anchor = caret - 1; }
    }

    public void delete() {
        if (hasSelection()) { deleteSelection(); return; }
        if (caret < sb.length()) sb.deleteCharAt(caret);
    }

    public String cut() { String s = selected(); deleteSelection(); return s; }

    public void move(int delta, boolean select) { moveTo(caret + delta, select); }
    public void home(boolean select) { moveTo(0, select); }
    public void end(boolean select) { moveTo(sb.length(), select); }

    public void moveTo(int pos, boolean select) {
        caret = Math.max(0, Math.min(sb.length(), pos));
        if (!select) anchor = caret;
    }
}
