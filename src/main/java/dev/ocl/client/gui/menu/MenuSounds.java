package dev.ocl.client.gui.menu;

import dev.ocl.client.util.Compat;

import dev.ocl.client.util.DataStore;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.LineEvent;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Проигрывание звуков интерфейса и клавиш. Варианты выбора («choice»):
 * встроенные звуки Minecraft (пресеты), встроенные клики мода, любой звук игры («mc:id»), свои .wav из {@code config/oclclient/menu/sounds}.
 */
public final class MenuSounds {
    /** Действия, на которые можно повесить звук. */
    public enum Action {
        OPEN("Открытие меню", "Рычаг", 1.0f),
        CLOSE("Закрытие меню", "Рычаг", 0.8f),
        SWITCH_MENU("Смена меню", "Книга", 1.0f),
        SELECT("Выбор категории / вкладки", "Клик (UI)", 1.0f),
        ENABLE("Включение функции", "Pling", 1.0f),
        DISABLE("Выключение функции", "Клик (UI)", 0.75f),
        CLICK("Клик по настройке", "Клик (UI)", 1.1f);

        public final String title, defaultChoice;
        public final float pitch;
        Action(String title, String defaultChoice, float pitch) {
            this.title = title; this.defaultChoice = defaultChoice; this.pitch = pitch;
        }
    }

    public static final String OFF = "Выкл";
    public static final String CUSTOM_PREFIX = "♪ ";
    public static final String MC_PREFIX = "mc:";
    private static final Map<String, String> PRESETS = new LinkedHashMap<>();
    /** Встроенные клики мода: название → имя файла в assets/oclclient/sounds/ui. */
    private static final Map<String, String> BUILTIN = new LinkedHashMap<>();
    private static final Set<String> EXTRAS = new LinkedHashSet<>();
    static {
        PRESETS.put("Клик (UI)", "ui.button.click");
        PRESETS.put("Pling", "block.note_block.pling");
        PRESETS.put("Колокольчик", "block.note_block.bell");
        PRESETS.put("Хэт", "block.note_block.hat");
        PRESETS.put("Рычаг", "block.lever.click");
        PRESETS.put("Кнопка", "block.stone_button.click_on");
        PRESETS.put("Опыт", "entity.experience_orb.pickup");
        PRESETS.put("Книга", "item.book.page_turn");
        PRESETS.put("Деревянная кнопка", "block.wooden_button.click_on");
        PRESETS.put("Нажимная плита", "block.stone_pressure_plate.click_on");
        PRESETS.put("Компаратор", "block.comparator.click");
        PRESETS.put("Удар", "entity.player.attack.strong");
        PRESETS.put("Взмах", "entity.player.attack.sweep");
        PRESETS.put("Урон", "entity.player.hurt");
        PRESETS.put("Подбор предмета", "entity.item.pickup");
        PRESETS.put("Тотем", "item.totem.use");
        PRESETS.put("Колокол", "block.bell.use");
        PRESETS.put("Наковальня", "block.anvil.use");
        PRESETS.put("Выстрел из лука", "entity.arrow.shoot");
        PRESETS.put("Слизень", "entity.slime.jump");
        PRESETS.put("Бочка", "block.barrel.open");

        BUILTIN.put("Клик: мультяшный", "cartoon_click");
        BUILTIN.put("Клик: железная кнопка", "iron_off");
        BUILTIN.put("Клик: переключатель", "room_switch");
        try {
            String[] ex = DataStore.load("sound_extras.json", String[].class, new String[0]);
            if (ex != null) for (String s : ex) if (s != null && !s.isBlank()) EXTRAS.add(s);
        } catch (Throwable ignored) {}
    }

    private static final AtomicInteger PLAYING = new AtomicInteger();

    private MenuSounds() {}

    public static File dir() {
        File d = java.nio.file.Path.of(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().toString(), "oclclient", "menu", "sounds").toFile();
        d.mkdirs();
        return d;
    }

    public static Map<String, String> presets() { return PRESETS; }
    public static Map<String, String> builtin() { return BUILTIN; }

    /** Запоминает вариант вида «mc:id», чтобы он попал в список выбора и пережил перезапуск. */
    public static void addExtra(String choice) {
        if (choice == null || !choice.startsWith(MC_PREFIX) || !EXTRAS.add(choice)) return;
        try { DataStore.save("sound_extras.json", EXTRAS.toArray(new String[0])); } catch (Throwable ignored) {}
    }

    /** Список вариантов для выбора: «Выкл», встроенные звуки, клики мода, добавленные звуки игры, свои .wav. */
    public static String[] choices() {
        List<String> r = new ArrayList<>();
        r.add(OFF);
        r.addAll(PRESETS.keySet());
        r.addAll(BUILTIN.keySet());
        r.addAll(EXTRAS);
        File[] fs = dir().listFiles();
        if (fs != null) {
            java.util.Arrays.sort(fs);
            for (File f : fs) if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".wav")) r.add(CUSTOM_PREFIX + f.getName());
        }
        return r.toArray(new String[0]);
    }

    /** Название варианта для показа человеку. */
    public static String label(String choice) {
        if (choice == null) return OFF;
        if (choice.startsWith(MC_PREFIX)) return choice.substring(MC_PREFIX.length());
        if (choice.startsWith(CUSTOM_PREFIX)) return choice.substring(CUSTOM_PREFIX.length());
        return choice;
    }

    /** Ссылка библиотеки («mc:id» / «res:имя» / «file:имя») → вариант выбора для настройки. */
    public static String choiceFromRef(String ref) {
        if (ref == null) return OFF;
        if (ref.startsWith("file:")) return CUSTOM_PREFIX + ref.substring(5);
        if (ref.startsWith("res:")) {
            String n = ref.substring(4);
            for (Map.Entry<String, String> e : BUILTIN.entrySet()) if (e.getValue().equals(n)) return e.getKey();
            return OFF;
        }
        if (ref.startsWith(MC_PREFIX)) {
            String id = ref.substring(MC_PREFIX.length());
            for (Map.Entry<String, String> e : PRESETS.entrySet()) if (e.getValue().equals(id)) return e.getKey();
            addExtra(ref);
            return ref;
        }
        return OFF;
    }

    /** Проигрывает выбранный вариант. volume 0..1. */
    public static void play(String choice, float pitch, float volume) {
        if (choice == null || choice.equals(OFF) || volume <= 0f) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        try {
            if (choice.startsWith(CUSTOM_PREFIX)) {
                playFile(new File(dir(), choice.substring(CUSTOM_PREFIX.length())), volume, pitch);
                return;
            }
            String res = BUILTIN.get(choice);
            if (res != null) { playResource(res, volume, pitch); return; }
            String id = choice.startsWith(MC_PREFIX) ? choice.substring(MC_PREFIX.length()) : PRESETS.get(choice);
            if (id == null) return;
            Identifier ident = Identifier.tryParse(id.contains(":") ? id : "minecraft:" + id);
            if (ident == null) return;
            mc.getSoundManager().play(Compat.uiSound(SoundEvent.of(ident), pitch, volume));
        } catch (Throwable t) {
            // звук интерфейса не должен ронять игру
        }
    }

    public static void playFile(File f, float volume, float pitch) {
        if (!f.isFile()) return;
        playAudio(() -> AudioSystem.getAudioInputStream(f), volume, pitch);
    }

    public static void playResource(String name, float volume, float pitch) {
        playAudio(() -> {
            InputStream in = MenuSounds.class.getResourceAsStream("/assets/oclclient/sounds/ui/" + name + ".wav");
            if (in == null) throw new IllegalStateException("нет ресурса " + name);
            return AudioSystem.getAudioInputStream(new BufferedInputStream(in));
        }, volume, pitch);
    }

    public static void playAudio(Callable<AudioInputStream> open, float volume, float pitch) {
        if (PLAYING.get() >= 8) return;
        PLAYING.incrementAndGet();
        Thread t = new Thread(() -> {
            try (AudioInputStream in = open.call()) {
                Clip clip = AudioSystem.getClip();
                clip.open(in);
                if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                    FloatControl gain = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
                    float db = (float) (20.0 * Math.log10(Math.max(0.0001, volume)));
                    gain.setValue(Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), db)));
                }
                if (Math.abs(pitch - 1f) > 0.02f && clip.isControlSupported(FloatControl.Type.SAMPLE_RATE)) {
                    try {
                        FloatControl sr = (FloatControl) clip.getControl(FloatControl.Type.SAMPLE_RATE);
                        sr.setValue(Math.max(sr.getMinimum(), Math.min(sr.getMaximum(), sr.getValue() * pitch)));
                    } catch (Throwable ignored) {}
                }
                clip.addLineListener(e -> { if (e.getType() == LineEvent.Type.STOP) clip.close(); });
                clip.start();
                Thread.sleep(Math.max(50, clip.getMicrosecondLength() / 1000 + 100));
            } catch (Throwable ignored) {
                // неподдерживаемый формат / нет аудиоустройства
            } finally {
                PLAYING.decrementAndGet();
            }
        }, "OCL-MenuSound");
        t.setDaemon(true);
        t.start();
    }
}
