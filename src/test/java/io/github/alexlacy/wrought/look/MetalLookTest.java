package io.github.alexlacy.wrought.look;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class MetalLookTest {
    @Test
    void labRoundTrips() {
        for (int rgb : new int[] {0x000000, 0xFFFFFF, 0xC8754A, 0x3A50A8, 0xA9ADB1}) {
            assertEquals(rgb, MetalLook.rgb(MetalLook.lab(rgb)), Integer.toHexString(rgb));
        }
    }

    @Test
    void copperTintsIronStrongly() {
        // 10% copper in iron should already lean visibly warm (a and b both up), as tint strength intends.
        var iron = MetalLook.lab(MetalLook.alloyColour(Map.of("fe", 1.0)));
        var mix = MetalLook.lab(MetalLook.alloyColour(Map.of("fe", 0.9, "cu", 0.1)));
        var copper = MetalLook.lab(MetalLook.ELEMENT.get("cu"));
        double share = (mix.a() - iron.a()) / (copper.a() - iron.a());
        assertTrue(share > 0.2 && share < 0.4, "10% copper should give about a quarter of copper's tint, got " + share);
    }

    @Test
    void temperRunsStrawToBlue() {
        assertEquals(-1, MetalLook.temperColour(150));
        var straw = MetalLook.lab(MetalLook.temperColour(225));
        var blue = MetalLook.lab(MetalLook.temperColour(295));
        assertTrue(straw.b() > 0.05, "straw is yellow");
        assertTrue(blue.b() < -0.05, "blue is blue");
    }

    @Test
    void grainGrowsWithAdditive() {
        assertEquals(0, sum(MetalLook.grain(1, 0.0005)));
        double few = sum(MetalLook.grain(1, 0.005)), many = sum(MetalLook.grain(1, 0.05));
        assertTrue(many > few, "more additive, busier pattern: " + few + " vs " + many);
        assertArrayEquals(MetalLook.grain(42, 0.02), MetalLook.grain(42, 0.02), "same seed, same pattern");
    }

    private static double sum(double[] d) {
        double s = 0;
        for (double v : d) s += v;
        return s;
    }

    /** Writes build/look-preview.png: rows are alloys, columns are processes and additive amounts. */
    @Test
    void writePreview() throws Exception {
        List<Map.Entry<String, Map<String, Double>>> alloys = List.of(
                Map.entry("wrought iron", Map.of("fe", 0.997, "c", 0.001, "p", 0.002)),
                Map.entry("high-carbon steel", Map.of("fe", 0.99, "c", 0.01)),
                Map.entry("copper", Map.of("cu", 1.0)),
                Map.entry("tin bronze", Map.of("cu", 0.88, "sn", 0.12)),
                Map.entry("gold", Map.of("au", 1.0)),
                Map.entry("tumbaga", Map.of("au", 0.3, "cu", 0.7)),
                Map.entry("Fe-Au-Cu thirds", Map.of("fe", 1 / 3.0, "au", 1 / 3.0, "cu", 1 / 3.0)),
                Map.entry("hihiirokane", Map.of("hihiirokane", 1.0)));
        record Col(MetalLook.Finish f, int temper, double add) {}
        List<Col> cols = List.of(new Col(MetalLook.Finish.CAST, 0, 0), new Col(MetalLook.Finish.FORGED, 0, 0),
                new Col(MetalLook.Finish.QUENCHED, 0, 0), new Col(MetalLook.Finish.FORGED, 225, 0),
                new Col(MetalLook.Finish.FORGED, 275, 0), new Col(MetalLook.Finish.FORGED, 295, 0),
                new Col(MetalLook.Finish.FORGED, 0, 0.004), new Col(MetalLook.Finish.FORGED, 0, 0.03),
                new Col(MetalLook.Finish.FORGED, 0, 0.1));
        int scale = 6, cell = MetalLook.SIZE * scale + 4;
        BufferedImage img = new BufferedImage(cols.size() * 2 * cell, alloys.size() * cell, BufferedImage.TYPE_INT_ARGB);
        for (int r = 0; r < alloys.size(); r++) {
            for (int c = 0; c < cols.size(); c++) {
                Col col = cols.get(c);
                var spec = new MetalLook.Spec(alloys.get(r).getValue(), col.f(), 0xF2F2F2, col.add(), col.temper(), 1234L + r);
                int[][] shapes = {MetalLook.bladeShape(), MetalLook.pickShape()};
                for (int k = 0; k < 2; k++) {
                    int[] px = MetalLook.compose(shapes[k], spec);
                    int ox = (c * 2 + k) * cell + 2, oy = r * cell + 2;
                    for (int i = 0; i < px.length; i++) {
                        for (int dy = 0; dy < scale; dy++) for (int dx = 0; dx < scale; dx++)
                            img.setRGB(ox + (i % 16) * scale + dx, oy + (i / 16) * scale + dy, px[i] == 0 ? 0xFF202124 : px[i]);
                    }
                }
            }
        }
        File out = new File("build/look-preview.png");
        out.getParentFile().mkdirs();
        ImageIO.write(img, "png", out);
        assertTrue(out.length() > 0);
    }
}
