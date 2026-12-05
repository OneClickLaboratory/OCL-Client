package dev.ocl.client.module.misc;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;

import dev.ocl.client.gui.ChestSearchScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.setting.NumberSetting;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.AbstractChestBlock;
import net.minecraft.block.BarrelBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.DispenserBlock;
import net.minecraft.block.EnderChestBlock;
import net.minecraft.block.HopperBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.block.enums.ChestType;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexRendering;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.screen.Generic3x3ContainerScreenHandler;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.HopperScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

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
    private ScreenHandler boundHandler;
    private BlockPos boundPos;
    private int ticks, cleanTick;

    public ChestSearchModule() {
        super("Поиск по сундукам", "Запоминает содержимое контейнеров и подсвечивает нужные", Category.UTIL);
        INSTANCE = this;
        setEnabled(true);
        add(new ButtonSetting("Открыть поиск", () -> mc.setScreen(new ChestSearchScreen())));
        add(new ButtonSetting("Сбросить подсветку", () -> { highlight = ""; pinned.clear(); }));
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world.isClient() && hand == Hand.MAIN_HAND && isEnabled()) {
                usePos = hit.getBlockPos();
                useTime = System.currentTimeMillis();
            }
            return ActionResult.PASS;
        });
    }

    private static boolean isContainerBlock(Block b) {
        return b instanceof AbstractChestBlock || b instanceof BarrelBlock || b instanceof ShulkerBoxBlock
                || b instanceof HopperBlock || b instanceof DispenserBlock;
    }

    private static boolean tracked(ScreenHandler h) {
        return h instanceof GenericContainerScreenHandler || h instanceof ShulkerBoxScreenHandler
                || h instanceof Generic3x3ContainerScreenHandler || h instanceof HopperScreenHandler;
    }

    @Override
    public void onTick() {
        if (mc.player == null || mc.world == null) return;
        long win = mc.getWindow().getHandle();
        if (openKey.consumePress(win, mc.currentScreen == null)) mc.setScreen(new ChestSearchScreen());

        ScreenHandler h = mc.player.currentScreenHandler;
        boolean open = h != null && h != mc.player.playerScreenHandler && tracked(h);
        if (open) {
            if (h != boundHandler) {
                boundHandler = h;
                ticks = 0;
                boundPos = null;
                if (usePos != null && System.currentTimeMillis() - useTime < 3000
                        && usePos.getSquaredDistance(Compat.pos(mc.player)) < 64) {
                    Block b = mc.world.getBlockState(usePos).getBlock();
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
            if (!mc.world.getChunkManager().isChunkLoaded(r.x >> 4, r.z >> 4)) continue;
            if (mc.world.getBlockState(new BlockPos(r.x, r.y, r.z)).isAir()) ChestDb.remove(r);
        }
    }

    private void addStack(Map<String, Integer> items, ItemStack s) {
        if (s.isEmpty()) return;
        items.merge(Registries.ITEM.getId(s.getItem()).toString(), s.getCount(), Integer::sum);
        ContainerComponent c = s.get(DataComponentTypes.CONTAINER);
        if (c != null) for (ItemStack in : c.iterateNonEmpty()) {
            items.merge(Registries.ITEM.getId(in.getItem()).toString(), in.getCount() * s.getCount(), Integer::sum);
        }
    }

    private void snapshot(ScreenHandler h) {
        int n = h.slots.size() - 36;
        if (n <= 0) return;
        ChestDb.Rec r = new ChestDb.Rec();
        r.dim = dev.ocl.client.waypoint.WaypointManager.dimId();
        r.x = boundPos.getX();
        r.y = boundPos.getY();
        r.z = boundPos.getZ();
        r.time = System.currentTimeMillis();
        r.items = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) addStack(r.items, h.getSlot(i).getStack());
        BlockState st = mc.world.getBlockState(boundPos);
        if (st.getBlock() instanceof ChestBlock && st.get(ChestBlock.CHEST_TYPE) != ChestType.SINGLE) {
            Direction d = ChestBlock.getFacing(st);
            BlockPos o = boundPos.offset(d);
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
        if ((highlight.isBlank() && pinned.isEmpty()) || mc.world == null) return;
        MatrixStack m = WorldCompat.matrices(c);
        VertexConsumerProvider vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Camera cam = WorldCompat.camera(c);
        Vec3d cp = Compat.cameraPos(cam);
        VertexConsumer lines = vcp.getBuffer(WorldCompat.lines());
        for (ChestDb.Rec r : ChestDb.current()) {
            if (!wanted(r)) continue;
            double dist = Math.sqrt((r.x + 0.5 - cp.x) * (r.x + 0.5 - cp.x) + (r.y + 0.5 - cp.y) * (r.y + 0.5 - cp.y)
                    + (r.z + 0.5 - cp.z) * (r.z + 0.5 - cp.z));
            if (dist > maxDist.get()) continue;
            box(m, lines, r.x, r.y, r.z, cp);
            if (r.two) box(m, lines, r.x2, r.y2, r.z2, cp);
            if (beam.get()) {
                WorldCompat.drawBox(m, lines, new Box(r.x + 0.4 - cp.x, r.y + 1 - cp.y, r.z + 0.4 - cp.z,
                        r.x + 0.6 - cp.x, r.y + 30 - cp.y, r.z + 0.6 - cp.z), 1f, 0.85f, 0.1f, 0.8f);
            }
            if (label.get()) drawLabel(m, vcp, cam, r, cp, dist);
        }
    }

    private void box(MatrixStack m, VertexConsumer lines, int x, int y, int z, Vec3d cp) {
        WorldCompat.drawBox(m, lines, new Box(x - cp.x, y - cp.y, z - cp.z, x + 1 - cp.x, y + 1 - cp.y, z + 1 - cp.z),
                1f, 0.85f, 0.1f, 1f);
    }

    private void drawLabel(MatrixStack m, VertexConsumerProvider vcp, Camera cam, ChestDb.Rec r, Vec3d cp, double dist) {
        TextRenderer tr = mc.textRenderer;
        String q = highlight.isBlank() ? "" : highlight;
        String text = ChestDb.summary(r, q, 2);
        if (text.isEmpty()) text = "Контейнер";
        m.push();
        m.translate(r.x + 0.5 - cp.x, r.y + 1.5 - cp.y, r.z + 0.5 - cp.z);
        m.multiply(cam.getRotation());
        float k = (float) Math.max(1.0, dist / 10.0) * 0.025f;
        m.scale(k, -k, k);
        Matrix4f mat = m.peek().getPositionMatrix();
        tr.draw(text, -tr.getWidth(text) / 2f, 0, 0xFFFFD83A, false, mat, vcp,
                TextRenderer.TextLayerType.SEE_THROUGH, 0x66000000, 0xF000F0);
        String d = (int) dist + " м";
        tr.draw(d, -tr.getWidth(d) / 2f, 10, 0xFFCCCCCC, false, mat, vcp,
                TextRenderer.TextLayerType.SEE_THROUGH, 0x66000000, 0xF000F0);
        m.pop();
    }
}
