import io.github.alexlacy.wrought.look.MetalLook;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * Writes the forged tools' and tool parts' sprites, item models and item definitions (run from the repository root):
 *   javac -d /tmp/tt src/main/java/io/github/alexlacy/wrought/look/MetalLook.java tools/textures/ToolTextures.java
 *   java -cp /tmp/tt ToolTextures
 *
 * Every metal part is drawn as greyscale layers the game tints from the item's custom_model_data, the same scheme as
 * the metal sample: a shading layer per finish (cast, forged, quenched), three grain overlays for additives, and a
 * temper film. A tool adds a greyscale wooden handle under its head, tinted by the handle's wood.
 *
 * Shapes are drawn on the diagonal like vanilla tools, in two coordinates: s = x + y (across the handle; 15 is the
 * middle diagonal) and t = x - y (along the handle, -15 at the bottom left to 15 at the top right).
 */
public class ToolTextures {
    static final String TEX = "src/main/resources/assets/wrought/textures/item/";
    static final String MODELS = "src/main/resources/assets/wrought/models/item/";
    static final String ITEMS = "src/main/resources/assets/wrought/items/";
    static final String[] FINISHES = {"cast", "forged", "quenched"};
    static final double[] GRAIN = {0.004, 0.02, 0.1};

    interface Shape { boolean in(int s, int t); }

    /** A tool: its head (metal) shape in the tool, the same head on its own as a part, and its handle (wood). */
    record Tool(String name, String part, Shape head, int partDs, int partDt, Shape handle) {}

    static final List<Tool> TOOLS = List.of(
            new Tool("pickaxe", "pickaxe_head", ToolTextures::pick, 0, -8, (s, t) -> (s == 14 || s == 15) && t >= -13 && t <= 7),
            new Tool("axe", "axe_head", ToolTextures::axe, 4, -8, (s, t) -> (s == 14 || s == 15) && t >= -13 && t <= 9),
            new Tool("shovel", "shovel_head", ToolTextures::shovel, 0, -10, (s, t) -> (s == 14 || s == 15) && t >= -13 && t <= 8),
            new Tool("hoe", "hoe_head", ToolTextures::hoe, 4, -8, (s, t) -> (s == 14 || s == 15) && t >= -13 && t <= 9),
            new Tool("sword", "sword_blade", ToolTextures::sword, 0, 0, (s, t) -> (s == 14 || s == 15) && t >= -11 && t <= -7));

    // ----- head shapes, in place on the tool -----

    static boolean pick(int s, int t) {
        double d = s - 15;
        if (Math.abs(d) > 9) return false;
        double c = 8 - 0.06 * d * d, w = 4.2 - 0.3 * Math.abs(d);
        return w > 0.6 && t >= c - w / 2 && t <= c + w / 2;
    }

    static boolean axe(int s, int t) {
        if (s < 5 || s > 17) return false;
        double hw = 2.2 + 0.4 * Math.max(0, 11 - s);
        if (s <= 6) hw -= 1.2 * (7 - s);
        return Math.abs(t - 7.5) <= hw;
    }

    static boolean shovel(int s, int t) {
        if (t < 6 || t > 15) return false;
        if (t <= 7) return Math.abs(s - 15) <= 1; // the socket
        double hw = t <= 12 ? 3.6 : 3.6 * Math.sqrt(Math.max(0, (15.5 - t) / 3.5));
        return Math.abs(s - 15) <= hw;
    }

    static boolean hoe(int s, int t) {
        if (s > 16 || s < 5) return false;
        double droop = s < 10 ? (10 - s) * 0.5 : 0;
        return t >= 8 - droop && t <= 10.5 - droop * 0.7;
    }

    static boolean sword(int s, int t) {
        int d = Math.abs(s - 15);
        if (t >= -4 && t <= 15) return t >= 13 ? d <= 0 || (t == 13 && d <= 1) : d <= 1; // blade and tip
        if (t == -6 || t == -5) return d <= 4;                                              // guard
        if (t >= -11 && t <= -7) return d == 0;                                             // tang, under the grip
        if (t >= -14 && t <= -12) return d <= 1;                                            // pommel
        return false;
    }

    // ----- rasterising and shading -----

    static boolean[] mask(Shape sh, int ds, int dt) {
        boolean[] m = new boolean[256];
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) m[y * 16 + x] = sh.in(x + y - ds, x - y - dt);
        return m;
    }

    static boolean at(boolean[] m, int x, int y) {
        return x >= 0 && y >= 0 && x < 16 && y < 16 && m[y * 16 + x];
    }

    /** Pixel-art bevel: light from the top left, dark edge on the bottom right. Greyscale ARGB (red = lightness). */
    static int[] shade(boolean[] m, double mid, boolean wood) {
        int[] px = new int[256];
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
            if (!m[y * 16 + x]) continue;
            boolean tl = !at(m, x - 1, y) || !at(m, x, y - 1), br = !at(m, x + 1, y) || !at(m, x, y + 1);
            double l = tl && br ? mid + 0.08 : tl ? Math.min(1, mid + 0.27) : br ? mid - 0.25 : mid;
            if (wood && (x - y) % 3 == 0) l *= 0.86; // grain rings along the handle
            px[y * 16 + x] = 0xFF000000 | (int) Math.round(Math.max(0, Math.min(1, l)) * 255) << 16;
        }
        return px;
    }

    static int[] grey(int[] px, double gain) {
        int[] out = new int[256];
        for (int i = 0; i < 256; i++) {
            if ((px[i] >>> 24) == 0) continue;
            int v = (int) Math.min(255, Math.round(255 * Math.min(1, MetalLook.lab(px[i] & 0xFFFFFF).l() * gain)));
            out[i] = (px[i] & 0xFF000000) | v << 16 | v << 8 | v;
        }
        return out;
    }

    static int[] greyFromRed(int[] px) {
        int[] out = new int[256];
        for (int i = 0; i < 256; i++) {
            if ((px[i] >>> 24) == 0) continue;
            int v = px[i] >> 16 & 255;
            out[i] = (px[i] & 0xFF000000) | v << 16 | v << 8 | v;
        }
        return out;
    }

    /** The metal layers for one shape: finish shading, three grain overlays and the temper film. */
    static void metalLayers(String name, boolean[] m) throws Exception {
        int[] shape = shade(m, 0.62, false);
        for (MetalLook.Finish f : MetalLook.Finish.values()) {
            var spec = new MetalLook.Spec(Map.of("ag", 1.0), f, 0xFFFFFF, 0, 0, 7L);
            write(TEX + "part/" + name + "_" + f.name().toLowerCase() + ".png", grey(MetalLook.compose(shape, spec), f == MetalLook.Finish.QUENCHED ? 1.6 : 1.15));
        }
        for (int k = 0; k < 3; k++) {
            double[] g = MetalLook.grain(7L, GRAIN[k]);
            int[] px = new int[256];
            for (int i = 0; i < 256; i++) if (m[i] && g[i] > 0.05) px[i] = ((int) Math.min(255, g[i] * 300)) << 24 | 0xFFFFFF;
            write(TEX + "part/" + name + "_grain_" + (k + 1) + ".png", px);
        }
        int[] film = new int[256];
        for (int i = 0; i < 256; i++) if (m[i]) { int l = shape[i] >> 16 & 255; film[i] = 0xB0 << 24 | l << 16 | l << 8 | l; }
        write(TEX + "part/" + name + "_temper.png", film);
    }

    // ----- models -----

    static String tint(int index, int def) {
        return "{\"type\": \"minecraft:custom_model_data\", \"index\": " + index + ", \"default\": " + def + "}";
    }

    static final int METAL_DEFAULT = 0xA9ADB1, ADDITIVE_DEFAULT = 0xF2F2F2, TEMPER_DEFAULT = 0xFFFFFF, WOOD_DEFAULT = 0xB8945F;

    /** One leaf: the model with these layers and the tints that colour them, in layer order. */
    static String leaf(String item, String part, String handle, String finish, int grain, boolean tempered) throws Exception {
        String model = item + "_" + finish + "_g" + grain + (tempered ? "_t" : "_n");
        List<String> layers = new ArrayList<>(), tints = new ArrayList<>();
        if (handle != null) { layers.add("wrought:item/handle/" + handle); tints.add(tint(3, WOOD_DEFAULT)); }
        layers.add("wrought:item/part/" + part + "_" + finish); tints.add(tint(0, METAL_DEFAULT));
        if (grain > 0) { layers.add("wrought:item/part/" + part + "_grain_" + grain); tints.add(tint(1, ADDITIVE_DEFAULT)); }
        if (tempered) { layers.add("wrought:item/part/" + part + "_temper"); tints.add(tint(2, TEMPER_DEFAULT)); }
        StringBuilder tex = new StringBuilder();
        for (int i = 0; i < layers.size(); i++) tex.append(i == 0 ? "" : ",\n").append("    \"layer").append(i).append("\": \"").append(layers.get(i)).append('"');
        Files.writeString(new File(MODELS + model + ".json").toPath(),
                "{\n  \"parent\": \"minecraft:item/handheld\",\n  \"textures\": {\n" + tex + "\n  }\n}\n");
        return "{\"type\": \"minecraft:model\", \"model\": \"wrought:item/" + model + "\", \"tints\": [" + String.join(", ", tints) + "]}";
    }

    /**
     * The item definition: custom_model_data float 1 picks the finish, float 0 the grain level, flag 0 the temper film
     * (thresholds as for the metal sample).
     */
    static void itemDefinition(String item, String part, String handle) throws Exception {
        List<String> finishes = new ArrayList<>();
        for (int f = 0; f < 3; f++) {
            List<String> g = new ArrayList<>();
            double[] th = {0.01, 0.4, 0.75};
            for (int k = 1; k <= 3; k++) g.add("{\"threshold\": " + th[k - 1] + ", \"model\": " + cond(leaf(item, part, handle, FINISHES[f], k, true), leaf(item, part, handle, FINISHES[f], k, false)) + "}");
            String byGrain = "{\"type\": \"minecraft:range_dispatch\", \"property\": \"minecraft:custom_model_data\", \"index\": 0, \"entries\": [" + String.join(", ", g)
                    + "], \"fallback\": " + cond(leaf(item, part, handle, FINISHES[f], 0, true), leaf(item, part, handle, FINISHES[f], 0, false)) + "}";
            finishes.add(byGrain);
        }
        String json = "{\"model\": {\"type\": \"minecraft:range_dispatch\", \"property\": \"minecraft:custom_model_data\", \"index\": 1, \"entries\": ["
                + "{\"threshold\": 0.5, \"model\": " + finishes.get(1) + "}, {\"threshold\": 1.5, \"model\": " + finishes.get(2) + "}], \"fallback\": " + finishes.get(0) + "}}\n";
        Files.writeString(new File(ITEMS + item + ".json").toPath(), json);
    }

    static String cond(String onTrue, String onFalse) {
        return "{\"type\": \"minecraft:condition\", \"property\": \"minecraft:custom_model_data\", \"index\": 0, \"on_true\": " + onTrue + ", \"on_false\": " + onFalse + "}";
    }

    // ----- preview -----

    /** What the game draws: each greyscale layer multiplied by its tint, alpha-blended in order. */
    static int[] tinted(List<int[]> layers, List<Integer> tints) {
        int[] out = new int[256];
        for (int k = 0; k < layers.size(); k++) {
            int[] l = layers.get(k);
            int t = tints.get(k);
            for (int i = 0; i < 256; i++) {
                int a = l[i] >>> 24;
                if (a == 0) continue;
                double al = a / 255.0;
                int r = (l[i] >> 16 & 255) * (t >> 16 & 255) / 255, g = (l[i] >> 8 & 255) * (t >> 8 & 255) / 255, b = (l[i] & 255) * (t & 255) / 255;
                int o = out[i];
                int or = o >> 16 & 255, og = o >> 8 & 255, ob = o & 255, oa = o >>> 24;
                int nr = (int) (r * al + or * (1 - al)), ng = (int) (g * al + og * (1 - al)), nb = (int) (b * al + ob * (1 - al));
                out[i] = Math.max(a, oa) << 24 | nr << 16 | ng << 8 | nb;
            }
        }
        return out;
    }

    static int[] read(String path) throws Exception {
        BufferedImage img = ImageIO.read(new File(path));
        int[] px = new int[256];
        img.getRGB(0, 0, 16, 16, px, 0, 16);
        return px;
    }

    static void write(String path, int[] px) throws Exception {
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0, 0, 16, 16, px, 0, 16);
        File f = new File(path);
        f.getParentFile().mkdirs();
        ImageIO.write(img, "png", f);
    }

    public static void main(String[] a) throws Exception {
        new File(MODELS).mkdirs();
        for (Tool t : TOOLS) {
            metalLayers(t.name, mask(t.head, 0, 0));
            metalLayers(t.part, mask(t.head, t.partDs, t.partDt));
            write(TEX + "handle/" + t.name + ".png", greyFromRed(shade(mask(t.handle, 0, 0), 0.72, true)));
            itemDefinition("forged_" + t.name, t.name, t.name);
            itemDefinition(t.part, t.part, null);
        }
        if (a.length > 0) preview(a[0]);
    }

    /** A preview sheet (scaled 4x): rows of metals, each with the five tools and five parts. */
    static void preview(String out) throws Exception {
        record M(String name, Map<String, Double> comp, String finish, int grain, int temperC, int wood) {}
        List<M> metals = List.of(
                new M("copper", Map.of("cu", 1.0), "cast", 0, 0, 0xB8945F),
                new M("arsenical copper", Map.of("cu", 0.97, "as", 0.03), "forged", 0, 0, 0xD7CB8D),
                new M("tumbaga", Map.of("au", 0.3, "cu", 0.7), "cast", 0, 0, 0xA5704A),
                new M("wrought iron", Map.of("fe", 0.997, "c", 0.001, "p", 0.002), "forged", 1, 0, 0x7A5A34),
                new M("steel, straw", Map.of("fe", 0.992, "c", 0.008), "forged", 0, 230, 0x4F3220),
                new M("steel, blue", Map.of("fe", 0.994, "c", 0.006), "forged", 0, 295, 0xE8B4B8),
                new M("steel, as quenched", Map.of("fe", 0.992, "c", 0.008), "quenched", 0, 0, 0xB8945F),
                new M("wootz", Map.of("fe", 0.985, "c", 0.015), "forged", 3, 0, 0x3E2A1A),
                new M("hihiirokane", Map.of("hihiirokane", 1.0), "forged", 0, 0, 0x5C8B8A));
        int scale = 4, cell = 18 * scale;
        BufferedImage sheet = new BufferedImage(cell * 10, cell * metals.size(), BufferedImage.TYPE_INT_ARGB);
        var gfx = sheet.createGraphics();
        gfx.setColor(new java.awt.Color(0x8B8B8B));
        gfx.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
        for (int r = 0; r < metals.size(); r++) {
            M m = metals.get(r);
            int metal = MetalLook.alloyColour(m.comp), temper = MetalLook.temperColour(m.temperC);
            for (int c = 0; c < 10; c++) {
                Tool t = TOOLS.get(c % 5);
                boolean part = c >= 5;
                String base = part ? t.part : t.name;
                List<int[]> layers = new ArrayList<>();
                List<Integer> tints = new ArrayList<>();
                if (!part) { layers.add(read(TEX + "handle/" + t.name + ".png")); tints.add(m.wood); }
                layers.add(read(TEX + "part/" + base + "_" + m.finish + ".png")); tints.add(metal);
                if (m.grain > 0) { layers.add(read(TEX + "part/" + base + "_grain_" + m.grain + ".png")); tints.add(0xF2F2F2); }
                if (temper >= 0 && !m.finish.equals("quenched")) { layers.add(read(TEX + "part/" + base + "_temper.png")); tints.add(temper); }
                int[] px = tinted(layers, tints);
                for (int i = 0; i < 256; i++) {
                    if ((px[i] >>> 24) == 0) continue;
                    gfx.setColor(new java.awt.Color(px[i], true));
                    gfx.fillRect(c * cell + scale + (i % 16) * scale, r * cell + scale + (i / 16) * scale, scale, scale);
                }
            }
        }
        ImageIO.write(sheet, "png", new File(out));
    }
}
