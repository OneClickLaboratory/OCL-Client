package dev.ocl.client.util;

import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.module.misc.BinderModule;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.Setting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.client.util.InputUtil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Всё, что висит на клавише: бинды Биндера, клавиши функций OCL-Client (настройки «Клавиша: …»),
 * а также управление Minecraft и других модов. Нужно клавиатуре биндов и диспетчеру.
 */
public final class KeyActions {
    private KeyActions() {}

    public enum Source { BINDER, FUNCTION, MINECRAFT, MOD }

    public static final class Item {
        public final Source source;
        public final BindManager.Bind bind;     // BINDER
        public final KeybindSetting setting;    // FUNCTION
        public final Module module;             // FUNCTION
        public final KeyBinding vanilla;        // MINECRAFT / MOD
        private String label, owner;

        Item(Source s, BindManager.Bind b, KeybindSetting k, Module m, KeyBinding v) {
            source = s; bind = b; setting = k; module = m; vanilla = v;
        }

        public BindTrigger trigger() { return bind != null ? BindTrigger.of(bind.trigger) : BindTrigger.PRESS; }

        /** Участвует ли действие в выборе через радиальное меню: только то, что мы умеем запускать сами. */
        public boolean arbitrates() {
            return switch (source) {
                case BINDER -> bind.value != null && !bind.value.isBlank();
                case FUNCTION -> module.isEnabled() && !(module instanceof BinderModule);
                default -> false;
            };
        }

        public boolean removable() { return source == Source.BINDER; }

        public String label() {
            if (label == null) {
                label = switch (source) {
                    case BINDER -> BindManager.label(bind);
                    case FUNCTION -> module.name + " — " + setting.name;
                    default -> I18n.translate(Compat.keyId(vanilla));
                };
            }
            return label;
        }

        /** Короткая метка владельца: «Бинд», «Функция», «Minecraft», «OCL-Client», «мод …». */
        public String owner() {
            if (owner == null) {
                owner = switch (source) {
                    case BINDER -> bind.isItem() ? "Предмет" : bind.isFunction() ? "Функция" : "Текст";
                    case FUNCTION -> "Функция";
                    default -> {
                        String cat = Compat.keyCategory(vanilla);
                        if (cat.startsWith("key.categories.")) yield "Minecraft";
                        if (cat.contains("oclclient")) yield "OCL-Client";
                        yield "мод «" + I18n.translate(cat) + "»";
                    }
                };
            }
            return owner;
        }

        public int color() {
            return switch (source) {
                case BINDER -> bind.isItem() ? 0xFFFFB347 : bind.isFunction() ? 0xFF6BE08A : 0xFF5C8DFF;
                case FUNCTION -> 0xFF6BE08A;
                case MINECRAFT -> 0xFF9A9AA6;
                case MOD -> 0xFFC792EA;
            };
        }
    }

    /** Снимок «клавиша → действия» на текущий момент. */
    public static final class Snapshot {
        private final Map<Integer, List<Item>> ocl = new HashMap<>();
        private final Map<String, List<KeyBinding>> byTranslationKey = new HashMap<>();
        private final Map<Integer, List<Item>> merged = new HashMap<>();
        private final boolean withVanilla;

        Snapshot(boolean withVanilla) { this.withVanilla = withVanilla; }

        /** Все действия на клавише: сначала бинды, потом функции, потом управление игры и модов. */
        public List<Item> on(int code) {
            if (code < 0) return List.of();
            List<Item> r = merged.get(code);
            if (r != null) return r;
            r = new ArrayList<>(ocl.getOrDefault(code, List.of()));
            if (withVanilla) {
                String tk = translationKey(code);
                if (tk != null) {
                    for (KeyBinding kb : byTranslationKey.getOrDefault(tk, List.of())) {
                        String cat = Compat.keyCategory(kb);
                        boolean vanilla = cat.startsWith("key.categories.");
                        r.add(new Item(vanilla ? Source.MINECRAFT : Source.MOD, null, null, null, kb));
                    }
                }
            }
            merged.put(code, r);
            return r;
        }

        /** Действия клавиши, между которыми выбирает радиальное меню для данного триггера. */
        public List<Item> group(int code, BindTrigger t) {
            List<Item> r = new ArrayList<>();
            for (Item i : ocl.getOrDefault(code, List.of())) if (i.arbitrates() && i.trigger() == t) r.add(i);
            return r;
        }

        /** Есть ли на клавише хоть один триггер, где действий больше одного (нужен выбор). */
        public boolean needsChoice(int code) {
            for (BindTrigger t : BindTrigger.values()) if (group(code, t).size() >= 2) return true;
            return false;
        }

        public Iterable<Integer> oclCodes() { return ocl.keySet(); }
    }

    private static String translationKey(int code) {
        try {
            return code >= KeybindSetting.MOUSE_BASE
                    ? InputUtil.Type.MOUSE.createFromCode(code - KeybindSetting.MOUSE_BASE).getTranslationKey()
                    : InputUtil.Type.KEYSYM.createFromCode(code).getTranslationKey();
        } catch (Exception e) {
            return null;
        }
    }

    public static Snapshot snapshot(boolean withVanilla) {
        Snapshot s = new Snapshot(withVanilla);
        for (BindManager.Bind b : BindManager.all()) {
            if (b.key >= 0) s.ocl.computeIfAbsent(b.key, k -> new ArrayList<>()).add(new Item(Source.BINDER, b, null, null, null));
        }
        for (Module m : ModuleManager.all()) {
            for (Setting st : m.getSettings()) {
                if (st instanceof KeybindSetting k && k.get() >= 0) {
                    s.ocl.computeIfAbsent(k.get(), kk -> new ArrayList<>()).add(new Item(Source.FUNCTION, null, k, m, null));
                }
            }
        }
        if (withVanilla) {
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.options != null) {
                for (KeyBinding kb : mc.options.allKeys) {
                    if (kb.isUnbound()) continue;
                    s.byTranslationKey.computeIfAbsent(kb.getBoundKeyTranslationKey(), k -> new ArrayList<>()).add(kb);
                }
            }
        }
        return s;
    }
}
