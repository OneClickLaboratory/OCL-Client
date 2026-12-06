package dev.ocl.client.module.misc;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.gui.menu.MenuSounds;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import java.util.EnumMap;
import java.util.Map;

/** Свои звуки на игровые действия: прыжок, удар, урон, подбор, смена слота, инвентарь, бег, приседание, смерть, новый уровень. */
public class ActionSoundsModule extends Module {
    public enum Act {
        JUMP("Прыжок", "Выкл", 1.0f),
        SWING("Взмах рукой / удар", "Выкл", 1.0f),
        HURT("Получение урона", "Выкл", 1.0f),
        PICKUP("Подбор предмета", "Выкл", 1.2f),
        HOTBAR("Смена слота хотбара", "Хэт", 1.0f),
        INV_OPEN("Открытие инвентаря / контейнера", "Книга", 1.0f),
        INV_CLOSE("Закрытие инвентаря / контейнера", "Книга", 0.8f),
        SPRINT("Начало бега", "Выкл", 1.0f),
        SNEAK("Приседание", "Выкл", 1.0f),
        DEATH("Смерть", "Выкл", 1.0f),
        LEVEL("Новый уровень опыта", "Выкл", 1.0f);

        public final String title, def;
        public final float pitch;
        Act(String title, String def, float pitch) { this.title = title; this.def = def; this.pitch = pitch; }
    }

    public static ActionSoundsModule INSTANCE;

    private final NumberSetting master = add(new NumberSetting("Общая громкость (%)", 80, 0, 200, 5));
    private final Map<Act, ModeSetting> choice = new EnumMap<>(Act.class);
    private final Map<Act, NumberSetting> vol = new EnumMap<>(Act.class);

    private boolean wasGround, wasSwing, wasSprint, wasSneak, wasDead, wasContainer;
    private int wasHurt, wasSlot = -1, wasLevel = -1, wasItems = -1;
    private Object lastWorld;
    private long lastFire;

    public ActionSoundsModule() {
        super("Звуки действий", "Свой звук (встроенный или .wav из папки sounds) и громкость на каждое действие игрока", Category.UTIL);
        INSTANCE = this;
        String[] list = MenuSounds.choices();
        for (Act a : Act.values()) {
            choice.put(a, add(new ModeSetting(a.title, a.def, list)));
            vol.put(a, add(new NumberSetting(a.title + ": громкость (%)", 100, 0, 200, 5)));
        }
        add(new ButtonSetting("Обновить список файлов", () -> {
            String[] l = MenuSounds.choices();
            for (ModeSetting m : choice.values()) m.setModes(l);
        }));
        add(new ButtonSetting("Открыть папку со звуками", () -> {
            try { Mc26.openUri(MenuSounds.dir().toURI()); } catch (Throwable ignored) {}
        }));
    }

    private void fire(Act a) {
        long now = System.currentTimeMillis();
        if (now - lastFire < 35) return;
        lastFire = now;
        float v = (float) (master.get() / 100.0 * vol.get(a).get() / 100.0);
        MenuSounds.play(choice.get(a).get(), a.pitch, Math.max(0f, v));
    }

    @Override
    public void onTick() {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) { lastWorld = null; return; }
        Inventory inv = p.getInventory();
        int items = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) { ItemStack s = inv.getItem(i); if (!s.isEmpty()) items += s.getCount(); }
        boolean container = Mc26.screen() instanceof AbstractContainerScreen<?>;
        boolean dead = p.getHealth() <= 0 || Mc26.screen() instanceof DeathScreen;

        if (lastWorld != mc.level) {
            // новый мир: просто запоминаем состояние, без звуков
            lastWorld = mc.level;
        } else {
            if (wasGround && !p.onGround() && p.getDeltaMovement().y > 0.2) fire(Act.JUMP);
            if (Mc26.swinging(p) && !wasSwing) fire(Act.SWING);
            if (p.hurtTime > 0 && wasHurt == 0) fire(Act.HURT);
            if (items > wasItems && wasItems >= 0 && Mc26.screen() == null) fire(Act.PICKUP);
            if (inv.getSelectedSlot() != wasSlot && wasSlot >= 0) fire(Act.HOTBAR);
            if (container && !wasContainer) fire(Act.INV_OPEN);
            if (!container && wasContainer && !dead) fire(Act.INV_CLOSE);
            if (p.isSprinting() && !wasSprint) fire(Act.SPRINT);
            if (p.isShiftKeyDown() && !wasSneak) fire(Act.SNEAK);
            if (dead && !wasDead) fire(Act.DEATH);
            if (p.experienceLevel > wasLevel && wasLevel >= 0) fire(Act.LEVEL);
        }
        wasGround = p.onGround();
        wasSwing = Mc26.swinging(p);
        wasHurt = p.hurtTime;
        wasItems = items;
        wasSlot = inv.getSelectedSlot();
        wasContainer = container;
        wasSprint = p.isSprinting();
        wasSneak = p.isShiftKeyDown();
        wasDead = dead;
        wasLevel = p.experienceLevel;
    }

    // ---- для страницы Sounds ----
    public ModeSetting choiceOf(Act a) { return choice.get(a); }
    public NumberSetting volOf(Act a) { return vol.get(a); }
    public NumberSetting masterSetting() { return master; }
}
