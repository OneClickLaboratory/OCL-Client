package dev.ocl.client.script.interop;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.*;
import java.util.regex.Pattern;

/** Таблица имён из файла Tiny v2 (mappings.tiny из архива Yarn: колонки intermediary → named). */
public final class TinyNames implements NameMap {
    private static final Pattern INTERMEDIARY = Pattern.compile("(^|[.$])class_\\d+");

    private final Map<String, String> n2r = new HashMap<>(), r2n = new HashMap<>();
    private final Map<String, Map<String, List<String>>> methods = new HashMap<>(), fields = new HashMap<>();
    private final Map<String, String> methodRev = new HashMap<>();

    private TinyNames() {}

    /** fromNs — как называется в игре (intermediary), toNs — как пишет скрипт (named). */
    public static TinyNames parse(Reader reader, String fromNs, String toNs) throws IOException {
        TinyNames t = new TinyNames();
        BufferedReader br = reader instanceof BufferedReader b ? b : new BufferedReader(reader, 1 << 16);
        String head = br.readLine();
        if (head == null || !head.startsWith("tiny\t2\t")) throw new IOException("Ожидался файл Tiny v2");
        String[] h = head.split("\t");
        int from = -1, to = -1;
        for (int i = 3; i < h.length; i++) {
            if (h[i].equals(fromNs)) from = i - 3;
            if (h[i].equals(toNs)) to = i - 3;
        }
        if (from < 0 || to < 0) throw new IOException("В таблице нет колонок " + fromNs + " и " + toNs);
        String curNamed = null;
        String line;
        while ((line = br.readLine()) != null) {
            if (line.isEmpty()) continue;
            char c0 = line.charAt(0);
            if (c0 == 'c') {
                String[] p = line.split("\t", -1);
                if (p.length < 2 + Math.max(from, to)) { curNamed = null; continue; }
                String rt = p[1 + from].replace('/', '.');
                String nm = p[1 + to].isEmpty() ? rt : p[1 + to].replace('/', '.');
                t.n2r.put(nm, rt);
                t.r2n.put(rt, nm);
                curNamed = nm;
            } else if (c0 == '\t' && curNamed != null && line.length() > 3 && line.charAt(2) == '\t') {
                char kind = line.charAt(1);
                if (kind != 'm' && kind != 'f') continue;
                String[] p = line.split("\t", -1);
                if (p.length < 3 + Math.max(from, to) + 1) continue;
                String rt = p[3 + from];
                String nm = p[3 + to].isEmpty() ? rt : p[3 + to];
                if (rt.equals(nm)) continue;
                var table = kind == 'm' ? t.methods : t.fields;
                table.computeIfAbsent(curNamed, k -> new HashMap<>()).computeIfAbsent(nm, k -> new ArrayList<>(1)).add(rt);
                if (kind == 'm') t.methodRev.put(curNamed + "#" + rt, nm);
            }
        }
        return t;
    }

    @Override public String runtimeClass(String named) { return n2r.getOrDefault(named, named); }

    @Override public String namedClass(String runtime) {
        String n = r2n.get(runtime);
        if (n != null) return n;
        int d = runtime.indexOf('$');
        if (d > 0) {
            String outer = r2n.get(runtime.substring(0, d));
            if (outer != null) return outer + runtime.substring(d);
        }
        // имя вида class_123 без записи в таблице: что это за класс, неизвестно
        if ((runtime.startsWith("net.minecraft.") || runtime.startsWith("com.mojang.")) && INTERMEDIARY.matcher(runtime).find()) return null;
        return runtime;
    }

    @Override public List<String> methodNames(String c, String n) { return look(methods, c, n); }
    @Override public List<String> fieldNames(String c, String n) { return look(fields, c, n); }

    private static List<String> look(Map<String, Map<String, List<String>>> m, String c, String n) {
        var cm = m.get(c);
        var l = cm == null ? null : cm.get(n);
        return l == null ? List.of() : l;
    }

    @Override public String namedMethod(String c, String r) { return methodRev.getOrDefault(c + "#" + r, r); }
    @Override public boolean usable() { return true; }
    public int classCount() { return r2n.size(); }
}
