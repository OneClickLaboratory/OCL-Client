package dev.ocl.client.script.js;

import java.util.ArrayList;
import java.util.List;

public class JSArray extends JSObject {
    public final ArrayList<Object> list;

    public JSArray(JSObject proto) { super(proto); list = new ArrayList<>(); }
    public JSArray(JSObject proto, List<Object> items) { super(proto); list = new ArrayList<>(items); }

    private static int index(String k) {
        int n = k.length();
        if (n == 0 || n > 9) return -1;
        int r = 0;
        for (int i = 0; i < n; i++) {
            char c = k.charAt(i);
            if (c < '0' || c > '9') return -1;
            r = r * 10 + (c - '0');
        }
        if (n > 1 && k.charAt(0) == '0') return -1;
        return r;
    }

    @Override
    protected Object getOwn(String k) {
        if (k.equals("length")) return (double) list.size();
        int i = index(k);
        if (i >= 0) return i < list.size() ? list.get(i) : NOT_FOUND;
        return super.getOwn(k);
    }

    public Object at(int i) { return i >= 0 && i < list.size() ? list.get(i) : JS.UNDEF; }

    public void setAt(int i, Object v) {
        if (i < 0 || i > 10_000_000) return;
        while (list.size() <= i) list.add(JS.UNDEF);
        list.set(i, v);
    }

    @Override
    public void put(String k, Object v) {
        if (k.equals("length")) {
            int n = Math.max(0, (int) JS.toNum(v));
            while (list.size() > n) list.remove(list.size() - 1);
            while (list.size() < n) list.add(JS.UNDEF);
            return;
        }
        int i = index(k);
        if (i >= 0) setAt(i, v); else super.put(k, v);
    }

    @Override
    public List<String> keys() {
        List<String> r = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) r.add(Integer.toString(i));
        r.addAll(props.keySet());
        return r;
    }
}
