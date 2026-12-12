package dev.ocl.client.ui;

/**
 * Готовые наборы блоков для редактора. Всё собрано из обычных блоков (панель, кнопка, текст, список функций):
 * после вставки шаблон правится в редакторе как любой другой интерфейс.
 */
public final class UiTemplates {
    private UiTemplates() {}

    /** Категории по кругу: {код, подпись на кнопке, заголовок}. */
    public static final String[][] RING = {
            {"PVP", "PvP", "PvP"}, {"MOVEMENT", "Ход", "Движение"}, {"RENDER", "Вид", "Визуал"}, {"PLAYER", "Игрок", "Игрок"},
            {"REDSTONE", "Редст", "Редстоун"}, {"UTIL", "Утил", "Утилиты"}, {"HUD", "HUD", "Интерфейс HUD"}, {"SCRIPTS", "Скр", "Скрипты"}};

    /** Круговое меню клиента: по кругу — группы, внутри круга — все функции выбранной группы. */
    public static UiGraph radialClickGui() {
        UiGraph g = new UiGraph("clickgui");
        UiGraph.Node root = g.add("screen", 0, 0);
        root.p.put("name", "radial_menu");

        int ring = 82, btn = 38;
        int outer = 2 * (ring + btn / 2 + 8), inner = 112;

        UiGraph.Node disc = g.add("panel", 0, 0, "name", "disc", "anchor", "c", "w", Integer.toString(outer), "h", Integer.toString(outer),
                "shape", "circle", "pad", "0", "color", "#F00E0E11", "border", "#FF3A3A44");
        g.link(root.id, disc.id);

        for (int i = 0; i < RING.length; i++) {
            double a = Math.toRadians(-90 + i * 360.0 / RING.length);
            UiGraph.Node b = g.add("button", 0, 0, "name", "group_" + RING[i][0].toLowerCase(), "label", RING[i][1], "anchor", "c",
                    "x", Integer.toString((int) Math.round(ring * Math.cos(a))), "y", Integer.toString((int) Math.round(ring * Math.sin(a))),
                    "w", Integer.toString(btn), "h", Integer.toString(btn), "shape", "circle",
                    "action", "set:cat=" + i, "activeWhen", "cat == " + i, "onColor", "#FF4C8DFF",
                    "color", "#FF1D1D23", "hover", "#FF2E2E38", "tooltip", RING[i][2]);
            g.link(disc.id, b.id);
        }

        UiGraph.Node core = g.add("panel", 0, 0, "name", "core", "anchor", "c", "w", Integer.toString(inner), "h", Integer.toString(inner),
                "shape", "circle", "pad", "0", "color", "#FF15151A", "border", "#FF4C8DFF");
        g.link(disc.id, core.id);

        for (int i = 0; i < RING.length; i++) {
            UiGraph.Node title = g.add("text", 0, 0, "text", RING[i][2], "anchor", "t", "y", "12", "align", "c", "w", "80",
                    "color", "#FF4C8DFF", "visible", "cat == " + i);
            UiGraph.Node list = g.add("modules", 0, 0, "name", "list_" + RING[i][0].toLowerCase(), "category", RING[i][0], "anchor", "c",
                    "y", "8", "w", "78", "h", "62", "rowH", "12", "visible", "cat == " + i);
            g.link(core.id, title.id);
            g.link(core.id, list.id);
        }

        UiGraph.Node back = g.add("button", 0, 0, "label", "Стандартное меню", "action", "classic_menu", "anchor", "b", "w", "120", "h", "16", "y", "-10");
        g.link(root.id, back.id);
        g.autoLayout();
        return g;
    }
}
