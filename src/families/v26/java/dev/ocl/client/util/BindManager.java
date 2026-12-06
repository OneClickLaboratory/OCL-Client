package dev.ocl.client.util;

import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.platform.InputConstants;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;
import dev.ocl.client.util.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Бинды: команда или предмет из хотбара на клавишу и/или в колесо. Хранится в config/oclclient/binds.json. */
public final class BindManager {
    public static final int MOUSE_BASE = 1000;
    public static final String COMMAND = "command";
    public static final String ITEM = "item";
    public static final String FUNCTION = "function";

    public static class Bind {
        public String name = "";
        public String type = COMMAND;
        public String value = "";
        public int key = -1;
        public boolean wheel = true;

        public boolean isItem() { return ITEM.equals(type); }
        public boolean isFunction() { return FUNCTION.equals(type); }
    }

    /** Брать предмет из основного инвентаря, если его нет в хотбаре (настройка модуля). */
    public static boolean fromInventory;

    private static List<Bind> binds;

    private BindManager() {}

    public static List<Bind> all() {
        if (binds == null) {
            binds = DataStore.load("binds.json", new TypeToken<List<Bind>>() {}.getType(), new ArrayList<Bind>());
        }
        return binds;
    }

    public static void save() { if (binds != null) DataStore.save("binds.json", binds); }

    // ---------- клавиши ----------
    public static boolean isDown(long window, int key) {
        if (key < 0) return false;
        if (key >= MOUSE_BASE) return GLFW.glfwGetMouseButton(window, key - MOUSE_BASE) == GLFW.GLFW_PRESS;
        return GLFW.glfwGetKey(window, key) == GLFW.GLFW_PRESS;
    }

    public static String keyName(int key) {
        if (key < 0) return "Нет";
        if (key >= MOUSE_BASE) return "Мышь " + (key - MOUSE_BASE + 1);
        try {
            return InputConstants.getKey(new net.minecraft.client.input.KeyEvent(key, 0, 0)).getDisplayName().getString();
        } catch (Exception e) {
            return "Key " + key;
        }
    }

    // ---------- предметы ----------
    public static Item item(String value) {
        if (value == null) return null;
        String v = value.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        if (v.isEmpty()) return null;
        if (!v.contains(":")) v = "minecraft:" + v;
        Identifier id = Identifier.tryParse(v);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) return null;
        return BuiltInRegistries.ITEM.getValue(id);
    }

    public static ItemStack icon(Bind b) {
        if (!b.isItem()) return ItemStack.EMPTY;
        Item i = item(b.value);
        return i == null ? ItemStack.EMPTY : new ItemStack(i);
    }

    public static String label(Bind b) {
        if (b.name != null && !b.name.isBlank()) return b.name;
        if (b.isItem()) {
            ItemStack s = icon(b);
            return s.isEmpty() ? b.value : s.getHoverName().getString();
        }
        return b.value == null ? "" : b.value;
    }

    // ---------- выполнение ----------
    public static void run(Bind b) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || b == null) return;
        if (b.isItem()) runItem(mc, b);
        else if (b.isFunction()) runFunction(b);
        else runCommand(mc, b);
    }

    public static Module module(String name) {
        if (name == null) return null;
        for (Module m : ModuleManager.all()) if (m.name.equals(name)) return m;
        return null;
    }

    private static void runFunction(Bind b) {
        Module m = module(b.value);
        if (m == null) { Toasts.push("Нет функции: " + b.value); return; }
        m.toggle();
        Toasts.push(m.name + ": " + (m.isEnabled() ? "вкл" : "выкл"));
    }

    private static void runCommand(Minecraft mc, Bind b) {
        ClientPacketListener h = mc.getConnection();
        if (h == null || b.value == null) return;
        for (String part : b.value.split(";;")) {
            String t = part.trim();
            if (t.isEmpty()) continue;
            if (t.startsWith("/")) h.sendCommand(t.substring(1));
            else h.sendChat(t);
        }
    }

    private static void runItem(Minecraft mc, Bind b) {
        Item item = item(b.value);
        if (item == null) { Toasts.push("Неизвестный предмет: " + b.value); return; }
        Inventory inv = mc.player.getInventory();
        for (int i = 0; i < 9; i++) {
            if (inv.getItem(i).is(item)) {
                inv.setSelectedSlot(i);
                return;
            }
        }
        if (fromInventory && mc.gameMode != null) {
            for (int i = 9; i < 36; i++) {
                if (inv.getItem(i).is(item)) {
                    mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, i, inv.getSelectedSlot(),
                            ClickType.SWAP, mc.player);
                    return;
                }
            }
        }
        Toasts.push("Нет в хотбаре: " + new ItemStack(item).getHoverName().getString());
    }
}
