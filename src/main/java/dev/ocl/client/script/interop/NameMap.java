package dev.ocl.client.script.interop;

import java.util.List;

/**
 * Перевод имён между тем, что пишет скрипт (Yarn, как в исходниках мода), и тем, что есть в игре во время работы.
 * В среде разработки имена совпадают. В собранной игре классы называются class_310, и без таблицы имён мост выключен.
 */
public interface NameMap {
    /** Runtime-имя класса по имени из скрипта. */
    String runtimeClass(String named);

    /** Имя из скрипта (Yarn) по runtime-имени. null — класс игры без имени: доступ закрыт. */
    String namedClass(String runtime);

    /** Runtime-имена методов, которые скрипт называет name в классе namedClass. Пусто — имя не менялось. */
    List<String> methodNames(String namedClass, String name);

    List<String> fieldNames(String namedClass, String name);

    /** Имя метода для скрипта по runtime-имени (нужно прокси-объектам). */
    String namedMethod(String namedClass, String runtimeName);

    /** false: таблицы имён нет, а среда не «named»: мост работать не может. */
    boolean usable();

    NameMap IDENTITY = new NameMap() {
        @Override public String runtimeClass(String named) { return named; }
        @Override public String namedClass(String runtime) { return runtime; }
        @Override public List<String> methodNames(String c, String n) { return List.of(); }
        @Override public List<String> fieldNames(String c, String n) { return List.of(); }
        @Override public String namedMethod(String c, String r) { return r; }
        @Override public boolean usable() { return true; }
    };

    NameMap UNAVAILABLE = new NameMap() {
        @Override public String runtimeClass(String named) { return null; }
        @Override public String namedClass(String runtime) { return null; }
        @Override public List<String> methodNames(String c, String n) { return List.of(); }
        @Override public List<String> fieldNames(String c, String n) { return List.of(); }
        @Override public String namedMethod(String c, String r) { return r; }
        @Override public boolean usable() { return false; }
    };
}
