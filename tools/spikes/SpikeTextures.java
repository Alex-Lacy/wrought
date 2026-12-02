import io.github.alexlacy.wrought.look.MetalLook;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/**
 * Writes the spike textures into src/main/resources/assets/wrought/textures (run from the repository root):
 *   javac -d /tmp/st src/main/java/io/github/alexlacy/wrought/look/MetalLook.java tools/spikes/SpikeTextures.java
 *   java -cp /tmp/st SpikeTextures
 * The metal sample's layers are greyscale so the game can tint them: shading per finish, three grain
 * densities, and a temper film. The rest are plain placeholder art.
 */
public class SpikeTextures {
    static final String ITEM = "src/main/resources/assets/wrought/textures/item/", BLOCK = "src/main/resources/assets/wrought/textures/block/";

    public static void main(String[] a) throws Exception {
        int[] blade = MetalLook.bladeShape();
        // Finish layers: the composer run on pure white "metal", so only lightness survives.
        for (MetalLook.Finish f : MetalLook.Finish.values()) {
            var spec = new MetalLook.Spec(java.util.Map.of("ag", 1.0), f, 0xFFFFFF, 0, 0, 7L);
            int[] px = MetalLook.compose(blade, spec);
            write(ITEM + "sample_" + f.name().toLowerCase() + ".png", grey(px, f == MetalLook.Finish.QUENCHED ? 1.6 : 1.15));
        }
        // Grain layers: white lines whose alpha is the grain mask, inside the blade only.
        double[] fractions = {0.004, 0.02, 0.1};
        for (int k = 0; k < 3; k++) {
            double[] g = MetalLook.grain(7L, fractions[k]);
            int[] px = new int[256];
            for (int i = 0; i < 256; i++) if ((blade[i] >>> 24) != 0 && g[i] > 0.05) px[i] = ((int) Math.min(255, g[i] * 300)) << 24 | 0xFFFFFF;
            write(ITEM + "sample_grain_" + (k + 1) + ".png", px);
        }
        // Temper film: a translucent white blade, tinted in game by the temper colour.
        int[] film = new int[256];
        for (int i = 0; i < 256; i++) if ((blade[i] >>> 24) != 0) film[i] = 0xB0 << 24 | grey1(blade[i]);
        write(ITEM + "sample_temper.png", film);
        // Antarcticite blade: icy crystal, and a slushy version with drips.
        int[] ice = new int[256], slush = new int[256];
        for (int i = 0; i < 256; i++) {
            if ((blade[i] >>> 24) == 0) continue;
            double l = (blade[i] >> 16 & 255) / 255.0;
            ice[i] = 0xFF000000 | MetalLook.rgb(new MetalLook.Lab(0.80 + 0.18 * l, -0.02, -0.035));
            slush[i] = 0xD0000000 | MetalLook.rgb(new MetalLook.Lab(0.62 + 0.15 * l, -0.015, -0.03));
        }
        for (int x = 3; x < 12; x += 3) for (int y = 0; y < 16; y++) {
            int i = y * 16 + x;
            if ((blade[i] >>> 24) != 0) {
                for (int d = 1; d <= 2 + x % 2 && y + d < 16; d++) slush[(y + d) * 16 + x] = 0xC0000000 | 0x9EC7DD;
                break;
            }
        }
        write(ITEM + "antarcticite_blade.png", ice);
        write(ITEM + "antarcticite_blade_slushy.png", slush);
        // Hihiiro ore: dark deepslate-like ground with scarlet clusters; raw hihiirokane: a scarlet lump.
        int[] ore = new int[256], raw = new int[256];
        java.util.Random r = new java.util.Random(3);
        for (int i = 0; i < 256; i++) {
            int x = i % 16, y = i / 16;
            double n = r.nextDouble();
            ore[i] = 0xFF000000 | MetalLook.rgb(new MetalLook.Lab(0.27 + 0.07 * n, 0.0, -0.005));
            boolean cluster = Math.abs((x * 7 + y * 3) % 11 - 5) < 2 && Math.abs((x * 2 - y * 5) % 9) < 3;
            if (cluster) ore[i] = 0xFF000000 | MetalLook.rgb(new MetalLook.Lab(0.55 + 0.12 * n, 0.17, 0.09));
            double dx = x - 7.5, dy = y - 8;
            if (dx * dx / 30 + dy * dy / 20 < 1) raw[i] = 0xFF000000 | MetalLook.rgb(new MetalLook.Lab(0.5 + 0.15 * (1 - (dx + dy) / 12) + 0.04 * n, 0.17, 0.09));
        }
        write(BLOCK + "hihiiro_ore.png", ore);
        write(ITEM + "raw_hihiirokane.png", raw);
    }

    static int grey1(int argb) {
        int l = argb >> 16 & 255;
        return l << 16 | l << 8 | l;
    }

    /** Greyscale (by the colour's lightness, brightened by gain) keeping alpha. */
    static int[] grey(int[] px, double gain) {
        int[] out = new int[px.length];
        for (int i = 0; i < px.length; i++) {
            if ((px[i] >>> 24) == 0) continue;
            double l = MetalLook.lab(px[i] & 0xFFFFFF).l();
            int v = (int) Math.min(255, Math.round(255 * Math.min(1, l * gain)));
            out[i] = (px[i] & 0xFF000000) | v << 16 | v << 8 | v;
        }
        return out;
    }

    static void write(String path, int[] px) throws Exception {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0, 0, 16, 16, px, 0, 16);
        File f = new File(path);
        f.getParentFile().mkdirs();
        ImageIO.write(img, "png", f);
    }
}
