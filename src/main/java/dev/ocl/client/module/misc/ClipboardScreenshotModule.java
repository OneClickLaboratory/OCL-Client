package dev.ocl.client.module.misc;

import dev.ocl.client.util.Compat;

import dev.ocl.client.module.Category;
import dev.ocl.client.module.Module;
import dev.ocl.client.setting.BoolSetting;
import dev.ocl.client.setting.KeybindSetting;
import dev.ocl.client.util.Toasts;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.ScreenshotRecorder;
import org.lwjgl.glfw.GLFW;

import javax.imageio.ImageIO;
import java.awt.GraphicsEnvironment;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Скриншот одной клавишей прямо в буфер обмена (Ctrl+V в Discord, Telegram и т.д.). */
public class ClipboardScreenshotModule extends Module {
    private final KeybindSetting key = add(new KeybindSetting("Клавиша", GLFW.GLFW_KEY_PRINT_SCREEN));
    private final BoolSetting saveFile = add(new BoolSetting("Ещё сохранять файл", false));

    public ClipboardScreenshotModule() {
        super("Скриншот в буфер", "Скриншот в буфер обмена одной клавишей", Category.UTIL);
        setEnabled(true);
    }

    @Override
    public void onTick() {
        if (mc.player == null) return;
        if (!key.consumePress(mc.getWindow().getHandle(), mc.currentScreen == null)) return;
        boolean save = saveFile.get();
        File dir = new File(mc.runDirectory, "screenshots");
        try {
            Compat.screenshot(mc, img -> {
                Thread th = new Thread(() -> process(img, save, dir), "OCL-Screenshot");
                th.setDaemon(true);
                th.start();
            });
        } catch (Throwable t) {
            Toasts.push("Не удалось сделать скриншот");
        }
    }

    private void process(NativeImage img, boolean save, File dir) {
        Path tmp = null;
        try {
            tmp = Files.createTempFile("ocl-shot", ".png");
            img.writeTo(tmp);
            img.close();
            BufferedImage src = ImageIO.read(tmp.toFile());
            BufferedImage rgb = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
            rgb.getGraphics().drawImage(src, 0, 0, null);
            if (save) {
                dir.mkdirs();
                String name = "ocl_" + DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss").format(LocalDateTime.now()) + ".png";
                ImageIO.write(rgb, "png", new File(dir, name));
            }
            if (GraphicsEnvironment.isHeadless()) {
                mc.execute(() -> Toasts.push("Буфер недоступен (headless)"));
                return;
            }
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new ImageTransfer(rgb), null);
            mc.execute(() -> Toasts.push("Скриншот скопирован в буфер"));
        } catch (Throwable t) {
            t.printStackTrace();
            mc.execute(() -> Toasts.push("Не удалось скопировать скриншот"));
        } finally {
            try { if (tmp != null) Files.deleteIfExists(tmp); } catch (Exception ignored) {}
        }
    }

    private record ImageTransfer(BufferedImage image) implements Transferable {
        @Override public DataFlavor[] getTransferDataFlavors() { return new DataFlavor[]{DataFlavor.imageFlavor}; }
        @Override public boolean isDataFlavorSupported(DataFlavor f) { return DataFlavor.imageFlavor.equals(f); }
        @Override public Object getTransferData(DataFlavor f) throws UnsupportedFlavorException {
            if (!isDataFlavorSupported(f)) throw new UnsupportedFlavorException(f);
            return image;
        }
    }
}
