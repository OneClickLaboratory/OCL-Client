package dev.ocl.client.bind;

/** Один бинд: клавиша и действие. */
public class Bind {
    public enum Type { COMMAND, ITEM }

    public String name = "Бинд";
    public Type type = Type.COMMAND;
    /** GLFW-код клавиши; >= 1000 — кнопка мыши (1000 + номер), -1 — не задано. */
    public int key = -1;
    /** Команда без слеша (например "home"). */
    public String command = "";
    /** id предмета (например "minecraft:golden_apple"). */
    public String item = "";
    public boolean enabled = true;

    /** Служебное: клавиша была зажата в прошлый тик. */
    public transient boolean pressState;
}
