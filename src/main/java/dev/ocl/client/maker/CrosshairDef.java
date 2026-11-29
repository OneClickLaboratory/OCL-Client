package dev.ocl.client.maker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Прицел из Maker: пиксели, разбиение на части и правила движка
 * («когда → какие части → что сделать»). Хранится как JSON в config/oclclient/maker/crosshairs.
 */
public final class CrosshairDef {
    public static final int MAX_PARTS = 12;

    /** Одно правило движка. mask — биты частей (бит i = часть i). */
    public static final class Rule {
        /** id триггера из {@link CrosshairEngine#TRIGGERS}. */
        public String trigger = "module_target";
        /** tint — покрасить, hide — спрятать, show — показывать только когда сработало, shift — разъехаться, alpha — прозрачность %. */
        public String action = "tint";
        public int mask;
        public int color = 0xFFFF4040;
        /** shift: пикселей наружу; alpha: проценты. */
        public int amount = 2;

        public Rule() {}

        public Rule(String trigger, String action, int mask, int color, int amount) {
            this.trigger = trigger;
            this.action = action;
            this.mask = mask;
            this.color = color;
            this.amount = amount;
        }
    }

    public int size = 15;
    public int[] px = new int[15 * 15];
    /** Номер части каждого пикселя, -1 — без части (рисуется без правил). */
    public int[] part = new int[15 * 15];
    public List<String> partNames = new ArrayList<>();
    public List<Rule> rules = new ArrayList<>();
    /** Ванильная инверсия цвета относительно фона. */
    public boolean invert = true;

    public CrosshairDef() { Arrays.fill(part, -1); }

    /** Чинит данные после загрузки из JSON. */
    public CrosshairDef normalize() {
        if (size < 3 || size > 64) size = 15;
        if (px == null || px.length != size * size) px = Arrays.copyOf(px == null ? new int[0] : px, size * size);
        if (part == null || part.length != size * size) {
            int[] np = new int[size * size];
            Arrays.fill(np, -1);
            if (part != null) System.arraycopy(part, 0, np, 0, Math.min(part.length, np.length));
            part = np;
        }
        if (partNames == null) partNames = new ArrayList<>();
        if (rules == null) rules = new ArrayList<>();
        while (partNames.size() > MAX_PARTS) partNames.remove(partNames.size() - 1);
        for (int i = 0; i < part.length; i++) if (part[i] >= partNames.size()) part[i] = -1;
        for (Rule r : rules) {
            if (r.trigger == null) r.trigger = "module_target";
            if (r.action == null) r.action = "tint";
        }
        return this;
    }

    public PixelImage image() { return new PixelImage(size, size, px); }

    public int allMask() { return (1 << partNames.size()) - 1; }

    // ---------------------------------------------------------------- заготовки

    public static final String[][] PRESETS = {
            {"plus", "Крест"}, {"gap", "С зазором"}, {"dot", "Точка"}, {"ring", "Круг"},
            {"square", "Рамка"}, {"corners", "Углы"}, {"blank", "Пусто"}};

    public static CrosshairDef preset(String id) {
        CrosshairDef d = new CrosshairDef();
        int s = d.size, c = s / 2;
        int white = 0xFFFFFFFF;
        switch (id) {
            case "plus" -> {
                for (int i = 1; i < s - 1; i++) { d.px[c * s + i] = white; d.px[i * s + c] = white; }
            }
            case "gap" -> {
                for (int i = 3; i <= 6; i++) {
                    d.px[c * s + (c - i)] = white; d.px[c * s + (c + i)] = white;
                    d.px[(c - i) * s + c] = white; d.px[(c + i) * s + c] = white;
                }
            }
            case "dot" -> {
                d.px[c * s + c] = white;
                d.px[c * s + c + 1] = white; d.px[(c + 1) * s + c] = white; d.px[(c + 1) * s + c + 1] = white;
            }
            case "ring" -> {
                for (int y = 0; y < s; y++) {
                    for (int x = 0; x < s; x++) {
                        long r = Math.round(Math.sqrt((x - c) * (x - c) + (y - c) * (y - c)));
                        if (r == 5) d.px[y * s + x] = white;
                    }
                }
            }
            case "square" -> {
                for (int i = 2; i <= 12; i++) {
                    d.px[2 * s + i] = white; d.px[12 * s + i] = white;
                    d.px[i * s + 2] = white; d.px[i * s + 12] = white;
                }
            }
            case "corners" -> {
                for (int i = 0; i < 4; i++) {
                    int a = 2 + i, b = 12 - i;
                    d.px[2 * s + a] = white; d.px[2 * s + b] = white; d.px[12 * s + a] = white; d.px[12 * s + b] = white;
                    d.px[a * s + 2] = white; d.px[b * s + 2] = white; d.px[a * s + 12] = white; d.px[b * s + 12] = white;
                }
            }
            default -> { }
        }
        d.splitBySides();
        d.defaultRules();
        return d;
    }

    /** Прицел из готовой картинки (например, текущий прицел игры). Размер приводится к квадрату. */
    public static CrosshairDef fromImage(PixelImage img) {
        CrosshairDef d = new CrosshairDef();
        int s = Math.max(3, Math.min(31, Math.max(img.w, img.h)));
        d.size = s;
        d.px = new int[s * s];
        d.part = new int[s * s];
        Arrays.fill(d.part, -1);
        PixelImage sq = new PixelImage(s, s);
        for (int y = 0; y < Math.min(s, img.h); y++) for (int x = 0; x < Math.min(s, img.w); x++) sq.px[y * s + x] = img.get(x, y);
        System.arraycopy(sq.px, 0, d.px, 0, s * s);
        d.splitBySides();
        d.defaultRules();
        return d;
    }

    /** Части по сторонам: центр, верх, низ, лево, право. Существующая разбивка заменяется. */
    public void splitBySides() {
        partNames.clear();
        partNames.addAll(List.of("Центр", "Верх", "Низ", "Лево", "Право"));
        Arrays.fill(part, -1);
        double c = (size - 1) / 2.0;
        for (int i = 0; i < px.length; i++) {
            if ((px[i] >>> 24) == 0) continue;
            double dx = (i % size) - c, dy = (i / size) - c;
            if (Math.abs(dx) <= 1 && Math.abs(dy) <= 1) part[i] = 0;
            else if (Math.abs(dy) > Math.abs(dx)) part[i] = dy < 0 ? 1 : 2;
            else part[i] = dx < 0 ? 3 : 4;
        }
    }

    /** Правила по умолчанию повторяют функции модуля «Прицел»: базовый цвет и красный на цели. */
    public void defaultRules() {
        rules.clear();
        rules.add(new Rule("module_color", "tint", allMask(), 0xFFFFFFFF, 0));
        rules.add(new Rule("module_target", "tint", allMask(), 0xFFFF4040, 0));
    }
}
