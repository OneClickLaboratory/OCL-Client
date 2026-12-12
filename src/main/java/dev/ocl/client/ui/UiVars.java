package dev.ocl.client.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;

import java.util.Locale;

/** Переменные для текста и условий: {health}, {food}, {name}, {title} и т.д. */
public final class UiVars implements UiRuntime.Vars {
    public static final String[] NAMES = {"health", "maxHealth", "food", "armor", "air", "level", "xp", "x", "y", "z", "fps",
            "creative", "name", "title", "widgets"};

    private final String title;
    private final int widgets;

    public UiVars(String title, int widgets) {
        this.title = title == null ? "" : title;
        this.widgets = widgets;
    }

    @Override
    public double num(String name) {
        if (UiState.has(name)) return UiState.get(name);
        MinecraftClient mc = MinecraftClient.getInstance();
        ClientPlayerEntity p = mc.player;
        switch (name) {
            case "widgets": return widgets;
            case "fps": return mc.getCurrentFps();
            default: break;
        }
        if (p == null) return 0;
        switch (name) {
            case "health": return p.getHealth();
            case "maxHealth": return p.getMaxHealth();
            case "food": return p.getHungerManager().getFoodLevel();
            case "armor": return p.getArmor();
            case "air": return p.getAir();
            case "level": return p.experienceLevel;
            case "xp": return p.experienceProgress;
            case "x": return p.getX();
            case "y": return p.getY();
            case "z": return p.getZ();
            case "creative": return p.isCreative() ? 1 : 0;
            default: return 0;
        }
    }

    @Override
    public String text(String name) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (name.equals("title")) return title;
        if (name.equals("name")) return mc.player == null ? mc.getSession().getUsername() : mc.player.getName().getString();
        double v = num(name);
        return Math.abs(v - Math.rint(v)) < 1e-9 ? Long.toString(Math.round(v)) : String.format(Locale.ROOT, "%.1f", v);
    }

    /** Примерные значения для превью в редакторе. */
    public static UiRuntime.Vars sample(String title) {
        return new UiRuntime.Vars() {
            @Override public double num(String n) {
                if (UiState.has(n)) return UiState.get(n);
                switch (n) {
                    case "health": return 14;
                    case "maxHealth": return 20;
                    case "food": return 17;
                    case "armor": return 12;
                    case "level": return 7;
                    case "xp": return 0.4;
                    case "widgets": return 8;
                    case "fps": return 144;
                    default: return 0;
                }
            }
            @Override public String text(String n) {
                if (n.equals("title")) return title;
                if (n.equals("name")) return "Player";
                double v = num(n);
                return Math.abs(v - Math.rint(v)) < 1e-9 ? Long.toString(Math.round(v)) : String.format(Locale.ROOT, "%.1f", v);
            }
        };
    }
}
