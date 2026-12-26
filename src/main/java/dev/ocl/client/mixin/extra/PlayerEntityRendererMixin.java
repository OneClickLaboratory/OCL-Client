package dev.ocl.client.mixin.extra;

import dev.ocl.client.cosmetics.LocalFlag;
import dev.ocl.client.util.Compat;
import dev.ocl.client.util.HeldAppleState;
import dev.ocl.client.module.render.BackToolsModule;
import dev.ocl.client.module.render.OptimizationModule;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntityRenderer.class)
public class PlayerEntityRendererMixin {
    /** Логотип OCL перед ником: глиф U+E000 из своего bitmap-шрифта (assets/oclclient/font/logo.json). */
    private static final Identifier OCL_LOGO_FONT = Identifier.of("oclclient", "logo");
    private static final Text OCL_LOGO_PREFIX = Text.literal("\uE000 ")
            .styled(s -> Compat.withFont(s.withColor(0xFFFFFF), OCL_LOGO_FONT));
    /** Помечаем состояние рендера: это ты сам — только на тебе рисуем бандану. */
    @Inject(method = "updateRenderState(Lnet/minecraft/client/network/AbstractClientPlayerEntity;Lnet/minecraft/client/render/entity/state/PlayerEntityRenderState;F)V",
            at = @At("TAIL"), require = 0)
    private void ocl$markLocal(AbstractClientPlayerEntity player, PlayerEntityRenderState state, float tickDelta, CallbackInfo ci) {
        if (((Object) state) instanceof LocalFlag lf) {
            lf.oclSetLocal(player == MinecraftClient.getInstance().player);
            lf.oclSetUuid(player.getUuid().toString());
            lf.oclSetColorKey(player.getUuid().hashCode());
            lf.oclSetFriendArmor(dev.ocl.client.module.player.FriendsModule.armorFor(player.getName().getString()));
        }
        if (state instanceof HeldAppleState hs) {
            boolean rightMain = player.getMainArm() == net.minecraft.util.Arm.RIGHT;
            hs.oclSetHeldItems(rightMain ? player.getMainHandStack() : player.getOffHandStack(),
                    rightMain ? player.getOffHandStack() : player.getMainHandStack());
        }
        // nametag: цвет и метка друзей, здоровье/дистанция
        try {
            if (state.displayName != null) {
                MinecraftClient mc = MinecraftClient.getInstance();
                float dist = mc.player == null ? 0f : mc.player.distanceTo(player);
                Text t = dev.ocl.client.module.player.FriendsModule.nametag(state.displayName, player.getName().getString(),
                        player.getHealth() + player.getAbsorptionAmount(), dist);
                if (t != null) state.displayName = t;
                state.displayName = Text.empty().append(OCL_LOGO_PREFIX).append(state.displayName);
            }
        } catch (Throwable ignored) {}
        try { BackToolsModule.capture(state, player); } catch (Throwable ignored) {}
        if (OptimizationModule.hidePlayerLimbAnimation()) {
            state.limbFrequency = 0f;
            state.limbAmplitudeMultiplier = 0f;
        }
    }
}
