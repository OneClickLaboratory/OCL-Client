package dev.ocl.client.script.nodes;

import java.util.*;

/**
 * Каталог блоков для редактора нод. Каждый блок описан шаблоном кода JavaScript.
 *
 * Плейсхолдеры в шаблонах:
 *   {in:порт}   выражение входа (провод или встроенное поле)
 *   {p:имя}     значение параметра как литерал JS
 *   {raw:имя}   значение списка выбора как есть (или код варианта; в нём тоже работают плейсхолдеры)
 *   {var:имя}   имя переменной модуля,  {fn:имя}  имя функции
 *   {flow:порт} код, подключённый к выходу потока
 *   {js:имя}    свой код из параметра ($a, $b, $c заменяются входами)
 *   {id}        номер блока (для локальных имён),  {setting}  ключ настройки,  {math}  арифметика val.math
 */
public final class NodeTypes {
    private NodeTypes() {}

    public static final String EVENT = "Событие", FLOW = "Поток", FUNC = "Функции", VAR = "Переменные", LOGIC = "Логика",
            MATH = "Математика", TEXT = "Текст", LIST = "Списки", MAP = "Словари", GAME = "Игра", ITEM = "Предмет",
            ENTITY = "Существо", VEC = "Вектор / позиция", COLOR = "Цвет", CONT = "Контейнер", ACTION = "Действие",
            DRAW = "Рисование", ANIM = "Анимации", SETTING = "Настройки", VALUE = "Значения", JAVA = "Java", CODE = "Код";

    /** Порядок групп в меню. */
    public static final String[] CATS = {EVENT, FLOW, FUNC, VAR, LOGIC, MATH, TEXT, LIST, MAP, GAME, ITEM, ENTITY, VEC, COLOR, CONT, ACTION, DRAW, ANIM, SETTING, VALUE, JAVA, CODE};

    public static final class Port {
        public final String id, label;
        public final boolean flow;
        /** Для входов-значений: тип встроенного поля (text/number/bool/any), если провод не подключён. */
        public final String ptype;
        public final String def;
        /** Для выходов-значений: JS-выражение (у событий и блоков с локальными значениями). */
        public final String code;
        /** Вход без встроенного поля: без провода блок работать не будет. */
        public boolean required;
        /** Выход-значение доступно только внутри этого выхода потока (например, элемент цикла внутри «тело»). */
        public String scope;
        /**
         * Тип данных порта: any, number, text, bool, list, list:T, map, item, entity, vec3, blockpos, color, container.
         * У выходов «=list» значит «тот же список, что на входе list», «=elem» — «элемент того списка».
         */
        public String dtype;

        Port(String id, String label, boolean flow, String ptype, String def, String code) {
            this.id = id; this.label = label; this.flow = flow; this.ptype = ptype; this.def = def; this.code = code;
            this.dtype = ptype == null ? "any" : ptype.equals("number") ? "number" : ptype.equals("text") ? "text" : ptype.equals("bool") ? "bool" : "any";
        }
    }

    public static final class Param {
        public final String id, label, type, def;
        public final String[] options;
        /** Для списков выбора: код каждого варианта (если отличается от подписи). */
        public String[] codes;
        public final double min, max;

        Param(String id, String label, String type, String def, String[] options, double min, double max) {
            this.id = id; this.label = label; this.type = type; this.def = def; this.options = options; this.min = min; this.max = max;
        }
    }

    public static final class Type {
        public final String id, title, cat;
        public final List<Port> in = new ArrayList<>(), out = new ArrayList<>();
        public final List<Param> params = new ArrayList<>();
        public String tpl = "", expr = "", decl = "", kw = "";
        /** Какое разрешение скрипта нужно блоку (например, «java»); пусто — никакого. */
        public String perm = "";
        public boolean needsHud, hasFlowIn = true, entry;
        /** Настройка модуля: kind = number/bool/text/key/mode/color. */
        public String settingKind;

        Type(String id, String title, String cat) { this.id = id; this.title = title; this.cat = cat; }

        public Port inPort(String id) { for (Port p : in) if (p.id.equals(id)) return p; return null; }
        public Port outPort(String id) { for (Port p : out) if (p.id.equals(id)) return p; return null; }
        public Param param(String id) { for (Param p : params) if (p.id.equals(id)) return p; return null; }
        /** Точка входа: событие или определение функции (с неё начинается генерация кода). */
        public boolean isEvent() { return entry; }
        public boolean isValue() { return !expr.isEmpty(); }
        public String searchText() { return (title + " " + cat + " " + kw + " " + id).toLowerCase(Locale.ROOT); }

        // ----- построитель -----
        Type flowIn() { in.add(new Port("in", "", true, null, null, null)); hasFlowIn = true; return this; }
        Type noFlowIn() { hasFlowIn = false; return this; }
        Type entry() { entry = true; hasFlowIn = false; return this; }
        Type flowOut(String id, String label) { out.add(new Port(id, label, true, null, null, null)); return this; }
        /** Вход-значение со встроенным полем. */
        Type inp(String id, String label, String ptype, String def) {
            in.add(new Port(id, label, false, ptype, def, null));
            params.add(new Param(id, label, ptype, def, null, -1e9, 1e9));
            return this;
        }
        /** Вход «что угодно»: поле само понимает число / да-нет / текст. */
        Type inpAny(String id, String label, String def) { return inp(id, label, "any", def); }
        /** Вход без поля: значение берётся только с провода. */
        Type inv(String id, String label) {
            Port p = new Port(id, label, false, null, null, null);
            p.required = true;
            p.dtype = id.equals("list") ? "list" : id.equals("map") ? "map" : "any";
            in.add(p);
            return this;
        }
        Type invOpt(String id, String label) { in.add(new Port(id, label, false, null, null, null)); return this; }
        /** Задать тип данных входа / выхода. */
        Type dti(String id, String dtype) { Port p = inPort(id); if (p != null) p.dtype = dtype; return this; }
        Type dto(String id, String dtype) { Port p = outPort(id); if (p != null) p.dtype = dtype; return this; }
        Type outt(String id, String label, String code, String dtype) {
            Port p = new Port(id, label, false, null, null, code);
            p.dtype = dtype;
            out.add(p);
            return this;
        }
        Type outv(String id, String label, String code) { out.add(new Port(id, label, false, null, null, code)); return this; }
        Type outv(String id, String label) { out.add(new Port(id, label, false, null, null, null)); return this; }
        /** Последний выход-значение виден только внутри указанного выхода потока. */
        Type scope(String flowPort) { out.get(out.size() - 1).scope = flowPort; return this; }
        Type text(String id, String label, String def) { params.add(new Param(id, label, "text", def, null, 0, 0)); return this; }
        Type num(String id, String label, String def, double min, double max) { params.add(new Param(id, label, "number", def, null, min, max)); return this; }
        Type anyp(String id, String label, String def) { params.add(new Param(id, label, "any", def, null, 0, 0)); return this; }
        Type varp(String id, String label, String def) { params.add(new Param(id, label, "var", def, null, 0, 0)); return this; }
        Type fnp(String id, String label) { params.add(new Param(id, label, "fn", "", null, 0, 0)); return this; }
        Type code(String id, String label, String def) { params.add(new Param(id, label, "code", def, null, 0, 0)); return this; }
        Type enm(String id, String label, String def, String... options) { params.add(new Param(id, label, "enum", def, options, 0, 0)); return this; }
        /** Список выбора, где вариант записан как «подпись|код». */
        Type enmc(String id, String label, String def, String... pairs) {
            String[] labels = new String[pairs.length], codes = new String[pairs.length];
            for (int i = 0; i < pairs.length; i++) {
                int k = pairs[i].indexOf('|');
                labels[i] = pairs[i].substring(0, k);
                codes[i] = pairs[i].substring(k + 1);
            }
            Param p = new Param(id, label, "enum", def, labels, 0, 0);
            p.codes = codes;
            params.add(p);
            return this;
        }
        Type tpl(String t) { tpl = t; return this; }
        Type expr(String e) { expr = e; return this; }
        Type hud() { needsHud = true; return this; }
        Type setting(String kind) { settingKind = kind; return this; }
        Type decl(String d) { decl = d; return this; }
        Type kw(String k) { kw = k; return this; }
        Type perm(String p) { perm = p; return this; }
    }

    private static final LinkedHashMap<String, Type> ALL = new LinkedHashMap<>();

    public static Collection<Type> all() { return ALL.values(); }
    public static Type get(String id) { return ALL.get(id); }

    private static Type t(String id, String title, String cat) {
        Type x = new Type(id, title, cat);
        ALL.put(id, x);
        return x;
    }

    private static Type event(String id, String title) { return t(id, title, EVENT).entry(); }
    private static Type value(String id, String title, String cat) { return t(id, title, cat).noFlowIn().outv("v", ""); }
    /** Значение с несколькими выходами («разобрать структуру»). */
    private static Type multi(String id, String title, String cat) { return t(id, title, cat).noFlowIn().expr("null"); }
    /** Поле структуры со входа: ((вход || {}).поле). */
    private static String fld(String port, String field) { return "((({in:" + port + "}) || {})." + field + ")"; }
    private static final String Z3 = "{x: 0, y: 0, z: 0}";
    private static void ret(String dtype, String... ids) {
        for (String id : ids) { Type t = ALL.get(id); if (t == null) throw new IllegalStateException("нет блока " + id); Port p = t.outPort("v"); if (p != null) p.dtype = dtype; }
    }

    private static final String[] STATS = {"health", "maxHealth", "hunger", "saturation", "armor", "air", "level", "x", "y", "z", "speed", "fps", "ping", "yaw", "pitch", "slot"};

    static {
        // ======================= СОБЫТИЯ =======================
        event("ev.tick", "Каждый тик").flowOut("next", "▶").outv("n", "Тик №", "n").tpl("on(\"tick\", (n) => {\n{flow:next}\n});");
        event("ev.interval", "Раз в N секунд").num("sec", "Секунд", "5", 0.05, 3600).flowOut("next", "▶")
                .tpl("on(\"enable\", () => {\nsetInterval(() => {\n{flow:next}\n}, {p:sec} * 1000);\n});");
        event("ev.hud", "Рисование (HUD)").flowOut("next", "▶").tpl("on(\"hud\", (g) => {\n{flow:next}\n});");
        event("ev.chat", "Сообщение в чате").flowOut("next", "▶").outv("msg", "Текст", "msg").tpl("on(\"chat\", (msg) => {\n{flow:next}\n});");
        event("ev.death", "Ты умер").flowOut("next", "▶").tpl("on(\"death\", () => {\n{flow:next}\n});");
        event("ev.join", "Вход в мир").flowOut("next", "▶").tpl("on(\"join\", () => {\n{flow:next}\n});");
        event("ev.enable", "Модуль включили").flowOut("next", "▶").tpl("on(\"enable\", () => {\n{flow:next}\n});");
        event("ev.disable", "Модуль выключили").flowOut("next", "▶").tpl("on(\"disable\", () => {\n{flow:next}\n});");
        event("ev.damage", "Получен урон").flowOut("next", "▶").outv("amount", "Урон", "amount").outv("hp", "Осталось", "hp")
                .tpl("on(\"damage\", (amount, hp) => {\n{flow:next}\n});");
        event("ev.heal", "Здоровье выросло").flowOut("next", "▶").outv("amount", "Сколько", "amount").outv("hp", "Стало", "hp")
                .tpl("on(\"heal\", (amount, hp) => {\n{flow:next}\n});");
        event("ev.attack", "Перед ударом по существу").flowOut("next", "▶").outv("target", "Цель", "target")
                .kw("attack удар бить атака цель")
                .tpl("on(\"attack\", (target) => {\n{flow:next}\n});");
        event("ev.key", "Нажата клавиша").text("key", "Клавиша", "R").flowOut("next", "▶").setting("key")
                .tpl("on(\"key\", (k) => {\nif (k !== \"{setting}\") return;\n{flow:next}\n});");
        event("ev.command", "Команда /ocl").text("name", "Имя команды", "hello").flowOut("next", "▶")
                .outv("args", "Аргументы", "args").outv("line", "Строка", "line")
                .tpl("command({p:name}, (args, line) => {\n{flow:next}\n});");

        // ======================= ПОТОК ВЫПОЛНЕНИЯ =======================
        t("if", "Если", FLOW).flowIn().inp("cond", "Условие", "bool", "true").flowOut("then", "да").flowOut("else", "нет").flowOut("next", "потом")
                .kw("условие if else ветвление")
                .tpl("if ({in:cond}) {\n{flow:then}\n} else {\n{flow:else}\n}\n{flow:next}");
        t("flow.seq", "По порядку (несколько веток)", FLOW).flowIn().flowOut("a", "1").flowOut("b", "2").flowOut("c", "3").flowOut("d", "4")
                .kw("последовательность sequence ветки")
                .tpl("{flow:a}\n{flow:b}\n{flow:c}\n{flow:d}");
        t("cooldown", "Не чаще раза в…", FLOW).flowIn().num("ms", "Миллисекунд", "1000", 50, 3600000).flowOut("then", "▶")
                .kw("пауза кулдаун ограничение")
                .decl("let c{id} = 0;")
                .tpl("if (Date.now() - c{id} >= {p:ms}) {\nc{id} = Date.now();\n{flow:then}\n}");
        t("flow.once", "Только один раз", FLOW).flowIn().flowOut("then", "▶").kw("однократно once")
                .decl("let o{id} = false;")
                .tpl("if (!o{id}) {\no{id} = true;\n{flow:then}\n}");
        t("repeat", "Повторить N раз", FLOW).flowIn().inp("n", "Раз", "number", "3").flowOut("then", "тело").flowOut("next", "потом")
                .outv("i", "№", "i{id}").scope("then").kw("цикл repeat")
                .tpl("for (let i{id} = 0; i{id} < Math.min({in:n}, 1000000); i{id}++) {\n{flow:then}\n}\n{flow:next}");
        t("flow.for", "Цикл от … до …", FLOW).flowIn().inp("from", "От", "number", "1").inp("to", "До", "number", "10").inp("step", "Шаг", "number", "1")
                .flowOut("body", "тело").flowOut("next", "потом").outv("i", "№", "i{id}").scope("body").kw("for счётчик цикл")
                .tpl("for (let i{id} = {in:from}; ({in:step} >= 0 ? i{id} <= {in:to} : i{id} >= {in:to}); i{id} += ({in:step} || 1)) {\n{flow:body}\n}\n{flow:next}");
        t("flow.while", "Пока условие верно", FLOW).flowIn().inp("cond", "Условие", "bool", "false").flowOut("body", "тело").flowOut("next", "потом")
                .kw("while цикл пока")
                .tpl("while ({in:cond}) {\n{flow:body}\n}\n{flow:next}");
        t("flow.foreach", "Для каждого из списка", FLOW).flowIn().inv("list", "Список").flowOut("body", "тело").flowOut("next", "потом")
                .outv("item", "Элемент", "e{id}").scope("body").outv("idx", "Номер", "k{id}").scope("body").kw("foreach перебор цикл")
                .tpl("const a{id} = {in:list} || [];\nfor (let k{id} = 0; k{id} < a{id}.length; k{id}++) {\nconst e{id} = a{id}[k{id}];\n{flow:body}\n}\n{flow:next}");
        t("flow.foreachmap", "Для каждого ключа словаря", FLOW).flowIn().inv("map", "Словарь").flowOut("body", "тело").flowOut("next", "потом")
                .outv("key", "Ключ", "k{id}").scope("body").outv("val", "Значение", "m{id}[k{id}]").scope("body").kw("перебор словарь цикл")
                .tpl("const m{id} = {in:map} || {};\nconst ks{id} = Object.keys(m{id});\nfor (let j{id} = 0; j{id} < ks{id}.length; j{id}++) {\nconst k{id} = ks{id}[j{id}];\n{flow:body}\n}\n{flow:next}");
        t("flow.break", "Прервать цикл", FLOW).flowIn().kw("break выйти").tpl("break;");
        t("flow.continue", "К следующему шагу цикла", FLOW).flowIn().kw("continue пропустить").tpl("continue;");
        t("flow.return", "Вернуть значение / выйти", FLOW).flowIn().invOpt("value", "Значение").kw("return завершить выход")
                .tpl("return {in:value};");
        t("flow.switch", "Выбор по значению", FLOW).flowIn().inv("v", "Значение")
                .anyp("c1", "Вариант 1", "1").anyp("c2", "Вариант 2", "2").anyp("c3", "Вариант 3", "3").anyp("c4", "Вариант 4", "4")
                .flowOut("o1", "1").flowOut("o2", "2").flowOut("o3", "3").flowOut("o4", "4").flowOut("od", "иначе").flowOut("next", "потом")
                .kw("switch case")
                .tpl("const s{id} = {in:v};\nif (s{id} === {p:c1}) {\n{flow:o1}\n} else if (s{id} === {p:c2}) {\n{flow:o2}\n} else if (s{id} === {p:c3}) {\n{flow:o3}\n} else if (s{id} === {p:c4}) {\n{flow:o4}\n} else {\n{flow:od}\n}\n{flow:next}");
        t("flow.try", "Попытаться / при ошибке", FLOW).flowIn().flowOut("try", "пробуем").flowOut("catch", "ошибка").flowOut("next", "потом")
                .outv("err", "Текст ошибки", "String(e{id}.message ?? e{id})").scope("catch").kw("try catch исключение")
                .tpl("try {\n{flow:try}\n} catch (e{id}) {\n{flow:catch}\n}\n{flow:next}");
        t("flow.throw", "Вызвать ошибку", FLOW).flowIn().inp("msg", "Текст", "text", "Ошибка").kw("throw")
                .tpl("throw new Error(String({in:msg}));");
        t("wait", "Подождать", FLOW).flowIn().inp("ms", "Миллисекунд", "number", "1000").flowOut("next", "потом").kw("задержка таймаут")
                .tpl("setTimeout(() => {\n{flow:next}\n}, {in:ms});");
        t("act.setint", "Запустить повтор по таймеру", FLOW).flowIn().inp("ms", "Каждые, мс", "number", "1000").flowOut("body", "каждый раз").flowOut("next", "потом")
                .outv("id", "Номер таймера", "t{id}").kw("setInterval повторять")
                .tpl("const t{id} = setInterval(() => {\n{flow:body}\n}, {in:ms});\n{flow:next}");
        t("act.clear", "Остановить таймер", FLOW).flowIn().inv("id", "Номер таймера").flowOut("next", "▶").kw("clearInterval")
                .tpl("clearInterval({in:id});\n{flow:next}");

        // ======================= ФУНКЦИИ =======================
        t("fn.def", "Функция (определение)", FUNC).entry().text("name", "Имя", "моя_функция").flowOut("body", "▶")
                .outv("a1", "Аргумент 1", "arg1").outv("a2", "Аргумент 2", "arg2").outv("a3", "Аргумент 3", "arg3").outv("a4", "Аргумент 4", "arg4")
                .outv("a5", "Аргумент 5", "arg5").outv("a6", "Аргумент 6", "arg6").outv("a7", "Аргумент 7", "arg7").outv("a8", "Аргумент 8", "arg8")
                .outv("more", "Остальные аргументы (список)", "more").kw("function процедура")
                .tpl("function {fn:name}(arg1, arg2, arg3, arg4, arg5, arg6, arg7, arg8, ...more) {\n{flow:body}\n}");
        t("fn.call", "Вызвать функцию", FUNC).flowIn().fnp("name", "Функция").inpAny("a1", "Арг 1", "").inpAny("a2", "Арг 2", "").inpAny("a3", "Арг 3", "")
                .inpAny("a4", "Арг 4", "").inpAny("a5", "Арг 5", "").inpAny("a6", "Арг 6", "").inpAny("a7", "Арг 7", "").inpAny("a8", "Арг 8", "")
                .flowOut("next", "▶").outv("r", "Результат", "r{id}").kw("call")
                .tpl("const r{id} = {fn:name}({args:a1,a2,a3,a4,a5,a6,a7,a8});\n{flow:next}");
        value("fn.callv", "Результат функции", FUNC).fnp("name", "Функция").inpAny("a1", "Арг 1", "").inpAny("a2", "Арг 2", "").inpAny("a3", "Арг 3", "")
                .inpAny("a4", "Арг 4", "").inpAny("a5", "Арг 5", "").inpAny("a6", "Арг 6", "").inpAny("a7", "Арг 7", "").inpAny("a8", "Арг 8", "")
                .kw("call вызвать значение").expr("{fn:name}({args:a1,a2,a3,a4,a5,a6,a7,a8})");
        value("fn.applyv", "Результат функции (аргументы списком)", FUNC).fnp("name", "Функция").inv("args", "Список аргументов")
                .kw("apply spread сколько угодно аргументов переменное число").expr("{fn:name}(...({in:args} || []))");
        value("fn.ref", "Функция как значение", FUNC).fnp("name", "Функция").kw("ссылка callback обратный вызов передать функцию").expr("{fn:name}");
        t("fn.lambda", "Безымянная функция (лямбда)", FUNC).flowIn().flowOut("body", "тело").flowOut("next", "потом")
                .outv("a1", "Арг 1", "p1_{id}").scope("body").outv("a2", "Арг 2", "p2_{id}").scope("body")
                .outv("a3", "Арг 3", "p3_{id}").scope("body").outv("a4", "Арг 4", "p4_{id}").scope("body")
                .outv("f", "Функция", "f{id}").kw("lambda closure замыкание callback обратный вызов безымянная")
                .tpl("const f{id} = (p1_{id}, p2_{id}, p3_{id}, p4_{id}) => {\n{flow:body}\n};\n{flow:next}");
        t("fn.callref", "Вызвать функцию-значение", FUNC).flowIn().inv("f", "Функция").inpAny("a1", "Арг 1", "").inpAny("a2", "Арг 2", "").inpAny("a3", "Арг 3", "")
                .inpAny("a4", "Арг 4", "").inpAny("a5", "Арг 5", "").inpAny("a6", "Арг 6", "")
                .flowOut("next", "▶").outv("r", "Результат", "r{id}").kw("call callback вызвать лямбду")
                .tpl("const r{id} = ({in:f})({args:a1,a2,a3,a4,a5,a6});\n{flow:next}");
        value("fn.callrefv", "Результат функции-значения", FUNC).inv("f", "Функция").inpAny("a1", "Арг 1", "").inpAny("a2", "Арг 2", "").inpAny("a3", "Арг 3", "")
                .inpAny("a4", "Арг 4", "").inpAny("a5", "Арг 5", "").inpAny("a6", "Арг 6", "").kw("call callback вызвать лямбду значение")
                .expr("({in:f})({args:a1,a2,a3,a4,a5,a6})");

        // ======================= ПЕРЕМЕННЫЕ =======================
        t("var.set", "Записать переменную", VAR).flowIn().varp("name", "Переменная", "счёт").inpAny("value", "Значение", "0").flowOut("next", "▶").kw("set присвоить")
                .tpl("{var:name} = {in:value};\n{flow:next}");
        t("var.add", "Изменить переменную на…", VAR).flowIn().varp("name", "Переменная", "счёт").inp("value", "Прибавить", "number", "1").flowOut("next", "▶").kw("add плюс увеличить")
                .tpl("{var:name} += {in:value};\n{flow:next}");
        t("var.toggle", "Переключить да/нет", VAR).flowIn().varp("name", "Переменная", "флаг").flowOut("next", "▶").kw("toggle переключатель")
                .tpl("{var:name} = !{var:name};\n{flow:next}");
        value("var.get", "Переменная", VAR).varp("name", "Переменная", "счёт").kw("get взять").expr("{var:name}");
        t("var.local", "Запомнить значение (локально)", VAR).flowIn().inpAny("value", "Значение", "0").flowOut("next", "▶")
                .outv("v", "Значение", "t{id}").kw("local const временная промежуточная")
                .tpl("const t{id} = {in:value};\n{flow:next}");
        t("act.store", "Сохранить на диск", VAR).flowIn().text("key", "Ключ", "ключ").inpAny("value", "Значение", "0").flowOut("next", "▶").kw("storage запомнить между запусками")
                .tpl("storage.set({p:key}, {in:value});\n{flow:next}");
        t("act.unstore", "Забыть сохранённое", VAR).flowIn().text("key", "Ключ", "ключ").flowOut("next", "▶").kw("storage удалить")
                .tpl("storage.remove({p:key});\n{flow:next}");
        value("store.get", "Из сохранённого", VAR).text("key", "Ключ", "ключ").inpAny("def", "Если нет", "0").kw("storage прочитать")
                .expr("storage.get({p:key}, {in:def})");
        value("store.keys", "Список сохранённых ключей", VAR).kw("storage").expr("storage.keys()");

        // ======================= ЛОГИКА =======================
        value("val.cmp", "Сравнить числа", LOGIC).inp("a", "A", "number", "0").enm("op", "Знак", "<", "<", ">", "<=", ">=", "==", "!=").inp("b", "B", "number", "0")
                .kw("больше меньше сравнение").expr("({in:a} {raw:op} {in:b})");
        value("l.eq", "Равно (любые значения)", LOGIC).inpAny("a", "A", "").enm("op", "Знак", "==", "==", "!=").inpAny("b", "B", "")
                .kw("равно сравнить текст").expr("({in:a} {raw:op} {in:b})");
        value("val.and", "И", LOGIC).inp("a", "A", "bool", "true").inp("b", "B", "bool", "true").kw("and").expr("({in:a} && {in:b})");
        value("val.or", "Или", LOGIC).inp("a", "A", "bool", "false").inp("b", "B", "bool", "false").kw("or").expr("({in:a} || {in:b})");
        value("val.not", "Не", LOGIC).inp("a", "A", "bool", "true").kw("not отрицание").expr("(!{in:a})");
        value("l.cond", "Выбрать из двух", LOGIC).inp("c", "Если", "bool", "true").inpAny("a", "то", "1").inpAny("b", "иначе", "0").kw("тернарный условие ?:")
                .expr("({in:c} ? {in:a} : {in:b})");
        value("l.default", "Значение или запасное", LOGIC).inv("a", "Значение").inpAny("b", "Запасное", "0").kw("если пусто по умолчанию")
                .expr("({in:a} ?? {in:b})");
        value("l.isnull", "Пусто?", LOGIC).inv("a", "Значение").kw("null undefined нет значения").expr("({in:a} == null)");
        value("l.type", "Проверка типа", LOGIC).inv("a", "Значение")
                .enmc("t", "Это", "число",
                        "число|(typeof {in:a} === \"number\")",
                        "текст|(typeof {in:a} === \"string\")",
                        "да/нет|(typeof {in:a} === \"boolean\")",
                        "список|Array.isArray({in:a})",
                        "словарь|(typeof {in:a} === \"object\" && {in:a} !== null && !Array.isArray({in:a}))",
                        "пусто|({in:a} == null)")
                .kw("typeof тип").expr("{raw:t}");

        // ======================= МАТЕМАТИКА =======================
        value("val.math", "Посчитать", MATH).inp("a", "A", "number", "0").enm("op", "Действие", "+", "+", "-", "*", "/", "%", "min", "max").inp("b", "B", "number", "0")
                .kw("плюс минус умножить арифметика").expr("{math}");
        value("m.fn", "Функция числа", MATH).inp("a", "Число", "number", "0")
                .enm("op", "Какая", "abs", "abs", "floor", "ceil", "trunc", "sqrt", "sign", "sin", "cos", "tan", "asin", "acos", "atan", "exp", "log", "log10")
                .kw("модуль корень синус косинус вниз вверх").expr("Math.{raw:op}({in:a})");
        value("val.round", "Округлить", MATH).inp("a", "Число", "number", "0").kw("round").expr("Math.round({in:a})");
        value("m.pow", "Степень", MATH).inp("a", "Число", "number", "2").inp("b", "Степень", "number", "2").kw("pow").expr("Math.pow({in:a}, {in:b})");
        value("m.atan2", "Угол по смещению (atan2)", MATH).inp("y", "Δ Y", "number", "0").inp("x", "Δ X", "number", "1").kw("угол направление").expr("Math.atan2({in:y}, {in:x})");
        value("m.clamp", "Ограничить диапазоном", MATH).inp("v", "Значение", "number", "0").inp("lo", "Мин", "number", "0").inp("hi", "Макс", "number", "1").kw("clamp")
                .expr("Math.min(Math.max({in:v}, {in:lo}), {in:hi})");
        value("m.lerp", "Смешать (lerp)", MATH).inp("a", "От", "number", "0").inp("b", "До", "number", "1").inp("t", "Доля 0..1", "number", "0.5").kw("интерполяция")
                .expr("({in:a} + ({in:b} - {in:a}) * {in:t})");
        value("m.remap", "Перевести из диапазона в диапазон", MATH).inp("v", "Значение", "number", "0").inp("a1", "Из: от", "number", "0").inp("b1", "Из: до", "number", "100")
                .inp("a2", "В: от", "number", "0").inp("b2", "В: до", "number", "1").kw("map масштаб процент")
                .expr("({in:a2} + ({in:v} - {in:a1}) * ({in:b2} - {in:a2}) / ({in:b1} - {in:a1}))");
        value("m.dist", "Расстояние между точками", MATH).inp("x1", "X1", "number", "0").inp("y1", "Y1", "number", "0").inp("z1", "Z1", "number", "0")
                .inp("x2", "X2", "number", "0").inp("y2", "Y2", "number", "0").inp("z2", "Z2", "number", "0").kw("distance длина вектора")
                .expr("Math.hypot({in:x2} - {in:x1}, {in:y2} - {in:y1}, {in:z2} - {in:z1})");
        value("m.const", "Константа", MATH).enm("c", "Какая", "PI", "PI", "E", "SQRT2", "LN2", "LN10").kw("пи число").expr("Math.{raw:c}");
        value("m.bit", "Битовая операция", MATH).inp("a", "A", "number", "0").enm("op", "Действие", "&", "&", "|", "^", "<<", ">>", ">>>").inp("b", "B", "number", "0")
                .kw("биты маска").expr("({in:a} {raw:op} {in:b})");
        value("m.tonum", "В число", MATH).inpAny("a", "Значение", "0").kw("number parse").expr("Number({in:a})");
        value("val.rand", "Случайное число", MATH).inp("a", "От", "number", "1").inp("b", "До", "number", "6").kw("random рандом")
                .expr("(Math.floor(Math.random() * (Math.max({in:a}, {in:b}) - Math.min({in:a}, {in:b}) + 1)) + Math.min({in:a}, {in:b}))");

        // ======================= ТЕКСТ =======================
        value("val.join", "Склеить текст", TEXT).inp("a", "A", "text", "").inp("b", "B", "text", "").kw("concat плюс")
                .expr("(String({in:a}) + String({in:b}))");
        value("t.join4", "Склеить 4 части", TEXT).inp("a", "1", "text", "").inp("b", "2", "text", "").inp("c", "3", "text", "").inp("d", "4", "text", "").kw("concat")
                .expr("(String({in:a}) + String({in:b}) + String({in:c}) + String({in:d}))");
        value("val.contains", "Текст содержит", TEXT).inp("a", "Текст", "text", "").inp("b", "Слово", "text", "").kw("includes")
                .expr("String({in:a}).includes(String({in:b}))");
        value("t.test", "Проверка текста", TEXT).inp("a", "Текст", "text", "")
                .enmc("op", "Условие", "содержит", "содержит|includes", "начинается с|startsWith", "заканчивается на|endsWith").inp("b", "Что", "text", "")
                .kw("startsWith endsWith").expr("String({in:a}).{raw:op}(String({in:b}))");
        value("t.len", "Длина текста", TEXT).inp("a", "Текст", "text", "").kw("length").expr("String({in:a}).length");
        value("t.sub", "Часть текста", TEXT).inp("a", "Текст", "text", "").inp("from", "С символа", "number", "0").inp("to", "До символа", "number", "9999").kw("slice substring")
                .expr("String({in:a}).slice({in:from}, {in:to})");
        value("t.find", "Позиция в тексте", TEXT).inp("a", "Текст", "text", "").inp("b", "Что искать", "text", "").kw("indexOf найти -1")
                .expr("String({in:a}).indexOf(String({in:b}))");
        value("t.replace", "Заменить в тексте", TEXT).inp("a", "Текст", "text", "").inp("b", "Что", "text", "").inp("c", "На что", "text", "").kw("replace")
                .expr("String({in:a}).replaceAll(String({in:b}), String({in:c}))");
        value("t.case", "Регистр / пробелы", TEXT).inp("a", "Текст", "text", "")
                .enmc("op", "Действие", "ВЕРХНИЙ", "ВЕРХНИЙ|toUpperCase", "нижний|toLowerCase", "обрезать пробелы|trim").kw("upper lower trim")
                .expr("String({in:a}).{raw:op}()");
        value("t.split", "Разбить текст на список", TEXT).inp("a", "Текст", "text", "").inp("sep", "Разделитель", "text", ",").kw("split")
                .expr("String({in:a}).split(String({in:sep}))");
        value("t.pad", "Дополнить слева", TEXT).inp("a", "Текст", "text", "").inp("n", "До длины", "number", "2").inp("ch", "Чем", "text", "0").kw("padStart нули")
                .expr("String({in:a}).padStart({in:n}, String({in:ch}))");
        value("t.char", "Символ по номеру", TEXT).inp("a", "Текст", "text", "").inp("i", "Номер", "number", "0").kw("charAt")
                .expr("String({in:a}).charAt({in:i})");
        value("t.repeat", "Повторить текст", TEXT).inp("a", "Текст", "text", "=").inp("n", "Раз", "number", "3").kw("repeat")
                .expr("String({in:a}).repeat(Math.max(0, Math.min({in:n}, 200)))");
        value("t.tostr", "В текст", TEXT).inpAny("a", "Значение", "").kw("string превратить")
                .expr("String({in:a})");
        value("t.fixed", "Число с N знаками", TEXT).inp("a", "Число", "number", "0").inp("n", "Знаков", "number", "1").kw("toFixed округлить дробь")
                .expr("Number({in:a}).toFixed({in:n})");
        value("t.json", "В JSON-текст", TEXT).inv("a", "Значение").kw("stringify").expr("JSON.stringify({in:a})");
        value("t.fromjson", "Из JSON-текста", TEXT).inp("a", "Текст", "text", "").kw("parse разобрать")
                .expr("(() => { try { return JSON.parse({in:a}); } catch (e) { return null; } })()");

        // ======================= СПИСКИ =======================
        value("li.new", "Пустой список", LIST).kw("array массив []").expr("[]");
        value("li.of", "Список из значений", LIST).inpAny("a", "1", "").inpAny("b", "2", "").inpAny("c", "3", "").inpAny("d", "4", "").kw("array массив")
                .expr("[{in:a}, {in:b}, {in:c}, {in:d}]");
        value("li.get", "Элемент списка по номеру", LIST).inv("list", "Список").inp("idx", "Номер (с 0)", "number", "0").kw("at индекс")
                .expr("({in:list} || [])[{in:idx}]");
        value("li.len", "Длина списка", LIST).inv("list", "Список").kw("length размер количество").expr("({in:list} || []).length");
        value("li.has", "Список содержит", LIST).inv("list", "Список").inpAny("v", "Значение", "").kw("includes")
                .expr("({in:list} || []).includes({in:v})");
        value("li.index", "Номер значения в списке", LIST).inv("list", "Список").inpAny("v", "Значение", "").kw("indexOf -1")
                .expr("({in:list} || []).indexOf({in:v})");
        value("li.join", "Склеить список в текст", LIST).inv("list", "Список").inp("sep", "Между", "text", ", ").kw("join")
                .expr("({in:list} || []).join(String({in:sep}))");
        value("li.slice", "Часть списка", LIST).inv("list", "Список").inp("from", "С номера", "number", "0").inp("to", "До номера", "number", "9999").kw("slice")
                .expr("({in:list} || []).slice({in:from}, {in:to})");
        value("li.copy", "Копия списка", LIST).inv("list", "Список").kw("clone").expr("({in:list} || []).slice()");
        value("li.range", "Числа от … до …", LIST).inp("a", "От", "number", "1").inp("b", "До", "number", "10").kw("range последовательность")
                .expr("(() => { const r = []; for (let i = {in:a}; i <= {in:b} && r.length < 100000; i++) r.push(i); return r; })()");
        value("li.random", "Случайный элемент списка", LIST).inv("list", "Список").kw("random рандом")
                .expr("(l => l[Math.floor(Math.random() * l.length)])({in:list} || [])");
        value("li.agg", "Итог по списку чисел", LIST).inv("list", "Список")
                .enmc("op", "Что", "сумма",
                        "сумма|({in:list} || []).reduce((s, x) => s + Number(x), 0)",
                        "минимум|Math.min(...({in:list} || []))",
                        "максимум|Math.max(...({in:list} || []))",
                        "среднее|(l => l.length ? l.reduce((s, x) => s + Number(x), 0) / l.length : 0)({in:list} || [])")
                .kw("sum min max avg").expr("{raw:op}");
        value("li.map", "Преобразовать функцией", LIST).inv("list", "Список").fnp("fn", "Функция").kw("map")
                .expr("({in:list} || []).map({fn:fn})");
        value("li.filter", "Отобрать функцией", LIST).inv("list", "Список").fnp("fn", "Функция (да/нет)").kw("filter")
                .expr("({in:list} || []).filter({fn:fn})");
        t("li.push", "Добавить в конец списка", LIST).flowIn().inv("list", "Список").inpAny("v", "Значение", "").flowOut("next", "▶").kw("push append")
                .tpl("{in:list}.push({in:v});\n{flow:next}");
        t("li.insert", "Вставить в список", LIST).flowIn().inv("list", "Список").inp("idx", "На место №", "number", "0").inpAny("v", "Значение", "").flowOut("next", "▶").kw("insert splice")
                .tpl("{in:list}.splice({in:idx}, 0, {in:v});\n{flow:next}");
        t("li.set", "Записать элемент списка", LIST).flowIn().inv("list", "Список").inp("idx", "Номер", "number", "0").inpAny("v", "Значение", "").flowOut("next", "▶").kw("set")
                .tpl("{in:list}[{in:idx}] = {in:v};\n{flow:next}");
        t("li.remove", "Удалить элемент по номеру", LIST).flowIn().inv("list", "Список").inp("idx", "Номер", "number", "0").flowOut("next", "▶").kw("splice delete")
                .tpl("{in:list}.splice({in:idx}, 1);\n{flow:next}");
        t("li.take", "Забрать элемент из списка", LIST).flowIn().inv("list", "Список").enmc("end", "Какой", "последний", "последний|pop", "первый|shift")
                .flowOut("next", "▶").outv("v", "Элемент", "t{id}").kw("pop shift очередь стек")
                .tpl("const t{id} = {in:list}.{raw:end}();\n{flow:next}");
        t("li.clear", "Очистить список", LIST).flowIn().inv("list", "Список").flowOut("next", "▶").kw("clear")
                .tpl("{in:list}.splice(0);\n{flow:next}");
        t("li.sort", "Отсортировать список", LIST).flowIn().inv("list", "Список")
                .enmc("mode", "Как", "числа ↑", "числа ↑|(a, b) => a - b", "числа ↓|(a, b) => b - a", "текст А→Я|(a, b) => String(a).localeCompare(String(b))")
                .flowOut("next", "▶").kw("sort")
                .tpl("{in:list}.sort({raw:mode});\n{flow:next}");
        t("li.reverse", "Перевернуть список", LIST).flowIn().inv("list", "Список").flowOut("next", "▶").kw("reverse")
                .tpl("{in:list}.reverse();\n{flow:next}");

        // ======================= СЛОВАРИ =======================
        value("mp.new", "Пустой словарь", MAP).kw("object объект {}").expr("{}");
        value("mp.get", "Значение по ключу", MAP).inv("map", "Словарь").inpAny("key", "Ключ", "").kw("поле field property")
                .expr("({in:map} || {})[{in:key}]");
        value("mp.has", "Есть ключ", MAP).inv("map", "Словарь").inpAny("key", "Ключ", "").kw("has")
                .expr("({in:map} || {}).hasOwnProperty({in:key})");
        value("mp.keys", "Список ключей", MAP).inv("map", "Словарь").kw("keys").expr("Object.keys({in:map} || {})");
        value("mp.values", "Список значений", MAP).inv("map", "Словарь").kw("values").expr("Object.values({in:map} || {})");
        value("mp.size", "Размер словаря", MAP).inv("map", "Словарь").kw("size length").expr("Object.keys({in:map} || {}).length");
        value("mp.copy", "Копия словаря", MAP).inv("map", "Словарь").kw("clone").expr("Object.assign({}, {in:map})");
        t("mp.set", "Записать по ключу", MAP).flowIn().inv("map", "Словарь").inpAny("key", "Ключ", "").inpAny("v", "Значение", "").flowOut("next", "▶").kw("set put")
                .tpl("{in:map}[{in:key}] = {in:v};\n{flow:next}");
        t("mp.delete", "Удалить ключ", MAP).flowIn().inv("map", "Словарь").inpAny("key", "Ключ", "").flowOut("next", "▶").kw("delete remove")
                .tpl("delete {in:map}[{in:key}];\n{flow:next}");

        // ======================= ИГРА (чтение состояния) =======================
        value("val.stat", "Параметр игрока", GAME).enm("stat", "Параметр", "health", STATS).kw("здоровье голод броня координаты").expr("((me() || {}).{raw:stat} ?? 0)");
        value("val.hand", "Предмет в руке", GAME).kw("hand").expr("(((me() || {}).hand) || {}).id");
        value("g.world", "Мир (все данные)", GAME).kw("world время погода биом").expr("world()");
        value("g.inv", "Инвентарь (список предметов)", CONT).kw("inventory").expr("inventory()");
        value("val.near", "Расстояние до ближайшего игрока", GAME).inp("r", "В радиусе", "number", "32")
                .expr("((entities({in:r}, \"player\")[0] || {distance: 9999}).distance)");
        value("g.block", "Блок в точке", GAME).inp("x", "X", "number", "0").inp("y", "Y", "number", "0").inp("z", "Z", "number", "0").kw("block")
                .expr("block({in:x}, {in:y}, {in:z})");
        value("g.ticks", "Тиков работает модуль", GAME).kw("ticks").expr("ticks()");
        value("val.time", "Время (мс)", GAME).kw("time now").expr("Date.now()");

        // ======================= ДЕЙСТВИЯ =======================
        t("act.print", "Написать себе в чат", ACTION).flowIn().inp("text", "Текст", "text", "Привет!").flowOut("next", "▶").kw("print")
                .tpl("print({in:text});\n{flow:next}");
        t("act.chat", "Отправить в чат", ACTION).flowIn().inp("text", "Текст", "text", "привет").flowOut("next", "▶").kw("chat send команда")
                .tpl("chat.send(String({in:text}));\n{flow:next}");
        t("act.toast", "Подсказка", ACTION).flowIn().inp("text", "Текст", "text", "Готово").flowOut("next", "▶").kw("toast")
                .tpl("toast(String({in:text}));\n{flow:next}");
        t("act.alert", "Крупное предупреждение", ACTION).flowIn().inp("text", "Текст", "text", "Внимание!").inp("color", "Цвет", "text", "#ff5555").flowOut("next", "▶").kw("alert")
                .tpl("alert(String({in:text}), {in:color});\n{flow:next}");
        t("act.sound", "Звук", ACTION).flowIn().text("sound", "Звук", "block.note_block.bell").num("pitch", "Высота", "1", 0, 2).flowOut("next", "▶").kw("sound")
                .tpl("sound({p:sound}, {p:pitch}, 1);\n{flow:next}");
        t("act.slot", "Выбрать слот хотбара", ACTION).flowIn().inp("n", "Слот 0..8 (0 — первый)", "number", "0").flowOut("next", "▶").kw("selectSlot хотбар переключить предмет")
                .tpl("selectSlot({in:n});\n{flow:next}");
        t("act.use", "Использовать предмет (как ПКМ)", ACTION).flowIn().flowOut("next", "▶").kw("use правая кнопка съесть бросить")
                .tpl("use();\n{flow:next}");
        t("act.log", "Записать в консоль скрипта", ACTION).flowIn().inpAny("v", "Значение", "").flowOut("next", "▶").kw("console log отладка")
                .tpl("console.log({in:v});\n{flow:next}");

        // ======================= РИСОВАНИЕ (только внутри события HUD) =======================
        t("draw.text", "Нарисовать текст", DRAW).flowIn().hud().inp("text", "Текст", "text", "Текст").inp("x", "X", "number", "6").inp("y", "Y", "number", "6")
                .inp("color", "Цвет", "text", "#ffffff").flowOut("next", "▶")
                .tpl("g.text(String({in:text}), {in:x}, {in:y}, {in:color});\n{flow:next}");
        t("draw.bar", "Нарисовать полоску", DRAW).flowIn().hud().inp("x", "X", "number", "6").inp("y", "Y", "number", "20")
                .inp("w", "Ширина", "number", "80").inp("h", "Высота", "number", "5").inp("f", "Доля 0..1", "number", "0.5")
                .inp("color", "Цвет", "text", "#55ff55").flowOut("next", "▶")
                .tpl("g.bar({in:x}, {in:y}, {in:w}, {in:h}, {in:f}, {in:color});\n{flow:next}");
        t("draw.rect", "Нарисовать плашку", DRAW).flowIn().hud().inp("x", "X", "number", "6").inp("y", "Y", "number", "6")
                .inp("w", "Ширина", "number", "80").inp("h", "Высота", "number", "20").flowOut("next", "▶")
                .tpl("g.round({in:x}, {in:y}, {in:w}, {in:h});\n{flow:next}");
        t("draw.fill", "Нарисовать прямоугольник", DRAW).flowIn().hud().inp("x", "X", "number", "6").inp("y", "Y", "number", "6")
                .inp("w", "Ширина", "number", "40").inp("h", "Высота", "number", "10").inp("color", "Цвет", "text", "#80000000").flowOut("next", "▶").kw("rect")
                .tpl("g.rect({in:x}, {in:y}, {in:w}, {in:h}, {in:color});\n{flow:next}");
        t("draw.panel", "Нарисовать панель", DRAW).flowIn().hud().inp("x", "X", "number", "6").inp("y", "Y", "number", "6")
                .inp("w", "Ширина", "number", "80").inp("h", "Высота", "number", "30").flowOut("next", "▶")
                .tpl("g.panel({in:x}, {in:y}, {in:w}, {in:h});\n{flow:next}");
        t("draw.item", "Нарисовать предмет", DRAW).flowIn().hud().inp("id", "Предмет", "text", "minecraft:diamond").inp("x", "X", "number", "6").inp("y", "Y", "number", "6")
                .flowOut("next", "▶").kw("item иконка")
                .tpl("g.item({in:id}, {in:x}, {in:y});\n{flow:next}");
        value("draw.width", "Ширина текста", DRAW).hud().inp("text", "Текст", "text", "").kw("width").expr("g.width(String({in:text}))");
        value("val.sw", "Ширина экрана", DRAW).hud().expr("g.w");
        value("val.sh", "Высота экрана", DRAW).hud().expr("g.h");

        // ======================= ПРЕДМЕТ (ItemStack) =======================
        multi("it.break", "Разобрать предмет", ITEM).inv("item", "Предмет").dti("item", "item")
                .kw("item stack itemstack поля id name count прочность чары компоненты теги")
                .outt("id", "id", fld("item", "id"), "text").outt("name", "Название", fld("item", "name"), "text")
                .outt("count", "Количество", fld("item", "count"), "number")
                .outt("dur", "Прочность (осталось)", "((it) => it ? it.maxDamage - it.damage : 0)({in:item})", "number")
                .outt("damage", "Урон прочности", fld("item", "damage"), "number").outt("maxDamage", "Макс. прочность", fld("item", "maxDamage"), "number")
                .outt("ench", "Зачарования", "(" + fld("item", "enchants") + " || [])", "list")
                .outt("tags", "Теги", "(" + fld("item", "tags") + " || [])", "list")
                .outt("comps", "Компоненты", "(" + fld("item", "components") + " || [])", "list")
                .outt("slot", "Слот", fld("item", "slot"), "number")
                .outt("empty", "Пустой?", "((({in:item}) || {empty: true}).empty)", "bool");
        value("g.enchant", "Уровень зачарования предмета", ITEM).inv("item", "Предмет").dti("item", "item").inp("ench", "Зачарование", "text", "breach")
                .kw("enchant чары зачарование breach sharpness 0 нет")
                .expr("((it) => { const e = (it || {}).enchants || []; for (let i = 0; i < e.length; i++) if (e[i].id.endsWith(\":\" + {in:ench})) return e[i].level; return 0; })({in:item})");
        value("it.tag", "Предмет имеет тег", ITEM).inv("item", "Предмет").dti("item", "item").inp("tag", "Тег", "text", "minecraft:swords").kw("tag тег")
                .expr("((((({in:item}) || {}).tags) || []).includes({in:tag}))");
        value("it.comp", "Предмет имеет компонент", ITEM).inv("item", "Предмет").dti("item", "item").inp("comp", "Компонент", "text", "minecraft:enchantments").kw("component компонент")
                .expr("((((({in:item}) || {}).components) || []).includes({in:comp}))");
        value("it.is", "Предмет — это…", ITEM).inv("item", "Предмет").dti("item", "item").inp("id", "Id содержит", "text", "mace").kw("тип проверка id")
                .expr("String(" + fld("item", "id") + " || \"\").includes({in:id})");
        value("g.findslot", "Слот хотбара с предметом", ITEM).inp("item", "Id содержит", "text", "mace").inp("ench", "Зачарование (пусто — любое)", "text", "breach")
                .kw("find hotbar найти слот булава меч")
                .expr("(() => { const want = String({in:item}); const en = String({in:ench}); const inv = inventory(); for (let i = 0; i < inv.length; i++) { const s = inv[i]; if (s.slot > 8 || !s.id.includes(want)) continue; if (en === \"\") return s.slot; for (let j = 0; j < s.enchants.length; j++) if (s.enchants[j].id.endsWith(\":\" + en)) return s.slot; } return -1; })()");

        // ======================= СУЩЕСТВО (Entity) =======================
        value("g.me", "Игрок (я)", ENTITY).kw("me объект игрок").expr("me()");
        value("g.ent", "Существа рядом (список)", ENTITY).inp("r", "Радиус", "number", "32").inp("type", "Тип (пусто — все)", "text", "").kw("entities мобы игроки список")
                .expr("({in:type} ? entities({in:r}, {in:type}) : entities({in:r}))");
        multi("en.break", "Разобрать существо", ENTITY).inv("e", "Существо").dti("e", "entity")
                .kw("entity поля позиция скорость здоровье эффекты тип дистанция щит")
                .outt("type", "Тип", fld("e", "type"), "text").outt("name", "Имя", fld("e", "name"), "text").outt("player", "Игрок?", fld("e", "player"), "bool")
                .outt("pos", "Позиция", fld("e", "pos"), "vec3").outt("vel", "Скорость (вектор)", fld("e", "velocity"), "vec3")
                .outt("speed", "Скорость (блок/с)", fld("e", "speed"), "number").outt("dist", "Дистанция", fld("e", "distance"), "number")
                .outt("hp", "Здоровье", fld("e", "health"), "number").outt("maxhp", "Макс. здоровье", fld("e", "maxHealth"), "number")
                .outt("armor", "Броня", fld("e", "armor"), "number")
                .outt("main", "В основной руке", fld("e", "mainHand"), "item").outt("off", "Во второй руке", fld("e", "offHand"), "item")
                .outt("fx", "Эффекты", "(" + fld("e", "effects") + " || [])", "list")
                .outt("block", "Блокирует?", fld("e", "blocking"), "bool").outt("shield", "Со щитом?", fld("e", "shield"), "bool");
        value("en.effect", "Уровень эффекта у существа", ENTITY).inv("e", "Существо").dti("e", "entity").inp("eff", "Эффект", "text", "strength").kw("effect эффект зелье 0 нет")
                .expr("((e) => { const f = (e || {}).effects || []; for (let i = 0; i < f.length; i++) if (f[i].id.endsWith(\":\" + {in:eff})) return f[i].level; return 0; })({in:e})");
        value("en.holds", "Существо держит…", ENTITY).inv("e", "Существо").dti("e", "entity").inp("what", "Id содержит", "text", "shield").kw("holds hand рука предмет")
                .expr("((e) => { const h = [(e || {}).mainHand, (e || {}).offHand]; for (let i = 0; i < 2; i++) if (h[i] && String(h[i].id).includes({in:what})) return true; return false; })({in:e})");

        // ======================= ВЕКТОР / ПОЗИЦИЯ (Vec3, BlockPos) =======================
        value("vec.me", "Моя позиция", VEC).kw("position pos координаты игрок").expr("((me() || {}).pos)");
        value("vec.look", "Куда я смотрю (вектор)", VEC).kw("direction look взгляд направление")
                .expr("((m) => { const yw = m.yaw * Math.PI / 180, pt = m.pitch * Math.PI / 180; return {x: -Math.sin(yw) * Math.cos(pt), y: -Math.sin(pt), z: Math.cos(yw) * Math.cos(pt)}; })(me() || {yaw: 0, pitch: 0})");
        value("vec.new", "Вектор из X Y Z", VEC).inp("x", "X", "number", "0").inp("y", "Y", "number", "0").inp("z", "Z", "number", "0").kw("vec3 vector собрать создать позиция")
                .expr("({x: {in:x}, y: {in:y}, z: {in:z}})");
        multi("vec.break", "Разобрать вектор", VEC).invOpt("v", "Вектор / позиция").dti("v", "vec3").kw("vec3 x y z координаты")
                .outt("x", "X", fld("v", "x"), "number").outt("y", "Y", fld("v", "y"), "number").outt("z", "Z", fld("v", "z"), "number");
        value("vec.add", "Вектор: сложить", VEC).invOpt("a", "A").dti("a", "vec3").invOpt("b", "B").dti("b", "vec3").kw("plus сумма")
                .expr("((a, b) => ({x: a.x + b.x, y: a.y + b.y, z: a.z + b.z}))({in:a} || " + Z3 + ", {in:b} || " + Z3 + ")");
        value("vec.sub", "Вектор: вычесть (A − B)", VEC).invOpt("a", "A").dti("a", "vec3").invOpt("b", "B").dti("b", "vec3").kw("minus разность")
                .expr("((a, b) => ({x: a.x - b.x, y: a.y - b.y, z: a.z - b.z}))({in:a} || " + Z3 + ", {in:b} || " + Z3 + ")");
        value("vec.scale", "Вектор: умножить на число", VEC).invOpt("v", "Вектор").dti("v", "vec3").inp("k", "Множитель", "number", "1").kw("scale")
                .expr("((a, k) => ({x: a.x * k, y: a.y * k, z: a.z * k}))({in:v} || " + Z3 + ", {in:k})");
        value("vec.len", "Вектор: длина", VEC).invOpt("v", "Вектор").dti("v", "vec3").kw("length magnitude")
                .expr("((a) => Math.hypot(a.x, a.y, a.z))({in:v} || " + Z3 + ")");
        value("vec.dist", "Расстояние между точками", VEC).invOpt("a", "A").dti("a", "vec3").invOpt("b", "B").dti("b", "vec3").kw("distance")
                .expr("((a, b) => Math.hypot(a.x - b.x, a.y - b.y, a.z - b.z))({in:a} || " + Z3 + ", {in:b} || " + Z3 + ")");
        value("vec.norm", "Вектор: единичной длины", VEC).invOpt("v", "Вектор").dti("v", "vec3").kw("normalize")
                .expr("((a) => { const l = Math.hypot(a.x, a.y, a.z) || 1; return {x: a.x / l, y: a.y / l, z: a.z / l}; })({in:v} || " + Z3 + ")");
        value("vec.dot", "Скалярное произведение", VEC).invOpt("a", "A").dti("a", "vec3").invOpt("b", "B").dti("b", "vec3").kw("dot")
                .expr("((a, b) => a.x * b.x + a.y * b.y + a.z * b.z)({in:a} || " + Z3 + ", {in:b} || " + Z3 + ")");
        value("vec.lerp", "Вектор: смешать A и B", VEC).invOpt("a", "A").dti("a", "vec3").invOpt("b", "B").dti("b", "vec3").inp("t", "Доля 0..1", "number", "0.5").kw("lerp")
                .expr("((a, b, t) => ({x: a.x + (b.x - a.x) * t, y: a.y + (b.y - a.y) * t, z: a.z + (b.z - a.z) * t}))({in:a} || " + Z3 + ", {in:b} || " + Z3 + ", {in:t})");
        value("vec.block", "Позиция → координаты блока", VEC).invOpt("v", "Позиция").dti("v", "vec3").kw("blockpos floor целые")
                .expr("((a) => ({x: Math.floor(a.x), y: Math.floor(a.y), z: Math.floor(a.z)}))({in:v} || " + Z3 + ")");
        value("bp.block", "Блок в позиции", VEC).invOpt("v", "Позиция").dti("v", "vec3").kw("block id блок по координатам")
                .expr("((a) => block(a.x, a.y, a.z))({in:v} || " + Z3 + ")");

        // ======================= ЦВЕТ (Color) =======================
        value("col.rgb", "Цвет из R G B", COLOR).inp("r", "R 0..255", "number", "255").inp("g", "G 0..255", "number", "255").inp("b", "B 0..255", "number", "255").kw("color цвет rgb")
                .expr("({r: {in:r}, g: {in:g}, b: {in:b}, a: 255})");
        value("col.new", "Цвет из R G B A", COLOR).inp("r", "R 0..255", "number", "255").inp("g", "G 0..255", "number", "255").inp("b", "B 0..255", "number", "255").inp("a", "A 0..255", "number", "255")
                .kw("color rgba прозрачность").expr("({r: {in:r}, g: {in:g}, b: {in:b}, a: {in:a}})");
        value("col.hsv", "Цвет из тона/яркости", COLOR).inp("h", "Тон 0..1", "number", "0.5").inp("s", "Насыщ. 0..1", "number", "1").inp("v", "Яркость 0..1", "number", "1").kw("hsv цвет радуга")
                .expr("((n) => ({r: (n >> 16) & 255, g: (n >> 8) & 255, b: n & 255, a: 255}))(hsv({in:h}, {in:s}, {in:v}))");
        value("col.hex", "Цвет из текста #RRGGBB", COLOR).inp("s", "Текст", "text", "#ff8800").kw("hex цвет строка")
                .expr("((s) => { const h = String(s).replace(\"#\", \"\"); if (h.length > 6) return {r: parseInt(h.slice(2, 4), 16) || 0, g: parseInt(h.slice(4, 6), 16) || 0, b: parseInt(h.slice(6, 8), 16) || 0, a: parseInt(h.slice(0, 2), 16) || 0}; return {r: parseInt(h.slice(0, 2), 16) || 0, g: parseInt(h.slice(2, 4), 16) || 0, b: parseInt(h.slice(4, 6), 16) || 0, a: 255}; })({in:s})");
        multi("col.break", "Разобрать цвет", COLOR).invOpt("c", "Цвет").dti("c", "color").kw("color r g b a")
                .outt("r", "R", fld("c", "r"), "number").outt("g", "G", fld("c", "g"), "number").outt("b", "B", fld("c", "b"), "number").outt("a", "A", fld("c", "a"), "number");
        value("col.mix", "Цвет: смешать A и B", COLOR).invOpt("a", "A").dti("a", "color").invOpt("b", "B").dti("b", "color").inp("t", "Доля 0..1", "number", "0.5").kw("lerp градиент")
                .expr("((a, b, t) => ({r: a.r + (b.r - a.r) * t, g: a.g + (b.g - a.g) * t, b: a.b + (b.b - a.b) * t, a: a.a + (b.a - a.a) * t}))({in:a} || {r: 0, g: 0, b: 0, a: 255}, {in:b} || {r: 255, g: 255, b: 255, a: 255}, {in:t})");
        value("col.tohex", "Цвет → текст #RRGGBB", COLOR).invOpt("c", "Цвет").dti("c", "color").kw("hex")
                .expr("((c) => { const h = (v) => (Math.max(0, Math.min(255, Math.round(v))) + 256).toString(16).slice(1); return \"#\" + h(c.r) + h(c.g) + h(c.b); })({in:c} || {r: 0, g: 0, b: 0})");

        // ======================= КОНТЕЙНЕР (инвентарь, сундук) =======================
        value("ct.player", "Инвентарь игрока (контейнер)", CONT).kw("container inventory слоты 0-8 хотбар 36-39 броня 40 вторая рука").expr("container(\"player\")");
        value("ct.open", "Открытый контейнер (сундук и т.п.)", CONT).kw("container chest сундук бочка открыт").expr("container(\"open\")");
        value("ct.slots", "Слоты контейнера (список)", CONT).invOpt("c", "Контейнер").dti("c", "container").kw("slots")
                .expr("((({in:c}) || {}).slots || [])");
        value("ct.slot", "Предмет в слоте №", CONT).invOpt("c", "Контейнер").dti("c", "container").inp("n", "Слот №", "number", "0").kw("slot")
                .expr("((({in:c}) || {}).slots || [])[{in:n}]");
        value("ct.hotbar", "Хотбар (9 слотов)", CONT).invOpt("c", "Контейнер").dti("c", "container").kw("hotbar")
                .expr("((({in:c}) || {}).slots || []).slice(0, 9)");
        value("ct.count", "Сколько предметов в контейнере", CONT).invOpt("c", "Контейнер").dti("c", "container").inp("id", "Id содержит", "text", "apple").kw("count сумма количество")
                .expr("((s, w) => { let n = 0; for (let i = 0; i < s.length; i++) if (!s[i].empty && s[i].id.includes(w)) n += s[i].count; return n; })(((({in:c}) || {}).slots || []), {in:id})");
        value("ct.find", "Непустые слоты с предметом", CONT).invOpt("c", "Контейнер").dti("c", "container").inp("id", "Id содержит (пусто — любые)", "text", "").kw("find filter найти")
                .expr("((s, w) => s.filter((x) => !x.empty && x.id.includes(w)))(((({in:c}) || {}).slots || []), {in:id})");
        value("ct.title", "Название контейнера", CONT).invOpt("c", "Контейнер").dti("c", "container").kw("title").expr("(" + fld("c", "title") + " || \"\")");

        // ======================= АГРЕГАЦИЯ СПИСКОВ ПО ПОЛЮ =======================
        // поле — путь через точку: «distance», «mainHand.id», «pos.y»
        final String PATH = "const ps = String(f).split(\".\"); let a = x; for (let i = 0; i < ps.length; i++) a = a == null ? null : a[ps[i]];";
        final String FILTER = "((l, f, w) => l.filter((x) => { " + PATH + " return {raw:op}; }))({in:list} || [], {in:field}, {in:v})";
        value("li.filterby", "Отобрать по полю", LIST).inv("list", "Список").inp("field", "Поле", "text", "distance")
                .enmc("op", "Условие", "меньше", "равно|a == w", "не равно|a != w", "больше|a > w", "меньше|a < w", "не меньше|a >= w", "не больше|a <= w",
                        "содержит|(Array.isArray(a) ? a.includes(w) : String(a).includes(String(w)))", "истина|!!a", "ложь|!a", "пусто|a == null")
                .inpAny("v", "Значение", "16").kw("filter where фильтр отфильтровать поле условие").expr(FILTER);
        value("li.findby", "Первый подходящий по полю", LIST).inv("list", "Список").inp("field", "Поле", "text", "health")
                .enmc("op", "Условие", "больше", "равно|a == w", "не равно|a != w", "больше|a > w", "меньше|a < w", "не меньше|a >= w", "не больше|a <= w",
                        "содержит|(Array.isArray(a) ? a.includes(w) : String(a).includes(String(w)))", "истина|!!a", "ложь|!a", "пусто|a == null")
                .inpAny("v", "Значение", "0").kw("find найти первый").expr("(" + FILTER + ")[0]");
        value("li.sortby", "Отсортировать по полю", LIST).inv("list", "Список").inp("field", "Поле", "text", "distance")
                .enmc("dir", "Порядок", "по возрастанию", "по возрастанию|1", "по убыванию|-1").kw("sort сортировка упорядочить")
                .expr("((l, f, d) => { const ps = String(f).split(\".\"); const g = (o) => { let a = o; for (let i = 0; i < ps.length; i++) a = a == null ? null : a[ps[i]]; return a; }; return l.slice().sort((p, q) => { const a = g(p), b = g(q); return d * (a < b ? -1 : a > b ? 1 : 0); }); })({in:list} || [], {in:field}, {raw:dir})");
        value("li.extreme", "Элемент с мин/макс полем", LIST).inv("list", "Список").inp("field", "Поле", "text", "distance")
                .enmc("op", "Какой", "минимум", "минимум|<", "максимум|>").kw("min max ближайший самый nearest")
                .expr("((l, f) => { const ps = String(f).split(\".\"); let best, bv, have = false; for (let k = 0; k < l.length; k++) { let a = l[k]; for (let i = 0; i < ps.length; i++) a = a == null ? null : a[ps[i]]; if (!have || a {raw:op} bv) { best = l[k]; bv = a; have = true; } } return best; })({in:list} || [], {in:field})");
        value("li.pluck", "Список значений поля", LIST).inv("list", "Список").inp("field", "Поле", "text", "name").kw("map pluck собрать поле")
                .expr("((l, f) => l.map((x) => { " + PATH + " return a; }))({in:list} || [], {in:field})");
        value("li.first", "Первый элемент", LIST).inv("list", "Список").kw("first head").expr("({in:list} || [])[0]");
        value("li.last", "Последний элемент", LIST).inv("list", "Список").kw("last").expr("(l => l[l.length - 1])({in:list} || [])");
        value("li.head", "Первые N элементов", LIST).inv("list", "Список").inp("n", "Сколько", "number", "3").kw("head take limit первые")
                .expr("({in:list} || []).slice(0, Math.max(0, {in:n}))");
        value("li.concat", "Объединить два списка", LIST).inv("list", "Список A").invOpt("b", "Список B").dti("b", "list").kw("concat склеить")
                .expr("({in:list} || []).concat({in:b} || [])");
        value("li.unique", "Убрать повторы", LIST).inv("list", "Список").kw("unique distinct уникальные")
                .expr("(l => { const r = []; for (let i = 0; i < l.length; i++) if (!r.includes(l[i])) r.push(l[i]); return r; })({in:list} || [])");


        // ======================= НАСТРОЙКИ МОДУЛЯ =======================
        value("set.num", "Настройка: число", SETTING).text("label", "Название", "Значение").num("def", "По умолчанию", "5", -1e6, 1e6)
                .num("min", "Минимум", "0", -1e6, 1e6).num("max", "Максимум", "10", -1e6, 1e6).setting("number").expr("settings.{setting}");
        value("set.bool", "Настройка: да/нет", SETTING).text("label", "Название", "Включено").enm("def", "По умолчанию", "true", "true", "false").setting("bool").expr("settings.{setting}");
        value("set.text", "Настройка: текст", SETTING).text("label", "Название", "Текст").text("def", "По умолчанию", "").setting("text").expr("settings.{setting}");
        value("set.mode", "Настройка: выбор из списка", SETTING).text("label", "Название", "Режим").text("opts", "Варианты через запятую", "Один,Два").text("def", "По умолчанию", "Один")
                .setting("mode").expr("settings.{setting}");
        value("set.color", "Настройка: цвет", SETTING).text("label", "Название", "Цвет").text("def", "По умолчанию", "#ff8800").setting("color").expr("settings.{setting}");

        // ======================= КОНСТАНТЫ =======================
        value("val.num", "Число", VALUE).num("n", "Число", "0", -1e9, 1e9).expr("{p:n}");
        value("val.text", "Текст", VALUE).text("s", "Текст", "").expr("{p:s}");
        value("val.bool", "Да / нет", VALUE).enm("b", "Значение", "true", "true", "false").expr("{raw:b}");
        value("val.null", "Пусто (нет значения)", VALUE).kw("null undefined").expr("null");

        // ======================= СВОЙ КОД =======================
        t("js.stmt", "Свой код JavaScript", CODE).flowIn().code("code", "Код", "console.log($a);").invOpt("a", "$a").invOpt("b", "$b").invOpt("c", "$c")
                .invOpt("d", "$d").invOpt("e", "$e").invOpt("f", "$f").invOpt("g", "$g").invOpt("h", "$h")
                .flowOut("next", "▶").kw("javascript js скрипт вставка")
                .tpl("{js:code}\n{flow:next}");
        value("js.expr", "Своё выражение JavaScript", CODE).code("code", "Выражение", "$a + $b").invOpt("a", "$a").invOpt("b", "$b").invOpt("c", "$c")
                .invOpt("d", "$d").invOpt("e", "$e").invOpt("f", "$f").invOpt("g", "$g").invOpt("h", "$h")
                .kw("javascript js формула").expr("({js:code})");

        t("js.top", "Код верхнего уровня (вспомогательные функции, константы)", CODE).entry()
                .code("code", "Код", "function helper(x) {\n  return x * 2;\n}").kw("javascript js глобальный функция объявление")
                .tpl("{js:code}");

        // ======================= JAVA (мост к классам игры; нужно разрешение «java») =======================
        // Имена классов, методов и полей — те же, что в исходниках мода (Yarn): net.minecraft.client.MinecraftClient, getHealth, player.
        value("jv.mc", "MinecraftClient", JAVA).perm("java").kw("minecraft client mc клиент игра").expr("Java.mc()");
        value("jv.player", "Игрок (объект Java)", JAVA).perm("java").kw("player ClientPlayerEntity я").expr("Java.player()");
        value("jv.world", "Мир (объект Java)", JAVA).perm("java").kw("world ClientWorld").expr("Java.world()");
        value("jv.screen", "Открытый экран (объект Java)", JAVA).perm("java").kw("screen currentScreen экран окно").expr("Java.screen()");
        value("jv.entity", "Существо по номеру (объект Java)", JAVA).perm("java").inp("id", "Номер (id)", "number", "0").kw("entity getEntityById").expr("Java.entity({in:id})");
        value("jv.new", "Создать объект Java", JAVA).perm("java").text("cls", "Класс", "net.minecraft.util.math.BlockPos")
                .inpAny("a1", "Арг 1", "").inpAny("a2", "Арг 2", "").inpAny("a3", "Арг 3", "").inpAny("a4", "Арг 4", "").inpAny("a5", "Арг 5", "").inpAny("a6", "Арг 6", "")
                .kw("new конструктор создать объект класс").expr("new (Java.type({p:cls}))({args:a1,a2,a3,a4,a5,a6})");
        value("jv.sget", "Статическое поле / константа", JAVA).perm("java").text("cls", "Класс", "net.minecraft.util.Hand").text("name", "Поле", "MAIN_HAND")
                .kw("static константа enum значение перечисления").expr("Java.type({p:cls})[{p:name}]");
        value("jv.scallv", "Статический метод (значение)", JAVA).perm("java").text("cls", "Класс", "java.lang.Math").text("m", "Метод", "floor")
                .inpAny("a1", "Арг 1", "").inpAny("a2", "Арг 2", "").inpAny("a3", "Арг 3", "").inpAny("a4", "Арг 4", "").inpAny("a5", "Арг 5", "").inpAny("a6", "Арг 6", "")
                .kw("static метод вызвать класс").expr("Java.type({p:cls})[{p:m}]({args:a1,a2,a3,a4,a5,a6})");
        t("jv.scall", "Статический метод (действие)", JAVA).perm("java").flowIn().text("cls", "Класс", "net.minecraft.client.MinecraftClient").text("m", "Метод", "getInstance")
                .inpAny("a1", "Арг 1", "").inpAny("a2", "Арг 2", "").inpAny("a3", "Арг 3", "").inpAny("a4", "Арг 4", "").inpAny("a5", "Арг 5", "").inpAny("a6", "Арг 6", "")
                .flowOut("next", "▶").outv("r", "Результат", "r{id}").kw("static метод вызвать класс действие")
                .tpl("const r{id} = Java.type({p:cls})[{p:m}]({args:a1,a2,a3,a4,a5,a6});\n{flow:next}");
        value("jv.callv", "Метод объекта (значение)", JAVA).perm("java").inv("obj", "Объект").text("m", "Метод", "getHealth")
                .inpAny("a1", "Арг 1", "").inpAny("a2", "Арг 2", "").inpAny("a3", "Арг 3", "").inpAny("a4", "Арг 4", "").inpAny("a5", "Арг 5", "").inpAny("a6", "Арг 6", "")
                .kw("method метод вызвать объект").expr("({in:obj})[{p:m}]({args:a1,a2,a3,a4,a5,a6})");
        t("jv.call", "Метод объекта (действие)", JAVA).perm("java").flowIn().inv("obj", "Объект").text("m", "Метод", "swingHand")
                .inpAny("a1", "Арг 1", "").inpAny("a2", "Арг 2", "").inpAny("a3", "Арг 3", "").inpAny("a4", "Арг 4", "").inpAny("a5", "Арг 5", "").inpAny("a6", "Арг 6", "")
                .flowOut("next", "▶").outv("r", "Результат", "r{id}").kw("method метод вызвать объект действие")
                .tpl("const r{id} = ({in:obj})[{p:m}]({args:a1,a2,a3,a4,a5,a6});\n{flow:next}");
        value("jv.get", "Поле объекта", JAVA).perm("java").inv("obj", "Объект").text("f", "Поле", "player").kw("field поле свойство прочитать")
                .expr("({in:obj})[{p:f}]");
        t("jv.set", "Записать поле объекта", JAVA).perm("java").flowIn().inv("obj", "Объект").text("f", "Поле", "itemUseCooldown").inpAny("v", "Значение", "0")
                .flowOut("next", "▶").kw("field поле записать присвоить")
                .tpl("({in:obj})[{p:f}] = {in:v};\n{flow:next}");
        value("jv.private", "Закрытое поле объекта", JAVA).perm("java").inv("obj", "Объект").text("f", "Поле", "itemUseCooldown").kw("private приватное поле accessor")
                .expr("({in:obj}).$get({p:f})");
        t("jv.setprivate", "Записать закрытое поле", JAVA).perm("java").flowIn().inv("obj", "Объект").text("f", "Поле", "itemUseCooldown").inpAny("v", "Значение", "0")
                .flowOut("next", "▶").kw("private приватное поле accessor записать")
                .tpl("({in:obj}).$set({p:f}, {in:v});\n{flow:next}");
        value("jv.is", "Объект — экземпляр класса", JAVA).perm("java").inv("obj", "Объект").text("cls", "Класс", "net.minecraft.entity.LivingEntity").kw("instanceof проверка типа")
                .expr("Java.isInstance({in:obj}, {p:cls})");
        value("jv.list", "Список Java → список", JAVA).perm("java").inv("x", "Массив / список Java").kw("array iterable массив перебрать преобразовать")
                .expr("Java.list({in:x})");
        value("jv.array", "Массив Java из списка", JAVA).perm("java").text("type", "Тип элемента", "int").inv("x", "Список").kw("array массив int double")
                .expr("Java.array({p:type}, {in:x})");
        value("jv.num", "Число определённого типа Java", JAVA).perm("java").enm("kind", "Тип", "int", "int", "long", "float", "double", "short", "byte")
                .inp("a", "Число", "number", "0").kw("int float long double приведение тип число").expr("Java.{raw:kind}({in:a})");
        value("jv.proxy", "Функция → интерфейс Java", JAVA).perm("java").text("cls", "Интерфейс", "java.lang.Runnable").inv("f", "Функция")
                .kw("proxy callback интерфейс Runnable Consumer обратный вызов").expr("Java.proxy({p:cls}, {in:f})");
        value("jv.str", "Объект Java → текст", JAVA).perm("java").inv("x", "Объект").kw("toString строка текст").expr("Java.str({in:x})");

        // ======================= СОБЫТИЯ ИГРЫ (нужны разрешения только там, где они дают доступ к объектам Java или отмену) =======================
        event("ev.useblock", "ПКМ по блоку").flowOut("next", "▶").outv("pos", "Позиция", "pos").outv("block", "Блок", "block")
                .kw("use block клик правая кнопка поставить открыть").tpl("on(\"use_block\", (pos, block) => {\n{flow:next}\n});");
        event("ev.attackblock", "ЛКМ по блоку (начал ломать)").flowOut("next", "▶").outv("pos", "Позиция", "pos").outv("block", "Блок", "block")
                .kw("attack block ломать удар").tpl("on(\"attack_block\", (pos, block) => {\n{flow:next}\n});");
        event("ev.screen", "Открыт экран").flowOut("next", "▶").outv("title", "Заголовок", "title").outv("screen", "Экран (объект Java)", "screen")
                .kw("screen gui окно инвентарь меню").tpl("on(\"screen\", (title, screen) => {\n{flow:next}\n});");
        event("ev.world", "Рисование в мире (3D)").perm("java").flowOut("next", "▶").outv("ctx", "Контекст рендера (объект Java)", "ctx")
                .kw("world render 3d мир рисовать WorldRenderContext").tpl("on(\"world\", (ctx) => {\n{flow:next}\n});");
        t("flow.cancel", "Отменить действие (в событиях клика)", FLOW).perm("java").flowIn().kw("cancel отмена запретить клик")
                .tpl("return true;");

        // --- Анимации (Game engine → Анимации): только клиент, управляют объектом anim ---
        t("ev.anim", "Событие анимаций (своё или встроенное)", ANIM).entry().text("event", "Событие", "my_event").flowOut("next", "▶")
                .outv("power", "Сила", "power").outv("ctx", "Подробности (текст)", "ctx").kw("anim событие анимация свое custom удар блок окно")
                .tpl("on(\"anim\", (ev, power, ctx) => {\nif (ev !== {p:event}) return;\n{flow:next}\n});");
        t("ev.ui", "Кнопка интерфейса (нажата / наведена)", ANIM).entry().text("name", "Имя блока (свойство «Имя» в редакторе интерфейса)", "my_button")
                .enm("kind", "Что произошло", "click", "click", "hover", "open").flowOut("next", "▶")
                .kw("ui интерфейс кнопка нажата клик button click hover наведение окно gui")
                .tpl("on(\"ui\", (name, kind) => {\nif (name !== {p:name} || kind !== {p:kind}) return;\n{flow:next}\n});");
        t("ev.animend", "Анимация закончилась", ANIM).entry().text("name", "Название анимации", "Отдача при ударе").flowOut("next", "▶")
                .kw("anim animend конец завершилась")
                .tpl("on(\"animend\", (name) => {\nif (name !== {p:name}) return;\n{flow:next}\n});");
        t("an.play", "Проиграть анимацию", ANIM).flowIn().inp("name", "Название", "text", "Отдача при ударе").inp("power", "Сила (1 = как задано)", "number", "1").flowOut("next", "▶")
                .kw("anim animation запустить анимация").tpl("anim.play({in:name}, {in:power});\n{flow:next}");
        t("an.stop", "Остановить анимацию", ANIM).flowIn().inp("name", "Название (пусто — все)", "text", "").flowOut("next", "▶")
                .kw("anim stop остановить").tpl("anim.stop({in:name});\n{flow:next}");
        t("an.fire", "Вызвать событие анимаций", ANIM).flowIn().inp("event", "Событие", "text", "my_event").inp("power", "Сила", "number", "1").flowOut("next", "▶")
                .kw("anim fire событие свое custom вызвать").tpl("anim.fire({in:event}, {in:power});\n{flow:next}");
        t("an.pulse", "Импульс канала (туда и обратно)", ANIM).flowIn().enmc("channel", "Канал", "Основная рука: Поворот вверх/вниз", dev.ocl.client.anim.AnimChannels.enumPairs(false))
                .inp("amount", "Значение в пике", "number", "20").inp("ms", "Длительность, мс", "number", "300")
                .enmc("ease", "Плавность", "Плавно", dev.ocl.client.anim.Easing.enumPairs()).flowOut("next", "▶")
                .kw("anim pulse импульс рука камера тряска вспышка").tpl("anim.pulse({raw:channel}, {in:amount}, {in:ms}, {raw:ease});\n{flow:next}");
        t("an.tween", "Плавно изменить канал и держать", ANIM).flowIn().enmc("channel", "Канал", "Камера: Поле зрения", dev.ocl.client.anim.AnimChannels.enumPairs(false))
                .inp("value", "Значение", "number", "-10").inp("ms", "Длительность, мс", "number", "400")
                .enmc("ease", "Плавность", "Плавно", dev.ocl.client.anim.Easing.enumPairs()).flowOut("next", "▶")
                .kw("anim tween плавно удерживать поле зрения").tpl("anim.tween({raw:channel}, {in:value}, {in:ms}, {raw:ease});\n{flow:next}");
        t("an.release", "Вернуть канал в ноль", ANIM).flowIn().enmc("channel", "Канал", "Все каналы", dev.ocl.client.anim.AnimChannels.enumPairs(true))
                .inp("ms", "Длительность, мс", "number", "300").flowOut("next", "▶")
                .kw("anim release сбросить вернуть").tpl("anim.release({raw:channel}, {in:ms});\n{flow:next}");
        value("an.value", "Значение канала анимации", ANIM).enmc("channel", "Канал", "Основная рука: Поворот вверх/вниз", dev.ocl.client.anim.AnimChannels.enumPairs(false))
                .kw("anim value канал значение").expr("anim.value({raw:channel})");
        value("an.playing", "Анимация сейчас идёт?", ANIM).inp("name", "Название", "text", "Отдача при ударе")
                .kw("anim playing идёт играет").expr("anim.playing({in:name})");
        value("an.ease", "Плавность по времени (0..1)", ANIM).inp("t", "Время 0..1", "number", "0.5")
                .enmc("ease", "Плавность", "Плавно", dev.ocl.client.anim.Easing.enumPairs())
                .kw("anim ease easing плавность кривая").expr("anim.ease({raw:ease}, {in:t})");
        ret("number", "an.value", "an.ease");
        ret("bool", "an.playing");

        // --- типы выходов ---
        ret("number", "li.len", "li.index", "mp.size", "val.math", "m.fn", "val.round", "m.pow", "m.atan2", "m.clamp", "m.lerp", "m.remap", "m.dist", "m.const", "m.bit", "m.tonum",
                "val.rand", "t.len", "t.find", "li.agg", "g.ticks", "val.time", "val.num", "g.enchant", "g.findslot", "en.effect", "vec.len", "vec.dist", "vec.dot", "ct.count", "val.sw", "val.sh", "draw.width");
        ret("text", "val.join", "t.join4", "t.sub", "t.replace", "t.case", "t.pad", "t.char", "t.repeat", "t.tostr", "t.fixed", "t.json", "val.text", "g.block", "bp.block", "ct.title", "col.tohex", "val.hand");
        ret("bool", "val.cmp", "l.eq", "val.and", "val.or", "val.not", "l.isnull", "l.type", "li.has", "mp.has", "val.contains", "t.test", "val.bool", "it.tag", "it.comp", "it.is", "en.holds");
        ret("list", "jv.list", "li.new", "li.of", "li.range", "li.pluck", "t.split", "mp.keys", "mp.values", "store.keys", "ct.slots");
        ret("list:item", "g.inv", "ct.hotbar", "ct.find");
        ret("list:entity", "g.ent");
        ret("=list", "li.slice", "li.copy", "li.filter", "li.filterby", "li.sortby", "li.head", "li.concat", "li.unique");
        ret("=elem", "li.get", "li.first", "li.last", "li.findby", "li.extreme", "li.random");
        ret("map", "mp.new", "mp.copy", "g.world");
        ret("entity", "g.me");
        ret("item", "ct.slot");
        ret("vec3", "vec.me", "vec.look", "vec.new", "vec.add", "vec.sub", "vec.scale", "vec.norm", "vec.lerp");
        ret("blockpos", "vec.block");
        ret("color", "col.rgb", "col.new", "col.hsv", "col.hex", "col.mix");
        ret("container", "ct.player", "ct.open");
        for (Type ty : ALL.values()) for (Port p : ty.in) if (!p.flow && p.id.equals("color") && "text".equals(p.ptype)) p.dtype = "color";
        for (String id : new String[]{"act.print", "act.chat", "act.toast"}) { Type ty = ALL.get(id); if (ty != null) ty.dti("text", "any"); }
    }
}
