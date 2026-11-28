package dev.ocl.client.script.js;

/** Вызываемое значение: функция скрипта или встроенная. */
public abstract class JSFunction extends JSObject {
    public String name = "";

    protected JSFunction(JSObject proto) { super(proto); }

    public abstract Object call(Interp in, Object self, Object[] args);

    /** new F(...): создаёт объект с прототипом F.prototype и вызывает F как конструктор. */
    public Object construct(Interp in, Object[] args) {
        Object p = get("prototype");
        JSObject o = new JSObject(p instanceof JSObject po ? po : in.objectProto);
        Object r = call(in, o, args);
        return r instanceof JSObject ? r : o;
    }

    public interface Native { Object call(Interp in, Object self, Object[] args); }

    public static final class NativeFn extends JSFunction {
        private final Native fn;
        public NativeFn(Interp in, String name, Native fn) {
            super(in.functionProto);
            this.name = name;
            this.fn = fn;
        }
        @Override public Object call(Interp in, Object self, Object[] args) { return fn.call(in, self, args); }
    }
}
