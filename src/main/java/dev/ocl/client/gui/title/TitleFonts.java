package dev.ocl.client.gui.title;

import dev.ocl.client.util.Compat;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

/**
 * Шрифты главного меню. Roboto и Inter лежат в assets/oclclient/font/*.ttf и
 * описываются одноимёнными JSON-провайдерами; ванильный шрифт — обычный
 * TextRenderer без стиля.
 */
public final class TitleFonts {
    public enum Choice {
        VANILLA("vanilla", "Vanilla", null),
        ROBOTO("roboto", "Roboto", Identifier.of("oclclient", "roboto")),
        INTER("inter", "Inter", Identifier.of("oclclient", "inter"));

        private final String key;
        private final String label;
        private final Identifier id;

        Choice(String key, String label, Identifier id) {
            this.key = key;
            this.label = label;
            this.id = id;
        }

        public String key() {
            return key;
        }

        public String label() {
            return label;
        }

        public Identifier id() {
            return id;
        }

        public Text styled(String text) {
            if (id == null) return Text.literal(text);
            return Text.literal(text).styled(style -> Compat.withFont(style, id));
        }
    }

    public static final Choice[] CHOICES = Choice.values();

    private TitleFonts() {}

    public static Choice byKey(String key) {
        if (key != null) {
            for (Choice c : CHOICES) {
                if (c.key.equalsIgnoreCase(key)) return c;
            }
        }
        return Choice.VANILLA;
    }
}
