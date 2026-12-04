package dev.ocl.client.script.nodes;

import com.google.gson.*;
import dev.ocl.client.script.ScriptManager;
import dev.ocl.client.script.ScriptPerms;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Сохранение графа: <имя>.nodes.json рядом с готовым <имя>.js, который подхватывает песочница. */
public final class NodeGraphIO {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final String SUFFIX = ".nodes.json";

    private NodeGraphIO() {}

    public static Path dir() { return ScriptManager.dir().resolve("nodes"); }

    public static String fileName(String name) {
        String s = name.trim().replaceAll("[^\\p{L}\\p{N} _\\-]", "").trim().replace(' ', '_');
        return s.isEmpty() ? "nodes" : s;
    }

    public static List<String> list() {
        List<String> r = new ArrayList<>();
        try (Stream<Path> s = Files.list(dir())) {
            s.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(SUFFIX)).sorted()
                    .forEach(n -> r.add(n.substring(0, n.length() - SUFFIX.length())));
        } catch (IOException ignored) {}
        return r;
    }

    /** Записывает граф и пересоздаёт .js. Возвращает предупреждения генератора. */
    public static List<String> save(NodeGraph g, String base) throws IOException {
        Files.createDirectories(dir());
        JsonObject o = new JsonObject();
        o.addProperty("name", g.name);
        o.addProperty("description", g.description);
        JsonArray ss = new JsonArray();
        for (NodeGraph.Script sc : g.scripts) {
            JsonObject so = new JsonObject();
            so.addProperty("id", sc.id);
            so.addProperty("name", sc.name);
            ss.add(so);
        }
        o.add("scripts", ss);
        JsonArray vs = new JsonArray();
        for (NodeGraph.Var v : g.vars) {
            JsonObject vo = new JsonObject();
            vo.addProperty("name", v.name);
            vo.addProperty("type", v.type);
            vo.addProperty("init", v.init);
            vs.add(vo);
        }
        o.add("variables", vs);
        JsonArray ns = new JsonArray();
        for (NodeGraph.Node n : g.nodes) {
            JsonObject no = new JsonObject();
            no.addProperty("id", n.id);
            no.addProperty("type", n.type);
            no.addProperty("x", n.x);
            no.addProperty("y", n.y);
            no.addProperty("script", n.script);
            JsonObject ps = new JsonObject();
            n.params.forEach(ps::addProperty);
            no.add("params", ps);
            ns.add(no);
        }
        o.add("nodes", ns);
        JsonArray ls = new JsonArray();
        for (NodeGraph.Link l : g.links) {
            JsonObject lo = new JsonObject();
            lo.addProperty("from", l.from);
            lo.addProperty("fromPort", l.fromPort);
            lo.addProperty("to", l.to);
            lo.addProperty("toPort", l.toPort);
            ls.add(lo);
        }
        o.add("links", ls);
        Files.writeString(dir().resolve(base + SUFFIX), GSON.toJson(o), StandardCharsets.UTF_8);
        NodeGraph.Result r = g.generate();
        Files.writeString(ScriptManager.dir().resolve(base + ".js"), r.code, StandardCharsets.UTF_8);
        // Граф сохраняют в редакторе, где видны все блоки, поэтому запрошенные им права выдаём сразу.
        // Чужой готовый .js такого не получает: ему нужен явный /ocl allow.
        if (!r.permissions.isEmpty()) {
            ScriptPerms.grant(base + ".js", ScriptPerms.sha256(r.code), r.permissions);
            ScriptManager.print("§e[" + base + "] §7выданы права: " + String.join(", ", r.permissions));
        }
        return r.warnings;
    }

    public static NodeGraph load(String base) {
        try {
            JsonObject o = GSON.fromJson(Files.readString(dir().resolve(base + SUFFIX), StandardCharsets.UTF_8), JsonObject.class);
            NodeGraph g = new NodeGraph();
            if (o.has("name")) g.name = o.get("name").getAsString();
            if (o.has("description")) g.description = o.get("description").getAsString();
            if (o.has("scripts")) {
                g.scripts.clear();
                for (JsonElement e : o.getAsJsonArray("scripts")) {
                    JsonObject so = e.getAsJsonObject();
                    g.addLoadedScript(new NodeGraph.Script(so.get("id").getAsInt(), so.get("name").getAsString()));
                }
            }
            if (o.has("variables")) {
                for (JsonElement e : o.getAsJsonArray("variables")) {
                    JsonObject vo = e.getAsJsonObject();
                    String type = vo.has("type") ? vo.get("type").getAsString() : "number";
                    g.vars.add(new NodeGraph.Var(vo.get("name").getAsString(), type, vo.has("init") ? vo.get("init").getAsString() : NodeGraph.defaultInit(type)));
                }
            }
            for (JsonElement e : o.getAsJsonArray("nodes")) {
                JsonObject no = e.getAsJsonObject();
                NodeGraph.Node n = new NodeGraph.Node();
                n.id = no.get("id").getAsInt();
                n.type = no.get("type").getAsString();
                n.x = no.get("x").getAsDouble();
                n.y = no.get("y").getAsDouble();
                if (no.has("script")) n.script = no.get("script").getAsInt();
                if (no.has("params")) for (var en : no.getAsJsonObject("params").entrySet()) n.params.put(en.getKey(), en.getValue().getAsString());
                if (n.def() != null) g.addLoaded(n);
            }
            for (JsonElement e : o.getAsJsonArray("links")) {
                JsonObject lo = e.getAsJsonObject();
                int from = lo.get("from").getAsInt(), to = lo.get("to").getAsInt();
                if (g.node(from) != null && g.node(to) != null)
                    g.links.add(new NodeGraph.Link(from, lo.get("fromPort").getAsString(), to, lo.get("toPort").getAsString()));
            }
            g.normalize();
            return g;
        } catch (Exception e) {
            return null;
        }
    }
}
