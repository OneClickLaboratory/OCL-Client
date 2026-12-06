package dev.ocl.client.mixin.extra;

import dev.ocl.client.module.render.EnchantGlintModule;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Предметы в интерфейсе (инвентарь, хотбар): запоминаем стек, чей блеск сейчас будет нарисован. */
@Mixin(GuiGraphicsExtractor.class)
public class DrawContextGlintMixin {
    @ModifyVariable(method = "renderItem", at = @At("HEAD"), argsOnly = true, require = 0)
    private ItemStack ocl$glintStack(ItemStack stack) {
        EnchantGlintModule.beginGui(stack);
        return stack;
    }
}
