package dev.ocl.client.mixin.extra;

import dev.ocl.client.cosmetics.Cosmetics;
import dev.ocl.client.cosmetics.LocalFlag;
import dev.ocl.client.maker.SkinManager;
import dev.ocl.client.module.render.BackToolsModule;
import dev.ocl.client.module.render.OptimizationModule;
import dev.ocl.client.util.Compat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.entity.player.PlayerSkinType;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.text.Text;
import net.minecraft.util.AssetInfo;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * [1.21.11] PlayerEntityRenderer стал generic (AvatarlikeEntity extends PlayerLikeEntity & ClientPlayerLikeEntity),
 * поэтому стёртая сигнатура updateRenderState теперь принимает PlayerLikeEntity, а не AbstractClientPlayerEntity.
 * Из-за старого дескриптора метка «это я» не ставилась — отсюда не работали бандана, Fake Trim и «Только я» у брони.
 */
@Mixin(PlayerEntityRenderer.class)
public class PlayerEntityRendererMixin {
    /** Логотип OCL перед ником: глиф U+E000 из своего bitmap-шрифта (assets/oclclient/font/logo.json). */
    private static final Identifier OCL_LOGO_FONT = Identifier.of("oclclient", "logo");
    private static final Text OCL_LOGO_PREFIX = Text.literal("\uE000 ")
            .styled(s -> Compat.withFont(s.withColor(0xFFFFFF), OCL_LOGO_FONT));

    @Inject(method = "updateRenderState(Lnet/minecraft/entity/PlayerLikeEntity;Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;F)V",
            at = @At("TAIL"), require = 0)
    private void ocl$markLocal(@Coerce Object player, PlayerEntityRenderState state, float tickDelta, CallbackInfo ci) {
        if (((Object) state) instanceof LocalFlag lf) {
            lf.oclSetLocal(player == MinecraftClient.getInstance().player);
            if (player instanceof net.minecraft.entity.Entity pe) {
                lf.oclSetUuid(pe.getUuid().toString());
                lf.oclSetColorKey(pe.getUuid().hashCode());
                lf.oclSetFriendArmor(dev.ocl.client.module.player.FriendsModule.armorFor(pe.getName().getString()));
            }
        }
        if (player instanceof AbstractClientPlayerEntity p) {
            // nametag: цвет и метка друзей, здоровье/дистанция
            try {
                if (state.displayName != null) {
                    MinecraftClient mc = MinecraftClient.getInstance();
                    float dist = mc.player == null ? 0f : mc.player.distanceTo(p);
                    net.minecraft.text.Text t = dev.ocl.client.module.player.FriendsModule.nametag(state.displayName, p.getName().getString(),
                            p.getHealth() + p.getAbsorptionAmount(), dist);
                    if (t != null) state.displayName = t;
                    state.displayName = Text.empty().append(OCL_LOGO_PREFIX).append(state.displayName);
                }
            } catch (Throwable ignored) {}
            try { BackToolsModule.capture(state, p); } catch (Throwable ignored) {}
            // Плащ и скин из меню: подменяем skinTextures прямо в состоянии рендера. Хук на getSkin() не работал:
            // в 1.21.11 этот метод есть только в интерфейсе ClientPlayerLikeEntity, а не в AbstractClientPlayerEntity.
            try {
                Identifier cape = Cosmetics.capeTextureFor(p);
                Identifier skin = SkinManager.textureFor(p);
                SkinTextures o = state.skinTextures;
                if ((cape != null || skin != null) && o != null) {
                    AssetInfo.TextureAsset body = skin != null ? new AssetInfo.TextureAssetInfo(skin, skin) : o.body();
                    AssetInfo.TextureAsset cp = cape != null ? new AssetInfo.TextureAssetInfo(cape, cape) : o.cape();
                    PlayerSkinType model = skin != null ? (SkinManager.slim() ? PlayerSkinType.SLIM : PlayerSkinType.WIDE) : o.model();
                    state.skinTextures = new SkinTextures(body, cp, o.elytra(), model, o.secure());
                }
            } catch (Throwable ignored) {}
        }
        if (OptimizationModule.hidePlayerLimbAnimation()) {
            state.limbSwingAnimationProgress = 0f;
            state.limbSwingAmplitude = 0f;
        }
    }
}
