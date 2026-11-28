package dev.ocl.client.module.misc;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.ModeSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.setting.TextSetting;
import dev.ocl.client.util.Toasts;
import dev.ocl.client.waypoint.WaypointManager;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.BarrelBlock;
import net.minecraft.block.BedBlock;
import net.minecraft.block.Block;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.EnderChestBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * AutoSethome: сам вводит в чат команду установки дома.
 * Когда: после установки кровати/сундука, по клавише или сразу после телепорта.
 * Команда и имя дома настраиваются: можно фиксированное ("home") или случайное ("H1BF7" — буквы/цифры).
 */
public class AutoSethomeModule extends Module {
    // ---- когда ставить дом ----
    private final BoolSetting onBed = add(new BoolSetting("Ставить дом при установке кровати", true));
    private final BoolSetting onChest = add(new BoolSetting("Ставить дом при установке сундука (в т.ч. эндер-сундука)", true));
    private final BoolSetting onBarrel = add(new BoolSetting("Ставить дом при установке бочки / шалкера", false));
    private final BoolSetting onTeleport = add(new BoolSetting("Ставить дом после телепорта", false));
    private final KeybindSetting key = add(new KeybindSetting("Клавиша: поставить дом сейчас", KeybindSetting.NONE));

    // ---- команда ----
    private final TextSetting command = add(new TextSetting("Команда", "/sethome", 32));
    private final ModeSetting nameMode = add(new ModeSetting("Имя дома", "Без имени", "Без имени", "Своё имя", "Случайное"));
    private final TextSetting fixedName = add(new TextSetting("Своё имя", "home", 24));
    private final TextSetting prefix = add(new TextSetting("Случайное: начало имени (напр. H)", "", 8));
    private final NumberSetting length = add(new NumberSetting("Случайное: длина", 5, 1, 16, 1));
    private final ModeSetting chars = add(new ModeSetting("Случайное: символы", "Буквы и цифры", "Буквы и цифры", "Только цифры", "Только буквы"));
    private final ModeSetting letterCase = add(new ModeSetting("Случайное: регистр букв", "ЗАГЛАВНЫЕ", "ЗАГЛАВНЫЕ", "строчные"));

    // ---- прочее ----
    private final NumberSetting delay = add(new NumberSetting("Задержка перед командой (тиков)", 10, 0, 100, 1));
    private final NumberSetting cooldown = add(new NumberSetting("Не чаще, чем раз в (сек)", 5, 0, 60, 1));
    private final BoolSetting waypoint = add(new BoolSetting("Ставить метку (Waypoint) на месте дома", false));
    private final BoolSetting notify = add(new BoolSetting("Уведомление при установке", true));

    private static final String DIGITS = "0123456789";
    private static final String LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private final Random rnd = new Random();

    /** Поставленный блок, который ждёт подтверждения от сервера. */
    private static final class Pending {
        final List<BlockPos> candidates;
        final Class<? extends Block> type;
        int age;
        Pending(List<BlockPos> c, Class<? extends Block> t) { candidates = c; type = t; }
    }

    private final List<Pending> pending = new ArrayList<>();
    private long tick;
    private long sendAt = -1;
    private long lastSent = -1000000;
    private Vec3d lastPos;
    private World lastWorld;

    public AutoSethomeModule() {
        super("AutoSethome", "Сам вводит /sethome после установки кровати или сундука, по клавише или после телепорта; команду и имя дома можно менять", Category.UTIL);
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (isEnabled() && world.isClient && player == mc.player) onUse(player.getStackInHand(hand), hit.getBlockPos(), hit.getSide(), world);
            return ActionResult.PASS;
        });
    }

    @Override
    public void onDisable() {
        pending.clear();
        sendAt = -1;
        lastPos = null;
    }

    // ------------------------------------------------------------------ триггеры

    private Class<? extends Block> kindOf(Block b) {
        if (onBed.get() && b instanceof BedBlock) return BedBlock.class;
        if (onChest.get() && (b instanceof ChestBlock || b instanceof EnderChestBlock)) return b.getClass();
        if (onBarrel.get() && (b instanceof BarrelBlock || b instanceof ShulkerBoxBlock)) return b.getClass();
        return null;
    }

    private void onUse(ItemStack stack, BlockPos clicked, net.minecraft.util.math.Direction side, World world) {
        if (!(stack.getItem() instanceof BlockItem bi)) return;
        Class<? extends Block> kind = kindOf(bi.getBlock());
        if (kind == null) return;
        List<BlockPos> c = new ArrayList<>();
        // блок встаёт либо на место заменяемого (трава), либо рядом с кликнутой гранью
        for (BlockPos p : new BlockPos[]{clicked, clicked.offset(side)}) {
            if (kind.isInstance(world.getBlockState(p).getBlock())) continue; // там уже стоит такой же блок — не наш
            c.add(p.toImmutable());
        }
        if (!c.isEmpty()) pending.add(new Pending(c, kind));
    }

    @Override
    public void onTick() {
        tick++;
        if (mc.player == null || mc.world == null) return;

        // установка блока: ждём, пока сервер не отменил (6 тиков), потом проверяем, что блок стоит
        for (int i = pending.size() - 1; i >= 0; i--) {
            Pending p = pending.get(i);
            p.age++;
            if (p.age < 6) continue;
            boolean placed = false;
            for (BlockPos pos : p.candidates) if (p.type.isInstance(mc.world.getBlockState(pos).getBlock())) placed = true;
            pending.remove(i);
            if (placed) schedule();
        }

        // клавиша
        if (key.consumePress(mc.getWindow().getHandle(), mc.currentScreen == null)) schedule();

        // телепорт: за один тик сместились больше чем на 8 блоков (или сменился мир)
        Vec3d pos = mc.player.getPos();
        if (lastWorld != mc.world) { lastWorld = mc.world; lastPos = null; }
        if (onTeleport.get() && lastPos != null && pos.squaredDistanceTo(lastPos) > 64.0) schedule();
        lastPos = pos;

        if (sendAt >= 0 && tick >= sendAt) {
            sendAt = -1;
            send();
        }
    }

    private void schedule() {
        if (sendAt >= 0) return;
        if (tick - lastSent < cooldown.getInt() * 20L) return;
        sendAt = tick + delay.getInt();
    }

    // ------------------------------------------------------------------ команда

    /** Команда целиком, без «/»: например "sethome H1BF7". */
    String buildCommand() {
        String cmd = command.get().trim();
        while (cmd.startsWith("/")) cmd = cmd.substring(1).trim();
        if (cmd.isEmpty()) cmd = "sethome";
        String name = homeName();
        return name.isEmpty() ? cmd : cmd + " " + name;
    }

    private String homeName() {
        if (nameMode.is("Своё имя")) return fixedName.get().trim();
        if (!nameMode.is("Случайное")) return "";
        String pool = chars.is("Только цифры") ? DIGITS : chars.is("Только буквы") ? LETTERS : LETTERS + DIGITS;
        StringBuilder sb = new StringBuilder(prefix.get().trim());
        for (int i = 0; i < length.getInt(); i++) sb.append(pool.charAt(rnd.nextInt(pool.length())));
        String s = sb.toString();
        return letterCase.is("строчные") ? s.toLowerCase() : s;
    }

    private void send() {
        if (mc.player == null || mc.getNetworkHandler() == null) return;
        String full = buildCommand();
        mc.getNetworkHandler().sendChatCommand(full);
        lastSent = tick;
        if (waypoint.get()) {
            String[] parts = full.split(" ", 2);
            WaypointManager.addHere(parts.length > 1 ? parts[1] : "Дом");
        }
        if (notify.get()) Toasts.push("Дом: /" + full);
    }
}
