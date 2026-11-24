package dev.ocl.client.module.render;

import dev.ocl.client.gui.HandEditorScreen;
import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.ButtonSetting;
import dev.ocl.client.setting.NumberSetting;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;

/** Положение и размер рук/предметов от первого лица. Двигается мышью в редакторе. */
public class ViewModelModule extends Module {
    public static ViewModelModule INSTANCE;
    private static boolean pushed;

    public final NumberSetting mainX, mainY, mainZ, mainScale;
    public final NumberSetting offX, offY, offZ, offScale;

    public ViewModelModule() {
        super("Руки (ViewModel)", "Положение и размер рук от первого лица", Category.RENDER);
        INSTANCE = this;
        add(new ButtonSetting("Открыть редактор рук", () -> {
            setEnabled(true);
            mc.setScreen(new HandEditorScreen());
        }));
        add(new ButtonSetting("Сбросить положение", this::reset));
        mainX = add(new NumberSetting("Основная: X", 0, -1, 1, 0.001));
        mainY = add(new NumberSetting("Основная: Y", 0, -1, 1, 0.001));
        mainZ = add(new NumberSetting("Основная: Z", 0, -1, 1, 0.001));
        mainScale = add(new NumberSetting("Основная: размер", 1, 0.2, 2.5, 0.01));
        offX = add(new NumberSetting("Вторая: X", 0, -1, 1, 0.001));
        offY = add(new NumberSetting("Вторая: Y", 0, -1, 1, 0.001));
        offZ = add(new NumberSetting("Вторая: Z", 0, -1, 1, 0.001));
        offScale = add(new NumberSetting("Вторая: размер", 1, 0.2, 2.5, 0.01));
    }

    public void reset() {
        for (NumberSetting n : new NumberSetting[]{mainX, mainY, mainZ, offX, offY, offZ}) n.set(0);
        mainScale.set(1);
        offScale.set(1);
    }

    public void resetHand(Hand hand) {
        boolean m = hand == Hand.MAIN_HAND;
        (m ? mainX : offX).set(0);
        (m ? mainY : offY).set(0);
        (m ? mainZ : offZ).set(0);
        (m ? mainScale : offScale).set(1);
    }

    public void move(Hand hand, double dx, double dy) {
        boolean m = hand == Hand.MAIN_HAND;
        NumberSetting x = m ? mainX : offX, y = m ? mainY : offY;
        x.set(x.get() + dx);
        y.set(y.get() + dy);
    }

    public void scale(Hand hand, double delta) {
        NumberSetting s = hand == Hand.MAIN_HAND ? mainScale : offScale;
        s.set(s.get() + delta);
    }

    // ---- вызывается из миксина ----
    public static void begin(Hand hand, AbstractClientPlayerEntity player, MatrixStack m) {
        pushed = false;
        ViewModelModule v = INSTANCE;
        if (v == null || !v.isEnabled()) return;

        boolean main = hand == Hand.MAIN_HAND;
        double x = (main ? v.mainX : v.offX).get();
        double y = (main ? v.mainY : v.offY).get();
        double z = (main ? v.mainZ : v.offZ).get();
        float s = (float) (main ? v.mainScale : v.offScale).get();

        boolean right = main == (player.getMainArm() == Arm.RIGHT);
        double px = right ? 0.56 : -0.56;

        m.push();
        pushed = true;
        m.translate(x, y, z);
        m.translate(px, -0.52, -0.72);   // масштаб вокруг центра руки, а не угла экрана
        m.scale(s, s, s);
        m.translate(-px, 0.52, 0.72);
    }

    public static void end(MatrixStack m) {
        if (pushed) {
            m.pop();
            pushed = false;
        }
    }
}
