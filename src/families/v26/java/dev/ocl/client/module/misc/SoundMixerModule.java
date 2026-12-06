package dev.ocl.client.module.misc;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.setting.Setting;
import dev.ocl.client.setting.TextSetting;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/**
 * Микшер звуков: громкость по группам звуков (шаги, взрывы, двери...) и по своим фильтрам (часть id звука),
 * в процентах от обычной, до 200%. Применяется к громкости каждого звука в момент проигрывания (AbstractSoundInstanceMixin).
 */
public class SoundMixerModule extends Module {
    public static SoundMixerModule INSTANCE;

    private record Group(String title, Predicate<String> match, NumberSetting vol) {}

    private final NumberSetting master = add(new NumberSetting("Общий множитель (%)", 100, 0, 200, 5));
    private final List<Group> groups = new ArrayList<>();
    private final TextSetting[] customText = new TextSetting[3];
    private final NumberSetting[] customVol = new NumberSetting[3];
    private final BoolSetting debug = add(new BoolSetting("Показывать id звуков (для своих фильтров)", false));

    private static final Map<Identifier, Float> CACHE = new ConcurrentHashMap<>();
    private int stamp;
    private static String lastId = "";
    private static long lastAt;

    private void group(String title, Predicate<String> match) {
        groups.add(new Group(title, match, add(new NumberSetting(title + " (%)", 100, 0, 200, 5))));
    }

    private static boolean has(String p, String... parts) {
        for (String s : parts) if (p.contains(s)) return true;
        return false;
    }

    public SoundMixerModule() {
        super("Микшер звуков", "Громкость каждого вида звуков по отдельности: шаги, взрывы, двери, музыка... и свои фильтры по id звука", Category.UTIL);
        INSTANCE = this;
        group("Шаги", p -> p.contains(".step"));
        group("Ломание блоков", p -> p.startsWith("block.") && p.endsWith(".break"));
        group("Установка блоков", p -> p.startsWith("block.") && p.endsWith(".place"));
        group("Копание (удары по блоку)", p -> p.startsWith("block.") && p.endsWith(".hit"));
        group("Падение", p -> p.endsWith(".fall") || has(p, "small_fall", "big_fall"));
        group("Урон по игроку", p -> p.startsWith("entity.player.hurt") || p.startsWith("entity.player.death"));
        group("Атака игрока", p -> p.startsWith("entity.player.attack"));
        group("Взрывы", p -> p.startsWith("entity.generic.explode") || p.startsWith("entity.tnt") || p.startsWith("entity.creeper.primed"));
        group("Опыт и уровни", p -> p.startsWith("entity.experience_orb") || p.startsWith("entity.player.levelup"));
        group("Подбор предметов", p -> p.startsWith("entity.item.pickup"));
        group("Еда и питьё", p -> has(p, "entity.generic.eat", "entity.generic.drink", "entity.player.burp"));
        group("Двери, люки, сундуки, бочки", p -> p.startsWith("block.") && has(p, "door", "trapdoor", "fence_gate", "chest", "barrel", "shulker_box", "ender_chest"));
        group("Рычаги, кнопки, нажимные плиты", p -> p.startsWith("block.") && has(p, "lever", "button", "pressure_plate", "tripwire"));
        group("Лук, арбалет, трезубец", p -> has(p, "entity.arrow", "item.crossbow", "item.trident", "entity.skeleton.shoot"));
        group("Броня и щит", p -> p.startsWith("item.armor") || p.startsWith("item.shield"));
        group("Вода и лава", p -> has(p, "block.water", "block.lava", "entity.generic.splash", "entity.player.splash", "entity.generic.swim", "entity.player.swim"));
        group("Музыка и пластинки", p -> p.startsWith("music"));
        group("Погода и гроза", p -> p.startsWith("weather.") || p.startsWith("entity.lightning_bolt"));
        group("Окружение (пещеры, ambient)", p -> p.startsWith("ambient."));
        group("Интерфейс (UI)", p -> p.startsWith("ui."));
        group("Прочие звуки мобов", p -> p.startsWith("entity.") && !has(p, "entity.player", "entity.item", "entity.experience_orb",
                "entity.arrow", "entity.generic", "entity.lightning_bolt", "entity.tnt"));
        for (int i = 0; i < 3; i++) {
            customText[i] = add(new TextSetting("Свой фильтр " + (i + 1) + ": часть id звука", "", 40));
            customVol[i] = add(new NumberSetting("Свой фильтр " + (i + 1) + ": громкость (%)", 100, 0, 200, 5));
        }
    }

    @Override public void onEnable() { CACHE.clear(); }
    @Override public void onDisable() { CACHE.clear(); }

    /** Следим за изменениями настроек, чтобы сбросить кэш громкостей. */
    @Override
    public void onTick() {
        int h = 7;
        for (Setting s : getSettings()) {
            if (s instanceof NumberSetting n) h = h * 31 + Double.hashCode(n.get());
            else if (s instanceof TextSetting t) h = h * 31 + t.get().hashCode();
        }
        if (h != stamp) { stamp = h; CACHE.clear(); }
    }

    private float compute(Identifier id) {
        String path = id.getPath();
        String full = id.toString();
        float m = (float) (master.get() / 100.0);
        for (int i = 0; i < 3; i++) {
            String pat = customText[i].get().trim().toLowerCase(Locale.ROOT);
            if (!pat.isEmpty() && full.contains(pat)) return m * (float) (customVol[i].get() / 100.0);
        }
        for (Group g : groups) {
            if (g.match.test(path)) return m * (float) (g.vol.get() / 100.0);
        }
        return m;
    }

    /** Множитель громкости для звука с таким id (1 — без изменений). */
    public static float multiplier(Identifier id) {
        SoundMixerModule m = INSTANCE;
        if (m == null || !m.isEnabled() || id == null) return 1f;
        if (m.debug.get()) { lastId = id.toString(); lastAt = System.currentTimeMillis(); }
        Float c = CACHE.get(id);
        if (c == null) {
            c = m.compute(id);
            CACHE.put(id, c);
        }
        return c;
    }

    @Override
    public void renderHud(GuiGraphicsExtractor ctx) {
        if (!debug.get() || lastId.isEmpty() || System.currentTimeMillis() - lastAt > 4000) return;
        ctx.text(mc.font, "Звук: " + lastId, 6, 40, 0xFFFFD866, true);
    }
}
