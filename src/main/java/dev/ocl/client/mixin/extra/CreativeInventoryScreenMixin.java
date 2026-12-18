package dev.ocl.client.mixin.extra;

import dev.ocl.client.util.LangSearchIndex;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** QOL: в креативном инвентаре ищем названия предметов на всех языках, а не только на текущем. */
@Mixin(CreativeInventoryScreen.class)
public abstract class CreativeInventoryScreenMixin {
    @Shadow private TextFieldWidget searchBox;

    @Inject(method = "search", at = @At("TAIL"), require = 0)
    private void ocl$multilangSearch(CallbackInfo ci) {
        if (searchBox == null) return;
        String text = searchBox.getText();
        if (text == null || text.isEmpty() || text.startsWith("#")) return;
        CreativeInventoryScreen self = (CreativeInventoryScreen) (Object) this;
        CreativeInventoryScreen.CreativeScreenHandler handler =
                (CreativeInventoryScreen.CreativeScreenHandler) (Object) self.getScreenHandler();
        if (handler == null) return;
        LangSearchIndex.appendMatches((List<ItemStack>) (List<?>) handler.itemList, text);
    }
}
