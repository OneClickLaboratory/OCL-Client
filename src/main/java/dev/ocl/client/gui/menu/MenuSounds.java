package dev.ocl.client.gui.menu;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.LineEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/** Проигрывание звуков меню: встроенные звуки Minecraft и свои .wav из {@code config/oclclient/menu/sounds}. */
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
    private static final String CUSTOM_PREFIX = "♪ ";
    private static final Map<String, String> PRESETS = new LinkedHashMap<>();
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
    }

    private static final AtomicInteger PLAYING = new AtomicInteger();

    private MenuSounds() {}

    public static File dir() {
        File d = java.nio.file.Path.of(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().toString(), "oclclient", "menu", "sounds").toFile();
        d.mkdirs();
        return d;
    }

    /** Список вариантов для выбора: «Выкл», встроенные звуки, свои .wav. */
    public static String[] choices() {
        List<String> r = new ArrayList<>();
        r.add(OFF);
        r.addAll(PRESETS.keySet());
        File[] fs = dir().listFiles();
        if (fs != null) {
            java.util.Arrays.sort(fs);
            for (File f : fs) if (f.isFile() && f.getName().toLowerCase(Locale.ROOT).endsWith(".wav")) r.add(CUSTOM_PREFIX + f.getName());
        }
        return r.toArray(new String[0]);
    }

    /** Проигрывает выбранный вариант. volume 0..1. */
    public static void play(String choice, float pitch, float volume) {
        if (choice == null || choice.equals(OFF) || volume <= 0f) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        try {
            if (choice.startsWith(CUSTOM_PREFIX)) {
                playWav(new File(dir(), choice.substring(CUSTOM_PREFIX.length())), volume);
                return;
            }
            String id = PRESETS.get(choice);
            if (id == null) return;
            mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvent.of(Identifier.of("minecraft", id)), pitch, volume));
        } catch (Throwable t) {
            // звук интерфейса не должен ронять игру
        }
    }

    private static void playWav(File f, float volume) {
        if (!f.isFile() || PLAYING.get() >= 6) return;
        PLAYING.incrementAndGet();
        Thread t = new Thread(() -> {
            try (AudioInputStream in = AudioSystem.getAudioInputStream(f)) {
                Clip clip = AudioSystem.getClip();
                clip.open(in);
                if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                    FloatControl gain = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
                    float db = (float) (20.0 * Math.log10(Math.max(0.0001, volume)));
                    gain.setValue(Math.max(gain.getMinimum(), Math.min(gain.getMaximum(), db)));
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
