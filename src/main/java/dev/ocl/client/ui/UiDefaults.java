package dev.ocl.client.ui;

/** Стартовые скины: то, что получает игрок, нажав «Создать скин». Дальше он правит их как хочет. */
public final class UiDefaults {
    private UiDefaults() {}

    public static UiGraph create(String id) {
        UiGraph g = new UiGraph(id);
        UiGraph.Node root = g.add("screen", 0, 0);
        UiScreens.Def def = UiScreens.def(id);
        boolean handled = def != null && def.handled();
        if (handled) root.p.put("dim", "0");   // затемнение у окон с предметами рисует сама игра
        switch (id) {
            case "inventory" -> inventory(g, root);
            case "crafting" -> crafting(g, root);
            case "clickgui" -> clickGui(g, root);
            case "pause", "title", "death" -> widgetList(g, root, id);
            default -> container(g, root, id);
        }
        g.autoLayout();
        return g;
    }

    private static UiGraph.Node win(UiGraph g, UiGraph.Node root, int w, int h) {
        UiGraph.Node p = g.add("panel", 0, 0, "anchor", "c", "w", Integer.toString(w), "h", Integer.toString(h), "pad", "0");
        g.link(root.id, p.id);
        return p;
    }

    private static void slots(UiGraph g, UiGraph.Node parent, String group, int x, int y, int cols) {
        UiGraph.Node s = g.add("slots", 0, 0, "group", group, "x", Integer.toString(x), "y", Integer.toString(y), "cols", Integer.toString(cols));
        g.link(parent.id, s.id);
    }

    private static void title(UiGraph g, UiGraph.Node parent, String text, int x, int y) {
        UiGraph.Node t = g.add("text", 0, 0, "text", text, "x", Integer.toString(x), "y", Integer.toString(y), "color", "#FFB4B4BE");
        g.link(parent.id, t.id);
    }

    private static void inventory(UiGraph g, UiGraph.Node root) {
        UiGraph.Node w = win(g, root, 200, 184);
        title(g, w, "{name}", 8, 6);
        slots(g, w, "armor", 8, 18, 1);
        slots(g, w, "offhand", 8, 100, 1);
        slots(g, w, "craft", 110, 22, 2);
        slots(g, w, "output", 160, 31, 1);
        slots(g, w, "main", 30, 100, 9);
        slots(g, w, "hotbar", 30, 158, 9);
        UiGraph.Node hp = g.add("bar", 0, 0, "x", "30", "y", "76", "w", "76", "h", "6", "value", "health", "max", "maxHealth", "color", "#FFE04050");
        UiGraph.Node food = g.add("bar", 0, 0, "x", "116", "y", "76", "w", "76", "h", "6", "value", "food", "max", "20", "color", "#FFE0A030");
        g.link(w.id, hp.id);
        g.link(w.id, food.id);
    }

    private static void crafting(UiGraph g, UiGraph.Node root) {
        UiGraph.Node w = win(g, root, 184, 170);
        title(g, w, "Верстак", 8, 6);
        slots(g, w, "craft", 30, 18, 3);
        slots(g, w, "output", 124, 36, 1);
        slots(g, w, "main", 8, 84, 9);
        slots(g, w, "hotbar", 8, 142, 9);
    }

    /** Колонка с автоматической высотой: подходит и маленькому, и большому сундуку. */
    private static void container(UiGraph g, UiGraph.Node root, String id) {
        UiGraph.Node w = g.add("panel", 0, 0, "anchor", "c", "w", "180", "h", "auto", "layout", "column", "gap", "4", "pad", "8");
        g.link(root.id, w.id);
        UiGraph.Node t = g.add("text", 0, 0, "text", "{title}", "color", "#FFB4B4BE");
        g.link(w.id, t.id);
        for (String grp : new String[]{"container", "craft", "output"}) {
            if (id.equals("furnace") && !grp.equals("container")) continue;
            UiGraph.Node s = g.add("slots", 0, 0, "group", grp, "cols", grp.equals("container") && id.equals("furnace") ? "3" : "9");
            g.link(w.id, s.id);
        }
        UiGraph.Node m = g.add("slots", 0, 0, "group", "main", "cols", "9");
        UiGraph.Node h = g.add("slots", 0, 0, "group", "hotbar", "cols", "9", "y", "4");
        g.link(w.id, m.id);
        g.link(w.id, h.id);
    }

    /** Все обычные кнопки экрана в столбце по порядку (до 10 штук); лишние сами скрываются условием. */
    private static void widgetList(UiGraph g, UiGraph.Node root, String id) {
        UiGraph.Node w = g.add("panel", 0, 0, "anchor", "c", "w", "190", "h", "auto", "layout", "column", "gap", "4", "pad", "10");
        g.link(root.id, w.id);
        UiGraph.Node t = g.add("text", 0, 0, "text", id.equals("pause") ? "Игровое меню" : id.equals("death") ? "Вы погибли" : "Minecraft",
                "scale", "1.5", "color", "#FFFFFFFF");
        g.link(w.id, t.id);
        for (int i = 0; i < 10; i++) {
            UiGraph.Node b = g.add("widget", 0, 0, "bind", "#" + i, "w", "fill", "h", "20", "visible", "widgets > " + i);
            g.link(w.id, b.id);
        }
    }

    private static void clickGui(UiGraph g, UiGraph.Node root) {
        UiGraph.Node w = g.add("panel", 0, 0, "anchor", "c", "w", "452", "h", "286", "layout", "row", "gap", "6", "pad", "8", "color", "#F00E0E11");
        g.link(root.id, w.id);
        String[][] cols = {{"PVP", "PvP"}, {"MOVEMENT", "Движение"}, {"RENDER", "Визуал"}, {"PLAYER", "Игрок"}};
        for (String[] c : cols) {
            UiGraph.Node col = g.add("panel", 0, 0, "w", "104", "h", "fill", "pad", "0", "color", "#00000000");
            g.link(w.id, col.id);
            UiGraph.Node t = g.add("text", 0, 0, "text", c[1], "color", "#FF4C8DFF");
            UiGraph.Node m = g.add("modules", 0, 0, "category", c[0], "y", "14", "w", "104", "h", "238");
            g.link(col.id, t.id);
            g.link(col.id, m.id);
        }
        UiGraph.Node back = g.add("button", 0, 0, "label", "Стандартное меню", "action", "classic_menu", "anchor", "b", "w", "120", "h", "16", "y", "-12");
        g.link(root.id, back.id);
    }
}
