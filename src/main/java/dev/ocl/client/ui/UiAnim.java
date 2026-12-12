package dev.ocl.client.ui;

import dev.ocl.client.anim.AnimEngine;
import dev.ocl.client.script.ScriptManager;

/**
 * Связь блоков интерфейса с анимациями и графами.
 *  • У блока можно выбрать анимацию (свойство «Анимация блока») и когда её запускать: при открытии окна, наведении,
 *    нажатии или по кругу. Анимация двигает/увеличивает/гасит сам блок через каналы «Блок интерфейса» (ui.x, ui.y, ui.s, ui.a).
 *  • Если у блока есть «Имя», на каждое его событие игра шлёт своё событие анимаций «ui:&lt;что&gt;:&lt;имя&gt;» (например ui:click:play)
 *    и событие графов «Кнопка интерфейса»: так анимации и графы цепляются к кнопкам без кода.
 */
public final class UiAnim {
    private UiAnim() {}

    public record Fx(double dx, double dy, double scale, double alpha) {
        public boolean identity() { return dx == 0 && dy == 0 && scale == 1 && alpha == 0; }
    }

    private static final Fx NONE = new Fx(0, 0, 1, 0);

    public static String anim(UiGraph.Node n) { return n.p.getOrDefault("anim", "").trim(); }
    public static String name(UiGraph.Node n) { return n.p.getOrDefault("name", "").trim(); }
    public static boolean wired(UiGraph.Node n) { return !anim(n).isEmpty() || !name(n).isEmpty(); }

    /** Текущее смещение/размер/прозрачность блока от его анимации. */
    public static Fx fx(UiGraph.Node n) {
        String a = anim(n);
        if (a.isEmpty()) return NONE;
        double dx = AnimEngine.valueOf(a, "ui.x"), dy = AnimEngine.valueOf(a, "ui.y");
        double s = AnimEngine.valueOf(a, "ui.s"), al = AnimEngine.valueOf(a, "ui.a");
        if (dx == 0 && dy == 0 && s == 0 && al == 0) return NONE;
        return new Fx(dx, dy, Math.max(0.05, 1 + s / 100.0), al / 100.0);
    }

    /** Событие блока: kind = open | hover | click. */
    public static void fire(UiGraph.Node n, String kind) {
        String a = anim(n);
        if (!a.isEmpty() && n.get("animOn").equals(kind)) AnimEngine.playByName(a, 1);
        String nm = name(n);
        if (nm.isEmpty()) return;
        AnimEngine.fire("ui:" + kind + ":" + nm);
        ScriptManager.onUiEvent(nm, kind);
    }

    /** Анимация «по кругу»: запускаем снова, как только закончилась. */
    public static void keepLooping(UiGraph.Node n) {
        String a = anim(n);
        if (a.isEmpty() || !n.get("animOn").equals("loop")) return;
        if (!AnimEngine.playing(a)) AnimEngine.playByName(a, 1);
    }
}
