package dev.ocl.client.script.nodes;

import java.util.*;

/** Каталог блоков для редактора нод. Каждый блок описан шаблоном кода JavaScript. */
public final class NodeTypes {
    private NodeTypes() {}

    public static final String EVENT = "Событие", LOGIC = "Логика", ACTION = "Действие", DRAW = "Рисование", VALUE = "Значения";

    public static final class Port {
        public final String id, label;
        public final boolean flow;
        /** Для входов-значений: тип встроенного поля (text/number/bool), если провод не подключён. */
        public final String ptype;
        public final String def;
        /** Для выходов-значений: JS-выражение (у событий). */
        public final String code;

        Port(String id, String label, boolean flow, String ptype, String def, String code) {
            this.id = id; this.label = label; this.flow = flow; this.ptype = ptype; this.def = def; this.code = code;
        }
    }

    public static final class Param {
        public final String id, label, type, def;
        public final String[] options;
        public final double min, max;

        Param(String id, String label, String type, String def, String[] options, double min, double max) {
            this.id = id; this.label = label; this.type = type; this.def = def; this.options = options; this.min = min; this.max = max;
        }
    }

    public static final class Type {
        public final String id, title, cat;
        public final List<Port> in = new ArrayList<>(), out = new ArrayList<>();
        public final List<Param> params = new ArrayList<>();
        public String tpl = "", expr = "", decl = "";
        public boolean needsHud, hasFlowIn = true;
        /** Настройка модуля: kind = number/bool/text/key. */
        public String settingKind;

        Type(String id, String title, String cat) { this.id = id; this.title = title; this.cat = cat; }

        public Port inPort(String id) { for (Port p : in) if (p.id.equals(id)) return p; return null; }
        public Port outPort(String id) { for (Port p : out) if (p.id.equals(id)) return p; return null; }
        public Param param(String id) { for (Param p : params) if (p.id.equals(id)) return p; return null; }
        public boolean isEvent() { return cat.equals(EVENT); }
        public boolean isValue() { return cat.equals(VALUE); }

        // ----- построитель -----
        Type flowIn() { in.add(new Port("in", "", true, null, null, null)); hasFlowIn = true; return this; }
        Type noFlowIn() { hasFlowIn = false; return this; }
        Type flowOut(String id, String label) { out.add(new Port(id, label, true, null, null, null)); return this; }
        /** Вход-значение со встроенным полем. */
        Type inp(String id, String label, String ptype, String def) {
            in.add(new Port(id, label, false, ptype, def, null));
            params.add(new Param(id, label, ptype, def, null, -1e9, 1e9));
            return this;
        }
        Type outv(String id, String label, String code) { out.add(new Port(id, label, false, null, null, code)); return this; }
        Type outv(String id, String label) { out.add(new Port(id, label, false, null, null, null)); return this; }
        Type text(String id, String label, String def) { params.add(new Param(id, label, "text", def, null, 0, 0)); return this; }
        Type num(String id, String label, String def, double min, double max) { params.add(new Param(id, label, "number", def, null, min, max)); return this; }
        Type enm(String id, String label, String def, String... options) { params.add(new Param(id, label, "enum", def, options, 0, 0)); return this; }
        Type tpl(String t) { tpl = t; return this; }
        Type expr(String e) { expr = e; return this; }
        Type hud() { needsHud = true; return this; }
        Type setting(String kind) { settingKind = kind; return this; }
        Type decl(String d) { decl = d; return this; }
    }

    private static final LinkedHashMap<String, Type> ALL = new LinkedHashMap<>();

    public static Collection<Type> all() { return ALL.values(); }
    public static Type get(String id) { return ALL.get(id); }

    private static Type t(String id, String title, String cat) {
        Type x = new Type(id, title, cat);
        ALL.put(id, x);
        return x;
    }

    private static Type event(String id, String title) { return t(id, title, EVENT).noFlowIn(); }
    private static Type value(String id, String title) { return t(id, title, VALUE).noFlowIn().outv("v", ""); }

    private static final String[] STATS = {"health", "maxHealth", "hunger", "saturation", "armor", "air", "level", "x", "y", "z", "speed", "fps", "ping", "yaw", "pitch"};

    static {
        // ---------------- события ----------------
        event("ev.tick", "Каждый тик").flowOut("next", "▶").tpl("on(\"tick\", () => {\n{flow:next}\n});");
        event("ev.interval", "Раз в N секунд").num("sec", "Секунд", "5", 0.05, 3600).flowOut("next", "▶")
                .tpl("on(\"enable\", () => {\nsetInterval(() => {\n{flow:next}\n}, {p:sec} * 1000);\n});");
        event("ev.hud", "Рисование (HUD)").flowOut("next", "▶").tpl("on(\"hud\", (g) => {\n{flow:next}\n});");
        event("ev.chat", "Сообщение в чате").flowOut("next", "▶").outv("msg", "Текст", "msg").tpl("on(\"chat\", (msg) => {\n{flow:next}\n});");
        event("ev.death", "Ты умер").flowOut("next", "▶").tpl("on(\"death\", () => {\n{flow:next}\n});");
        event("ev.join", "Вход в мир").flowOut("next", "▶").tpl("on(\"join\", () => {\n{flow:next}\n});");
        event("ev.enable", "Модуль включили").flowOut("next", "▶").tpl("on(\"enable\", () => {\n{flow:next}\n});");
        event("ev.damage", "Получен урон").flowOut("next", "▶").outv("amount", "Урон", "amount").outv("hp", "Осталось", "hp")
                .tpl("on(\"damage\", (amount, hp) => {\n{flow:next}\n});");
        event("ev.key", "Нажата клавиша").text("key", "Клавиша", "R").flowOut("next", "▶").setting("key")
                .tpl("on(\"key\", (k) => {\nif (k !== \"{setting}\") return;\n{flow:next}\n});");
        event("ev.command", "Команда /ocl").text("name", "Имя команды", "hello").flowOut("next", "▶")
                .outv("args", "Аргументы", "args").outv("line", "Строка", "line")
                .tpl("command({p:name}, (args, line) => {\n{flow:next}\n});");

        // ---------------- логика ----------------
        t("if", "Если", LOGIC).flowIn().inp("cond", "Условие", "bool", "true").flowOut("then", "да").flowOut("else", "нет")
                .tpl("if ({in:cond}) {\n{flow:then}\n} else {\n{flow:else}\n}");
        t("cooldown", "Не чаще раза в…", LOGIC).flowIn().num("ms", "Миллисекунд", "1000", 50, 3600000).flowOut("then", "▶")
                .decl("let c{id} = 0;")
                .tpl("if (Date.now() - c{id} >= {p:ms}) {\nc{id} = Date.now();\n{flow:then}\n}");
        t("repeat", "Повторить N раз", LOGIC).flowIn().inp("n", "Раз", "number", "3").flowOut("then", "тело").flowOut("next", "потом")
                .outv("i", "№").tpl("for (let i{id} = 0; i{id} < Math.min({in:n}, 1000); i{id}++) {\n{flow:then}\n}\n{flow:next}");
        t("wait", "Подождать", LOGIC).flowIn().inp("ms", "Миллисекунд", "number", "1000").flowOut("next", "потом")
                .tpl("setTimeout(() => {\n{flow:next}\n}, {in:ms});");
        t("var.set", "Записать переменную", LOGIC).flowIn().text("name", "Имя", "счёт").inp("value", "Значение", "number", "0").flowOut("next", "▶")
                .tpl("{var:name} = {in:value};\n{flow:next}");
        t("var.add", "Изменить переменную на…", LOGIC).flowIn().text("name", "Имя", "счёт").inp("value", "Прибавить", "number", "1").flowOut("next", "▶")
                .tpl("{var:name} += {in:value};\n{flow:next}");

        // ---------------- действия ----------------
        t("act.print", "Написать себе в чат", ACTION).flowIn().inp("text", "Текст", "text", "Привет!").flowOut("next", "▶")
                .tpl("print({in:text});\n{flow:next}");
        t("act.chat", "Отправить в чат", ACTION).flowIn().inp("text", "Текст", "text", "привет").flowOut("next", "▶")
                .tpl("chat.send(String({in:text}));\n{flow:next}");
        t("act.toast", "Подсказка", ACTION).flowIn().inp("text", "Текст", "text", "Готово").flowOut("next", "▶")
                .tpl("toast(String({in:text}));\n{flow:next}");
        t("act.alert", "Крупное предупреждение", ACTION).flowIn().inp("text", "Текст", "text", "Внимание!").text("color", "Цвет", "#ff5555").flowOut("next", "▶")
                .tpl("alert(String({in:text}), {p:color});\n{flow:next}");
        t("act.sound", "Звук", ACTION).flowIn().text("sound", "Звук", "block.note_block.bell").num("pitch", "Высота", "1", 0, 2).flowOut("next", "▶")
                .tpl("sound({p:sound}, {p:pitch}, 1);\n{flow:next}");
        t("act.store", "Сохранить значение", ACTION).flowIn().text("key", "Ключ", "ключ").inp("value", "Значение", "number", "0").flowOut("next", "▶")
                .tpl("storage.set({p:key}, {in:value});\n{flow:next}");

        // ---------------- рисование ----------------
        t("draw.text", "Нарисовать текст", DRAW).flowIn().hud().inp("text", "Текст", "text", "Текст").inp("x", "X", "number", "6").inp("y", "Y", "number", "6")
                .text("color", "Цвет", "#ffffff").flowOut("next", "▶")
                .tpl("g.text(String({in:text}), {in:x}, {in:y}, {p:color});\n{flow:next}");
        t("draw.bar", "Нарисовать полоску", DRAW).flowIn().hud().inp("x", "X", "number", "6").inp("y", "Y", "number", "20")
                .inp("w", "Ширина", "number", "80").inp("h", "Высота", "number", "5").inp("f", "Доля 0..1", "number", "0.5")
                .text("color", "Цвет", "#55ff55").flowOut("next", "▶")
                .tpl("g.bar({in:x}, {in:y}, {in:w}, {in:h}, {in:f}, {p:color});\n{flow:next}");
        t("draw.rect", "Нарисовать плашку", DRAW).flowIn().hud().inp("x", "X", "number", "6").inp("y", "Y", "number", "6")
                .inp("w", "Ширина", "number", "80").inp("h", "Высота", "number", "20").flowOut("next", "▶")
                .tpl("g.round({in:x}, {in:y}, {in:w}, {in:h});\n{flow:next}");

        // ---------------- значения ----------------
        value("val.num", "Число").num("n", "Число", "0", -1e9, 1e9).expr("{p:n}");
        value("val.text", "Текст").text("s", "Текст", "").expr("{p:s}");
        value("val.bool", "Да / нет").enm("b", "Значение", "true", "true", "false").expr("{raw:b}");
        value("val.stat", "Параметр игрока").enm("stat", "Параметр", "health", STATS).expr("((me() || {}).{raw:stat} ?? 0)");
        value("val.cmp", "Сравнить").inp("a", "A", "number", "0").enm("op", "Знак", "<", "<", ">", "<=", ">=", "==", "!=").inp("b", "B", "number", "0")
                .expr("({in:a} {raw:op} {in:b})");
        value("val.math", "Посчитать").inp("a", "A", "number", "0").enm("op", "Действие", "+", "+", "-", "*", "/", "%", "min", "max").inp("b", "B", "number", "0")
                .expr("{math}");
        value("val.and", "И").inp("a", "A", "bool", "true").inp("b", "B", "bool", "true").expr("({in:a} && {in:b})");
        value("val.or", "Или").inp("a", "A", "bool", "false").inp("b", "B", "bool", "false").expr("({in:a} || {in:b})");
        value("val.not", "Не").inp("a", "A", "bool", "true").expr("(!{in:a})");
        value("val.join", "Склеить текст").inp("a", "A", "text", "").inp("b", "B", "text", "").expr("(String({in:a}) + String({in:b}))");
        value("val.contains", "Текст содержит").inp("a", "Текст", "text", "").inp("b", "Слово", "text", "").expr("String({in:a}).includes(String({in:b}))");
        value("val.round", "Округлить").inp("a", "Число", "number", "0").expr("Math.round({in:a})");
        value("var.get", "Переменная").text("name", "Имя", "счёт").expr("{var:name}");
        value("store.get", "Из сохранённого").text("key", "Ключ", "ключ").inp("def", "Если нет", "number", "0").expr("storage.get({p:key}, {in:def})");
        value("val.time", "Время (мс)").expr("Date.now()");
        value("val.rand", "Случайное число").inp("a", "От", "number", "1").inp("b", "До", "number", "6")
                .expr("(Math.floor(Math.random() * (Math.max({in:a}, {in:b}) - Math.min({in:a}, {in:b}) + 1)) + Math.min({in:a}, {in:b}))");
        value("val.hand", "Предмет в руке").expr("(((me() || {}).hand) || {}).id");
        value("val.near", "Расстояние до ближайшего игрока").inp("r", "В радиусе", "number", "32")
                .expr("((entities({in:r}, \"player\")[0] || {distance: 9999}).distance)");
        value("val.sw", "Ширина экрана").hud().expr("g.w");
        value("val.sh", "Высота экрана").hud().expr("g.h");
        value("set.num", "Настройка: число").text("label", "Название", "Значение").num("def", "По умолчанию", "5", -1e6, 1e6)
                .num("min", "Минимум", "0", -1e6, 1e6).num("max", "Максимум", "10", -1e6, 1e6).setting("number").expr("settings.{setting}");
        value("set.bool", "Настройка: да/нет").text("label", "Название", "Включено").enm("def", "По умолчанию", "true", "true", "false").setting("bool").expr("settings.{setting}");
        value("set.text", "Настройка: текст").text("label", "Название", "Текст").text("def", "По умолчанию", "").setting("text").expr("settings.{setting}");
    }
}
