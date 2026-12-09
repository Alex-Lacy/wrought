package io.github.alexlacy.wrought.client;

import static io.github.alexlacy.wrought.smelt.BloomeryMenu.*;

import io.github.alexlacy.wrought.chem.BloomeryConfig;
import io.github.alexlacy.wrought.smelt.BloomeryBlockEntity;
import io.github.alexlacy.wrought.smelt.BloomeryMenu;
import io.github.alexlacy.wrought.smelt.BloomerySettings;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The bloomery's screen, a placeholder per docs/placeholder-style.md. Left: a strip showing each layer's temperature,
 * then the shaft, top to bottom: the 2 rows the player loads, the mix label, and the 4 lower rows, shown read-only.
 * Middle: the hearth, a temperature gauge beside the molten bar (one band per liquid, lightest on top, height by
 * volume), and the bloom below them. Right: the outputs, and the fuel bed with its fill button.
 */
public class BloomeryScreen extends AbstractContainerScreen<BloomeryMenu> {
    private static final int TEXT = 0xFF404040, BLOCKED = 0xFFA02A1E, HEAT = 0xFFE0762A, HEAT_TOP = 0xFFF4B060, GHOST = 0xFF767676,
            WELL = 0xFF1E1A18, TICKS = 0xFFE0E0E0, CLAY = 0xFF373737, ARROW = 0xFF8B8B8B, EMBER = 0xFF6A2010;
    private static final int METAL = 0xFFF2D27A, METAL_TOP = 0xFFFFF0C0, SLAG = 0xFFA4481E, SLAG_TOP = 0xFFC8703C, MATTE = 0xFF5E4A36,
            MATTE_TOP = 0xFF846A50, BLOOM = 0xFF4A4038, BLOOM_TOP = 0xFF746A60;
    private static final int SHAFT_BOTTOM = LOWER_Y + (BloomeryBlockEntity.LAYERS - EDITABLE) * 18 - 2;
    /** The hearth: gauge and molten bar side by side, the bloom under them. */
    private static final int HEARTH_Y = SHAFT_Y, HEARTH_H = 92, GAUGE_W = 12, BLOOM_Y = HEARTH_Y + HEARTH_H + 3;
    private static final int GAUGE_MAX_C = 1500;
    /** The molten bar holds this volume (cm³) before it starts to squeeze its bands. */
    private static final double BAR_CM3 = 1500;
    /** Tooltips wrap at this width. */
    private static final int TOOLTIP_W = 180;
    private static final String[] GHOST_PIECE = {
            "", "", "", "   ###", "  #####   ###", "  #####  #####", "   ###   #####", "          ###", "     ###", "    #####",
            "    #####", "     ###", "", "", "", ""};
    private static final String[] GHOST_CHARCOAL = {
            "", "", "", "      ##", "    ######", "   ########", "  ##########", "  ###########", "  ###########", "   ##########",
            "    ########", "     #####", "", "", "", ""};
    private Button fill;

    public BloomeryScreen(BloomeryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, INVENTORY_Y + 82);
        inventoryLabelY = INVENTORY_Y - 10;
    }

    static String degrees(double c) {
        return String.format(Locale.ROOT, "%,d", Math.round(c));
    }

    static String kg(double kg) {
        return String.format(Locale.ROOT, "%.2f", kg);
    }

    @Override
    protected void init() {
        super.init();
        fill = addRenderableWidget(Button.builder(Component.literal("▼"), b -> {
            var mc = Minecraft.getInstance();
            if (mc.gameMode != null) mc.gameMode.handleInventoryButtonClick(menu.containerId, FILL);
        }).bounds(leftPos + FILL_X, topPos + FUEL_Y, FILL_W, 16).build());
        // placeholder tap holes beside the molten bar, at their heights up the hearth (lowest first)
        var holes = BloomeryBlockEntity.FURNACE.holesCm();
        for (int i = 0; i < holes.size(); i++) {
            int id = TAP + i;
            double cm = holes.get(i);
            int y = HEARTH_Y + HEARTH_H - (int) Math.round(HEARTH_H * cm / BloomeryBlockEntity.FURNACE.depthCm()) - 4;
            addRenderableWidget(Button.builder(Component.literal("•"), b -> {
                var mc = Minecraft.getInstance();
                if (mc.gameMode != null) mc.gameMode.handleInventoryButtonClick(menu.containerId, id);
            }).bounds(leftPos + BAR_X + BAR_W + 2, topPos + Math.max(HEARTH_Y, Math.min(HEARTH_Y + HEARTH_H - 8, y)), 8, 8)
                    .tooltip(Tooltip.create(Component.translatable("container.wrought.bloomery.tap", String.format(Locale.ROOT, "%.0f", cm)))).build());
        }
        update();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        update();
    }

    /** The fill button works when the fuel slot has charcoal and a layer below the top rows is empty; its tooltip says why not. */
    private void update() {
        if (fill == null) return;
        boolean fuel = menu.getSlot(BloomeryBlockEntity.FUEL).getItem().is(Items.CHARCOAL);
        boolean room = false;
        for (int l = EDITABLE; l < BloomeryBlockEntity.LAYERS; l++) if (layerEmpty(l)) room = true;
        fill.active = fuel && room;
        Component tip = Component.translatable("container.wrought.bloomery.fill");
        if (!room) tip = tip.copy().append("\n").append(Component.translatable("container.wrought.bloomery.fill.full"));
        else if (!fuel) tip = tip.copy().append("\n").append(Component.translatable("container.wrought.bloomery.fill.no_fuel"));
        else tip = tip.copy().append("\n").append(Component.translatable("container.wrought.bloomery.fill.how", BloomerySettings.get().maxCharcoalPerLayer()));
        fill.setTooltip(Tooltip.create(tip));
    }

    private ItemStack at(int slot) {
        return menu.getSlot(slot).getItem();
    }

    private boolean layerEmpty(int l) {
        for (int i = 0; i < BloomeryBlockEntity.PER_LAYER; i++) if (!at(l * BloomeryBlockEntity.PER_LAYER + i).isEmpty()) return false;
        return true;
    }

    /** Charcoal per kg of ore as loaded in the given layers, or NaN with no ore. */
    private double mix(int from, int to) {
        BloomeryConfig c = BloomerySettings.get();
        double coal = 0, ore = 0;
        for (int l = from; l < to; l++) {
            coal += at(BloomeryBlockEntity.charcoal(l)).getCount() * c.charcoalKg();
            for (int i = 0; i < 2; i++) ore += BloomeryBlockEntity.oreKg(at(BloomeryBlockEntity.piece(l, i)), c);
        }
        return ore > 0 ? coal / ore : Double.NaN;
    }

    static Component mixWord(double r) {
        String w = r < 0.6 ? "very_lean" : r < 0.9 ? "lean" : r < 1.2 ? "even" : r < 1.6 ? "rich" : "very_rich";
        return Component.translatable("container.wrought.bloomery.mix." + w);
    }

    static Component mixWordLower(double r) {
        String w = r < 0.6 ? "very_lean" : r < 0.9 ? "lean" : r < 1.2 ? "even" : r < 1.6 ? "rich" : "very_rich";
        return Component.translatable("container.wrought.bloomery.mix_lower." + w);
    }

    private BloomeryBlockEntity bloomery() {
        var level = Minecraft.getInstance().level;
        return level != null && level.getBlockEntity(menu.pos()) instanceof BloomeryBlockEntity be ? be : null;
    }

    private double layerTemp(int l) {
        return BloomeryBlockEntity.layerTemp(menu.temperature(), l, BloomerySettings.get());
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int xm, int ym) {
        g.text(font, title, titleLabelX, titleLabelY, TEXT, false);
        BloomeryBlockEntity.Status st = menu.status();
        Component status = switch (st) {
            case COLD -> Component.translatable("container.wrought.bloomery.cold");
            case PREHEATING -> Component.translatable("container.wrought.bloomery.preheating", degrees(menu.temperature()));
            case SMELTING -> Component.translatable("container.wrought.bloomery.smelting", degrees(menu.temperature()));
            case COOLING -> Component.translatable("container.wrought.bloomery.cooling", degrees(menu.temperature()));
        };
        int sx = imageWidth - 8 - font.width(status);
        if (st != BloomeryBlockEntity.Status.COLD && st != BloomeryBlockEntity.Status.COOLING) g.fill(sx - 7, titleLabelY + 1, sx - 2, titleLabelY + 6, HEAT);
        g.text(font, status, sx, titleLabelY, TEXT, false);
        // Air from the bellows (no air is what stops a hot smelt, so it is in the blocked colour)
        int speed = menu.bellowsSpeed();
        Component air = speed > 0 ? Component.translatable("container.wrought.bloomery.air", speed) : Component.translatable("container.wrought.bloomery.no_air");
        g.text(font, air, imageWidth - 8 - font.width(air), titleLabelY + 11, speed > 0 ? TEXT : BLOCKED, false);
        g.text(font, Component.translatable("container.wrought.bloomery.shaft"), SHAFT_X, SHAFT_Y - 11, TEXT, false);
        g.text(font, Component.translatable("container.wrought.bloomery.hearth"), GAUGE_X, HEARTH_Y - 11, TEXT, false);
        g.text(font, Component.translatable("container.wrought.bloomery.metal"), OUT_X, METAL_Y - 11, TEXT, false);
        g.text(font, Component.translatable("container.wrought.bloomery.slag"), OUT_X, SLAG_Y - 11, TEXT, false);
        Component matte = Component.translatable("container.wrought.bloomery.matte");
        g.text(font, matte, imageWidth - 8 - font.width(matte), MATTE_Y + 19, TEXT, false);
        g.text(font, Component.translatable("container.wrought.bloomery.fuel"), FUEL_X, FUEL_Y - 11, TEXT, false);
        // the mix being loaded, under the top rows
        double m = mix(0, EDITABLE);
        if (!Double.isNaN(m))
            g.text(font, Component.translatable("container.wrought.bloomery.mix_short", mixWord(m), String.format(Locale.ROOT, "%.1f", m)), SHAFT_X, MIX_Y + 1, TEXT, false);
        // the bloom's mass under its lump
        BloomeryBlockEntity be = bloomery();
        double bloomKg = be == null ? 0 : sum(be.bloomGrams()) / 1000;
        if (bloomKg >= 0.001) {
            Component t = Component.translatable("container.wrought.bloomery.kg", String.format(Locale.ROOT, "%.1f", bloomKg));
            g.text(font, t, GAUGE_X + (BAR_X + BAR_W - GAUGE_X - font.width(t)) / 2, BLOOM_Y + 15, TEXT, false);
        }
        g.text(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, TEXT, false);
    }

    private static double sum(Map<String, Double> m) {
        double s = 0;
        for (double v : m.values()) s += v;
        return s;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractBackground(g, mouseX, mouseY, a);
        int x0 = leftPos, y0 = topPos;
        g.fill(x0, y0, x0 + imageWidth, y0 + imageHeight, 0xFF000000);
        g.fill(x0 + 1, y0 + 1, x0 + imageWidth - 1, y0 + imageHeight - 1, 0xFFFFFFFF);
        g.fill(x0 + 3, y0 + 3, x0 + imageWidth - 1, y0 + imageHeight - 1, 0xFF555555);
        g.fill(x0 + 3, y0 + 3, x0 + imageWidth - 3, y0 + imageHeight - 3, 0xFFC6C6C6);
        // the shaft's clay walls around the layer column, open at the top, and a line under the rows the player loads
        int wl = x0 + SHAFT_X - 3, wr = x0 + CHARCOAL_X + 19, wb = y0 + SHAFT_BOTTOM + 3;
        g.fill(wl, y0 + SHAFT_Y - 1, wl + 1, wb, CLAY);
        g.fill(wr - 1, y0 + SHAFT_Y - 1, wr, wb, CLAY);
        g.fill(wl, wb - 1, wr, wb, CLAY);
        strip(g, x0 + STRIP_X, y0);
        // flow: shaft bottom into the hearth, hearth out to the outputs
        int ay = y0 + BloomeryMenu.rowY(BloomeryBlockEntity.LAYERS - 1) + 8;
        arrow(g, wr + 1, x0 + GAUGE_X, ay);
        int hx = x0 + BAR_X + BAR_W + 2;
        for (int oy : new int[] {METAL_Y, SLAG_Y}) arrow(g, hx + 2, x0 + OUT_X - 2, y0 + oy + 7);
        g.fill(hx, y0 + METAL_Y + 7, hx + 2, y0 + SLAG_Y + 9, ARROW);
        g.fill(hx - 2, y0 + METAL_Y + 7, hx, y0 + METAL_Y + 9, ARROW);
        gauge(g, x0 + GAUGE_X, y0 + HEARTH_Y);
        molten(g, x0 + BAR_X, y0 + HEARTH_Y);
        bloom(g, x0 + (GAUGE_X + BAR_X + BAR_W) / 2, y0 + BLOOM_Y + 6);
        for (Slot s : menu.slots) {
            slot(g, x0 + s.x, y0 + s.y);
            if (s.index < EDITABLE * BloomeryBlockEntity.PER_LAYER && !s.hasItem())
                ghost(g, x0 + s.x, y0 + s.y, s.index % BloomeryBlockEntity.PER_LAYER == 2 ? GHOST_CHARCOAL : GHOST_PIECE);
            if (s.index == BloomeryBlockEntity.FUEL && !s.hasItem()) ghost(g, x0 + s.x, y0 + s.y, GHOST_CHARCOAL);
        }
    }

    /** A flow arrow from {@code x1} to its head at {@code x2}. */
    private static void arrow(GuiGraphicsExtractor g, int x1, int x2, int y) {
        g.fill(x1, y, x2 - 3, y + 2, ARROW);
        for (int i = 0; i < 3; i++) g.fill(x2 - 3 + i, y - 2 + i, x2 - 2 + i, y + 4 - i, ARROW);
    }

    /** The colour of something at {@code t} °C: dark below a red heat, through red and orange to a yellow white. */
    static int heatColour(double t) {
        if (t < 450) return WELL;
        double f = Math.min(1, (t - 450) / 1050);
        int[] from = {0x30, 0x10, 0x08}, mid = {0xE0, 0x76, 0x2A}, to = {0xFF, 0xE8, 0xA0};
        int[] out = new int[3];
        for (int i = 0; i < 3; i++)
            out[i] = (int) Math.round(f < 0.6 ? from[i] + (mid[i] - from[i]) * f / 0.6 : mid[i] + (to[i] - mid[i]) * (f - 0.6) / 0.4);
        return 0xFF000000 | out[0] << 16 | out[1] << 8 | out[2];
    }

    /** Each layer's temperature beside its row, in a clay frame. */
    private void strip(GuiGraphicsExtractor g, int x, int y0) {
        g.fill(x - 1, y0 + SHAFT_Y - 1, x + 5, y0 + SHAFT_BOTTOM + 1, CLAY);
        g.fill(x, y0 + SHAFT_Y, x + 4, y0 + SHAFT_BOTTOM, WELL);
        if (menu.temperature() < 450) return;
        for (int l = 0; l < BloomeryBlockEntity.LAYERS; l++) {
            int top = y0 + BloomeryMenu.rowY(l) - (l == EDITABLE ? LOWER_Y - MIX_Y - 1 : 1), bottom = y0 + BloomeryMenu.rowY(l) + 17;
            if (l == 0) top = y0 + SHAFT_Y;
            if (l == BloomeryBlockEntity.LAYERS - 1) bottom = y0 + SHAFT_BOTTOM;
            g.fill(x, top, x + 4, bottom, heatColour(layerTemp(l)));
        }
    }

    /** Hearth temperature: a clay-framed well filling from the bottom, ticks at 900 (too cold below) and every 300 °C. */
    private void gauge(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x - 1, y - 1, x + GAUGE_W + 1, y + HEARTH_H + 1, CLAY);
        g.fill(x, y, x + GAUGE_W, y + HEARTH_H, WELL);
        int t = Math.max(0, Math.min(GAUGE_MAX_C, menu.temperature()));
        int h = Math.round(HEARTH_H * t / (float) GAUGE_MAX_C);
        if (h > 0) {
            g.fill(x, y + HEARTH_H - h, x + GAUGE_W, y + HEARTH_H, HEAT);
            g.fill(x, y + HEARTH_H - h, x + GAUGE_W, y + HEARTH_H - h + 1, HEAT_TOP);
        }
        for (int c = 300; c < GAUGE_MAX_C; c += 300) {
            int ty = y + HEARTH_H - Math.round(HEARTH_H * c / (float) GAUGE_MAX_C);
            g.fill(x, ty, x + 3, ty + 1, TICKS);
        }
        int cold = y + HEARTH_H - Math.round(HEARTH_H * 900 / (float) GAUGE_MAX_C);
        g.fill(x, cold, x + GAUGE_W, cold + 1, BLOCKED);
    }

    /** The molten bar's bands, bottom (heaviest) first: [top y, bottom y] per liquid, in the order of {@link BloomeryBlockEntity#molten}. */
    private int[][] bands(List<BloomeryBlockEntity.Molten> liquids) {
        double vol = 0;
        for (var m : liquids) vol += m.volume();
        double scale = HEARTH_H / Math.max(BAR_CM3, vol);
        int[][] out = new int[liquids.size()][];
        int bottom = HEARTH_H;
        for (int i = liquids.size() - 1; i >= 0; i--) {
            int h = Math.max(1, (int) Math.round(liquids.get(i).volume() * scale));
            int top = Math.max(0, bottom - h);
            out[i] = new int[] {top, bottom};
            bottom = top;
        }
        return out;
    }

    /** The hearth's liquids, a band each, lightest on top, each as tall as its volume. */
    private void molten(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x - 1, y - 1, x + BAR_W + 1, y + HEARTH_H + 1, CLAY);
        g.fill(x, y, x + BAR_W, y + HEARTH_H, WELL);
        BloomeryBlockEntity be = bloomery();
        if (be == null) return;
        List<BloomeryBlockEntity.Molten> liquids = be.molten();
        int[][] b = bands(liquids);
        for (int i = 0; i < liquids.size(); i++) {
            int[] c = switch (liquids.get(i).kind()) {
                case "slag" -> new int[] {SLAG, SLAG_TOP};
                case "matte" -> new int[] {MATTE, MATTE_TOP};
                default -> new int[] {METAL, METAL_TOP};
            };
            if (b[i][1] <= b[i][0]) continue;
            g.fill(x, y + b[i][0], x + BAR_W, y + b[i][1], c[0]);
            g.fill(x, y + b[i][0], x + BAR_W, y + b[i][0] + 1, c[1]);
        }
    }

    /** The bloom: a rough lump, bigger as it grows. */
    private void bloom(GuiGraphicsExtractor g, int cx, int cy) {
        BloomeryBlockEntity be = bloomery();
        double kg = be == null ? 0 : sum(be.bloomGrams()) / 1000;
        if (kg < 0.001) return;
        int r = (int) Math.max(2, Math.min(7, 2 + Math.sqrt(kg) * 2));
        for (int dy = -r; dy <= r; dy++) {
            double w = Math.sqrt(Math.max(0, 1 - (double) (dy * dy) / (r * r))) * (r + 3);
            int bump = (dy & 1) == 0 ? 1 : 0;
            int half = (int) Math.round(w) - bump;
            if (half <= 0) continue;
            g.fill(cx - half, cy + dy, cx + half + bump, cy + dy + 1, dy < -r / 2 ? BLOOM_TOP : BLOOM);
        }
    }

    @Override
    protected void extractTooltip(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        List<Component> lines = hoverLines(mouseX - leftPos, mouseY - topPos);
        if (lines == null || !menu.getCarried().isEmpty()) {
            super.extractTooltip(g, mouseX, mouseY);
            return;
        }
        List<FormattedCharSequence> seq = new ArrayList<>();
        // wrapped to a readable width, so no line runs off the screen
        for (Component c : lines) seq.addAll(font.split(c, TOOLTIP_W));
        g.setTooltipForNextFrame(seq, mouseX, mouseY);
    }

    /** The tooltip for what is under the mouse, or null to show the item's. */
    private List<Component> hoverLines(int x, int y) {
        // a lower layer, or a layer's strip segment
        for (int l = 0; l < BloomeryBlockEntity.LAYERS; l++) {
            int ry = BloomeryMenu.rowY(l);
            if (y < ry - 1 || y >= ry + 17) continue;
            if (x >= STRIP_X - 1 && x < STRIP_X + 5) return List.of(layerLine(l));
            if (l >= EDITABLE && x >= SHAFT_X - 1 && x < CHARCOAL_X + 17) return layerLines(l);
        }
        if (y >= MIX_Y && y < LOWER_Y - 2 && x >= SHAFT_X && x < CHARCOAL_X + 17) {
            double m = mix(0, EDITABLE);
            if (!Double.isNaN(m)) return List.of(Component.translatable("container.wrought.bloomery.mix_tip", mixWord(m), String.format(Locale.ROOT, "%.1f", m)));
        }
        if (y >= HEARTH_Y && y < HEARTH_Y + HEARTH_H && x >= GAUGE_X - 1 && x < GAUGE_X + GAUGE_W + 1)
            return List.of(Component.translatable("container.wrought.bloomery.hearth_temp", degrees(menu.temperature())),
                    Double.isNaN(menu.ratio()) ? Component.translatable("container.wrought.bloomery.zone_mix.none")
                            : Component.translatable("container.wrought.bloomery.zone_mix", mixWordLower(menu.ratio()), String.format(Locale.ROOT, "%.2f", menu.ratio())));
        BloomeryBlockEntity be = bloomery();
        if (be == null) return null;
        if (y >= HEARTH_Y && y < HEARTH_Y + HEARTH_H && x >= BAR_X - 1 && x < BAR_X + BAR_W + 1) {
            List<BloomeryBlockEntity.Molten> liquids = be.molten();
            if (liquids.isEmpty()) return List.of(Component.translatable("container.wrought.bloomery.molten.none"));
            int[][] b = bands(liquids);
            for (int i = 0; i < liquids.size(); i++) {
                if (y - HEARTH_Y < b[i][0] || y - HEARTH_Y >= b[i][1]) continue;
                var m = liquids.get(i);
                List<Component> out = new ArrayList<>();
                out.add(Component.translatable("container.wrought.bloomery.molten." + m.kind()));
                out.add(Component.translatable("container.wrought.bloomery.molten.line", kg(m.totalGrams() / 1000), degrees(menu.temperature())));
                composition(out, m.grams());
                return out;
            }
            return List.of(Component.translatable("container.wrought.bloomery.molten.room"));
        }
        if (y >= BLOOM_Y && y < BLOOM_Y + 24 && x >= GAUGE_X - 1 && x < BAR_X + BAR_W + 1) {
            double g = sum(be.bloomGrams());
            if (g < 1) return List.of(Component.translatable("container.wrought.bloomery.bloom.none"));
            List<Component> out = new ArrayList<>();
            out.add(Component.translatable("container.wrought.bloomery.bloom", kg(g / 1000)));
            composition(out, be.bloomGrams());
            out.add(Component.translatable("container.wrought.bloomery.bloom.slag", String.format(Locale.ROOT, "%.1f", be.bloomSlagPct())));
            return out;
        }
        return null;
    }

    /** Up to 5 components by mass share, largest first. */
    private static void composition(List<Component> out, Map<String, Double> grams) {
        double total = sum(grams);
        if (total <= 0) return;
        List<Map.Entry<String, Double>> es = new ArrayList<>(grams.entrySet());
        es.sort(Collections.reverseOrder(Map.Entry.comparingByValue()));
        for (int i = 0; i < Math.min(5, es.size()); i++) {
            double pct = 100 * es.get(i).getValue() / total;
            if (pct < 0.05) break;
            out.add(Component.translatable("container.wrought.bloomery.share", es.get(i).getKey(), String.format(Locale.ROOT, pct < 1 ? "%.2f" : "%.1f", pct)));
        }
    }

    private Component layerLine(int l) {
        return Component.translatable("container.wrought.bloomery.layer", l + 1, degrees(layerTemp(l)));
    }

    /** A lower layer: its temperature, mix, and what its pieces have become. */
    private List<Component> layerLines(int l) {
        List<Component> out = new ArrayList<>();
        out.add(layerLine(l));
        if (layerEmpty(l)) {
            out.add(Component.translatable("container.wrought.bloomery.layer.empty"));
            return out;
        }
        double m = mix(l, l + 1);
        if (!Double.isNaN(m)) out.add(Component.translatable("container.wrought.bloomery.layer.mix", mixWord(m), String.format(Locale.ROOT, "%.1f", m)));
        out.add(Component.translatable("container.wrought.bloomery.layer.charcoal", at(BloomeryBlockEntity.charcoal(l)).getCount()));
        for (int i = 0; i < 2; i++) {
            ItemStack p = at(BloomeryBlockEntity.piece(l, i));
            if (p.isEmpty()) continue;
            var v = BloomeryBlockEntity.view(p);
            if (v == null) continue;
            out.add(Component.translatable("container.wrought.bloomery.layer.piece", p.getHoverName(), kg(v.kgNow()), kg(v.kgCharged()),
                    Component.translatable(v.dried() ? "container.wrought.bloomery.layer.dried" : "container.wrought.bloomery.layer.wet"),
                    String.format(Locale.ROOT, "%.0f", 100 * v.reduced())));
        }
        return out;
    }

    private static void ghost(GuiGraphicsExtractor g, int x, int y, String[] rows) {
        for (int r = 0; r < rows.length; r++) {
            String row = rows[r];
            for (int c = 0; c < row.length(); c++) {
                if (row.charAt(c) != '#') continue;
                int end = c;
                while (end < row.length() && row.charAt(end) == '#') end++;
                g.fill(x + c, y + r, x + end, y + r + 1, GHOST);
                c = end;
            }
        }
    }

    private static void slot(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x - 1, y - 1, x + 17, y + 17, 0xFF373737);
        g.fill(x, y, x + 17, y + 17, 0xFFFFFFFF);
        g.fill(x, y, x + 16, y + 16, 0xFF8B8B8B);
    }
}
