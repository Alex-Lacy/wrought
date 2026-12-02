package io.github.alexlacy.wrought.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.alexlacy.wrought.forge.CrucibleBlockEntity;
import io.github.alexlacy.wrought.forge.Heat;
import io.github.alexlacy.wrought.forge.MeltBlockEntity;
import io.github.alexlacy.wrought.forge.Metal;
import io.github.alexlacy.wrought.forge.SmelterMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * The smelter's screen: a cutaway of the shaft (fire, metal, unmelted charge and slag, to scale), gauges for heat, fuel
 * and the lining, and beside them the same things in words. It is drawn from plain rectangles, so it needs no texture.
 */
public class SmelterScreen extends AbstractContainerScreen<SmelterMenu> {
    public static final int WIDTH = 252, HEIGHT = 176;
    private static final int TEXT = 0xFF404040, WARN = 0xFFA02A1E, FAINT = 0xFF707070;
    /** The cutaway and the three gauges: left edge, and the top and height they share. */
    private static final int SHAFT_X = 10, SHAFT_W = 38, HEAT_X = 54, FUEL_X = 68, LINING_X = 82, GAUGE_W = 8, TOP = 20, TALL = 120;
    private static final int WORDS_X = 98;
    /** The top of the heat gauge (C). */
    private static final int HOTTEST = 1700;

    public SmelterScreen(SmelterMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, WIDTH, HEIGHT);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int xm, int ym) {
        graphics.text(font, title, titleLabelX, titleLabelY, TEXT, false);
    }

    private static void frame(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, 0xFF373737);
        g.fill(x, y, x + w, y + h, 0xFF1E1A18);
    }

    /** A gauge filled from the bottom to {@code share} of its height. */
    private static void gauge(GuiGraphicsExtractor g, int x, int y, double share, int colour) {
        frame(g, x, y, GAUGE_W, TALL);
        int filled = (int) Math.round(TALL * Math.max(0, Math.min(1, share)));
        if (filled > 0) g.fill(x, y + TALL - filled, x + GAUGE_W, y + TALL, colour);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractBackground(g, mouseX, mouseY, a);
        int x0 = (width - imageWidth) / 2, y0 = (height - imageHeight) / 2;
        // the panel, in the vanilla manner: a dark edge, a light and a dark bevel, and grey inside
        g.fill(x0, y0, x0 + imageWidth, y0 + imageHeight, 0xFF000000);
        g.fill(x0 + 1, y0 + 1, x0 + imageWidth - 1, y0 + imageHeight - 1, 0xFFFFFFFF);
        g.fill(x0 + 3, y0 + 3, x0 + imageWidth - 1, y0 + imageHeight - 1, 0xFF555555);
        g.fill(x0 + 3, y0 + 3, x0 + imageWidth - 3, y0 + imageHeight - 3, 0xFFC6C6C6);

        int temperature = menu.get(SmelterMenu.TEMPERATURE), capacity = Math.max(1, menu.get(SmelterMenu.CAPACITY));
        boolean lit = menu.flag(SmelterMenu.LIT);
        var state = MeltBlockEntity.PoolState.values()[Math.max(0, Math.min(3, menu.get(SmelterMenu.STATE)))];

        // the shaft, cut open: brick walls, the fire at the bottom, then metal, what hasn't melted, and the slag floating on top
        int sx = x0 + SHAFT_X, sy = y0 + TOP;
        g.fill(sx - 4, sy - 1, sx + SHAFT_W + 4, sy + TALL + 5, 0xFF373737);
        // buff fire brick, the colour of the block itself, in courses
        g.fill(sx - 3, sy, sx + SHAFT_W + 3, sy + TALL + 4, 0xFFCBB68A);
        for (int row = 0; row * 4 < TALL + 4; row++) g.fill(sx - 3, sy + row * 4 + 3, sx + SHAFT_W + 3, Math.min(sy + TALL + 4, sy + row * 4 + 4), 0xFF8E8064);
        for (int row = 0; row * 8 < TALL + 4; row++) g.fill(sx - 3, sy + row * 8, sx - 2, Math.min(sy + TALL + 4, sy + row * 8 + 3), 0xFF8E8064);
        g.fill(sx, sy, sx + SHAFT_W, sy + TALL, 0xFF1E1A18);
        int floor = sy + TALL;
        if (lit) {
            int glow = Heat.glow(Math.max(temperature, 700));
            g.fill(sx, floor - 3, sx + SHAFT_W, floor, 0xFF000000 | (glow < 0 ? 0xC22A0E : glow));
            floor -= 3;
        }
        int room = floor - sy;
        int pool = menu.get(SmelterMenu.POOL), solid = Math.max(0, menu.get(SmelterMenu.METAL) - pool), slag = menu.get(SmelterMenu.SLAG);
        int poolTall = pool <= 0 ? 0 : Math.max(2, room * pool / capacity), solidTall = solid <= 0 ? 0 : Math.max(2, room * solid / capacity);
        int slagTall = slag <= 0 ? 0 : Math.max(2, Math.min(room / 4, room * slag / capacity));
        int level = floor;
        if (poolTall > 0) {
            int colour = state == MeltBlockEntity.PoolState.FROZEN ? menu.colour() : Heat.tint(menu.colour(), temperature);
            g.fill(sx, level - poolTall, sx + SHAFT_W, level, 0xFF000000 | colour);
            level -= poolTall;
        }
        if (solidTall > 0) { // lumps, not a level surface
            for (int y = level - solidTall; y < level; y += 4)
                for (int x = sx + ((y - level) / 4 % 2 == 0 ? 1 : 4); x + 5 <= sx + SHAFT_W; x += 7) g.fill(x, y, x + 5, Math.min(level, y + 3), 0xFF8C8C92);
            level -= solidTall;
        }
        if (slagTall > 0) g.fill(sx, Math.max(sy, level - slagTall), sx + SHAFT_W, level, 0xFF5A4A3C);

        // heat, with the marks where the metal starts to melt and where it is all molten
        int glow = Heat.glow(temperature);
        gauge(g, x0 + HEAT_X, sy, temperature / (double) HOTTEST, 0xFF000000 | (glow < 0 ? 0x6E6E6E : glow));
        for (int which : new int[]{SmelterMenu.SOLIDUS, SmelterMenu.LIQUIDUS}) {
            int at = menu.get(which);
            if (at <= 0 || at > HOTTEST) continue;
            int y = sy + TALL - (int) Math.round(TALL * at / (double) HOTTEST);
            g.fill(x0 + HEAT_X - 2, y, x0 + HEAT_X + GAUGE_W + 2, y + 1, which == SmelterMenu.SOLIDUS ? 0xFFE8E8E8 : 0xFFFFD25A);
        }
        gauge(g, x0 + FUEL_X, sy, menu.get(SmelterMenu.FUEL) / 10.0 / Math.max(1, menu.get(SmelterMenu.FUEL_MAX)), lit ? 0xFFF27A1A : 0xFF3A3A3A);
        double sound = 1 - menu.get(SmelterMenu.WEAR) / 1000.0;
        gauge(g, x0 + LINING_X, sy, sound, sound > 0.7 ? 0xFF6FA35C : sound > 0.3 ? 0xFFD2A93C : 0xFFB5382A);

        int y = y0 + TOP - 2;
        for (Line line : lines()) { // a long line runs on to the next: the panel is narrow
            for (var part : font.split(Component.literal(line.text), imageWidth - WORDS_X - 8)) {
                g.text(font, part, x0 + WORDS_X, y, line.colour, false);
                y += 10;
            }
        }

        if (mouseY >= sy && mouseY < sy + TALL + 4) {
            String tip = null;
            if (mouseX >= sx - 3 && mouseX < sx + SHAFT_W + 3) tip = "The shaft: fire, metal, unmelted charge, then slag";
            else if (mouseX >= x0 + HEAT_X - 2 && mouseX < x0 + HEAT_X + GAUGE_W + 2) tip = "Heat. White mark: starts to melt. Yellow mark: fully molten";
            else if (mouseX >= x0 + FUEL_X - 2 && mouseX < x0 + FUEL_X + GAUGE_W + 2) tip = "Fuel bed: charcoal or coal from the top. It only burns. Iron resting in it takes up carbon";
            else if (mouseX >= x0 + LINING_X - 2 && mouseX < x0 + LINING_X + GAUGE_W + 2) tip = "Lining. Patch it with clay";
            if (tip != null) g.setTooltipForNextFrame(font, Component.literal(tip), mouseX, mouseY);
        }
    }

    private record Line(String text, int colour) {}

    private static String percent(double share) {
        double pct = 100 * share;
        return pct >= 9.95 ? String.format(Locale.ROOT, "%.0f%%", pct) : pct >= 1.995 ? String.format(Locale.ROOT, "%.1f%%", pct) : String.format(Locale.ROOT, "%.2f%%", pct);
    }

    /** The same things in words, most important first. */
    private List<Line> lines() {
        List<Line> out = new ArrayList<>();
        int temperature = menu.get(SmelterMenu.TEMPERATURE), blast = menu.get(SmelterMenu.BLAST), fuel = menu.get(SmelterMenu.FUEL);
        boolean lit = menu.flag(SmelterMenu.LIT);
        out.add(new Line(temperature + " C, " + Heat.describe(temperature), TEXT));
        out.add(new Line("Fire: " + (lit ? (blast > 60 ? "roaring" : blast > 15 ? "blown up" : "at idle heat") : fuel > 0 ? "not lit" : "out of fuel"), TEXT));
        int minutes = menu.get(SmelterMenu.MINUTES);
        out.add(new Line(String.format(Locale.ROOT, "Fuel: %.1f of %d charcoal", fuel / 10.0, menu.get(SmelterMenu.FUEL_MAX))
                + (minutes >= 0 ? String.format(Locale.ROOT, ", %.0f min", minutes / 10.0) : ""), TEXT));
        int metal = menu.get(SmelterMenu.METAL);
        out.add(new Line("Charge: " + (metal == 0 ? "none" : CrucibleBlockEntity.ingots(metal)) + " of " + menu.get(SmelterMenu.CAPACITY) / 9 + " ingots", TEXT));
        Map<String, Double> pool = menu.pool();
        if (menu.get(SmelterMenu.POOL) > 0 && !pool.isEmpty()) {
            var state = MeltBlockEntity.PoolState.values()[Math.max(0, Math.min(3, menu.get(SmelterMenu.STATE)))];
            String name = Metal.cast(pool, 0).shortName();
            out.add(new Line(switch (state) {
                case MOLTEN -> "Molten " + name;
                case MUSHY -> "Mushy " + name + ", molten at " + menu.get(SmelterMenu.LIQUIDUS) + " C";
                default -> "Solid " + name + ", melts from " + menu.get(SmelterMenu.SOLIDUS) + " C";
            }, TEXT));
            int shown = 0;
            for (var e : pool.entrySet()) {
                if (shown++ == 5) break;
                out.add(new Line("  " + percent(e.getValue()) + " " + Metal.elementName(e.getKey()), FAINT));
            }
            if (pool.getOrDefault("fe", 0.0) > 0.5) out.add(new Line("Iron takes carbon from the fuel", FAINT)); // why charcoal shows up in the metal

        }
        int pieces = menu.get(SmelterMenu.PIECES), slag = menu.get(SmelterMenu.SLAG), wear = menu.get(SmelterMenu.WEAR);
        int meltsAt = menu.get(SmelterMenu.MELTS_AT);
        if (pieces > 0) out.add(new Line(meltsAt > temperature ? String.format(Locale.ROOT, "Not melting: needs about %,d C", meltsAt)
                : pieces + (pieces == 1 ? " piece" : " pieces") + " not melted yet", TEXT));
        if (slag > 0) out.add(new Line("Slag: " + slag + ", tap it off first", TEXT));
        if (menu.flag(SmelterMenu.OVERHEATED)) out.add(new Line("Too hot: metal burns into slag", WARN));
        if (wear >= 1000) out.add(new Line("Lining breached: it leaks", WARN));
        else if (wear > 700) out.add(new Line("Lining cracked, " + wear / 10 + "% gone", WARN));
        else if (wear > 300) out.add(new Line("Lining worn, " + wear / 10 + "% gone", TEXT));
        if (menu.flag(SmelterMenu.FUMES)) out.add(new Line("Fumes have no way out", WARN));
        out.add(new Line("Slag tap " + (menu.flag(SmelterMenu.SLAG_OPEN) ? "open" : "plugged") + ", metal tap " + (menu.flag(SmelterMenu.TAP_OPEN) ? "open" : "plugged"), TEXT));
        out.add(new Line("Sneak-use top or bottom half: taps", FAINT));
        return out;
    }
}
