package dev.ocl.client.bind;

import dev.ocl.client.setting.KeybindSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Бинды «клавиша -> команда или предмет из хотбара» (config/oclclient-binds.json). */
public final class BindManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("oclclient-binds.json");
    private static List<Bind> all = new ArrayList<>();

    private BindManager() {}

    public static List<Bind> all() { return all; }

    public static void load() {
        try {
            if (!Files.exists(FILE)) return;
            List<Bind> l = GSON.fromJson(Files.readString(FILE, StandardCharsets.UTF_8),
                    new TypeToken<List<Bind>>() {}.getType());
            if (l != null) all = l;
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static void save() {
        try {
            Files.writeString(FILE, GSON.toJson(all), StandardCharsets.UTF_8);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static Bind add() {
        Bind b = new Bind();
        b.name = "Бинд " + (all.size() + 1);
        all.add(b);
        save();
        return b;
    }

    public static void remove(Bind b) {
        all.remove(b);
        save();
    }

    public static ItemStack stack(Bind b) {
        Item item = Registries.ITEM.get(Identifier.tryParse(b.item));
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }

    /** Выполняет бинд: команду отправляет без открытия чата, предмет берёт в руку из хотбара. */
    public static void execute(Bind b) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.getNetworkHandler() == null) return;
        if (b.type == Bind.Type.COMMAND) {
            String cmd = b.command.trim();
            if (cmd.startsWith("/")) cmd = cmd.substring(1);
            if (cmd.isEmpty()) return;
            mc.getNetworkHandler().sendChatCommand(cmd);
            return;
        }
        Item item = Registries.ITEM.get(Identifier.tryParse(b.item));
        if (Identifier.tryParse(b.item) == null || item == null) return;
        int selected = mc.player.getInventory().selectedSlot;
        int found = -1;
        for (int i = 0; i < 9; i++) {
            if (mc.player.getInventory().main.get(i).isOf(item)) { found = i; break; }
        }
        if (found < 0) {
            mc.player.sendMessage(Text.literal("В хотбаре нет: " + stack(b).getName().getString()), true);
            return;
        }
        if (found == selected) return;
        mc.player.getInventory().selectedSlot = found;
        mc.getNetworkHandler().sendPacket(new UpdateSelectedSlotC2SPacket(found));
    }

    /** Раз в тик: срабатывание клавиш биндов в игре (без открытых экранов). */
    public static void tick() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.currentScreen != null) {
            for (Bind b : all) b.pressState = false;
            return;
        }
        long win = mc.getWindow().getHandle();
        for (Bind b : all) {
            if (!b.enabled || b.key < 0) { b.pressState = false; continue; }
            boolean down = KeybindSetting.isKeyDown(win, b.key);
            if (down && !b.pressState) execute(b);
            b.pressState = down;
        }
    }
}
