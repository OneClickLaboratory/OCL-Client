package dev.ocl.client.mixin.extra;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Доступ к приватным doAttack / doItemUse (нужны автокликеру). */
@Mixin(Minecraft.class)
public interface MinecraftClientAccessor {
    @Invoker("startAttack")
    boolean ocl$doAttack();

    @Invoker("startUseItem")
    void ocl$doItemUse();

    /** Задержка между использованиями предмета (4 тика) — нужна Fast XP. */
    @Accessor("rightClickDelay")
    void ocl$setItemUseCooldown(int value);
}
