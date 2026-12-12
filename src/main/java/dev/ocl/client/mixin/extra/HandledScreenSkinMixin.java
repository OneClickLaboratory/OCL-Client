package dev.ocl.client.mixin.extra;

import dev.ocl.client.ui.UiManager;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Скины интерфейса для окон с предметами. Перед отрисовкой расставляем слоты по скину и растягиваем «окно» на весь экран
 * (так клики мимо окна не выбрасывают предметы), а обычный фон окна заменяем рисунком скина.
 *
 * ВАЖНО: в 1.21.x игра рисует фон окна из renderBackground(), а не из render(). Раньше подмена стояла только в render(),
 * молча не срабатывала, и игра рисовала родной фон на весь экран плиткой. Теперь подмена стоит в обоих методах,
 * а если фон всё равно не подменился — скин на этом окне выключается (см. {@link UiManager#afterRender}).
 */
@Mixin(HandledScreen.class)
public abstract class HandledScreenSkinMixin {
    private static final String BG = "Lnet/minecraft/client/gui/screen/ingame/HandledScreen;drawBackground(Lnet/minecraft/client/gui/DrawContext;FII)V";

    @Shadow protected int x;
    @Shadow protected int y;
    @Shadow protected int backgroundWidth;
    @Shadow protected int backgroundHeight;
    @Shadow protected int titleX;
    @Shadow protected int titleY;
    @Shadow protected int playerInventoryTitleX;
    @Shadow protected int playerInventoryTitleY;

    /** Исходные значения полей окна: нужны, чтобы вернуть всё как было, если скин пришлось выключить. */
    private int[] ocl$orig;

    @Inject(method = "render", at = @At("HEAD"), require = 0)
    private void ocl$skinPrepare(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        HandledScreen<?> self = (HandledScreen<?>) (Object) this;
        if (!UiManager.prepare(self)) return;
        if (ocl$orig == null) ocl$orig = new int[]{x, y, backgroundWidth, backgroundHeight, titleX, titleY, playerInventoryTitleX, playerInventoryTitleY};
        x = 0;
        y = 0;
        backgroundWidth = self.width;
        backgroundHeight = self.height;
        // обычные подписи окна («Инвентарь», «Сундук») уводим за экран: их можно показать блоком «Текст» с {title}
        titleX = titleY = playerInventoryTitleX = playerInventoryTitleY = -4000;
    }

    @Redirect(method = "renderBackground", at = @At(value = "INVOKE", target = BG), require = 0)
    private void ocl$skinBackground(HandledScreen<?> self, DrawContext context, float delta, int mouseX, int mouseY) {
        ocl$drawBg(self, context, delta, mouseX, mouseY);
    }

    @Redirect(method = "render", at = @At(value = "INVOKE", target = BG), require = 0)
    private void ocl$skinBackgroundOld(HandledScreen<?> self, DrawContext context, float delta, int mouseX, int mouseY) {
        ocl$drawBg(self, context, delta, mouseX, mouseY);
    }

    private static void ocl$drawBg(HandledScreen<?> self, DrawContext context, float delta, int mouseX, int mouseY) {
        if (!UiManager.drawBackground(self, context, mouseX, mouseY)) {
            ((HandledScreenAccessor) (Object) self).ocl$drawBackground(context, delta, mouseX, mouseY);
        }
    }

    @Inject(method = "render", at = @At("TAIL"), require = 0)
    private void ocl$skinAfter(DrawContext context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        HandledScreen<?> self = (HandledScreen<?>) (Object) this;
        if (UiManager.afterRender(self) && ocl$orig != null) {
            // фон не подменился: возвращаем окну исходные размеры и подписи
            x = ocl$orig[0]; y = ocl$orig[1];
            backgroundWidth = ocl$orig[2]; backgroundHeight = ocl$orig[3];
            titleX = ocl$orig[4]; titleY = ocl$orig[5];
            playerInventoryTitleX = ocl$orig[6]; playerInventoryTitleY = ocl$orig[7];
            ocl$orig = null;
        }
    }
}
