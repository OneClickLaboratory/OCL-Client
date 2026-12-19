package dev.ocl.client.mixin.extra;

import com.mojang.authlib.yggdrasil.ProfileResult;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.session.Session;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.concurrent.CompletableFuture;

/** Доступ к приватным полям/методам MinecraftClient. */
@Mixin(MinecraftClient.class)
public interface MinecraftClientAccessor {
    @Invoker("doAttack")
    boolean ocl$doAttack();

    @Invoker("doItemUse")
    void ocl$doItemUse();

    @Invoker("handleBlockBreaking")
    void ocl$handleBlockBreaking(boolean attacking);

    @Accessor("itemUseCooldown")
    int ocl$getItemUseCooldown();

    /** Задержка между использованиями предмета (4 тика) — нужна Fast XP. */
    @Accessor("itemUseCooldown")
    void ocl$setItemUseCooldown(int value);

    /** Подмена сессии для offline-аккаунтов (поле final, поэтому @Mutable). */
    @Mutable
    @Accessor("session")
    void ocl$setSession(Session session);

    /** Профиль игрока (в т.ч. для одиночной игры); поле final, поэтому @Mutable. */
    @Mutable
    @Accessor("gameProfileFuture")
    void ocl$setGameProfileFuture(CompletableFuture<ProfileResult> future);

    @Accessor("gameProfileFuture")
    CompletableFuture<ProfileResult> ocl$getGameProfileFuture();
}
