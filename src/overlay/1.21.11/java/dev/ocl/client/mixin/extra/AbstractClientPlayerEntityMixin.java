package dev.ocl.client.mixin.extra;

import dev.ocl.client.cosmetics.Cosmetics;
import dev.ocl.client.maker.SkinManager;
import dev.ocl.client.module.render.CustomFovModule;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.entity.player.PlayerSkinType;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.util.AssetInfo;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** [1.21.11] SkinTextures переехал в net.minecraft.entity.player и стал (body, cape, elytra, PlayerSkinType, secure); getSkinTextures() -> getSkin(). */
@Mixin(AbstractClientPlayerEntity.class)
public class AbstractClientPlayerEntityMixin {
    @Inject(method = "getFovMultiplier", at = @At("RETURN"), cancellable = true, require = 0)
    private void ocl$noVanillaFov(boolean firstPerson, float fovEffectScale, CallbackInfoReturnable<Float> cir) {
        if (CustomFovModule.disablesVanilla()) cir.setReturnValue(1.0f);
    }

    /** Косметика и Maker: подменяет плащ и скин на выбранные в меню (только у тебя). */
    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true, require = 0)
    private void ocl$cape(CallbackInfoReturnable<SkinTextures> cir) {
        AbstractClientPlayerEntity self = (AbstractClientPlayerEntity) (Object) this;
        Identifier cape = Cosmetics.capeTextureFor(self);
        Identifier skin = SkinManager.textureFor(self);
        if (cape == null && skin == null) return;
        SkinTextures o = cir.getReturnValue();
        if (o == null) return;
        AssetInfo.TextureAsset body = skin != null ? new AssetInfo.TextureAssetInfo(skin, skin) : o.body();
        AssetInfo.TextureAsset cp = cape != null ? new AssetInfo.TextureAssetInfo(cape, cape) : o.cape();
        PlayerSkinType model = skin != null ? (SkinManager.slim() ? PlayerSkinType.SLIM : PlayerSkinType.WIDE) : o.model();
        cir.setReturnValue(new SkinTextures(body, cp, o.elytra(), model, o.secure()));
    }
}
