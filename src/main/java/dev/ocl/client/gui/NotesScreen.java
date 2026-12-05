package dev.ocl.client.gui;

import com.google.gson.reflect.TypeToken;
import dev.ocl.client.util.DataStore;
import dev.ocl.client.util.Expr;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Окно заметок (слева) и калькулятора (справа). Игра не ставится на паузу. */
public class NotesScreen extends OclScreen {
    private static final int LINES = 12;
    private static final List<String> HISTORY = new ArrayList<>();

    private final List<String> notes;
    private final List<TextFieldWidget> noteFields = new ArrayList<>();
    private TextFieldWidget calc;
    private String result = "";

    public NotesScreen() {
        super(Text.literal("Заметки и калькулятор"));
        List<String> saved = DataStore.load("notes.json", new TypeToken<List<String>>() {}.getType(), new ArrayList<String>());
        notes = new ArrayList<>(saved);
        while (notes.size() < LINES) notes.add("");
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void init() {
        noteFields.clear();
        int w = Math.min(width - 20, 560);
        int x0 = (width - w) / 2;
        int left = w * 55 / 100;
        for (int i = 0; i < LINES; i++) {
            int idx = i;
            TextFieldWidget f = new TextFieldWidget(textRenderer, x0, 34 + i * 20, left - 8, 18, Text.empty());
            f.setMaxLength(200);
            f.setText(notes.get(i));
            f.setChangedListener(s -> notes.set(idx, s));
            addDrawableChild(f);
            noteFields.add(f);
        }
        int cx = x0 + left + 4;
        calc = new TextFieldWidget(textRenderer, cx, 34, w - left - 4, 18, Text.literal("Выражение"));
        calc.setMaxLength(120);
        calc.setChangedListener(s -> result = evaluate(s));
        addDrawableChild(calc);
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
            MinecraftClient mc = MinecraftClient.getInstance();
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
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (calc != null && calc.isFocused() && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)
                && !result.isEmpty()) {
            HISTORY.add(0, calc.getText() + " " + result);
            while (HISTORY.size() > 8) HISTORY.remove(HISTORY.size() - 1);
            calc.setText("");
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // фон рисуется в render(); ванильный блюр меню размывал уже нарисованный интерфейс
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        int w = Math.min(width - 20, 560);
        int x0 = (width - w) / 2;
        int left = w * 55 / 100;
        ctx.drawText(textRenderer, "Заметки", x0, 20, Theme.TEXT, true);
        ctx.drawText(textRenderer, "Калькулятор", x0 + left + 4, 20, Theme.TEXT, true);
        int cx = x0 + left + 4;
        ctx.drawText(textRenderer, result.isEmpty() ? "Enter — в историю" : result, cx, 58,
                result.isEmpty() ? Theme.TEXT_DIM : 0xFF55FF55, true);
        int y = 76;
        for (String h : HISTORY) {
            ctx.drawText(textRenderer, textRenderer.trimToWidth(h, w - left - 4), cx, y, Theme.TEXT_DIM, false);
            y += 11;
        }
        ctx.drawText(textRenderer, "x y z — твои координаты; stack, chest, shulker, dchest; + - * / % ^ ( ) sqrt()",
                x0, 34 + LINES * 20 + 6, Theme.TEXT_DIM, false);
    }

    @Override
    public void removed() { DataStore.save("notes.json", notes); }
}
