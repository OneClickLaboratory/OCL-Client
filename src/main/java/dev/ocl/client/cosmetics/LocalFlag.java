package dev.ocl.client.cosmetics;

/** Метка на состоянии рендера игрока: true — это ты сам (бандана рисуется только на тебе). */
public interface LocalFlag {
    boolean oclIsLocal();
    void oclSetLocal(boolean v);
    /** hash UUID игрока — ключ для «Цвета брони» (режим «У каждого свой»). */
    default int oclColorKey() { return 0; }
    default void oclSetColorKey(int k) {}
}
