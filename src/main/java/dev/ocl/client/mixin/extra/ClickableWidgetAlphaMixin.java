package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.hud.InterfaceOpacityModule;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ClickableWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Прозрачность кнопок и виджетов ванильных экранов (кнопки меню паузы, поля ввода и т. д.). */
@Mixin(ClickableWidget.class)
public abstract class ClickableWidgetAlphaMixin {
    @Shadow protected float alpha;
    @Unique private boolean ocl$touched;

    @Inject(method = "render", at = @At("HEAD"), require = 0)
    private void ocl$alpha(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        float f = InterfaceOpacityModule.widgets();
        if (f < 0.999f && MinecraftClient.getInstance().currentScreen != null) {
            this.alpha = f;
            ocl$touched = true;
        } else if (ocl$touched) {
            this.alpha = 1f;   // вернуть как было, когда ползунок снова на 100%
            ocl$touched = false;
        }
    }
}
