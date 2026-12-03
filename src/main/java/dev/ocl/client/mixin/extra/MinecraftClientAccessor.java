package dev.ocl.client.mixin.extra;

import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Доступ к приватным doAttack / doItemUse (нужны автокликеру). */
@Mixin(MinecraftClient.class)
public interface MinecraftClientAccessor {
    @Invoker("doAttack")
    boolean ocl$doAttack();

    @Invoker("doItemUse")
    void ocl$doItemUse();

    /** Задержка между использованиями предмета (4 тика) — нужна Fast XP. */
    @Accessor("itemUseCooldown")
    void ocl$setItemUseCooldown(int value);
}
