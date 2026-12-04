package dev.ocl.client.script;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/** Кладёт примеры и справку в пустую папку скриптов при первом запуске. */
final class ScriptExamples {
    private static final List<String> FILES = List.of(
            "01_info_hud.js", "02_low_hp_alert.js", "03_chat_responder.js", "04_death_point.js", "05_session_stats.js", "06_java_bridge.js", "README.txt");

    private ScriptExamples() {}

    static void installIfEmpty(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            if (s.findAny().isPresent()) return;
        }
        for (String f : FILES) {
            try (InputStream in = ScriptExamples.class.getResourceAsStream("/assets/oclclient/examples/" + f)) {
                if (in != null) Files.write(dir.resolve(f), in.readAllBytes());
            }
        }
    }
}
