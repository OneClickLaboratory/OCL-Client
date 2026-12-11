package dev.ocl.client.script;

import dev.ocl.client.anim.AnimChannels;
import dev.ocl.client.anim.AnimEngine;
import dev.ocl.client.anim.AnimEvents;
import dev.ocl.client.anim.Easing;
import dev.ocl.client.script.js.*;

/**
 * Объект anim в скриптах и блоках Graphs: управление анимациями клиента (Game engine → Анимации).
 * Только клиент и только визуал: рука, камера, окно, вспышка. Изменяющие вызовы работают, пока модуль включён.
 *
 *   anim.play("имя", сила?)            запустить анимацию со страницы «Анимации»
 *   anim.stop("имя"?)                  остановить (без имени — все)
 *   anim.fire("событие", сила?, текст?) вызвать событие: запустит все анимации с этим запуском
 *   anim.pulse("hand.rx", 20, 300)     импульс канала: туда и обратно за 300 мс
 *   anim.tween("cam.fov", -10, 400)    плавно привести канал к значению и держать
 *   anim.release("cam.fov", 300)       вернуть канал в ноль (без имени — все)
 *   anim.value("hand.rx")              текущее значение канала
 *   anim.playing("имя")                идёт ли анимация
 *   anim.ease("out", t)                плавность: t 0..1 → 0..1
 *   anim.channels() / anim.events()    списки доступных каналов и событий
 *   on("anim", (событие, сила, текст) => …)   событие анимации (в том числе своё)
 *   on("animend", (имя) => …)          анимация закончилась
 */
final class AnimApi {
    private AnimApi() {}

    private static Object arg(Object[] a, int i) { return i < a.length ? a[i] : JS.UNDEF; }
    private static double num(Object[] a, int i, double def) { return i < a.length && a[i] != JS.UNDEF ? JS.toNum(a[i]) : def; }
    private static String str(Object[] a, int i, String def) { return i < a.length && a[i] != JS.UNDEF ? JS.toStr(a[i]) : def; }

    private static boolean may(ScriptInstance inst) {
        return !inst.loading && inst.module != null && inst.module.isEnabled() && AnimEngine.allowScriptCall();
    }

    static void install(ScriptInstance inst) {
        Interp in = inst.in;
        JSObject o = in.obj();

        in.def(o, "play", (i, s, a) -> may(inst) && AnimEngine.playByName(str(a, 0, ""), num(a, 1, 1)));
        in.def(o, "stop", (i, s, a) -> {
            if (may(inst)) AnimEngine.stop(str(a, 0, ""));
            return JS.UNDEF;
        });
        in.def(o, "fire", (i, s, a) -> may(inst) ? (double) AnimEngine.fire(str(a, 0, ""), num(a, 1, 1), str(a, 2, "")) : 0.0);
        in.def(o, "pulse", (i, s, a) -> may(inst) && AnimEngine.pulse(str(a, 0, ""), num(a, 1, 10), num(a, 2, 300), str(a, 3, "smooth")));
        in.def(o, "tween", (i, s, a) -> may(inst) && AnimEngine.tween(str(a, 0, ""), num(a, 1, 0), num(a, 2, 300), str(a, 3, "smooth")));
        in.def(o, "release", (i, s, a) -> {
            if (may(inst)) AnimEngine.release(str(a, 0, ""), num(a, 1, 0));
            return JS.UNDEF;
        });
        in.def(o, "value", (i, s, a) -> AnimEngine.value(str(a, 0, "")));
        in.def(o, "playing", (i, s, a) -> AnimEngine.playing(str(a, 0, "")));
        in.def(o, "ease", (i, s, a) -> Easing.apply(str(a, 0, "smooth"), num(a, 1, 0)));
        in.def(o, "channels", (i, s, a) -> {
            JSArray r = in.arr();
            for (AnimChannels.Ch c : AnimChannels.ALL) r.list.add(c.id());
            return r;
        });
        in.def(o, "events", (i, s, a) -> {
            JSArray r = in.arr();
            for (AnimEvents.Ev e : AnimEvents.ALL) r.list.add(e.id());
            for (String e : AnimEngine.store().events) r.list.add(e);
            return r;
        });
        in.global("anim", o);
    }
}
