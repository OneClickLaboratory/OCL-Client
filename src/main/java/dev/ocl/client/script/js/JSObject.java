package dev.ocl.client.script.js;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

public class JSObject {
    protected static final Object NOT_FOUND = new Object();

    public final LinkedHashMap<String, Object> props = new LinkedHashMap<>();
    public JSObject proto;

    public JSObject() {}
    public JSObject(JSObject proto) { this.proto = proto; }

    protected Object getOwn(String k) {
        Object v = props.get(k);
        if (v == null && !props.containsKey(k)) return NOT_FOUND;
        return v;
    }

    public Object get(String k) {
        for (JSObject o = this; o != null; o = o.proto) {
            Object v = o.getOwn(k);
            if (v != NOT_FOUND) return v;
        }
        return JS.UNDEF;
    }

    public void put(String k, Object v) { props.put(k, v); }

    public boolean hasOwn(String k) { return getOwn(k) != NOT_FOUND; }

    public boolean has(String k) {
        for (JSObject o = this; o != null; o = o.proto) if (o.getOwn(k) != NOT_FOUND) return true;
        return false;
    }

    public boolean delete(String k) { props.remove(k); return true; }

    public List<String> keys() { return new ArrayList<>(props.keySet()); }
}
