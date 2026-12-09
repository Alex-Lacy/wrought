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
 * then the shaft, top to bottom: the 2 rows the player loads, a gap, and the 4 lower rows, shown read-only.
 * Middle: the hearth, a temperature gauge beside the bowl drawn to scale (bed, bands at their heights, the bloom's
 * seat, the tap holes), and the bloom below them. Right: the outputs, and the fuel bed with its fill button.
 */
public class BloomeryScreen extends AbstractContainerScreen<BloomeryMenu> {
    private static final int TEXT = 0xFF404040, BLOCKED = 0xFFA02A1E, HEAT = 0xFFE0762A, HEAT_TOP = 0xFFF4B060, GHOST = 0xFF767676,
            WELL = 0xFF1E1A18, TICKS = 0xFFE0E0E0, CLAY = 0xFF373737, ARROW = 0xFF8B8B8B, EMBER = 0xFF6A2010;
    private static final int METAL = 0xFFF2D27A, METAL_TOP = 0xFFFFF0C0, SLAG = 0xFFA4481E, SLAG_TOP = 0xFFC8703C, MATTE = 0xFF5E4A36,
            MATTE_TOP = 0xFF846A50, BLOOM = 0xFF4A4038, BLOOM_TOP = 0xFF746A60, FROZEN = 0xFF6E6A66, FROZEN_TOP = 0xFF8E8A86, BED = 0xFF2A2420;
    private static final int SHAFT_BOTTOM = LOWER_Y + (BloomeryBlockEntity.LAYERS - EDITABLE) * 18 - 2;
    /** The hearth: gauge and molten bar side by side, the bloom under them. */
    private static final int HEARTH_Y = SHAFT_Y, HEARTH_H = 92, GAUGE_W = 12, BLOOM_Y = HEARTH_Y + HEARTH_H + 3;
    private static final int GAUGE_MAX_C = 1500;
    /** Tooltips wrap at this width. */
    private static final int TOOLTIP_W = 180;
    private static final String[] GHOST_PIECE = {
            "", "", "", "   ###", "  #####   ###", "  #####  #####", "   ###   #####", "          ###", "     ###", "    #####",
            "    #####", "     ###", "", "", "", ""};
    private static final String[] GHOST_CHARCOAL = {
            "", "", "", "      ##", "    ######", "   ########", "  ##########", "  ###########", "  ###########", "   ##########",
            "    ########", "     #####", "", "", "", ""};
    private Button fill;
    private final List<Button> taps = new ArrayList<>();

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
        taps.clear();
        for (int i = 0; i < holes.size(); i++) {
            int id = TAP + i;
            double cm = holes.get(i);
            int y = HEARTH_Y + HEARTH_H - (int) Math.round(HEARTH_H * cm / BloomeryBlockEntity.FURNACE.depthCm()) - 4;
            taps.add(addRenderableWidget(Button.builder(Component.literal("•"), b -> {
                var mc = Minecraft.getInstance();
                if (mc.gameMode != null) mc.gameMode.handleInventoryButtonClick(menu.containerId, id);
            }).bounds(leftPos + BAR_X + BAR_W + 2, topPos + Math.max(HEARTH_Y, Math.min(HEARTH_Y + HEARTH_H - 8, y)), 8, 8)
                    .build()));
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
        // each tap hole says what it would let out now
        BloomeryBlockEntity be = bloomery();
        var holes = BloomeryBlockEntity.FURNACE.holesCm();
        for (int i = 0; i < taps.size(); i++) {
            double cm = holes.get(i);
            Component t = Component.translatable("container.wrought.bloomery.tap", String.format(Locale.ROOT, "%.0f", cm));
            var out = be == null ? List.<BloomeryBlockEntity.TapOut>of() : be.hearthView.tapPreview(cm);
            if (out.isEmpty()) t = t.copy().append("\n").append(Component.translatable("container.wrought.bloomery.tap.nothing"));
            for (var o : out)
                t = t.copy().append("\n").append(o.frozen() ? Component.translatable("container.wrought.bloomery.tap.frozen", kindName(o.kind()))
                        : Component.translatable("container.wrought.bloomery.tap.line", kindName(o.kind()), kg(o.grams() / 1000)));
            taps.get(i).setTooltip(Tooltip.create(t));
        }
    }

    static Component kindName(String kind) {
        return Component.translatable("container.wrought.bloomery." + kind);
    }

    private ItemStack at(int slot) {
        return menu.getSlot(slot).getItem();
    }

    private boolean layerEmpty(int l) {
        for (int i = 0; i < BloomeryBlockEntity.PER_LAYER; i++) if (!at(l * BloomeryBlockEntity.PER_LAYER + i).isEmpty()) return false;
        return true;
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

    /** A height in the bowl (cm above the floor) as a y offset in the hearth panel, to scale (placeholder; Visual owns the look). */
    private int cmY(double cm, double depth) {
        return HEARTH_H - (int) Math.round(HEARTH_H * Math.max(0, Math.min(depth, cm)) / depth);
    }

    /** The bowl to scale, floor to rim: the charcoal bed, every band at its real height (frozen ones greyed), the bloom's seat and the tap holes. */
    private void molten(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x - 1, y - 1, x + BAR_W + 1, y + HEARTH_H + 1, CLAY);
        g.fill(x, y, x + BAR_W, y + HEARTH_H, WELL);
        BloomeryBlockEntity be = bloomery();
        if (be == null) return;
        var v = be.hearthView;
        double depth = v.depthCm();
        if (v.bedTopCm() > 0) g.fill(x, y + cmY(v.bedTopCm(), depth), x + 2, y + HEARTH_H, BED);
        for (var m : v.bands()) {
            int top = cmY(m.topCm(), depth), bottom = Math.max(top + 1, cmY(m.bottomCm(), depth));
            int[] c = m.frozen() ? new int[] {FROZEN, FROZEN_TOP} : switch (m.kind()) {
                case "slag" -> new int[] {SLAG, SLAG_TOP};
                case "matte" -> new int[] {MATTE, MATTE_TOP};
                default -> new int[] {METAL, METAL_TOP};
            };
            g.fill(x + 2, y + top, x + BAR_W, y + bottom, c[0]);
            g.fill(x + 2, y + top, x + BAR_W, y + top + 1, c[1]);
        }
        if (!v.bloom().isEmpty()) {
            int by = cmY(v.bloomBaseCm(), depth);
            g.fill(x + 3, y + by - 3, x + BAR_W - 1, y + by, BLOOM);
        }
        for (double h : BloomeryBlockEntity.FURNACE.holesCm()) {
            int hy = cmY(h, depth);
            g.fill(x + BAR_W - 2, y + hy, x + BAR_W, y + hy + 1, TICKS);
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
        // a layer's strip segment: its temperature
        for (int l = 0; l < BloomeryBlockEntity.LAYERS; l++) {
            int ry = BloomeryMenu.rowY(l);
            if (y >= ry - 1 && y < ry + 17 && x >= STRIP_X - 1 && x < STRIP_X + 5) return List.of(layerLine(l));
        }
        // a piece: its own tooltip and what it has become
        if (hoveredSlot != null && hoveredSlot.hasItem() && hoveredSlot.index < BloomeryBlockEntity.LAYER_SLOTS
                && hoveredSlot.index % BloomeryBlockEntity.PER_LAYER != 2) {
            var v = BloomeryBlockEntity.view(hoveredSlot.getItem());
            if (v != null) {
                List<Component> out = new ArrayList<>(getTooltipFromContainerItem(hoveredSlot.getItem()));
                out.add(Component.translatable("container.wrought.bloomery.piece_line", kg(v.kgNow()), String.format(Locale.ROOT, "%.0f", 100 * v.reduced())));
                return out;
            }
        }
        BloomeryBlockEntity be = bloomery();
        if (y >= HEARTH_Y && y < HEARTH_Y + HEARTH_H && x >= GAUGE_X - 1 && x < GAUGE_X + GAUGE_W + 1) {
            List<Component> out = new ArrayList<>();
            out.add(Component.translatable("container.wrought.bloomery.hearth_temp", degrees(menu.temperature())));
            if (be != null) out.add(Component.translatable("container.wrought.bloomery.bed", String.format(Locale.ROOT, "%.1f", be.hearthView.bedKg())));
            return out;
        }
        if (be == null) return null;
        var v = be.hearthView;
        if (y >= HEARTH_Y && y < HEARTH_Y + HEARTH_H && x >= BAR_X - 1 && x < BAR_X + BAR_W + 1) {
            for (var m : v.bands()) {
                int top = cmY(m.topCm(), v.depthCm()), bottom = Math.max(top + 1, cmY(m.bottomCm(), v.depthCm()));
                if (y - HEARTH_Y < top || y - HEARTH_Y >= bottom) continue;
                List<Component> out = new ArrayList<>();
                out.add(Component.translatable((m.frozen() ? "container.wrought.bloomery.frozen." : "container.wrought.bloomery.molten.") + m.kind()));
                out.add(Component.translatable("container.wrought.bloomery.molten.line", kg(m.totalGrams() / 1000), degrees(menu.temperature())));
                out.add(Component.translatable("container.wrought.bloomery.molten.surface", String.format(Locale.ROOT, "%.1f", m.topCm())));
                composition(out, m.grams());
                return out;
            }
            return List.of(Component.translatable(v.liquids().isEmpty() ? "container.wrought.bloomery.molten.none" : "container.wrought.bloomery.molten.room"));
        }
        if (y >= BLOOM_Y && y < BLOOM_Y + 24 && x >= GAUGE_X - 1 && x < BAR_X + BAR_W + 1) {
            double g = sum(be.bloomGrams());
            if (g < 1) return List.of(Component.translatable("container.wrought.bloomery.bloom.none"));
            List<Component> out = new ArrayList<>();
            out.add(Component.translatable("container.wrought.bloomery.bloom", kg(g / 1000)));
            composition(out, be.bloomGrams());
            out.add(Component.translatable("container.wrought.bloomery.bloom.slag", String.format(Locale.ROOT, "%.1f", be.bloomSlagPct())));
            if (!Double.isNaN(v.bloomMeltsC())) out.add(Component.translatable("container.wrought.bloomery.bloom.melts", degrees(v.bloomMeltsC())));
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
