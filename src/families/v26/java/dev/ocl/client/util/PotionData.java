package dev.ocl.client.util;

import java.util.List;
import java.util.Locale;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** Рецепты зелий (Java Edition) и их длительности. 0 в длительности — такого варианта нет. */
public final class PotionData {
    private PotionData() {}

    /**
     * @param name       название
     * @param ingredient предмет для иконки
     * @param ingName    название ингредиента
     * @param base       что кладётся в нижние слоты стойки
     * @param normal     длительность обычного зелья, тики
     * @param ext        удлинённого (редстоун), тики
     * @param strong     уровня II (светящаяся пыль), тики; для мгновенных — не используется
     * @param instant    мгновенное зелье (лечение / вред)
     * @param note       примечание
     */
    public record Info(String name, Item ingredient, String ingName, String base, int normal, int ext, int strong,
                       boolean instant, String note) {}

    public static final String AWKWARD = "Необычное зелье (бутылка воды + адская бородавка)";
    public static final String WATER = "Бутылка воды";

    public static final List<Info> ALL = List.of(
            new Info("Ночное зрение", Items.GOLDEN_CARROT, "Золотая морковь", AWKWARD, 3600, 9600, 0, false, ""),
            new Info("Невидимость", Items.FERMENTED_SPIDER_EYE, "Ферментированный паучий глаз", "Зелье ночного зрения", 3600, 9600, 0, false, ""),
            new Info("Прыгучесть", Items.RABBIT_FOOT, "Заячья лапка", AWKWARD, 3600, 9600, 1800, false, ""),
            new Info("Огнестойкость", Items.MAGMA_CREAM, "Лавовый крем", AWKWARD, 3600, 9600, 0, false, ""),
            new Info("Скорость", Items.SUGAR, "Сахар", AWKWARD, 3600, 9600, 1800, false, ""),
            new Info("Замедление", Items.FERMENTED_SPIDER_EYE, "Ферментированный паучий глаз", "Зелье скорости или прыгучести", 1800, 4800, 400, false, "Уровень II даёт Замедление IV на 0:20"),
            new Info("Подводное дыхание", Items.PUFFERFISH, "Иглобрюх", AWKWARD, 3600, 9600, 0, false, ""),
            new Info("Исцеление", Items.GLISTERING_MELON_SLICE, "Сверкающий ломтик арбуза", AWKWARD, 0, 0, 0, true, "Лечит 4 HP, уровень II — 8 HP"),
            new Info("Вред", Items.FERMENTED_SPIDER_EYE, "Ферментированный паучий глаз", "Зелье исцеления или яда", 0, 0, 0, true, "Урон 6 HP, уровень II — 12 HP"),
            new Info("Яд", Items.SPIDER_EYE, "Паучий глаз", AWKWARD, 900, 1800, 420, false, ""),
            new Info("Регенерация", Items.GHAST_TEAR, "Слеза гаста", AWKWARD, 900, 1800, 440, false, ""),
            new Info("Сила", Items.BLAZE_POWDER, "Огненный порошок", AWKWARD, 3600, 9600, 1800, false, ""),
            new Info("Слабость", Items.FERMENTED_SPIDER_EYE, "Ферментированный паучий глаз", WATER, 1800, 4800, 0, false, "Варится на обычной воде, без бородавки"),
            new Info("Черепашья мощь", Items.TURTLE_HELMET, "Шлем черепахи", AWKWARD, 400, 800, 400, false, "Замедление IV + сопротивление III (II: замедление VI + сопротивление IV)"),
            new Info("Медленное падение", Items.PHANTOM_MEMBRANE, "Мембрана фантома", AWKWARD, 1800, 4800, 0, false, ""),
            new Info("Ветровой заряд", Items.BREEZE_ROD, "Стержень вихря", WATER, 3600, 0, 0, false, "Нельзя удлинить и усилить"),
            new Info("Оплетение", Items.COBWEB, "Паутина", WATER, 3600, 0, 0, false, "Нельзя удлинить и усилить"),
            new Info("Слизь", Items.SLIME_BLOCK, "Блок слизи", WATER, 3600, 0, 0, false, "Нельзя удлинить и усилить"),
            new Info("Заражение", Items.STONE, "Камень", WATER, 3600, 0, 0, false, "Нельзя удлинить и усилить")
    );

    /** Время в читаемом виде: до минуты — секунды с десятыми, дальше — м:сс. */
    public static String time(int ticks) {
        if (ticks >= 1200) {
            int s = Math.round(ticks / 20f);
            return (s / 60) + ":" + String.format(Locale.ROOT, "%02d", s % 60);
        }
        return String.format(Locale.ROOT, "%.1f с", ticks / 20.0);
    }

    /** Сила взрывного зелья на расстоянии d блоков от точки падения (прямое попадание — 1.0). */
    public static double power(double d) { return d >= 4.0 ? 0 : 1.0 - d / 4.0; }

    /** Сколько тиков эффекта получит цель; эффект короче секунды не накладывается. 0 — эффекта нет. */
    public static int ticks(int base, double power) {
        int t = (int) (power * base + 0.5);
        return t > 20 ? t : 0;
    }
}
