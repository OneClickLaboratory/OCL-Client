package dev.ocl.client.module;

public enum Category {
    PVP("PvP"),
    MOVEMENT("Движение"),
    RENDER("Визуал"),
    PLAYER("Игрок"),
    UTIL("Утилиты"),
    HUD("HUD");

    public final String title;
    Category(String title) { this.title = title; }
}
