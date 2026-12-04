package dev.ocl.client.script.interop;

import dev.ocl.client.script.js.HostObject;
import dev.ocl.client.script.js.Interp;
import dev.ocl.client.script.js.JSObject;

import java.util.List;
import java.util.Objects;

/** Объект Java внутри скрипта: поля и методы доступны через точку. */
public final class JavaObj extends JSObject implements HostObject {
    public final Object target;
    final JavaBridge bridge;

    JavaObj(JavaBridge bridge, Object target) {
        this.bridge = bridge;
        this.target = target;
    }

    @Override public Object get(String k) { return bridge.getMember(this, k); }
    @Override public void put(String k, Object v) { bridge.setMember(this, k, v); }
    @Override public boolean has(String k) { return bridge.getMember(this, k) != dev.ocl.client.script.js.JS.UNDEF; }
    @Override public boolean hasOwn(String k) { return has(k); }
    @Override public boolean delete(String k) { return false; }
    @Override public List<String> keys() { return List.of(); }

    @Override public String hostString() {
        try { return String.valueOf(target); } catch (RuntimeException e) { return "[объект Java]"; }
    }

    @Override public boolean hostSame(Object other) {
        if (!(other instanceof JavaObj o)) return false;
        if (o.target == target) return true;
        try { return Objects.equals(target, o.target); } catch (RuntimeException e) { return false; }
    }

    @Override public List<Object> hostIterate(Interp in) { return bridge.iterate(target); }
}
