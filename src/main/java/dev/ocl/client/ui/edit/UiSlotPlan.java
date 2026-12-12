package dev.ocl.client.ui.edit;

import dev.ocl.client.ui.UiRuntime;

import java.util.ArrayList;
import java.util.List;

/**
 * Единственное место, где считается, в какой точке экрана окажется настоящий слот.
 * Его используют и игра (расстановка слотов при открытии окна), и редактор (рисует предметы ровно в этих же точках),
 * поэтому «в редакторе совпало» всегда означает «в игре совпадёт».
 */
public final class UiSlotPlan {
    private UiSlotPlan() {}

    public record Cell(int nodeId, String group, int index, int cellX, int cellY, int size, int slotX, int slotY) {}

    public static List<Cell> cells(UiRuntime.Layout lay) {
        List<Cell> out = new ArrayList<>();
        for (UiRuntime.Item it : lay.items) {
            if (!it.n.type.equals("slots")) continue;
            String group = it.n.get("group");
            int off = (it.size - 16) / 2;
            for (int k = 0; k < it.slotCount; k++) {
                int cx = UiRuntime.cellX(it, k), cy = UiRuntime.cellY(it, k);
                out.add(new Cell(it.n.id, group, it.slotFrom + k, cx, cy, it.size, cx + off, cy + off));
            }
        }
        return out;
    }
}
