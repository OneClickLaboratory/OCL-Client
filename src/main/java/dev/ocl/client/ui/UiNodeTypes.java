package dev.ocl.client.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Типы блоков графа интерфейса. Чистая Java, как и NodeTypes у Graphs: не зависит от Minecraft.
 * Блок = тип + набор свойств. Родитель → дети задаются связями (см. {@link UiGraph}).
 */
public final class UiNodeTypes {
    private UiNodeTypes() {}

    public enum Kind { NUM, TEXT, COLOR, BOOL, ENUM, EXPR }

    public static final class Prop {
        public final String key, label, def;
        public final Kind kind;
        public final String[] options;
        Prop(String key, String label, Kind kind, String def, String... options) {
            this.key = key; this.label = label; this.kind = kind; this.def = def; this.options = options;
        }
    }

    public static final class Type {
        public final String id, title, hint;
        public final int color;
        public final boolean container;
        public final List<Prop> props = new ArrayList<>();
        Type(String id, String title, int color, boolean container, String hint) {
            this.id = id; this.title = title; this.color = color; this.container = container; this.hint = hint;
        }
        Type p(String key, String label, Kind k, String def, String... opts) { props.add(new Prop(key, label, k, def, opts)); return this; }
        public Prop prop(String key) { for (Prop p : props) if (p.key.equals(key)) return p; return null; }
    }

    public static final String[] ANCHORS = {"tl", "t", "tr", "l", "c", "r", "bl", "b", "br"};
    public static final String[] GROUPS = {"hotbar", "main", "armor", "offhand", "craft", "output", "container"};
    public static final String[] CATEGORIES = {"ALL", "PVP", "MOVEMENT", "RENDER", "PLAYER", "REDSTONE", "UTIL", "HUD", "SCRIPTS"};

    private static final Map<String, Type> TYPES = new LinkedHashMap<>();

    private static Type t(String id, String title, int color, boolean container, String hint) {
        Type t = new Type(id, title, color, container, hint);
        TYPES.put(id, t);
        return t;
    }

    /** Общие свойства положения: смещение, размер, привязка к углу родителя, условие показа. */
    private static Type geo(Type t, boolean size) {
        t.p("anchor", "Привязка", Kind.ENUM, "tl", ANCHORS);
        t.p("x", "X", Kind.NUM, "0");
        t.p("y", "Y", Kind.NUM, "0");
        if (size) {
            t.p("w", "Ширина", Kind.TEXT, "100");   // число, «50%» или «fill»
            t.p("h", "Высота", Kind.TEXT, "20");
        }
        return t;
    }

    static {
        geo(t("screen", "Экран", 0xFFE0A030, true, "Корень. Всё, что подключено к нему, рисуется поверх окна."), false)
                .p("dim", "Затемнить фон", Kind.BOOL, "1")
                .p("hideVanilla", "Скрыть обычные кнопки", Kind.BOOL, "1")
                .p("visible", "Условие", Kind.EXPR, "true");

        geo(t("panel", "Панель", 0xFF4C8DFF, true, "Прямоугольник-контейнер. Раскладка row/column/grid сама расставляет детей."), true)
                .p("color", "Цвет", Kind.COLOR, "#F0141418")
                .p("border", "Рамка", Kind.COLOR, "#00000000")
                .p("round", "Скругление", Kind.BOOL, "1")
                .p("layout", "Раскладка", Kind.ENUM, "none", "none", "row", "column", "grid")
                .p("gap", "Отступ между", Kind.NUM, "4")
                .p("pad", "Поля", Kind.NUM, "6")
                .p("cols", "Колонок (grid)", Kind.NUM, "3")
                .p("visible", "Условие", Kind.EXPR, "true");

        geo(t("text", "Текст", 0xFFB388FF, false, "Текст. В тексте работают {health} {food} {name} {title} {x} {y} {z} {fps} и др."), false)
                .p("w", "Ширина (0 — по тексту)", Kind.TEXT, "0")
                .p("h", "Высота (0 — по тексту)", Kind.TEXT, "0")
                .p("text", "Текст", Kind.TEXT, "Текст")
                .p("color", "Цвет", Kind.COLOR, "#FFFFFFFF")
                .p("scale", "Масштаб", Kind.NUM, "1")
                .p("align", "Выравнивание", Kind.ENUM, "l", "l", "c", "r")
                .p("shadow", "Тень", Kind.BOOL, "1")
                .p("visible", "Условие", Kind.EXPR, "true");

        geo(t("image", "Картинка", 0xFF6FD0FF, false, "src: ресурс «namespace:путь.png» или «icon:имя» из иконок клиента."), true)
                .p("src", "Источник", Kind.TEXT, "icon:home")
                .p("tint", "Оттенок", Kind.COLOR, "#FFFFFFFF")
                .p("visible", "Условие", Kind.EXPR, "true");

        geo(t("bar", "Полоса", 0xFF6FF0A8, false, "Полоса значения: value и max — имена переменных или числа (health / maxHealth)."), true)
                .p("value", "Значение", Kind.EXPR, "health")
                .p("max", "Максимум", Kind.EXPR, "maxHealth")
                .p("color", "Цвет", Kind.COLOR, "#FFE04050")
                .p("bg", "Фон", Kind.COLOR, "#FF26262E")
                .p("vertical", "Вертикальная", Kind.BOOL, "0")
                .p("visible", "Условие", Kind.EXPR, "true");

        geo(t("button", "Кнопка", 0xFFFF7A3D, false,
                "action: close | ocl_menu | classic_menu | cmd:/home | module:Fullbright | widget:Вернуться | back"), true)
                .p("label", "Надпись", Kind.TEXT, "Кнопка")
                .p("action", "Действие", Kind.TEXT, "close")
                .p("color", "Цвет", Kind.COLOR, "#FF1D1D23")
                .p("hover", "Цвет при наведении", Kind.COLOR, "#FF26262E")
                .p("textColor", "Цвет текста", Kind.COLOR, "#FFFFFFFF")
                .p("round", "Скругление", Kind.BOOL, "1")
                .p("visible", "Условие", Kind.EXPR, "true");

        geo(t("slots", "Слоты", 0xFFFFE5A0, false,
                "Настоящие слоты окна. Расставь их как угодно — перенос предметов, шифт-клик и прочее работают как раньше."), false)
                .p("group", "Группа", Kind.ENUM, "main", GROUPS)
                .p("cols", "Колонок", Kind.NUM, "9")
                .p("size", "Размер ячейки", Kind.NUM, "18")
                .p("gap", "Отступ", Kind.NUM, "0")
                .p("from", "С какого слота", Kind.NUM, "0")
                .p("count", "Сколько (-1 все)", Kind.NUM, "-1")
                .p("color", "Фон ячейки", Kind.COLOR, "#FF1D1D23")
                .p("border", "Рамка ячейки", Kind.COLOR, "#FF3A3A44")
                .p("visible", "Условие", Kind.EXPR, "true");

        geo(t("widget", "Кнопка игры", 0xFF8A8A94, false,
                "Привязка к обычной кнопке игры по тексту (например «Настройки»): двигает и показывает её как есть."), true)
                .p("bind", "Текст кнопки", Kind.TEXT, "")
                .p("visible", "Условие", Kind.EXPR, "true");

        geo(t("modules", "Список функций", 0xFF5EE0B0, false,
                "Список функций клиента: ЛКМ — включить/выключить. Из таких блоков собирается свой GUI клиента."), true)
                .p("category", "Категория", Kind.ENUM, "ALL", CATEGORIES)
                .p("rowH", "Высота строки", Kind.NUM, "16")
                .p("color", "Цвет строки", Kind.COLOR, "#FF1D1D23")
                .p("onColor", "Цвет включённой", Kind.COLOR, "#FF4C8DFF")
                .p("visible", "Условие", Kind.EXPR, "true");
    }

    public static Type get(String id) { return TYPES.get(id); }
    public static List<Type> all() { return new ArrayList<>(TYPES.values()); }

    public static Prop prop(String type, String key) {
        Type t = TYPES.get(type);
        return t == null ? null : t.prop(key);
    }
}
