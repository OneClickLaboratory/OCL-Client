package dev.ocl.client.module.pvp;

import dev.ocl.client.util.Mc26;

import dev.ocl.client.util.Compat;
import dev.ocl.client.util.WorldCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.ocl.client.gui.Theme;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.HudModule;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.NumberSetting;
import dev.ocl.client.util.Alerts;
import dev.ocl.client.util.ExplosionMath;
import dev.ocl.client.util.Gradient;
import dev.ocl.client.util.Hud;
import dev.ocl.client.util.WorldRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import dev.ocl.client.util.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Explosion Predictor: считает, сколько урона вы получите, если рядом сейчас взорвётся TNT, кристалл Края,
 * кровать (в Незере/Крае) или заряженный якорь возрождения (в Верхнем мире/Краю). Учитывает дистанцию,
 * укрытие за блоками, броню, защиту от взрывов, сопротивление и сложность. Показывает «останется X♥» или «СМЕРТЬ».
 */
public class ExplosionPredictorModule extends HudModule {
    private static final class Src {
        String name;
        Vec3 pos, labelPos;
        float power, dmg, remaining;
        double dist;
        int fuse = -1;
    }

    private final BoolSetting tnt = add(new BoolSetting("TNT", true));
    private final BoolSetting crystals = add(new BoolSetting("Кристаллы Края", true));
    private final BoolSetting beds = add(new BoolSetting("Кровати (Незер / Край)", true));
    private final BoolSetting anchors = add(new BoolSetting("Якоря возрождения (Верхний мир / Край)", true));
    private final BoolSetting labels = add(new BoolSetting("Подписи урона в мире", true));
    private final BoolSetting alert = add(new BoolSetting("Предупреждать о смертельном взрыве", true));
    private final BoolSetting sound = add(new BoolSetting("Звук предупреждения", true));
    private final NumberSetting range = add(new NumberSetting("Дистанция расчёта", 12, 4, 16, 1));
    private final NumberSetting rows = add(new NumberSetting("Строк в списке", 5, 1, 8, 1));

    private final List<Src> sources = new ArrayList<>();
    private final List<BlockPos> blockCache = new ArrayList<>();
    private final List<BlockPos> anchorCache = new ArrayList<>();
    private int tickCount;
    private boolean hasTotem;
    private float hpNow;

    public ExplosionPredictorModule() {
        super("Explosion Predictor", "Прогноз урона от взрыва TNT, кристаллов, кроватей и якорей", Category.PVP);
        setEnabled(true);
    }

    @Override public void onDisable() { sources.clear(); }

    @Override
    public void onTick() {
        if (mc.player == null || mc.level == null) { sources.clear(); return; }
        tickCount++;
        if (tickCount % 10 == 0) scanBlocks();
        if (tickCount % 2 != 0) return;

        hasTotem = mc.player.getMainHandItem().is(Items.TOTEM_OF_UNDYING) || mc.player.getOffhandItem().is(Items.TOTEM_OF_UNDYING);
        hpNow = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        double r = range.get();
        List<Src> next = new ArrayList<>();

        for (Entity e : mc.level.entitiesForRendering()) {
            if (e == mc.player) continue;
            if (e.distanceToSqr(mc.player) > r * r) continue;
            if (e instanceof PrimedTnt t && tnt.get()) {
                Src s = make("TNT", new Vec3(t.getX(), t.getY(0.0625), t.getZ()), 4.0f);
                s.labelPos = new Vec3(t.getX(), t.getY() + t.getBbHeight() + 0.9, t.getZ());
                s.fuse = t.getFuse();
                if (s.dist <= s.power * 2) next.add(s);
            } else if (e instanceof EndCrystal c && crystals.get()) {
                Src s = make("Кристалл", new Vec3(c.getX(), c.getY() + 1.0, c.getZ()), 6.0f);
                s.labelPos = new Vec3(c.getX(), c.getY() + c.getBbHeight() + 0.5, c.getZ());
                if (s.dist <= s.power * 2) next.add(s);
            }
        }
        if (beds.get() && !Compat.bedWorks(mc.level)) {
            for (BlockPos bp : blockCache) {
                Src s = make("Кровать", Vec3.atCenterOf(bp), 5.0f);
                s.labelPos = Vec3.atCenterOf(bp).add(0, 0.9, 0);
                if (s.dist <= s.power * 2) next.add(s);
            }
        }
        if (anchors.get() && !Compat.anchorWorks(mc.level)) {
            for (BlockPos bp : anchorCache) {
                Src s = make("Якорь", Vec3.atCenterOf(bp), 5.0f);
                s.labelPos = Vec3.atCenterOf(bp).add(0, 0.9, 0);
                if (s.dist <= s.power * 2) next.add(s);
            }
        }
        next.sort(Comparator.comparingDouble((Src s) -> s.dmg).reversed());
        if (next.size() > 12) next = new ArrayList<>(next.subList(0, 12));
        sources.clear();
        sources.addAll(next);

        if (alert.get() && !hasTotem) {
            for (Src s : sources) {
                boolean imminent = s.fuse < 0 || s.fuse <= 40;
                if (s.remaining <= 0 && imminent) {
                    Alerts.raise("explosion_lethal", "СМЕРТЕЛЬНЫЙ ВЗРЫВ: " + s.name, 0xFFFF4040, sound.get(), 1500);
                    break;
                }
            }
        }
    }

    private Src make(String name, Vec3 pos, float power) {
        Src s = new Src();
        s.name = name;
        s.pos = pos;
        s.power = power;
        s.dist = Math.sqrt(mc.player.distanceToSqr(pos));
        s.dmg = ExplosionMath.damage(mc.player, pos, power);
        s.remaining = hpNow - s.dmg;
        return s;
    }

    private void scanBlocks() {
        blockCache.clear();
        anchorCache.clear();
        if (mc.level == null || mc.player == null) return;
        boolean needBeds = beds.get() && !Compat.bedWorks(mc.level);
        boolean needAnchors = anchors.get() && !Compat.anchorWorks(mc.level);
        if (!needBeds && !needAnchors) return;
        int r = (int) Math.ceil(range.get());
        BlockPos c = mc.player.blockPosition();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = -r; x <= r; x++) {
            for (int y = -r; y <= r; y++) {
                for (int z = -r; z <= r; z++) {
                    m.set(c.getX() + x, c.getY() + y, c.getZ() + z);
                    BlockState st = mc.level.getBlockState(m);
                    if (needBeds && st.getBlock() instanceof BedBlock && st.getValue(BedBlock.PART) == BedPart.HEAD) {
                        blockCache.add(m.immutable());
                    } else if (needAnchors && st.is(Blocks.RESPAWN_ANCHOR) && st.getValue(RespawnAnchorBlock.CHARGE) > 0) {
                        anchorCache.add(m.immutable());
                    }
                }
            }
        }
    }

    private static int colorFor(Src s, float hp) {
        if (s.remaining <= 0) return 0xFFFF4040;
        float used = hp <= 0 ? 1f : s.dmg / hp;
        return 0xFF000000 | Gradient.durability(1f - Math.min(1f, used));
    }

    private static String dmgText(Src s) {
        return String.format(Locale.ROOT, "-%.1f\u2665", s.dmg / 2f);
    }

    @Override
    public int[] hudBounds() {
        int n = Math.max(1, Math.min(sources.size(), rows.getInt()));
        return new int[]{Hud.sw() / 2 - 80, Hud.sh() / 2 + 100, 160, 6 + n * 11 + 11};
    }

    @Override
    public void render(GuiGraphicsExtractor ctx) {
        if (sources.isEmpty() || mc.player == null) return;
        int n = Math.min(sources.size(), rows.getInt());
        int[] b = hudBounds();
        int w = b[2];
        Hud.panel(ctx, b[0], b[1], w, b[3]);
        ctx.text(mc.font, "Взрывы рядом" + (hasTotem ? "  (тотем в руке)" : ""), b[0] + 7, b[1] + 3, Theme.ACCENT, true);
        int y = b[1] + 14;
        for (int i = 0; i < n; i++) {
            Src s = sources.get(i);
            int col = colorFor(s, hpNow);
            String left = String.format(Locale.ROOT, "%s %.1fм", s.name, s.dist);
            String right = s.remaining <= 0 ? "СМЕРТЬ" : dmgText(s) + " \u2192 " + String.format(Locale.ROOT, "%.1f\u2665", s.remaining / 2f);
            ctx.text(mc.font, left, b[0] + 7, y, Theme.TEXT, true);
            ctx.text(mc.font, right, b[0] + w - 6 - mc.font.width(right), y, col, true);
            y += 11;
        }
    }

    @Override
    public void renderWorld(WorldRenderContext c) {
        if (!labels.get() || sources.isEmpty() || mc.level == null) return;
        PoseStack m = WorldCompat.matrices(c);
        MultiBufferSource vcp = WorldCompat.consumers(c);
        if (m == null || vcp == null) return;
        Camera cam = WorldCompat.camera(c);
        Vec3 cp = Compat.cameraPos(cam);
        Font tr = mc.font;
        for (Src s : sources) {
            if (s.labelPos == null) continue;
            double dx = s.labelPos.x - cp.x, dy = s.labelPos.y - cp.y, dz = s.labelPos.z - cp.z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            String text = s.remaining <= 0 ? "СМЕРТЬ " + dmgText(s) : dmgText(s);
            if (s.fuse >= 0) text += String.format(Locale.ROOT, "  %.1fс", s.fuse / 20f);
            m.pushPose();
            m.translate(dx, dy, dz);
            m.mulPose(new org.joml.Matrix4f().rotation(cam.rotation()));
            float k = (float) (Math.max(1.0, dist / 8.0) * 0.025);
            m.scale(k, -k, k);
            Matrix4f mat = m.last().pose();
            Mc26.drawInBatch(tr, text, -tr.width(text) / 2f, 0, colorFor(s, hpNow), true, mat, vcp,
                    Font.DisplayMode.SEE_THROUGH, 0x50000000, 0xF000F0);
            m.popPose();
        }
    }
}
