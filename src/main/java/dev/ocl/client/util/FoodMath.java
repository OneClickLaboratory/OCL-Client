package dev.ocl.client.util;

/** Чистая логика голода/регенерации (без Minecraft), повторяет HungerManager.update 1.21.x. */
public final class FoodMath {
    private FoodMath() {}

    /** Итог симуляции: сколько здоровья (в HP, 2 HP = сердце) вернётся и за сколько тиков. */
    public record Regen(float health, int ticks) {}

    public static int foodAfter(int food, int nutrition) {
        return Math.max(0, Math.min(20, food + nutrition));
    }

    public static float satAfter(float sat, float gain, int newFood) {
        return Math.max(0f, Math.min(newFood, sat + gain));
    }

    /**
     * Симулирует естественную регенерацию после еды.
     * Насыщение ≥ 0 и голод ≥ 20 — быстрое лечение (раз в 10 тиков, тратит насыщение);
     * голод ≥ 18 — медленное (1 HP раз в 80 тиков). Остановка: здоровье полное или голод < 18.
     * Истощение (exhaustion) на клиенте приблизительное, поэтому результат — оценка.
     */
    public static Regen regen(int food, float sat, float exhaustion, float health, float maxHealth, int maxTicks) {
        float start = health;
        int timer = 0;
        int ticks = 0;
        while (ticks < maxTicks && health < maxHealth) {
            ticks++;
            if (exhaustion > 4f) {
                exhaustion -= 4f;
                if (sat > 0f) sat = Math.max(sat - 1f, 0f);
                else food = Math.max(food - 1, 0);
            }
            if (sat > 0f && food >= 20) {
                if (++timer >= 10) {
                    float f = Math.min(sat, 6f);
                    health = Math.min(maxHealth, health + f / 6f);
                    exhaustion += f;
                    timer = 0;
                }
            } else if (food >= 18) {
                if (++timer >= 80) {
                    health = Math.min(maxHealth, health + 1f);
                    exhaustion += 6f;
                    timer = 0;
                }
            } else {
                break; // голод ниже 18 — естественного лечения нет
            }
        }
        return new Regen(health - start, ticks);
    }
}
