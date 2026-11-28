package dev.ocl.client.script.js;

import dev.ocl.client.script.js.Lexer.T;
import dev.ocl.client.script.js.Lexer.Tok;
import dev.ocl.client.script.js.Nodes.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Разбор подмножества JavaScript (ES2015+, без классов, регулярных выражений и генераторов). */
final class Parser {
    private static final Set<String> RESERVED = Set.of(
            "var", "let", "const", "function", "return", "if", "else", "for", "while", "do", "break", "continue",
            "switch", "case", "default", "try", "catch", "finally", "throw", "new", "typeof", "void", "delete",
            "in", "instanceof", "this", "true", "false", "null");

    private final List<Tok> t;
    private int p;
    private boolean noIn;

    private Parser(List<Tok> toks) { t = toks; }

    static Block parseProgram(String src) {
        Parser ps = new Parser(new Lexer(src).lex());
        List<Node> body = new ArrayList<>();
        while (ps.peek().type != T.EOF) body.add(ps.statement());
        return new Block(body, false);
    }

    private static Node parseExprSource(String src, int line) {
        Parser ps = new Parser(new Lexer(src).lex());
        Node n = ps.expression();
        if (ps.peek().type != T.EOF) throw new ScriptError("Лишний текст внутри ${...}", line);
        return n;
    }

    // ---------------- помощники ----------------
    private Tok peek() { return t.get(p); }
    private Tok peek(int k) { return t.get(Math.min(p + k, t.size() - 1)); }
    private Tok next() { Tok x = t.get(p); if (x.type != T.EOF) p++; return x; }

    private boolean isP(String s) { Tok x = peek(); return x.type == T.PUNCT && x.text.equals(s); }
    private boolean isKw(String s) { Tok x = peek(); return x.type == T.ID && x.text.equals(s); }
    private boolean eatP(String s) { if (isP(s)) { p++; return true; } return false; }
    private boolean eatKw(String s) { if (isKw(s)) { p++; return true; } return false; }

    private ScriptError err(String msg) { return new ScriptError(msg, peek().line); }

    private void expectP(String s) {
        if (!eatP(s)) throw err("Ожидалось '" + s + "', а найдено " + peek());
    }

    private String ident() {
        Tok x = peek();
        if (x.type != T.ID || RESERVED.contains(x.text)) throw err("Ожидалось имя, а найдено " + x);
        p++;
        return x.text;
    }

    private void semi() {
        if (eatP(";")) return;
        Tok x = peek();
        if (x.type == T.EOF || (x.type == T.PUNCT && x.text.equals("}")) || x.nl) return;
        throw err("Ожидалось ';', а найдено " + x);
    }

    private <N extends Node> N at(N n, int line) { n.line = line; return n; }

    // ---------------- операторы ----------------
    private Node statement() {
        Tok x = peek();
        int line = x.line;
        if (x.type == T.PUNCT) {
            if (x.text.equals("{")) return block();
            if (x.text.equals(";")) { p++; return new Empty(); }
        }
        if (x.type == T.ID) {
            switch (x.text) {
                case "var": case "const": { Node d = varDecl(); semi(); return d; }
                case "let": {
                    Tok n = peek(1);
                    if (n.type == T.ID || (n.type == T.PUNCT && (n.text.equals("[") || n.text.equals("{")))) {
                        Node d = varDecl(); semi(); return d;
                    }
                    break;
                }
                case "function": {
                    if (peek(1).type == T.ID) { p++; return new FuncDecl(function(ident(), false)); }
                    break;
                }
                case "if": {
                    p++; expectP("(");
                    Node c = expression(); expectP(")");
                    Node a = statement();
                    Node b = eatKw("else") ? statement() : null;
                    return at(new If(c, a, b), line);
                }
                case "for": return forStmt();
                case "while": {
                    p++; expectP("(");
                    Node c = expression(); expectP(")");
                    return at(new While(c, statement(), false), line);
                }
                case "do": {
                    p++;
                    Node body = statement();
                    if (!eatKw("while")) throw err("Ожидалось while");
                    expectP("(");
                    Node c = expression(); expectP(")");
                    eatP(";");
                    return at(new While(c, body, true), line);
                }
                case "return": {
                    p++;
                    Node arg = null;
                    Tok n = peek();
                    if (!(n.nl || n.type == T.EOF || (n.type == T.PUNCT && (n.text.equals(";") || n.text.equals("}"))))) arg = expression();
                    semi();
                    return at(new Return(arg), line);
                }
                case "break": { p++; if (peek().type == T.ID && !peek().nl) p++; semi(); return new Break(); }
                case "continue": { p++; if (peek().type == T.ID && !peek().nl) p++; semi(); return new Continue(); }
                case "throw": {
                    p++;
                    Node arg = expression();
                    semi();
                    return at(new Throw(arg), line);
                }
                case "try": return tryStmt();
                case "switch": return switchStmt();
                default:
            }
        }
        Node e = expression();
        semi();
        return at(new ExprStmt(e), line);
    }

    private Block block() {
        expectP("{");
        List<Node> body = new ArrayList<>();
        while (!isP("}")) {
            if (peek().type == T.EOF) throw err("Не закрыта '{'");
            body.add(statement());
        }
        p++;
        return new Block(body, true);
    }

    private VarDecl varDecl() {
        Tok k = next();
        int line = k.line;
        VarDecl d = new VarDecl(k.text.equals("var") ? Pattern.VAR : k.text.equals("let") ? Pattern.LET : Pattern.CONST);
        d.line = line;
        do {
            d.targets.add(bindingTarget());
            d.inits.add(eatP("=") ? assignment() : null);
        } while (eatP(","));
        return d;
    }

    private Node forStmt() {
        int line = next().line;
        expectP("(");
        Node init = null;
        if (isP(";")) {
            // без инициализации
        } else if (isKw("var") || isKw("const") || (isKw("let") && (peek(1).type == T.ID || peek(1).text.equals("[") || peek(1).text.equals("{")))) {
            Tok k = peek();
            int save = p;
            p++;
            int mode = k.text.equals("var") ? Pattern.VAR : k.text.equals("let") ? Pattern.LET : Pattern.CONST;
            Pattern target = bindingTarget();
            if (isKw("of") || isKw("in")) {
                boolean of = next().text.equals("of");
                Node it = of ? assignment() : expression();
                expectP(")");
                return at(new ForEach(of, mode, target, it, statement()), line);
            }
            p = save;
            boolean old = noIn;
            noIn = true;
            init = varDecl();
            noIn = old;
        } else {
            boolean old = noIn;
            noIn = true;
            Node e = expression();
            noIn = old;
            if (isKw("of") || isKw("in")) {
                boolean of = next().text.equals("of");
                Node it = of ? assignment() : expression();
                expectP(")");
                return at(new ForEach(of, Pattern.ASSIGN, toPattern(e), it, statement()), line);
            }
            init = new ExprStmt(e);
        }
        expectP(";");
        Node test = isP(";") ? null : expression();
        expectP(";");
        Node update = isP(")") ? null : expression();
        expectP(")");
        return at(new For(init, test, update, statement()), line);
    }

    private Node tryStmt() {
        int line = next().line;
        Block body = block();
        Pattern param = null;
        Block handler = null, fin = null;
        if (eatKw("catch")) {
            if (eatP("(")) { param = bindingTarget(); expectP(")"); }
            handler = block();
        }
        if (eatKw("finally")) fin = block();
        if (handler == null && fin == null) throw err("try без catch и finally");
        return at(new Try(body, param, handler, fin), line);
    }

    private Node switchStmt() {
        int line = next().line;
        expectP("(");
        Switch s = new Switch(expression());
        s.line = line;
        expectP(")");
        expectP("{");
        while (!isP("}")) {
            if (eatKw("case")) s.tests.add(expression());
            else if (eatKw("default")) s.tests.add(null);
            else throw err("Ожидалось case или default");
            expectP(":");
            List<Node> body = new ArrayList<>();
            while (!isP("}") && !isKw("case") && !isKw("default")) body.add(statement());
            s.bodies.add(body);
        }
        p++;
        return s;
    }

    // ---------------- шаблоны привязки ----------------
    private Pattern bindingTarget() {
        if (isP("[")) {
            p++;
            ArrPat ap = new ArrPat();
            while (!isP("]")) {
                if (isP(",")) { p++; ap.targets.add(null); ap.defaults.add(null); continue; }
                if (eatP("...")) { ap.rest = bindingTarget(); break; }
                ap.targets.add(bindingTarget());
                ap.defaults.add(eatP("=") ? assignment() : null);
                if (!isP("]")) expectP(",");
            }
            expectP("]");
            return ap;
        }
        if (isP("{")) {
            p++;
            ObjPat op = new ObjPat();
            while (!isP("}")) {
                if (eatP("...")) { op.rest = bindingTarget(); break; }
                Object key;
                Pattern target;
                if (isP("[")) {
                    p++;
                    key = assignment();
                    expectP("]");
                    expectP(":");
                    target = bindingTarget();
                } else {
                    Tok k = next();
                    if (k.type != T.ID && k.type != T.STR && k.type != T.NUM) throw new ScriptError("Ожидалось имя свойства", k.line);
                    key = k.type == T.NUM ? JS.numToStr(k.num) : k.text;
                    target = eatP(":") ? bindingTarget() : new IdentPat(k.text);
                }
                op.keys.add(key);
                op.targets.add(target);
                op.defaults.add(eatP("=") ? assignment() : null);
                if (!isP("}")) expectP(",");
            }
            expectP("}");
            return op;
        }
        return new IdentPat(ident());
    }

    /** Выражение слева от = или в for-of → шаблон. */
    private Pattern toPattern(Node n) {
        if (n instanceof Pattern pt) return pt;
        if (n instanceof Ident id) return new IdentPat(id.name);
        if (n instanceof Member m) return new MemberPat(m);
        if (n instanceof ArrayLit al) {
            ArrPat ap = new ArrPat();
            for (Node it : al.items) {
                if (it == null) { ap.targets.add(null); ap.defaults.add(null); }
                else if (it instanceof Spread s) ap.rest = toPattern(s.arg);
                else if (it instanceof Assign a && a.op.equals("=")) { ap.targets.add(toPattern(a.target)); ap.defaults.add(a.value); }
                else { ap.targets.add(toPattern(it)); ap.defaults.add(null); }
            }
            return ap;
        }
        if (n instanceof ObjectLit ol) {
            ObjPat op = new ObjPat();
            for (int i = 0; i < ol.keys.size(); i++) {
                Node v = ol.vals.get(i);
                if (v instanceof Spread s) { op.rest = toPattern(s.arg); continue; }
                op.keys.add(ol.keys.get(i));
                if (v instanceof Assign a && a.op.equals("=")) { op.targets.add(toPattern(a.target)); op.defaults.add(a.value); }
                else { op.targets.add(toPattern(v)); op.defaults.add(null); }
            }
            return op;
        }
        throw new ScriptError("Нельзя присвоить это выражение", n.line);
    }

    // ---------------- выражения ----------------
    Node expression() {
        Node e = assignment();
        if (isP(",")) {
            List<Node> l = new ArrayList<>();
            l.add(e);
            while (eatP(",")) l.add(assignment());
            return new Seq(l);
        }
        return e;
    }

    private boolean arrowAhead() {
        Tok x = peek();
        if (x.type == T.ID && !RESERVED.contains(x.text) && peek(1).type == T.PUNCT && peek(1).text.equals("=>")) return true;
        if (x.type == T.PUNCT && x.text.equals("(")) {
            int depth = 0, i = p;
            while (i < t.size()) {
                Tok k = t.get(i);
                if (k.type == T.EOF) return false;
                if (k.type == T.PUNCT) {
                    if (k.text.equals("(") || k.text.equals("[") || k.text.equals("{")) depth++;
                    else if (k.text.equals(")") || k.text.equals("]") || k.text.equals("}")) {
                        depth--;
                        if (depth == 0) {
                            Tok nx = t.get(Math.min(i + 1, t.size() - 1));
                            return nx.type == T.PUNCT && nx.text.equals("=>");
                        }
                    }
                }
                i++;
            }
        }
        return false;
    }

    private Node arrow() {
        int line = peek().line;
        FuncDef d = new FuncDef();
        d.arrow = true;
        if (isP("(")) params(d);
        else { d.params.add(new IdentPat(ident())); d.defaults.add(null); }
        expectP("=>");
        if (isP("{")) d.body = block();
        else { d.body = assignment(); d.exprBody = true; }
        return at(new FuncExpr(d), line);
    }

    private void params(FuncDef d) {
        expectP("(");
        while (!isP(")")) {
            if (eatP("...")) { d.rest = bindingTarget(); break; }
            d.params.add(bindingTarget());
            d.defaults.add(eatP("=") ? assignment() : null);
            if (!isP(")")) expectP(",");
        }
        expectP(")");
    }

    private FuncDef function(String name, boolean allowAnon) {
        FuncDef d = new FuncDef();
        d.name = name == null ? "" : name;
        params(d);
        d.body = block();
        return d;
    }

    Node assignment() {
        if (arrowAhead()) return arrow();
        int line = peek().line;
        Node left = conditional();
        Tok x = peek();
        if (x.type == T.PUNCT) {
            switch (x.text) {
                case "=": case "+=": case "-=": case "*=": case "/=": case "%=": case "**=": case "<<=": case ">>=": case ">>>=":
                case "&=": case "|=": case "^=": case "&&=": case "||=": case "??=": {
                    p++;
                    Node target;
                    if (x.text.equals("=")) {
                        target = (left instanceof Ident || left instanceof Member) ? left : toPattern(left);
                    } else {
                        if (!(left instanceof Ident || left instanceof Member)) throw new ScriptError("Нельзя присвоить это выражение", line);
                        target = left;
                    }
                    return at(new Assign(x.text, target, assignment()), line);
                }
                default:
            }
        }
        return left;
    }

    private Node conditional() {
        Node c = binary(0);
        if (isP("?")) {
            int line = next().line;
            boolean old = noIn;
            noIn = false;
            Node a = assignment();
            noIn = old;
            expectP(":");
            Node b = assignment();
            return at(new Cond(c, a, b), line);
        }
        return c;
    }

    private static int prec(String op) {
        switch (op) {
            case "??": return 1;
            case "||": return 2;
            case "&&": return 3;
            case "|": return 4;
            case "^": return 5;
            case "&": return 6;
            case "==": case "!=": case "===": case "!==": return 7;
            case "<": case ">": case "<=": case ">=": case "instanceof": case "in": return 8;
            case "<<": case ">>": case ">>>": return 9;
            case "+": case "-": return 10;
            case "*": case "/": case "%": return 11;
            case "**": return 12;
            default: return -1;
        }
    }

    private Node binary(int minPrec) {
        Node left = unary();
        while (true) {
            Tok x = peek();
            String op = null;
            if (x.type == T.PUNCT) op = x.text;
            else if (x.type == T.ID && (x.text.equals("instanceof") || (x.text.equals("in") && !noIn))) op = x.text;
            if (op == null) break;
            int pr = prec(op);
            if (pr < 0 || pr < minPrec) break;
            p++;
            Node right = op.equals("**") ? binary(pr) : binary(pr + 1);
            if (op.equals("&&") || op.equals("||") || op.equals("??")) left = at(new Logical(op, left, right), x.line);
            else left = at(new Binary(op, left, right), x.line);
        }
        return left;
    }

    private Node unary() {
        Tok x = peek();
        if (x.type == T.PUNCT) {
            switch (x.text) {
                case "!": case "-": case "+": case "~": p++; return at(new Unary(x.text, unary()), x.line);
                case "++": case "--": {
                    p++;
                    Node tg = unary();
                    if (!(tg instanceof Ident || tg instanceof Member)) throw new ScriptError("Нельзя изменить это выражение", x.line);
                    return at(new Update(x.text.equals("++"), true, tg), x.line);
                }
                default:
            }
        } else if (x.type == T.ID && (x.text.equals("typeof") || x.text.equals("void") || x.text.equals("delete"))) {
            p++;
            return at(new Unary(x.text, unary()), x.line);
        }
        Node e = postfix();
        return e;
    }

    private Node postfix() {
        Node e = callMember();
        Tok x = peek();
        if (x.type == T.PUNCT && !x.nl && (x.text.equals("++") || x.text.equals("--"))) {
            if (!(e instanceof Ident || e instanceof Member)) throw new ScriptError("Нельзя изменить это выражение", x.line);
            p++;
            return at(new Update(x.text.equals("++"), false, e), x.line);
        }
        return e;
    }

    private Node callMember() {
        Node e;
        int line = peek().line;
        boolean sawOpt = false;
        if (isKw("new")) {
            p++;
            Node callee = memberOnly();
            List<Node> args = isP("(") ? arguments() : new ArrayList<>();
            e = at(new New(callee, args), line);
        } else {
            e = primary();
        }
        while (true) {
            Tok x = peek();
            if (x.type != T.PUNCT) break;
            if (x.text.equals(".")) {
                p++;
                e = at(new Member(e, new Lit(propName()), false), x.line);
            } else if (x.text.equals("?.")) {
                p++;
                sawOpt = true;
                if (isP("(")) e = at(new Call(e, arguments(), true), x.line);
                else if (isP("[")) {
                    p++;
                    Node k = expression();
                    expectP("]");
                    e = at(new Member(e, k, true), x.line);
                } else e = at(new Member(e, new Lit(propName()), true), x.line);
            } else if (x.text.equals("[")) {
                p++;
                boolean old = noIn;
                noIn = false;
                Node k = expression();
                noIn = old;
                expectP("]");
                e = at(new Member(e, k, false), x.line);
            } else if (x.text.equals("(")) {
                e = at(new Call(e, arguments(), false), x.line);
            } else break;
        }
        return sawOpt ? new OptChain(e) : e;
    }

    /** Для new: только member-цепочка без вызовов. */
    private Node memberOnly() {
        Node e = isKw("new") ? callMember() : primary();
        while (true) {
            Tok x = peek();
            if (x.type == T.PUNCT && x.text.equals(".")) {
                p++;
                e = at(new Member(e, new Lit(propName()), false), x.line);
            } else if (x.type == T.PUNCT && x.text.equals("[")) {
                p++;
                Node k = expression();
                expectP("]");
                e = at(new Member(e, k, false), x.line);
            } else break;
        }
        return e;
    }

    private String propName() {
        Tok x = next();
        if (x.type != T.ID) throw new ScriptError("Ожидалось имя свойства после '.', а найдено " + x, x.line);
        return x.text;
    }

    private List<Node> arguments() {
        expectP("(");
        List<Node> args = new ArrayList<>();
        boolean old = noIn;
        noIn = false;
        while (!isP(")")) {
            if (eatP("...")) args.add(new Spread(assignment()));
            else args.add(assignment());
            if (!isP(")")) expectP(",");
        }
        noIn = old;
        p++;
        return args;
    }

    private Node primary() {
        Tok x = next();
        int line = x.line;
        switch (x.type) {
            case NUM: return new Lit(x.num);
            case STR: return new Lit(x.text);
            case TPL: {
                List<Node> ex = new ArrayList<>();
                for (String s : x.exprs) ex.add(parseExprSource(s, line));
                return at(new Template(x.quasis, ex), line);
            }
            case ID: {
                switch (x.text) {
                    case "true": return new Lit(Boolean.TRUE);
                    case "false": return new Lit(Boolean.FALSE);
                    case "null": return new Lit(null);
                    case "this": return new This();
                    case "function": {
                        String name = (peek().type == T.ID && !isP("(")) ? ident() : "";
                        return at(new FuncExpr(function(name, true)), line);
                    }
                    default:
                }
                if (RESERVED.contains(x.text)) throw new ScriptError("Неожиданное слово '" + x.text + "'", line);
                return at(new Ident(x.text), line);
            }
            case PUNCT: {
                if (x.text.equals("(")) {
                    boolean old = noIn;
                    noIn = false;
                    Node e = expression();
                    noIn = old;
                    expectP(")");
                    return e;
                }
                if (x.text.equals("[")) return arrayLiteral(line);
                if (x.text.equals("{")) return objectLiteral(line);
                break;
            }
            default:
        }
        throw new ScriptError("Неожиданный токен " + x, line);
    }

    private Node arrayLiteral(int line) {
        List<Node> items = new ArrayList<>();
        boolean old = noIn;
        noIn = false;
        while (!isP("]")) {
            if (isP(",")) { p++; items.add(null); continue; }
            if (eatP("...")) items.add(new Spread(assignment()));
            else items.add(assignment());
            if (!isP("]")) expectP(",");
        }
        noIn = old;
        p++;
        return at(new ArrayLit(items), line);
    }

    private Node objectLiteral(int line) {
        ObjectLit o = new ObjectLit();
        boolean old = noIn;
        noIn = false;
        while (!isP("}")) {
            if (eatP("...")) {
                o.keys.add("");
                o.vals.add(new Spread(assignment()));
            } else {
                Object key;
                Tok k = peek();
                boolean shorthandOk = false;
                if (isP("[")) {
                    p++;
                    key = assignment();
                    expectP("]");
                } else {
                    p++;
                    if (k.type == T.ID) { key = k.text; shorthandOk = !RESERVED.contains(k.text); }
                    else if (k.type == T.STR) key = k.text;
                    else if (k.type == T.NUM) key = JS.numToStr(k.num);
                    else throw new ScriptError("Ожидалось имя свойства, а найдено " + k, k.line);
                }
                Node val;
                if (isP("(")) { // метод: foo() { ... }
                    FuncDef d = new FuncDef();
                    d.name = key instanceof String s ? s : "";
                    params(d);
                    d.body = block();
                    val = at(new FuncExpr(d), k.line);
                } else if (eatP(":")) {
                    val = assignment();
                } else if (shorthandOk) {
                    val = at(new Ident((String) key), k.line);
                    if (isP("=")) { // {a = 1} в деструктурирующем присваивании
                        p++;
                        val = at(new Assign("=", val, assignment()), k.line);
                    }
                } else throw new ScriptError("Ожидалось ':' после имени свойства", k.line);
                o.keys.add(key);
                o.vals.add(val);
            }
            if (!isP("}")) expectP(",");
        }
        noIn = old;
        p++;
        return at(o, line);
    }
}
