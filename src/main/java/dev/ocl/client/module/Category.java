package dev.ocl.client.module;

public enum Category {
    PVP("PvP"),
    MOVEMENT("Движение"),
    RENDER("Визуал"),
    PLAYER("Игрок"),
    REDSTONE("Редстоун"),
    UTIL("Утилиты"),
    HUD("HUD"),
    SCRIPTS("Скрипты"),
    CONFIGS("Конфиги");

    public final String title;
    Category(String title) { this.title = title; }
}
