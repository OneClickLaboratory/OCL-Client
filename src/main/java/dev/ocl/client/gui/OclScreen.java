package dev.ocl.client.gui;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/**
 * Базовый экран OCL. В базовой сборке это просто Screen: старые методы ввода
 * (mouseClicked(double,double,int), keyPressed(int,int,int), charTyped(char,int)...) в нём уже есть.
 * Для 1.21.11 файл подменяется оверлеем, где эти методы мостятся на Click/KeyInput/CharInput.
 */
public abstract class OclScreen extends Screen {
    protected OclScreen(Text title) { super(title); }
}
