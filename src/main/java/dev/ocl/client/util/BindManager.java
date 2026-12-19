package dev.ocl.client.util;

import com.google.gson.reflect.TypeToken;
import dev.ocl.client.module.Module;
import dev.ocl.client.module.ModuleManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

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
        /** Когда срабатывает: press / hold / double / release (в старых binds.json поля нет — значит нажатие). */
        public String trigger = BindTrigger.PRESS.id;
        /** Готовое действие (не сохраняется в binds.json): им пользуются временные колёса, например «колесо взаимодействия». */
        public transient Runnable action;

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
            return InputUtil.fromKeyCode(key, 0).getLocalizedText().getString();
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
        if (id == null || !Registries.ITEM.containsId(id)) return null;
        return Registries.ITEM.get(id);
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
            return s.isEmpty() ? b.value : s.getName().getString();
        }
        return b.value == null ? "" : b.value;
    }

    // ---------- выполнение ----------
    public static void run(Bind b) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || b == null) return;
        if (b.action != null) { b.action.run(); return; }
        // Если в мульти-инстансе выбран другой экземпляр — действие выполняет он, а не мы.
        if (dev.ocl.client.multi.MultiInstanceManager.forwardLocalBind(b.type, b.value)) return;
        if (b.isItem()) runItem(mc, b);
        else if (b.isFunction()) runFunction(b);
        else runCommand(mc, b);
    }

    /** Выполнить бинд, присланный другим инстансом, без повторной пересылки. */
    public static void runRemote(String type, String value) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null || value == null || value.isBlank()) return;
        Bind b = new Bind();
        b.type = type == null || type.isBlank() ? COMMAND : type;
        b.value = value;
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

    private static void runCommand(MinecraftClient mc, Bind b) {
        ClientPlayNetworkHandler h = mc.getNetworkHandler();
        if (h == null || b.value == null) return;
        for (String part : b.value.split(";;")) {
            String t = part.trim();
            if (t.isEmpty()) continue;
            if (t.startsWith("/")) h.sendChatCommand(t.substring(1));
            else h.sendChatMessage(t);
        }
    }

    private static void runItem(MinecraftClient mc, Bind b) {
        Item item = item(b.value);
        if (item == null) { Toasts.push("Неизвестный предмет: " + b.value); return; }
        PlayerInventory inv = mc.player.getInventory();
        for (int i = 0; i < 9; i++) {
            if (inv.getStack(i).isOf(item)) {
                inv.selectedSlot = i;
                return;
            }
        }
        if (fromInventory && mc.interactionManager != null) {
            for (int i = 9; i < 36; i++) {
                if (inv.getStack(i).isOf(item)) {
                    mc.interactionManager.clickSlot(mc.player.playerScreenHandler.syncId, i, inv.selectedSlot,
                            SlotActionType.SWAP, mc.player);
                    return;
                }
            }
        }
        Toasts.push("Нет в хотбаре: " + new ItemStack(item).getName().getString());
    }
}
