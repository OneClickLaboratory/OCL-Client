package dev.ocl.client.module.pvp;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Alerts;
import net.minecraft.util.math.MathHelper;

/**
 * Trap Alert: предупреждает, что рядом работает поршень — но только если его слышно.
 * Модуль не сканирует мир и не знает, где стоят поршни: он реагирует на звук работы поршня, который сервер
 * и так присылает клиенту, и только в радиусе, где этот звук слышен в игре (не больше 16 блоков).
 * Координаты не показываются — только примерная сторона, как на слух.
 */
public class TrapAlertModule extends Module {
    public static TrapAlertModule INSTANCE;

    /** Радиус, в котором слышен звук поршня (громкость 0.5 → затухание на 16 блоках). */
    private static final double AUDIBLE = 16.0;

    private final NumberSetting radius = add(new NumberSetting("Радиус (блоков, не больше слышимости 16)", 16, 4, 16, 1));
    private final BoolSetting direction = add(new BoolSetting("Показывать примерную сторону (как на слух)", true));
    private final BoolSetting sound = add(new BoolSetting("Звуковой сигнал", false));
    private final NumberSetting cooldown = add(new NumberSetting("Не чаще, чем раз в (сек)", 4, 1, 30, 1));

    public TrapAlertModule() {
        super("Trap Alert", "Предупреждает о работающем рядом поршне — только если его слышно (по звуку, без сканирования мира)", Category.PVP);
        INSTANCE = this;
    }

    /** Из миксина на пакет звука. Вызывается в главном потоке. */
    public static void onSound(String soundId, double x, double y, double z, float volume) {
        TrapAlertModule m = INSTANCE;
        if (m == null || !m.isEnabled() || m.mc.player == null) return;
        if (!soundId.equals("block.piston.extend") && !soundId.equals("block.piston.contract")) return;
        double audible = AUDIBLE * Math.max(1.0f, volume);
        double lim = Math.min(m.radius.get(), audible);
        double dx = x - m.mc.player.getX(), dy = y - m.mc.player.getY(), dz = z - m.mc.player.getZ();
        if (dx * dx + dy * dy + dz * dz > lim * lim) return;

        String text = "Рядом сработал поршень";
        if (m.direction.get()) text += " (" + side(m, dx, dz) + ")";
        Alerts.raise("trap_piston", text, 0xFFFF8040, m.sound.get(), m.cooldown.getInt() * 1000L);
    }

    /** Сторона относительно взгляда: впереди / справа / сзади / слева. */
    private static String side(TrapAlertModule m, double dx, double dz) {
        if (dx * dx + dz * dz < 4.0) return "совсем близко";
        // yaw 0 = на юг (+Z), поворот по часовой стрелке
        double target = Math.toDegrees(Math.atan2(-dx, dz));
        double rel = MathHelper.wrapDegrees(target - m.mc.player.getYaw());
        double a = Math.abs(rel);
        if (a < 45) return "впереди";
        if (a > 135) return "сзади";
        return rel > 0 ? "справа" : "слева";
    }
}
