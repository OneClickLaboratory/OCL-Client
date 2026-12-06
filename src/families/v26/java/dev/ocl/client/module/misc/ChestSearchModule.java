package dev.ocl.client.module.misc;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ocl.client.gui.ChestSearchScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.WorldRenderContext;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.Font;
import dev.ocl.client.util.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.DispenserMenu;
import net.minecraft.world.inventory.HopperMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import dev.ocl.client.util.GLFW;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Запоминает содержимое всех контейнеров, которые ты открывал, и ищет по ним предметы.
 * Работает полностью на клиенте — серверный мод не нужен.
 */
public class ChestSearchModule extends Module {
    public static ChestSearchModule INSTANCE;

    private final KeybindSetting openKey = add(new KeybindSetting("Клавиша: поиск", GLFW.GLFW_KEY_J));
    private final NumberSetting maxDist = add(new NumberSetting("Дистанция подсветки", 300, 20, 2000, 10));
    private final BoolSetting label = add(new BoolSetting("Подпись над контейнером", true));
    private final BoolSetting beam = add(new BoolSetting("Луч", true));

    /** Подсвечивать все контейнеры, где есть этот запрос (задаётся в окне поиска). */
    public String highlight = "";
    public final Set<String> pinned = new HashSet<>();

    private BlockPos usePos;
    private long useTime;
    private AbstractContainerMenu boundHandler;
    private BlockPos boundPos;
    private int ticks, cleanTick;

    public ChestSearchModule() {
        super("Поиск по сундукам", "Запоминает содержимое контейнеров и подсвечивает нужные", Category.UTIL);
        INSTANCE = this;
        setEnabled(true);
        add(new ButtonSetting("Открыть поиск", () -> Mc26.setScreen(new ChestSearchScreen())));
        add(new ButtonSetting("Сбросить подсветку", () -> { highlight = ""; pinned.clear(); }));
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world.isClientSide() && hand == InteractionHand.MAIN_HAND && isEnabled()) {
                usePos = hit.getBlockPos();
                useTime = System.currentTimeMillis();
            }
            return InteractionResult.PASS;
        });
    }

    private static boolean isContainerBlock(Block b) {
        return b instanceof AbstractChestBlock || b instanceof BarrelBlock || b instanceof ShulkerBoxBlock
                || b instanceof HopperBlock || b instanceof DispenserBlock;
    }

    private static boolean tracked(AbstractContainerMenu h) {
        return h instanceof ChestMenu || h instanceof ShulkerBoxMenu
                || h instanceof DispenserMenu || h instanceof HopperMenu;
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) return;
        long win = mc.getWindow().handle();
        if (openKey.consumePress(win, Mc26.screen() == null)) Mc26.setScreen(new ChestSearchScreen());

        AbstractContainerMenu h = mc.player.containerMenu;
        boolean open = h != null && h != mc.player.inventoryMenu && tracked(h);
        if (open) {
            if (h != boundHandler) {
                boundHandler = h;
                ticks = 0;
                boundPos = null;
                if (usePos != null && System.currentTimeMillis() - useTime < 3000
                        && usePos.distToCenterSqr(Compat.pos(mc.player)) < 64) {
                    Block b = mc.level.getBlockState(usePos).getBlock();
                    if (isContainerBlock(b) && !(b instanceof EnderChestBlock)) boundPos = usePos;
                }
            }
            ticks++;
            if (boundPos != null && (ticks == 4 || ticks % 20 == 0)) snapshot(h);
        } else if (boundHandler != null) {
            if (boundPos != null) snapshot(boundHandler);
            boundHandler = null;
            boundPos = null;
        }

        if (++cleanTick % 100 == 0) cleanup();
    }

    /** Убираем записи о сломанных контейнерах (только в загруженных чанках). */
    private void cleanup() {
        for (ChestDb.Rec r : new java.util.ArrayList<>(ChestDb.current())) {
            if (!mc.level.getChunkSource().hasChunk(r.x >> 4, r.z >> 4)) continue;
            if (mc.level.getBlockState(new BlockPos(r.x, r.y, r.z)).isAir()) ChestDb.remove(r);
        }
    }

    private void addStack(Map<String, Integer> items, ItemStack s) {
        if (s.isEmpty()) return;
        items.merge(BuiltInRegistries.ITEM.getKey(s.getItem()).toString(), s.getCount(), Integer::sum);
        ItemContainerContents c = s.get(DataComponents.CONTAINER);
        if (c != null) for (ItemStack in : c.nonEmptyItems()) {
            items.merge(BuiltInRegistries.ITEM.getKey(in.getItem()).toString(), in.getCount() * s.getCount(), Integer::sum);
        }
    }

    private void snapshot(AbstractContainerMenu h) {
        int n = h.slots.size() - 36;
        if (n <= 0) return;
        ChestDb.Rec r = new ChestDb.Rec();
        r.dim = dev.ocl.client.waypoint.WaypointManager.dimId();
        r.x = boundPos.getX();
        r.y = boundPos.getY();
        r.z = boundPos.getZ();
        r.time = System.currentTimeMillis();
        r.items = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) addStack(r.items, h.getSlot(i).getItem());
        BlockState st = mc.level.getBlockState(boundPos);
        if (st.getBlock() instanceof ChestBlock && st.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            Direction d = ChestBlock.getConnectedDirection(st);
            BlockPos o = boundPos.relative(d);
            r.two = true;
            r.x2 = o.getX();
            r.y2 = o.getY();
            r.z2 = o.getZ();
        }
        ChestDb.put(r);
    }

    private boolean wanted(ChestDb.Rec r) {
        if (pinned.contains(r.key())) return true;
        return !highlight.isBlank() && ChestDb.count(r, highlight) > 0;
    }

    @Override
    public void renderWorld(WorldRenderContext c) {
        if ((highlight.isBlank() && pinned.isEmpty()) || mc.level == null) return;
        PoseStack m = WorldCompat.matrices(c);
        MultiBufferSource vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Camera cam = WorldCompat.camera(c);
        Vec3 cp = Compat.cameraPos(cam);
        VertexConsumer lines = vcp.getBuffer(WorldCompat.lines());
        for (ChestDb.Rec r : ChestDb.current()) {
            if (!wanted(r)) continue;
            double dist = Math.sqrt((r.x + 0.5 - cp.x) * (r.x + 0.5 - cp.x) + (r.y + 0.5 - cp.y) * (r.y + 0.5 - cp.y)
                    + (r.z + 0.5 - cp.z) * (r.z + 0.5 - cp.z));
            if (dist > maxDist.get()) continue;
            box(m, lines, r.x, r.y, r.z, cp);
            if (r.two) box(m, lines, r.x2, r.y2, r.z2, cp);
            if (beam.get()) {
                WorldCompat.drawBox(m, lines, new AABB(r.x + 0.4 - cp.x, r.y + 1 - cp.y, r.z + 0.4 - cp.z,
                        r.x + 0.6 - cp.x, r.y + 30 - cp.y, r.z + 0.6 - cp.z), 1f, 0.85f, 0.1f, 0.8f);
            }
            if (label.get()) drawLabel(m, vcp, cam, r, cp, dist);
        }
    }

    private void box(PoseStack m, VertexConsumer lines, int x, int y, int z, Vec3 cp) {
        WorldCompat.drawBox(m, lines, new AABB(x - cp.x, y - cp.y, z - cp.z, x + 1 - cp.x, y + 1 - cp.y, z + 1 - cp.z),
                1f, 0.85f, 0.1f, 1f);
    }

    private void drawLabel(PoseStack m, MultiBufferSource vcp, Camera cam, ChestDb.Rec r, Vec3 cp, double dist) {
        Font tr = mc.font;
        String q = highlight.isBlank() ? "" : highlight;
        String text = ChestDb.summary(r, q, 2);
        if (text.isEmpty()) text = "Контейнер";
        m.pushPose();
        m.translate(r.x + 0.5 - cp.x, r.y + 1.5 - cp.y, r.z + 0.5 - cp.z);
        m.mulPose(new org.joml.Matrix4f().rotation(cam.rotation()));
        float k = (float) Math.max(1.0, dist / 10.0) * 0.025f;
        m.scale(k, -k, k);
        Matrix4f mat = m.last().pose();
        Mc26.drawInBatch(tr, text, -tr.width(text) / 2f, 0, 0xFFFFD83A, false, mat, vcp,
                Font.DisplayMode.SEE_THROUGH, 0x66000000, 0xF000F0);
        String d = (int) dist + " м";
        Mc26.drawInBatch(tr, d, -tr.width(d) / 2f, 10, 0xFFCCCCCC, false, mat, vcp,
                Font.DisplayMode.SEE_THROUGH, 0x66000000, 0xF000F0);
        m.popPose();
    }
}
