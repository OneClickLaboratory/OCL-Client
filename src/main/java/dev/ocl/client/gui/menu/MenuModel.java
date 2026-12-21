package dev.ocl.client.gui.menu;

import dev.ocl.client.module.Module;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Дерево меню: Меню → Категория (иконка слева) → Группа (строка со стрелкой) → Вкладка → Подвкладка → Функции.
 * Любой уровень можно пропустить: у категории могут быть сразу функции, у вкладки — только функции без подвкладок,
 * у меню — только функции без категорий. Категория может быть страницей (Page) или открывать свой экран.
 */
public final class MenuModel {
    private MenuModel() {}

    public enum Kind { TREE, PAGE, ACTION }

    /** Верхний уровень, выбирается панелью «Меню». */
    public static final class Menu {
        public final String id, title;
        public final List<Cat> cats = new ArrayList<>();
        /** Функции без категорий (если меню простое). */
        public final List<Module> direct = new ArrayList<>();

        public Menu(String id, String title) { this.id = id; this.title = title; }

        public Cat cat(String id, String title, String icon) {
            Cat c = new Cat(id, title, icon);
            cats.add(c);
            return c;
        }

        public Menu add(Module... ms) { for (Module m : ms) if (m != null) direct.add(m); return this; }
    }

    /** Иконка в левой полосе. */
    public static final class Cat {
        public final String id, title, icon;
        public Kind kind = Kind.TREE;
        public final List<Group> groups = new ArrayList<>();
        public final List<Module> direct = new ArrayList<>();
        public Supplier<Page> page;
        public Function<Screen, Screen> opener;
        private Page pageInstance;

        Cat(String id, String title, String icon) { this.id = id; this.title = title; this.icon = icon; }

        public Group group(String title) {
            Group g = new Group(title);
            groups.add(g);
            return g;
        }

        public Cat add(Module... ms) { for (Module m : ms) if (m != null) direct.add(m); return this; }

        /** Категория-страница: показывает свой интерфейс вместо функций. */
        public Cat page(Supplier<Page> p) { kind = Kind.PAGE; page = p; return this; }

        /** Категория-кнопка: по клику открывает другой экран (получает текущий, чтобы вернуться назад). */
        public Cat action(Function<Screen, Screen> open) { kind = Kind.ACTION; opener = open; return this; }

        public Page pageInstance() {
            if (pageInstance == null && page != null) pageInstance = page.get();
            return pageInstance;
        }
    }

    /** Группа — строка со стрелкой, раскрывается в список вкладок. */
    public static final class Group {
        public final String title;
        public final List<Tab> tabs = new ArrayList<>();

        Group(String title) { this.title = title; }

        public Tab tab(String title) {
            Tab t = new Tab(title);
            tabs.add(t);
            return t;
        }
    }

    /** Вкладка или подвкладка: содержит функции, а вкладка ещё и подвкладки. */
    public static final class Tab {
        public final String title;
        public final List<Module> modules = new ArrayList<>();
        public final List<Tab> subs = new ArrayList<>();

        Tab(String title) { this.title = title; }

        public Tab sub(String title) {
            Tab t = new Tab(title);
            subs.add(t);
            return t;
        }

        public Tab add(Module... ms) { for (Module m : ms) if (m != null) modules.add(m); return this; }

        public Tab addAll(List<Module> ms) { modules.addAll(ms); return this; }
    }

    /** Страница категории с собственным интерфейсом (аккаунт, конфиги, настройки…). */
    public abstract static class Page {
        public abstract void render(PageContext c, int mx, int my);
        public boolean mouseClicked(PageContext c, double mx, double my, int button) { return false; }
        public boolean keyPressed(int key, int scan, int mods) { return false; }
        public boolean charTyped(char chr, int mods) { return false; }
        public boolean scrolled(double amount) { return false; }
        public boolean mouseDragged(double mx) { return false; }
        /** Перетаскивание с обеими координатами (для слайдеров/палитр). */
        public boolean mouseDragged(double mx, double my) { return mouseDragged(mx); }
        public void mouseReleased() {}
        public void filesDropped(java.util.List<java.nio.file.Path> paths) {}
        /** Страница потеряла фокус (переключили категорию или кликнули в другое место). */
        public void blur() {}

        /** Страница использует левую колонку навигации для собственных вкладок. */
        public boolean usesNav() { return false; }

        /** Отрисовка вкладок страницы в левой колонке навигации. */
        public void renderNav(PageContext nav, int mx, int my) {}

        /** Клик по вкладке страницы в левой колонке навигации. */
        public boolean navClicked(PageContext nav, double mx, double my, int button) { return false; }
    }
}
