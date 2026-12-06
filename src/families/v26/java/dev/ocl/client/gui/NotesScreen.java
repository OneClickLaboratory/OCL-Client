package dev.ocl.client.gui;

import com.google.gson.reflect.TypeToken;
import dev.ocl.client.util.DataStore;
import dev.ocl.client.util.Expr;
import dev.ocl.client.util.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** Окно заметок (слева) и калькулятора (справа). Игра не ставится на паузу. */
public class NotesScreen extends OclScreen {
    private static final int LINES = 12;
    private static final List<String> HISTORY = new ArrayList<>();

    private final List<String> notes;
    private final List<EditBox> noteFields = new ArrayList<>();
    private EditBox calc;
    private String result = "";

    public NotesScreen() {
        super(Component.literal("Заметки и калькулятор"));
        List<String> saved = DataStore.load("notes.json", new TypeToken<List<String>>() {}.getType(), new ArrayList<String>());
        notes = new ArrayList<>(saved);
        while (notes.size() < LINES) notes.add("");
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    protected void init() {
        noteFields.clear();
        int w = Math.min(width - 20, 560);
        int x0 = (width - w) / 2;
        int left = w * 55 / 100;
        for (int i = 0; i < LINES; i++) {
            int idx = i;
            EditBox f = new EditBox(font, x0, 34 + i * 20, left - 8, 18, Component.empty());
            f.setMaxLength(200);
            f.setValue(notes.get(i));
            f.setResponder(s -> notes.set(idx, s));
            addRenderableWidget(f);
            noteFields.add(f);
        }
        int cx = x0 + left + 4;
        calc = new EditBox(font, cx, 34, w - left - 4, 18, Component.literal("Выражение"));
        calc.setMaxLength(120);
        calc.setResponder(s -> result = evaluate(s));
        addRenderableWidget(calc);
        setInitialFocus(calc);
    }

    private String evaluate(String s) {
        if (s.isBlank()) return "";
        try {
            Map<String, Double> vars = new HashMap<>();
            vars.put("stack", 64.0);
            vars.put("chest", 1728.0);
            vars.put("shulker", 1728.0);
            vars.put("dchest", 3456.0);
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                vars.put("x", (double) mc.player.getBlockX());
                vars.put("y", (double) mc.player.getBlockY());
                vars.put("z", (double) mc.player.getBlockZ());
            }
            return "= " + Expr.format(Expr.eval(s, vars));
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent oclKey) { int keyCode = oclKey.key(); int scanCode = 0; int modifiers = oclKey.modifiers();
        if (calc != null && calc.isFocused() && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)
                && !result.isEmpty()) {
            HISTORY.add(0, calc.getValue() + " " + result);
            while (HISTORY.size() > 8) HISTORY.remove(HISTORY.size() - 1);
            calc.setValue("");
            return true;
        }
        return super.keyPressed(oclKey);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(ctx, mouseX, mouseY, delta);
        int w = Math.min(width - 20, 560);
        int x0 = (width - w) / 2;
        int left = w * 55 / 100;
        ctx.text(font, "Заметки", x0, 20, Theme.TEXT, true);
        ctx.text(font, "Калькулятор", x0 + left + 4, 20, Theme.TEXT, true);
        int cx = x0 + left + 4;
        ctx.text(font, result.isEmpty() ? "Enter — в историю" : result, cx, 58,
                result.isEmpty() ? Theme.TEXT_DIM : 0xFF55FF55, true);
        int y = 76;
        for (String h : HISTORY) {
            ctx.text(font, font.plainSubstrByWidth(h, w - left - 4), cx, y, Theme.TEXT_DIM, false);
            y += 11;
        }
        ctx.text(font, "x y z — твои координаты; stack, chest, shulker, dchest; + - * / % ^ ( ) sqrt()",
                x0, 34 + LINES * 20 + 6, Theme.TEXT_DIM, false);
    }

    @Override
    public void removed() { DataStore.save("notes.json", notes); }
}
