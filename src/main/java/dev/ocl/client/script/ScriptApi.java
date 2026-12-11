package dev.ocl.client.script;

import dev.ocl.client.util.Compat;

import dev.ocl.client.gui.Theme;
import dev.ocl.client.script.js.*;
import dev.ocl.client.util.Alerts;
import dev.ocl.client.util.Hud;
import dev.ocl.client.util.Render2D;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;

/**
 * API, доступное скрипту: чтение состояния игры, вывод на экран, сообщения в чат и ограниченное управление
 * (selectSlot, use). Всё остальное (атаки, блоки, пакеты, любые классы игры) даёт только мост Java (см. JavaApi),
 * и только скриптам с разрешением «java». Доступа к файлам, сети и процессам нет ни у кого.
 */
final class ScriptApi {
    private ScriptApi() {}

    private static final MinecraftClient mc = MinecraftClient.getInstance();
    private static DrawContext curCtx;
    private static int blockReads;
    private static long blockReadTick = -1;

    private static Object arg(Object[] a, int i) { return i < a.length ? a[i] : JS.UNDEF; }
    private static double num(Object[] a, int i) { return JS.toNum(arg(a, i)); }
    private static String str(Object[] a, int i) { return JS.toStr(arg(a, i)); }
    private static double d(double v) { return v; }

    static void install(ScriptInstance inst) {
        Interp in = inst.in;

        // ----- объявление модуля и события -----
        in.global("module", in.fn("module", (i, s, a) -> {
            if (!inst.loading) throw i.error("Error", "module() можно вызывать только на верхнем уровне скрипта");
            if (arg(a, 0) instanceof JSObject o) {
                inst.declared = o;
                ScriptManager.resolvePerms(inst, o); // сразу: верхний уровень скрипта может уже пользоваться Java
            }
            return JS.UNDEF;
        }));
        in.global("on", in.fn("on", (i, s, a) -> {
            String ev = str(a, 0);
            if (!(arg(a, 1) instanceof JSFunction f)) throw i.error("TypeError", "on(событие, функция): второй аргумент должен быть функцией");
            inst.handlers.computeIfAbsent(ev, k -> new ArrayList<>()).add(f);
            return JS.UNDEF;
        }));
        in.global("command", in.fn("command", (i, s, a) -> {
            String name = str(a, 0).toLowerCase().replaceAll("[^a-zа-я0-9_\\-]", "");
            if (name.isEmpty() || !(arg(a, 1) instanceof JSFunction f)) throw i.error("TypeError", "command(имя, функция, справка?)");
            inst.commands.put(name, f);
            if (a.length > 2) inst.commandHelp.put(name, str(a, 2));
            return JS.UNDEF;
        }));

        JavaApi.install(inst);

        // ----- консоль -----
        JSObject console = in.obj();
        JSFunction.Native logFn = (i, s, a) -> {
            StringBuilder sb = new StringBuilder();
            for (int k = 0; k < a.length; k++) {
                if (k > 0) sb.append(' ');
                sb.append(a[k] instanceof JSObject o && !(o instanceof JSFunction) ? i.toJson(o) : JS.toStr(a[k]));
            }
            inst.addLog(sb.toString());
            return JS.UNDEF;
        };
        in.def(console, "log", logFn);
        in.def(console, "warn", logFn);
        in.def(console, "error", logFn);
        in.global("console", console);

        // ----- чат -----
        JSObject chat = in.obj();
        in.def(chat, "print", (i, s, a) -> { ScriptManager.print(str(a, 0)); return JS.UNDEF; });
        in.def(chat, "send", (i, s, a) -> {
            if (inst.loading || inst.module == null || !inst.module.isEnabled()) return false;
            return ScriptManager.sendChat(inst, str(a, 0));
        });
        in.global("chat", chat);
        in.global("print", chat.get("print"));

        // ----- экран -----
        in.global("toast", in.fn("toast", (i, s, a) -> { Toasts.push(str(a, 0)); return JS.UNDEF; }));
        in.global("alert", in.fn("alert", (i, s, a) -> {
            Alerts.raise("script:" + inst.file + ":" + str(a, 0), str(a, 0), ScriptModule.parseColor(arg(a, 1), 0xFF5555) | 0xFF000000, false, 1500);
            return JS.UNDEF;
        }));
        AnimApi.install(inst);
        in.global("sound", in.fn("sound", (i, s, a) -> {
            try {
                String id = str(a, 0);
                if (!id.contains(":")) id = "minecraft:" + id;
                Identifier ident = Identifier.tryParse(id);
                SoundEvent ev = ident == null ? null : Registries.SOUND_EVENT.get(ident);
                if (ev != null) mc.getSoundManager().play(Compat.uiSound(ev,
                        a.length > 2 ? (float) num(a, 2) : 1f, a.length > 1 ? (float) Math.max(0, Math.min(2, num(a, 1))) : 1f));
            } catch (Throwable ignored) {}
            return JS.UNDEF;
        }));

        // ----- таймеры -----
        in.global("setTimeout", in.fn("setTimeout", (i, s, a) -> timer(inst, a, false)));
        in.global("setInterval", in.fn("setInterval", (i, s, a) -> timer(inst, a, true)));
        JSFunction.Native clear = (i, s, a) -> {
            int id = (int) num(a, 0);
            inst.timers.removeIf(t -> t.id == id);
            return JS.UNDEF;
        };
        in.global("clearTimeout", in.fn("clearTimeout", clear));
        in.global("clearInterval", in.fn("clearInterval", clear));

        // ----- хранилище -----
        inst.storage = ScriptManager.readStorage(inst);
        JSObject st = in.obj();
        in.def(st, "get", (i, s, a) -> { Object v = inst.storage.get(str(a, 0)); return v == JS.UNDEF && a.length > 1 ? a[1] : v; });
        in.def(st, "set", (i, s, a) -> {
            inst.storage.put(str(a, 0), arg(a, 1));
            if (i.toJson(inst.storage).length() > 65536) { inst.storage.delete(str(a, 0)); throw i.error("RangeError", "storage: превышен лимит 64 КБ"); }
            inst.storageDirty = true;
            return JS.UNDEF;
        });
        in.def(st, "remove", (i, s, a) -> { inst.storage.delete(str(a, 0)); inst.storageDirty = true; return JS.UNDEF; });
        in.def(st, "keys", (i, s, a) -> i.arr(inst.storage.keys()));
        in.global("storage", st);

        // ----- настройки -----
        inst.settings = in.obj();
        in.global("settings", inst.settings);
        // ----- состояние игры -----
        in.global("me", in.fn("me", (i, s, a) -> me(i)));
        in.global("container", in.fn("container", (i, sc, a) -> container(i, a)));
        in.global("inventory", in.fn("inventory", (i, s, a) -> inventory(i)));
        in.global("entities", in.fn("entities", (i, s, a) -> entities(i, a)));
        in.global("world", in.fn("world", (i, s, a) -> world(i)));
        in.global("block", in.fn("block", (i, s, a) -> block(a)));
        in.global("selectSlot", in.fn("selectSlot", (i, s, a) -> selectSlot(inst, i, num(a, 0))));
        in.global("use", in.fn("use", (i, s, a) -> useItem(inst, i)));
        in.global("ticks", in.fn("ticks", (i, s, a) -> inst.module == null ? 0.0 : (double) inst.module.ticks()));
        in.global("color", in.fn("color", (i, s, a) -> (double) (((int) num(a, 0) & 255) << 16 | ((int) num(a, 1) & 255) << 8 | ((int) num(a, 2) & 255))));
        in.global("hsv", in.fn("hsv", (i, s, a) -> (double) (java.awt.Color.HSBtoRGB((float) num(a, 0), (float) num(a, 1), (float) num(a, 2)) & 0xFFFFFF)));
    }

    private static Object timer(ScriptInstance inst, Object[] a, boolean repeat) {
        if (!(arg(a, 0) instanceof JSFunction f)) throw inst.in.error("TypeError", "Первый аргумент должен быть функцией");
        if (inst.timers.size() >= 32) throw inst.in.error("RangeError", "Слишком много таймеров (максимум 32)");
        ScriptInstance.Timer t = new ScriptInstance.Timer();
        t.id = inst.nextTimerId++;
        t.fn = f;
        int ticks = (int) Math.max(1, Math.round(num(a, 1) / 50.0));
        long now = inst.module == null ? 0 : inst.module.ticks();
        t.dueTick = now + ticks;
        t.periodTicks = repeat ? ticks : 0;
        inst.timers.add(t);
        return (double) t.id;
    }

    // ---------------- ограниченное управление ----------------
    private static int ctlCalls;
    private static long ctlTick = -1;

    /** Не больше 10 действий управления в тик на все скрипты и только пока модуль включён. */
    private static boolean mayControl(ScriptInstance inst) {
        if (inst.loading || inst.module == null || !inst.module.isEnabled() || mc.player == null || mc.world == null) return false;
        long t = mc.world.getTime();
        if (t != ctlTick) { ctlTick = t; ctlCalls = 0; }
        return ++ctlCalls <= 10;
    }

    /** selectSlot(0..8): выбрать слот хотбара. Возвращает true, если слот выбран. */
    private static Object selectSlot(ScriptInstance inst, Interp in, double n) {
        if (!mayControl(inst) || Double.isNaN(n)) return false;
        int slot = (int) n;
        if (slot < 0 || slot > 8) return false;
        mc.player.getInventory().selectedSlot = slot;
        return true;
    }

    /** use(): использовать предмет в основной руке (как правая кнопка мыши). */
    private static Object useItem(ScriptInstance inst, Interp in) {
        if (!mayControl(inst) || mc.interactionManager == null) return false;
        mc.interactionManager.interactItem(mc.player, net.minecraft.util.Hand.MAIN_HAND);
        return true;
    }

    // ---------------- чтение состояния ----------------
    private static JSObject stackObj(Interp in, ItemStack st) {
        JSObject o = in.obj();
        boolean empty = st == null || st.isEmpty();
        o.put("id", empty ? "minecraft:air" : Registries.ITEM.getId(st.getItem()).toString());
        o.put("name", empty ? "" : st.getName().getString());
        o.put("count", empty ? 0.0 : (double) st.getCount());
        o.put("damage", empty ? 0.0 : (double) st.getDamage());
        o.put("maxDamage", empty ? 0.0 : (double) st.getMaxDamage());
        o.put("empty", empty);
        JSArray ench = in.arr();
        if (!empty) {
            try {
                for (var e : st.getEnchantments().getEnchantmentEntries()) {
                    JSObject eo = in.obj();
                    eo.put("id", e.getKey().getKey().map(k -> k.getValue().toString()).orElse("?"));
                    eo.put("level", (double) e.getIntValue());
                    ench.list.add(eo);
                }
            } catch (Throwable ignored) {}
        }
        o.put("enchants", ench);
        JSArray tags = in.arr(), comps = in.arr();
        if (!empty) {
            try { st.streamTags().forEach(t -> tags.list.add(t.id().toString())); } catch (Throwable ignored) {}
            try {
                for (var t : st.getComponents().getTypes()) {
                    Identifier cid = Registries.DATA_COMPONENT_TYPE.getId(t);
                    if (cid != null) comps.list.add(cid.toString());
                }
            } catch (Throwable ignored) {}
        }
        o.put("tags", tags);
        o.put("components", comps);
        return o;
    }

    private static JSObject vec(Interp in, double x, double y, double z) {
        JSObject v = in.obj();
        v.put("x", x); v.put("y", y); v.put("z", z);
        return v;
    }

    private static JSArray effectsOf(Interp in, LivingEntity le) {
        JSArray fx = in.arr();
        for (var e : le.getStatusEffects()) {
            JSObject eo = in.obj();
            eo.put("id", e.getEffectType().getKey().map(k -> k.getValue().toString()).orElse("?"));
            eo.put("level", (double) (e.getAmplifier() + 1));
            eo.put("seconds", (double) (e.getDuration() / 20));
            fx.list.add(eo);
        }
        return fx;
    }

    /** container("player") — слоты игрока 0-35, броня 36-39, вторая рука 40; container("open") — открытый сундук и т.п. */
    private static Object container(Interp in, Object[] a) {
        if (mc.player == null) return null;
        String which = a.length > 0 ? str(a, 0) : "player";
        JSObject c = in.obj();
        JSArray slots = in.arr();
        if (which.equals("open")) {
            var h = mc.player.currentScreenHandler;
            if (h == null || h == mc.player.playerScreenHandler) return null;
            c.put("title", mc.currentScreen == null ? "" : mc.currentScreen.getTitle().getString());
            for (int k = 0; k < h.slots.size() && k < 100; k++) {
                JSObject o = stackObj(in, h.slots.get(k).getStack());
                o.put("slot", (double) k);
                slots.list.add(o);
            }
        } else {
            var inv = mc.player.getInventory();
            c.put("title", "inventory");
            for (int k = 0; k < inv.size() && k < 41; k++) {
                JSObject o = stackObj(in, inv.getStack(k));
                o.put("slot", (double) k);
                slots.list.add(o);
            }
        }
        c.put("slots", slots);
        return c;
    }

    private static Object me(Interp in) {
        var p = mc.player;
        if (p == null) return null;
        JSObject o = in.obj();
        o.put("name", p.getName().getString());
        o.put("id", (double) p.getId());
        o.put("x", p.getX()); o.put("y", p.getY()); o.put("z", p.getZ());
        o.put("pos", vec(in, p.getX(), p.getY(), p.getZ()));
        o.put("velocity", vec(in, p.getVelocity().x, p.getVelocity().y, p.getVelocity().z));
        o.put("type", "player"); o.put("player", true); o.put("distance", 0.0);
        o.put("mainHand", stackObj(in, p.getMainHandStack()));
        o.put("offHand", stackObj(in, p.getOffHandStack()));
        o.put("blocking", p.isBlocking());
        o.put("shield", p.getMainHandStack().isOf(net.minecraft.item.Items.SHIELD) || p.getOffHandStack().isOf(net.minecraft.item.Items.SHIELD));
        o.put("yaw", (double) p.getYaw()); o.put("pitch", (double) p.getPitch());
        o.put("health", (double) p.getHealth()); o.put("maxHealth", (double) p.getMaxHealth());
        o.put("absorption", (double) p.getAbsorptionAmount());
        o.put("hunger", (double) p.getHungerManager().getFoodLevel());
        o.put("saturation", (double) p.getHungerManager().getSaturationLevel());
        o.put("armor", (double) p.getArmor());
        o.put("air", (double) p.getAir());
        o.put("level", (double) p.experienceLevel);
        o.put("xp", (double) p.experienceProgress);
        o.put("onGround", p.isOnGround());
        o.put("sneaking", p.isSneaking());
        o.put("sprinting", p.isSprinting());
        o.put("swimming", p.isSwimming());
        o.put("flying", p.getAbilities().flying);
        o.put("burning", p.isOnFire());
        o.put("speed", Math.sqrt(p.getVelocity().x * p.getVelocity().x + p.getVelocity().z * p.getVelocity().z) * 20.0);
        o.put("dimension", mc.world == null ? "" : mc.world.getRegistryKey().getValue().toString());
        o.put("gamemode", mc.interactionManager == null ? "" : Compat.gameModeId(mc.interactionManager.getCurrentGameMode()));
        o.put("slot", (double) p.getInventory().selectedSlot);
        o.put("hand", stackObj(in, p.getMainHandStack()));
        o.put("offhand", stackObj(in, p.getOffHandStack()));
        o.put("fps", (double) mc.getCurrentFps());
        int ping = -1;
        if (mc.getNetworkHandler() != null) {
            PlayerListEntry e = mc.getNetworkHandler().getPlayerListEntry(p.getUuid());
            if (e != null) ping = e.getLatency();
        }
        o.put("ping", (double) ping);
        JSObject armor = in.obj();
        armor.put("head", stackObj(in, p.getEquippedStack(net.minecraft.entity.EquipmentSlot.HEAD)));
        armor.put("chest", stackObj(in, p.getEquippedStack(net.minecraft.entity.EquipmentSlot.CHEST)));
        armor.put("legs", stackObj(in, p.getEquippedStack(net.minecraft.entity.EquipmentSlot.LEGS)));
        armor.put("feet", stackObj(in, p.getEquippedStack(net.minecraft.entity.EquipmentSlot.FEET)));
        o.put("armorItems", armor);
        o.put("effects", effectsOf(in, p));
        return o;
    }

    private static Object inventory(Interp in) {
        JSArray r = in.arr();
        if (mc.player == null) return r;
        var inv = mc.player.getInventory();
        for (int k = 0; k < inv.size(); k++) {
            ItemStack st = inv.getStack(k);
            if (st.isEmpty()) continue;
            JSObject o = stackObj(in, st);
            o.put("slot", (double) k);
            r.list.add(o);
        }
        return r;
    }

    private static Object entities(Interp in, Object[] a) {
        JSArray r = in.arr();
        if (mc.world == null || mc.player == null) return r;
        double radius = a.length > 0 ? Math.max(1, Math.min(64, num(a, 0))) : 32;
        String only = a.length > 1 ? str(a, 1) : null;
        List<Entity> list = new ArrayList<>();
        for (Entity e : mc.world.getEntities()) {
            if (e == mc.player) continue;
            if (e.distanceTo(mc.player) > radius) continue;
            list.add(e);
        }
        list.sort((x, y) -> Float.compare(x.distanceTo(mc.player), y.distanceTo(mc.player)));
        for (Entity e : list) {
            if (r.list.size() >= 100) break;
            String type = Registries.ENTITY_TYPE.getId(e.getType()).getPath();
            boolean isPlayer = e instanceof net.minecraft.entity.player.PlayerEntity;
            if (only != null && !only.equals(type) && !(only.equals("player") && isPlayer)) continue;
            r.list.add(entityObj(in, e));
        }
        return r;
    }

    /** Описание существа для скрипта (события attack и список entities). */
    static JSObject entityObj(Interp in, Entity e) {
        JSObject o = in.obj();
        o.put("type", Registries.ENTITY_TYPE.getId(e.getType()).getPath());
        o.put("name", e.getName().getString());
        o.put("id", (double) e.getId());
        o.put("player", e instanceof net.minecraft.entity.player.PlayerEntity);
        o.put("x", e.getX()); o.put("y", e.getY()); o.put("z", e.getZ());
        o.put("pos", vec(in, e.getX(), e.getY(), e.getZ()));
        o.put("velocity", vec(in, e.getVelocity().x, e.getVelocity().y, e.getVelocity().z));
        o.put("speed", Math.sqrt(e.getVelocity().lengthSquared()) * 20.0);
        o.put("distance", mc.player == null ? 0.0 : (double) e.distanceTo(mc.player));
        o.put("health", 0.0); o.put("maxHealth", 0.0); o.put("armor", 0.0);
        o.put("blocking", false); o.put("shield", false);
        o.put("mainHand", stackObj(in, null)); o.put("offHand", stackObj(in, null));
        o.put("effects", in.arr());
        if (e instanceof LivingEntity le) {
            o.put("health", (double) le.getHealth()); o.put("maxHealth", (double) le.getMaxHealth());
            o.put("armor", (double) le.getArmor());
            o.put("mainHand", stackObj(in, le.getMainHandStack())); o.put("offHand", stackObj(in, le.getOffHandStack()));
            o.put("blocking", le.isBlocking());
            o.put("shield", le.getMainHandStack().isOf(net.minecraft.item.Items.SHIELD) || le.getOffHandStack().isOf(net.minecraft.item.Items.SHIELD));
            o.put("effects", effectsOf(in, le));
        }
        return o;
    }

    private static Object world(Interp in) {
        if (mc.world == null) return null;
        JSObject o = in.obj();
        long t = mc.world.getTimeOfDay();
        o.put("time", (double) (t % 24000));
        o.put("day", (double) (t / 24000));
        o.put("raining", mc.world.isRaining());
        o.put("thundering", mc.world.isThundering());
        o.put("dimension", mc.world.getRegistryKey().getValue().toString());
        if (mc.player != null) {
            BlockPos bp = mc.player.getBlockPos();
            o.put("light", (double) mc.world.getLightLevel(bp));
            o.put("biome", mc.world.getBiome(bp).getKey().map(k -> k.getValue().toString()).orElse("?"));
        }
        o.put("singleplayer", mc.isInSingleplayer());
        o.put("server", mc.getCurrentServerEntry() == null ? "" : mc.getCurrentServerEntry().address);
        return o;
    }

    /** Блок рядом с игроком (до 8 клеток, не больше 100 запросов в тик): поиск руды вдали недоступен. */
    private static Object block(Object[] a) {
        if (mc.world == null || mc.player == null) return null;
        long tick = mc.world.getTime();
        if (tick != blockReadTick) { blockReadTick = tick; blockReads = 0; }
        if (++blockReads > 100) return null;
        BlockPos pos = BlockPos.ofFloored(num(a, 0), num(a, 1), num(a, 2));
        if (pos.getSquaredDistance(Compat.pos(mc.player)) > 64) return null;
        return Registries.BLOCK.getId(mc.world.getBlockState(pos).getBlock()).toString();
    }

    private static int ch(Object v) { return v instanceof Double d ? Math.max(0, Math.min(255, (int) Math.round(d))) : 0; }

    // ---------------- рисование ----------------
    private static int argb(Object v, int dflt) {
        if (v instanceof JSObject o && o.has("r")) {
            int r = ch(o.get("r")), g = ch(o.get("g")), b = ch(o.get("b"));
            int al = o.has("a") ? ch(o.get("a")) : 255;
            return al << 24 | r << 16 | g << 8 | b;
        }
        if (v instanceof String s) {
            String h = s.startsWith("#") ? s.substring(1) : s;
            try {
                long l = Long.parseLong(h, 16);
                return h.length() > 6 ? (int) l : 0xFF000000 | (int) l;
            } catch (NumberFormatException ignored) { return dflt; }
        }
        if (v instanceof Double d) {
            long l = d.longValue();
            return l > 0xFFFFFFL ? (int) l : 0xFF000000 | (int) l;
        }
        return dflt;
    }

    static void drawHud(ScriptInstance inst, DrawContext ctx) {
        Interp in = inst.in;
        curCtx = ctx;
        JSObject g = in.obj();
        var tr = mc.textRenderer;
        g.put("w", (double) Hud.sw());
        g.put("h", (double) Hud.sh());
        in.def(g, "text", (i, s, a) -> {
            ctx.drawText(tr, str(a, 0), (int) num(a, 1), (int) num(a, 2), argb(arg(a, 3), Theme.TEXT), !(arg(a, 4) instanceof Boolean b) || b);
            return JS.UNDEF;
        });
        in.def(g, "width", (i, s, a) -> (double) tr.getWidth(str(a, 0)));
        in.def(g, "rect", (i, s, a) -> {
            int x = (int) num(a, 0), y = (int) num(a, 1), w = (int) num(a, 2), h = (int) num(a, 3);
            ctx.fill(x, y, x + Math.max(0, w), y + Math.max(0, h), argb(arg(a, 4), 0x80000000));
            return JS.UNDEF;
        });
        in.def(g, "round", (i, s, a) -> {
            Render2D.round(ctx, (int) num(a, 0), (int) num(a, 1), (int) num(a, 2), (int) num(a, 3), argb(arg(a, 4), Theme.hudBg()));
            return JS.UNDEF;
        });
        in.def(g, "panel", (i, s, a) -> { Hud.panel(ctx, (int) num(a, 0), (int) num(a, 1), (int) num(a, 2), (int) num(a, 3)); return JS.UNDEF; });
        in.def(g, "bar", (i, s, a) -> {
            int x = (int) num(a, 0), y = (int) num(a, 1), w = (int) num(a, 2), h = (int) num(a, 3);
            double f = Math.max(0, Math.min(1, num(a, 4)));
            ctx.fill(x, y, x + w, y + h, 0x80000000);
            ctx.fill(x, y, x + (int) (w * f), y + h, argb(arg(a, 5), 0xFF55FF55));
            return JS.UNDEF;
        });
        in.def(g, "item", (i, s, a) -> {
            try {
                Identifier id = Identifier.tryParse(str(a, 0).contains(":") ? str(a, 0) : "minecraft:" + str(a, 0));
                if (id != null && Registries.ITEM.containsId(id)) ctx.drawItem(new ItemStack(Registries.ITEM.get(id)), (int) num(a, 1), (int) num(a, 2));
            } catch (Throwable ignored) {}
            return JS.UNDEF;
        });
        inst.emitWith("hud", g);
        curCtx = null;
    }
}
