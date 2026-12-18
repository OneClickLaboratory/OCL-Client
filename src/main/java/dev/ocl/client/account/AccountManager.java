package dev.ocl.client.account;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.yggdrasil.ProfileResult;
import dev.ocl.client.mixin.extra.MinecraftClientAccessor;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.DataStore;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.session.Session;
import net.minecraft.util.Uuids;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Менеджер offline-аккаунтов Minecraft (не аккаунтов OCL).
 *
 * Ники хранятся в config/oclclient/accounts.json. Применение ника подменяет
 * сессию клиента: UUID считается offline, access token фиктивный, вход в OCL
 * и Mojang не выполняется. Такие аккаунты подходят для серверов с
 * online-mode=false; на online-mode серверах авторизация не пройдёт.
 */
public final class AccountManager {
    private static final String FILE = "accounts.json";
    private static final int MIN_LEN = 3;
    private static final int MAX_LEN = 16;

    private static final String[] ADJECTIVES = {
            "Dark", "Frost", "Neon", "Swift", "Iron", "Shadow", "Crimson", "Lucky",
            "Silent", "Toxic", "Golden", "Pixel", "Storm", "Ghost", "Turbo", "Cosmic",
            "Sharp", "Wild", "Epic", "Cyber", "Lunar", "Solar", "Rapid", "Chill"
    };
    private static final String[] NOUNS = {
            "Wolf", "Fox", "Bear", "Falcon", "Ninja", "Craft", "Blade", "Raven",
            "Tiger", "Knight", "Rider", "Sniper", "Dragon", "Viper", "Hawk", "Mage",
            "Rogue", "Spark", "Stone", "Arrow"
    };

    public static final class State {
        public List<String> accounts = new ArrayList<>();
        public String active = "";
    }

    private static State state;
    private static Session launcherSession;
    private static CompletableFuture<ProfileResult> launcherProfile;

    private AccountManager() {}

    private static State st() {
        if (state == null) {
            state = DataStore.load(FILE, State.class, new State());
            if (state == null) state = new State();
            if (state.accounts == null) state.accounts = new ArrayList<>();
            if (state.active == null) state.active = "";
        }
        return state;
    }

    public static List<String> accounts() {
        return List.copyOf(st().accounts);
    }

    public static String active() {
        return st().active;
    }

    public static boolean isActive(String name) {
        return name != null && name.equalsIgnoreCase(st().active);
    }

    public static boolean isValid(String name) {
        if (name == null) return false;
        String n = name.trim();
        if (n.length() < MIN_LEN || n.length() > MAX_LEN) return false;
        for (int i = 0; i < n.length(); i++) {
            if (!isAllowedChar(n.charAt(i))) return false;
        }
        return true;
    }

    public static boolean isAllowedChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9') || c == '_';
    }

    public static String normalize(String name) {
        return name == null ? "" : name.trim();
    }

    public static boolean contains(String name) {
        if (name == null) return false;
        for (String a : st().accounts) {
            if (a.equalsIgnoreCase(name)) return true;
        }
        return false;
    }

    /** Добавляет аккаунт в сохранённый список, не меняя текущую сессию. */
    public static boolean add(String name) {
        String n = normalize(name);
        if (!isValid(n) || contains(n)) return false;
        st().accounts.add(n);
        DataStore.save(FILE, st());
        return true;
    }

    public static boolean remove(String name) {
        String n = normalize(name);
        if (n.isEmpty()) return false;
        State s = st();
        boolean removed = s.accounts.removeIf(a -> a.equalsIgnoreCase(n));
        if (removed) {
            if (s.active.equalsIgnoreCase(n)) s.active = "";
            DataStore.save(FILE, s);
        }
        return removed;
    }

    /** Сохраняет ник и применяет его как offline-сессию Minecraft. */
    public static boolean apply(String name) {
        String n = normalize(name);
        if (!isValid(n)) return false;

        State s = st();
        String canonical = n;
        for (String a : s.accounts) {
            if (a.equalsIgnoreCase(n)) {
                canonical = a;
                break;
            }
        }
        if (!contains(canonical)) s.accounts.add(canonical);
        s.active = canonical;
        DataStore.save(FILE, s);
        setSession(canonical);
        return true;
    }

    /** Сбрасывает кэш, чтобы подхватить accounts.json, загруженный из облака. */
    public static void reload() {
        state = null;
    }

    /** Запоминает сессию лаунчера, чтобы к ней можно было вернуться из меню. */
    public static void captureLauncherSession() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) return;
        if (launcherSession == null) launcherSession = mc.getSession();
        if (launcherProfile == null) {
            launcherProfile = ((MinecraftClientAccessor) (Object) mc).ocl$getGameProfileFuture();
        }
    }

    /** Применяет сохранённый offline-аккаунт при запуске клиента. */
    public static void restoreOnStart() {
        captureLauncherSession();
        String a = active();
        if (!isValid(a)) return;
        if (!contains(a)) {
            st().accounts.add(a);
            DataStore.save(FILE, st());
        }
        setSession(a);
    }

    public static boolean hasLauncherAccount() {
        MinecraftClient mc = MinecraftClient.getInstance();
        return launcherSession != null && mc != null && !sameSession(mc.getSession(), launcherSession);
    }

    public static String launcherName() {
        return launcherSession == null ? "" : launcherSession.getUsername();
    }

    /** Возвращает аккаунт, с которым клиент был запущен, и забывает offline-выбор. */
    public static boolean restoreLauncher() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || launcherSession == null) return false;
        MinecraftClientAccessor acc = (MinecraftClientAccessor) (Object) mc;
        acc.ocl$setSession(launcherSession);
        acc.ocl$setGameProfileFuture(launcherProfile != null
                ? launcherProfile
                : CompletableFuture.completedFuture(profile(launcherSession.getUuidOrNull(), launcherSession.getUsername())));
        st().active = "";
        DataStore.save(FILE, st());
        return true;
    }

    public static String currentName() {
        MinecraftClient mc = MinecraftClient.getInstance();
        return mc == null || mc.getSession() == null ? "" : mc.getSession().getUsername();
    }

    public static String randomName() {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int i = 0; i < 40; i++) {
            String name = ADJECTIVES[rnd.nextInt(ADJECTIVES.length)]
                    + NOUNS[rnd.nextInt(NOUNS.length)]
                    + (10 + rnd.nextInt(90));
            if (isValid(name) && !contains(name)) return name;
        }
        return "Player" + (1000 + rnd.nextInt(9000));
    }

    private static void setSession(String name) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) return;
        UUID uuid = Uuids.getOfflinePlayerUuid(name);
        Session session = Compat.makeOfflineSession(name, uuid);
        MinecraftClientAccessor acc = (MinecraftClientAccessor) (Object) mc;
        acc.ocl$setSession(session);
        // Профиль нужен одиночной игре и экранам, которые читают getGameProfile().
        acc.ocl$setGameProfileFuture(CompletableFuture.completedFuture(profile(uuid, name)));
    }

    private static ProfileResult profile(UUID uuid, String name) {
        return new ProfileResult(new GameProfile(uuid, name));
    }

    private static boolean sameSession(Session a, Session b) {
        if (a == null || b == null) return false;
        return a.getUsername().equalsIgnoreCase(b.getUsername())
                && Objects.equals(a.getUuidOrNull(), b.getUuidOrNull());
    }
}
