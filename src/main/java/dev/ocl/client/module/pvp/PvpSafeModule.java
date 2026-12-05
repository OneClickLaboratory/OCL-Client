package dev.ocl.client.module.pvp;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.setting.TextSetting;
import dev.ocl.client.util.Toasts;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ActionResult;

import java.util.Locale;

/**
 * PvpSafe: пока идёт бой, команды побега (/hub, /spawn, /logout…) не отправляются на сервер.
 * Бой начинается, когда ты ударил игрока или тебя ударили рядом с другим игроком, и длится заданное время.
 */
public class PvpSafeModule extends Module {
    public static PvpSafeModule INSTANCE;

    private final NumberSetting combatTime = add(new NumberSetting("Время боя (сек)", 10, 1, 60, 1));
    private final TextSetting blocked = add(new TextSetting("Заблокированные команды (через запятую)",
            "hub, an, grief, limbo, logout, lobby, spawn", 200));
    private final BoolSetting notify = add(new BoolSetting("Уведомление, когда команда задержана", true));

    private long fightUntil;
    private int prevHurt;

    public PvpSafeModule() {
        super("PvpSafe", "Не даёт отправить команды побега вроде /hub, пока ты в бою", Category.PVP);
        INSTANCE = this;
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (isEnabled() && world.isClient() && player == mc.player && entity instanceof PlayerEntity) startFight();
            return ActionResult.PASS;
        });
    }

    @Override public void onDisable() { fightUntil = 0; }

    private void startFight() { fightUntil = System.currentTimeMillis() + combatTime.getInt() * 1000L; }

    @Override
    public void onTick() {
        if (mc.player == null || mc.world == null) return;
        int h = mc.player.hurtTime;
        if (h > 0 && prevHurt == 0) {
            // нас ударили: считаем боем, если рядом есть другой игрок
            for (PlayerEntity p : mc.world.getPlayers()) {
                if (p != mc.player && p.squaredDistanceTo(mc.player) < 100.0) { startFight(); break; }
            }
        }
        prevHurt = h;
    }

    /** Из миксина на отправку команды. true — команду не отправлять. */
    public static boolean holdBack(String command) {
        PvpSafeModule m = INSTANCE;
        if (m == null || !m.isEnabled()) return false;
        long left = m.fightUntil - System.currentTimeMillis();
        if (left <= 0) return false;
        String name = command == null ? "" : command.trim();
        while (name.startsWith("/")) name = name.substring(1);
        int sp = name.indexOf(' ');
        if (sp >= 0) name = name.substring(0, sp);
        int ns = name.indexOf(':'); // minecraft:hub, essentials:spawn
        if (ns >= 0) name = name.substring(ns + 1);
        name = name.toLowerCase(Locale.ROOT);
        if (name.isEmpty()) return false;
        for (String b : m.blocked.get().split(",")) {
            String s = b.trim().toLowerCase(Locale.ROOT);
            while (s.startsWith("/")) s = s.substring(1);
            if (!s.isEmpty() && s.equals(name)) {
                if (m.notify.get()) Toasts.push("PvpSafe: /" + name + " заблокирована ещё " + (left / 1000 + 1) + " с");
                return true;
            }
        }
        return false;
    }
}
