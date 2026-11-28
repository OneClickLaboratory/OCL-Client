package dev.ocl.client.script.js;

import java.util.LinkedHashMap;

/** Map и Set. Ключи сравниваются как в JS (число по значению, строка по тексту, объект по ссылке). */
public final class JSMap extends JSObject {
    public final boolean isSet;
    public final LinkedHashMap<Object, Object[]> data = new LinkedHashMap<>();

    public JSMap(JSObject proto, boolean isSet) { super(proto); this.isSet = isSet; }

    public static Object norm(Object k) {
        if (k instanceof Double d && d == 0) return 0.0; // -0 → 0
        if (k == JS.UNDEF) return "\u0000undef";
        return k == null ? "\u0000null" : k;
    }

    @Override
    protected Object getOwn(String k) {
        if (k.equals("size")) return (double) data.size();
        return super.getOwn(k);
    }
}
