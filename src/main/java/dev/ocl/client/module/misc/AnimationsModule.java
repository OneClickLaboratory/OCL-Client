package dev.ocl.client.module.misc;

import dev.ocl.client.anim.AnimEngine;
import dev.ocl.client.anim.AnimHooks;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Hud;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.BlockState;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.DeathScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.registry.Registries;
import net.minecraft.util.ActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;

/**
 * Game engine → Анимации. Здесь живёт «двигатель» анимаций: он ловит события игры (удар, установка блока, открытие окна…)
 * и запускает по ним анимации, которые пользователь собрал на странице «Анимации» (AnimationsPage) или в Graphs.
 * Всё считается и рисуется только на клиенте: на сервер ничего не уходит, игра не меняется — двигаются рука, камера, окно и вспышка.
 */
public class AnimationsModule extends Module {
    public static AnimationsModule INSTANCE;

    private final NumberSetting master = add(new NumberSetting("Общая сила (%)", 100, 0, 200, 5));
    private final BoolSetting cam = add(new BoolSetting("Анимации камеры (тряска, поле зрения)", true));
    private final BoolSetting hand = add(new BoolSetting("Анимации рук", true));
    private final BoolSetting screens = add(new BoolSetting("Анимации окон", true));
    private final BoolSetting flash = add(new BoolSetting("Вспышки цветом", true));

    // состояние для событий
    private Object lastWorld;
    private boolean wasGround = true, wasSwing, wasSprint, wasSneak, wasDead, wasUsing, wasLow, attackWas, wasWater;
    private float wasHealth = -1;
    private int wasHurt, wasSlot = -1, wasLevel = -1, wasItems = -1;
    private double minFallSpeed;
    private String useCtx = "";
    private long tick;

    // установка и ломание блоков
    private BlockPos placePos, placePos2;
    private BlockState placeBefore, placeBefore2;
    private String placeCtx = "";
    private long placeTick = -100;
    private BlockPos snapPos;
    private BlockState snapState;

    public AnimationsModule() {
        super("Анимации", "Свои анимации на удары, установку блоков, открытие окон и свои события (руки, камера, окна, вспышки). Только на клиенте", Category.RENDER);
        INSTANCE = this;
        add(new ButtonSetting("Остановить все анимации", () -> AnimEngine.stop("")));

        // удар по существу и ПКМ по блоку (по образцу CombatTracker и AutoSethome)
        AttackEntityCallback.EVENT.register((player, world, h, entity, hit) -> {
            if (isEnabled() && world.isClient() && player == mc.player && entity != null) onAttack(entity);
            return ActionResult.PASS;
        });
        UseBlockCallback.EVENT.register((player, world, h, hit) -> {
            if (isEnabled() && world.isClient() && player == mc.player) onUseBlock(player.getStackInHand(h), hit.getBlockPos(), hit.getSide(), world);
            return ActionResult.PASS;
        });
        setEnabled(true);
    }

    @Override
    public void onEnable() {
        AnimEngine.load();
        AnimEngine.setRunning(true);
        AnimHooks.install();
        lastWorld = null;
    }

    @Override
    public void onDisable() {
        AnimEngine.flush(true);
        AnimEngine.setRunning(false);
    }

    // ------------------------------------------------------------------ события

    private static String itemId(ItemStack st) {
        return st == null || st.isEmpty() ? "air" : Registries.ITEM.getId(st.getItem()).toString();
    }

    private void onAttack(Entity target) {
        AnimEngine.fire("attack", 1, Registries.ENTITY_TYPE.getId(target.getType()).toString());
    }

    private void onUseBlock(ItemStack held, BlockPos pos, net.minecraft.util.math.Direction side, net.minecraft.world.World world) {
        BlockState state = world.getBlockState(pos);
        AnimEngine.fire("block_use", 1, Registries.BLOCK.getId(state.getBlock()).toString());
        if (held != null && held.getItem() instanceof BlockItem bi) {
            // блок ставится на клиенте сразу — проверим в ближайшие тики, изменился ли мир
            placePos = pos;
            placePos2 = pos.offset(side);
            placeBefore = state;
            placeBefore2 = world.getBlockState(placePos2);
            placeCtx = Registries.BLOCK.getId(bi.getBlock()).toString();
            placeTick = tick;
        }
    }

    @Override
    public void onPreTick() {
        // запоминаем блок под прицелом до обработки ввода: в этот же тик его могут сломать
        snapPos = null;
        snapState = null;
        if (mc.player == null || mc.world == null) return;
        HitResult hr = mc.crosshairTarget;
        if (hr instanceof BlockHitResult bhr && hr.getType() == HitResult.Type.BLOCK) {
            snapPos = bhr.getBlockPos();
            snapState = mc.world.getBlockState(snapPos);
        }
        attackWas = mc.options.attackKey.isPressed();
    }

    @Override
    public void onTick() {
        tick++;
        AnimEngine.configure(master.get(), cam.get(), hand.get(), screens.get(), flash.get());
        AnimEngine.update();
        AnimEngine.flush(false);

        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null) { lastWorld = null; return; }
        PlayerInventory inv = p.getInventory();
        int items = 0;
        for (int i = 0; i < inv.size(); i++) { ItemStack s = inv.getStack(i); if (!s.isEmpty()) items += s.getCount(); }
        boolean dead = p.getHealth() <= 0 || mc.currentScreen instanceof DeathScreen;

        if (lastWorld != mc.world) {
            lastWorld = mc.world;     // новый мир: просто запоминаем состояние
            placeTick = -100;
        } else {
            if (wasGround && !p.isOnGround() && p.getVelocity().y > 0.2) AnimEngine.fire("jump");
            if (!p.isOnGround()) minFallSpeed = Math.min(minFallSpeed, p.getVelocity().y);
            if (!wasGround && p.isOnGround()) {
                if (minFallSpeed < -0.45) AnimEngine.fire("land", Math.min(3.0, -minFallSpeed / 0.8), "");
                minFallSpeed = 0;
            }
            if (p.handSwinging && !wasSwing) AnimEngine.fire("swing", 1, itemId(p.getMainHandStack()));
            if (p.hurtTime > 0 && wasHurt == 0) AnimEngine.fire("hurt");
            if (items > wasItems && wasItems >= 0 && mc.currentScreen == null) AnimEngine.fire("pickup");
            if (inv.selectedSlot != wasSlot && wasSlot >= 0) AnimEngine.fire("hotbar", 1, itemId(p.getMainHandStack()));
            if (p.isSprinting() && !wasSprint) AnimEngine.fire("sprint");
            if (!p.isSprinting() && wasSprint) AnimEngine.fire("sprint_end");
            if (p.isSneaking() && !wasSneak) AnimEngine.fire("sneak");
            if (!p.isSneaking() && wasSneak) AnimEngine.fire("sneak_end");
            boolean water = p.isTouchingWater();
            if (water && !wasWater) AnimEngine.fire("water_enter");
            if (!water && wasWater) AnimEngine.fire("water_exit");
            wasWater = water;
            if (wasHealth >= 0 && p.getHealth() > wasHealth + 0.01f) AnimEngine.fire("heal");
            boolean using = p.isUsingItem();
            if (using && !wasUsing) { useCtx = itemId(p.getActiveItem()); AnimEngine.fire("use_start", 1, useCtx); }
            if (!using && wasUsing) AnimEngine.fire("use_end", 1, useCtx);
            wasUsing = using;
            if (dead && !wasDead) AnimEngine.fire("death");
            if (!dead && wasDead) AnimEngine.fire("respawn");
            if (p.experienceLevel > wasLevel && wasLevel >= 0) AnimEngine.fire("level_up");
            boolean low = p.getHealth() > 0 && p.getHealth() <= 6f;
            if (low && !wasLow) AnimEngine.fire("low_health");
            if (!low && wasLow && p.getHealth() > 0) AnimEngine.fire("low_health_end");
            wasLow = low;

            // установка блока: мир изменился возле места клика
            if (placePos != null && tick - placeTick <= 4) {
                if (mc.world.getBlockState(placePos2) != placeBefore2 || mc.world.getBlockState(placePos) != placeBefore) {
                    placeTick = -100;
                    placePos = null;
                    AnimEngine.fire("block_place", 1, placeCtx);
                }
            } else if (placePos != null) {
                placePos = null;
            }

            // ломание блока: блок под прицелом исчез, пока держали ЛКМ
            if (snapPos != null && snapState != null && !snapState.isAir() && (attackWas || mc.options.attackKey.isPressed())
                    && mc.world.getBlockState(snapPos).isAir()) {
                AnimEngine.fire("block_break", 1, Registries.BLOCK.getId(snapState.getBlock()).toString());
                snapPos = null;
            }
        }
        wasHealth = p.getHealth();
        AnimEngine.setState("ground", p.isOnGround());
        AnimEngine.setState("air", !p.isOnGround());
        AnimEngine.setState("moving", p.getVelocity().horizontalLength() > 0.04);
        AnimEngine.setState("sprint", p.isSprinting());
        AnimEngine.setState("sneak", p.isSneaking());
        AnimEngine.setState("water", p.isTouchingWater());
        AnimEngine.setState("using", p.isUsingItem());
        AnimEngine.setState("lowhp", p.getHealth() > 0 && p.getHealth() <= 6f);
        AnimEngine.setState("gui", mc.currentScreen != null);
        wasGround = p.isOnGround();
        wasSwing = p.handSwinging;
        wasHurt = p.hurtTime;
        wasItems = items;
        wasSlot = inv.selectedSlot;
        wasSprint = p.isSprinting();
        wasSneak = p.isSneaking();
        wasDead = dead;
        wasLevel = p.experienceLevel;
    }

    @Override
    public void renderHud(DrawContext ctx) {
        if (mc.currentScreen == null) AnimHooks.drawFlash(ctx, Hud.sw(), Hud.sh());
    }
}
