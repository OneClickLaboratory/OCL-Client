package dev.ocl.client.cosmetics;

/** Метка на состоянии рендера игрока: true — это ты сам (бандана/косметика рисуется на тебе). */
public interface LocalFlag {
    boolean oclIsLocal();
    void oclSetLocal(boolean v);
    /** UUID игрока (строка) — по нему берётся облачная косметика других игроков. */
    default String oclUuid() { return ""; }
    default void oclSetUuid(String uuid) {}
    /** hash UUID игрока — ключ для «Цвета брони» (режим «У каждого свой»). */
    default int oclColorKey() { return 0; }
    default void oclSetColorKey(int k) {}
    /** Цвет брони друга: 0xFFRRGGBB или 0 — не друг / не красить. */
    default int oclFriendArmor() { return 0; }
    default void oclSetFriendArmor(int argb) {}
}
