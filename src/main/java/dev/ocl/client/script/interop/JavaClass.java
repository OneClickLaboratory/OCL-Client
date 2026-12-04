package dev.ocl.client.script.interop;

import dev.ocl.client.script.js.HostObject;
import dev.ocl.client.script.js.Interp;
import dev.ocl.client.script.js.JSFunction;

import java.util.List;

/** Класс Java: статические поля и методы через точку, new — конструктор. */
public final class JavaClass extends JSFunction implements HostObject {
    final Class<?> cls;
    final String named;
    final JavaBridge bridge;

    JavaClass(Interp in, JavaBridge bridge, Class<?> cls, String named) {
        super(in.functionProto);
        this.bridge = bridge;
        this.cls = cls;
        this.named = named;
        this.name = named;
    }

    @Override public Object get(String k) { return bridge.getStatic(this, k); }
    @Override public Object call(Interp in, Object self, Object[] args) { throw in.error("TypeError", "Класс Java создаётся через new: new " + named + "(…)"); }
    @Override public Object construct(Interp in, Object[] args) { return bridge.construct(this, args); }
    @Override public String hostString() { return "class " + named; }
    @Override public boolean hostSame(Object o) { return o instanceof JavaClass c && c.cls == cls; }
    @Override public List<Object> hostIterate(Interp in) { return null; }
}
