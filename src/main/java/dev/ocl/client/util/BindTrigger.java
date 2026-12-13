package dev.ocl.client.util;

/** Когда срабатывает бинд: на нажатие, зажатие, двойное нажатие или отпускание клавиши. */
public enum BindTrigger {
    PRESS("press", "Нажатие", "Нажатие клавиши"),
    HOLD("hold", "Зажатие", "Клавишу удерживают"),
    DOUBLE("double", "Двойное", "Двойное нажатие"),
    RELEASE("release", "Отжатие", "Клавишу отпускают");

    public final String id, label, full;

    BindTrigger(String id, String label, String full) {
        this.id = id;
        this.label = label;
        this.full = full;
    }

    public static BindTrigger of(String id) {
        if (id != null) for (BindTrigger t : values()) if (t.id.equals(id)) return t;
        return PRESS;
    }

    public BindTrigger next() { return values()[(ordinal() + 1) % values().length]; }
}
