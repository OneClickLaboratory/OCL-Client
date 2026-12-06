package dev.ocl.client.script.interop;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Какие классы Java видны скрипту. Белый список: игра, Fabric API, математика и коллекции.
 * Всё, что работает с файлами, сетью, процессами, потоками и сессией игрока, закрыто.
 * Проверка идёт и по классу объекта, и по классу каждого значения, которое возвращается в скрипт,
 * поэтому до закрытых классов нельзя добраться окольным путём.
 */
public final class JavaPolicy {
    private static final String[] ALLOW_PREFIX = {
            "net.minecraft.", "com.mojang.blaze3d.", "com.mojang.brigadier.", "org.joml.",
            "net.fabricmc.fabric.api.", "java.util.function.", "java.util.stream."
    };

    private static final Set<String> ALLOW_EXACT = Set.of(
            "java.lang.Object", "java.lang.String", "java.lang.StringBuilder", "java.lang.CharSequence", "java.lang.Math", "java.lang.StrictMath",
            "java.lang.Integer", "java.lang.Long", "java.lang.Double", "java.lang.Float", "java.lang.Short", "java.lang.Byte",
            "java.lang.Character", "java.lang.Boolean", "java.lang.Number", "java.lang.Iterable", "java.lang.Comparable",
            "java.lang.Runnable", "java.lang.Enum", "java.lang.Void",
            "java.util.List", "java.util.ArrayList", "java.util.LinkedList", "java.util.Map", "java.util.HashMap", "java.util.LinkedHashMap",
            "java.util.TreeMap", "java.util.Set", "java.util.HashSet", "java.util.LinkedHashSet", "java.util.TreeSet", "java.util.Collection",
            "java.util.Collections", "java.util.Arrays", "java.util.Objects", "java.util.Optional", "java.util.OptionalInt",
            "java.util.OptionalDouble", "java.util.OptionalLong", "java.util.UUID", "java.util.Random", "java.util.Deque", "java.util.ArrayDeque",
            "java.util.Queue", "java.util.PriorityQueue", "java.util.Iterator", "java.util.ListIterator", "java.util.Comparator",
            "java.util.AbstractMap", "java.util.ImmutableCollections", "java.util.BitSet", "java.util.EnumMap", "java.util.EnumSet",
            "org.lwjgl.glfw.GLFW");

    /** Закрыто, даже если лежит внутри разрешённого пакета. */
    private static final String[] DENY_PREFIX = {
            "net.minecraft.client.session.", "net.minecraft.client.util.Session", "net.minecraft.client.util.ProfileKeys",
            "net.minecraft.client.util.NetworkUtils", "net.minecraft.client.util.ScreenshotRecorder",
            "net.minecraft.client.texture.NativeImage", "net.minecraft.client.resource.server.",
            "net.minecraft.util.Util", "net.minecraft.util.PathUtil", "net.minecraft.util.path.", "net.minecraft.util.Downloader",
            "net.minecraft.util.crash.", "net.minecraft.nbt.NbtIo", "net.minecraft.world.level.storage.",
            "net.minecraft.resource.", "net.minecraft.server.dedicated.", "net.minecraft.server.Main",
            "net.minecraft.client.main."
    };

    /** Методы, которых нет ни у какого класса: рефлексия, ожидание потоков, доступ к ключам входа. */
    private static final Set<String> DENY_METHOD = Set.of(
            "getClass", "wait", "notify", "notifyAll", "getSession", "getSessionService", "getAccessToken", "getAuthenticationService",
            "getApiServices", "getUserApiService", "getProfileKeys", "getServicesSignatureVerifier");

    private final NameMap names;
    private final ConcurrentHashMap<Class<?>, Boolean> cache = new ConcurrentHashMap<>();

    public JavaPolicy(NameMap names) { this.names = names; }

    public NameMap names() { return names; }

    public boolean deniedMethodName(String n) { return DENY_METHOD.contains(n); }

    public boolean allowedClass(Class<?> c) {
        while (c.isArray()) c = c.getComponentType();
        if (c.isPrimitive()) return true;
        return cache.computeIfAbsent(c, this::compute);
    }

    private boolean compute(Class<?> c) {
        if (java.lang.reflect.Proxy.isProxyClass(c)) {
            for (Class<?> i : c.getInterfaces()) if (!allowedClass(i)) return false;
            return true;
        }
        String n = names.namedClass(c.getName());
        if (n == null) return false;
        for (String p : DENY_PREFIX) if (n.startsWith(p)) return false;
        for (String p : ALLOW_PREFIX) if (n.startsWith(p)) return true;
        // реализация Fabric API (…fabric.impl…) допустима, только если она реализует интерфейс из …fabric.api…:
        // так в скрипт попадают объекты вроде контекста рендера мира
        if (n.startsWith("net.fabricmc.fabric.impl.")) {
            for (Class<?> k = c; k != null; k = k.getSuperclass())
                for (Class<?> i : k.getInterfaces())
                    if (i.getName().startsWith("net.fabricmc.fabric.api.") && allowedClass(i)) return true;
            return false;
        }
        int d = n.indexOf('$');
        return ALLOW_EXACT.contains(d > 0 ? n.substring(0, d) : n);
    }

    /** Закрытые поля и методы можно трогать только у классов игры: для остальных работает только публичный интерфейс. */
    public boolean mayReachPrivate(Class<?> c) {
        String n = names.namedClass(c.getName());
        return n != null && (n.startsWith("net.minecraft.") || n.startsWith("com.mojang.blaze3d."));
    }
}
