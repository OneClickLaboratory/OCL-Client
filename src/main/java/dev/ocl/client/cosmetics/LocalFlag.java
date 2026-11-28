package dev.ocl.client.cosmetics;

/** Метка на состоянии рендера игрока: true — это ты сам (бандана рисуется только на тебе). */
public interface LocalFlag {
    boolean oclIsLocal();
    void oclSetLocal(boolean v);
}
