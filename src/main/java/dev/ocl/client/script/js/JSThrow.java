package dev.ocl.client.script.js;

/** Исключение, брошенное скриптом (throw) или рантаймом (TypeError и т.п.) — его ловит try/catch. */
public final class JSThrow extends RuntimeException {
    public final transient Object value;

    public JSThrow(Object value) {
        super(null, null, false, false);
        this.value = value;
    }

    @Override public String getMessage() { return JS.toStr(value); }
}
