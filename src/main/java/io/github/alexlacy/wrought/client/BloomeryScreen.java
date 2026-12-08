package io.github.alexlacy.wrought.client;

import static io.github.alexlacy.wrought.smelt.BloomeryMenu.*;

import io.github.alexlacy.wrought.smelt.BloomeryBlockEntity;
import io.github.alexlacy.wrought.smelt.BloomeryMenu;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * The bloomery's screen, a placeholder per docs/placeholder-style.md. Left: the shaft, 6 layers top to bottom (2 pieces
 * and a charcoal each), and the fuel slot. Middle: the hearth temperature gauge. Right: the outputs. The status line is
 * at the top right: "Cold", "Preheating: 850 °C" or "Smelting: 1,240 °C".
 */
public class BloomeryScreen extends AbstractContainerScreen<BloomeryMenu> {
    private static final int TEXT = 0xFF404040, BLOCKED = 0xFFA02A1E, HEAT = 0xFFE0762A, HEAT_TOP = 0xFFF4B060, GHOST = 0xFF767676,
            WELL = 0xFF1E1A18, TICKS = 0xFFE0E0E0, CLAY = 0xFF373737, ARROW = 0xFF8B8B8B;
    /** Gauge: a clay frame from ambient to 1,500 °C. */
    private static final int GAUGE_X = FUEL_X + 1, GAUGE_Y = FUEL_Y + 26, GAUGE_W = 14, GAUGE_H = SHAFT_Y + 6 * 18 - 2 - (FUEL_Y + 26);
    private static final int GAUGE_MAX_C = 1500;
    private static final String[] GHOST_PIECE = {
            "", "", "", "   ###", "  #####   ###", "  #####  #####", "   ###   #####", "          ###", "     ###", "    #####",
            "    #####", "     ###", "", "", "", ""};
    private static final String[] GHOST_CHARCOAL = {
            "", "", "", "      ##", "    ######", "   ########", "  ##########", "  ###########", "  ###########", "   ##########",
            "    ########", "     #####", "", "", "", ""};

    public BloomeryScreen(BloomeryMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, INVENTORY_Y + 82);
        inventoryLabelY = INVENTORY_Y - 10;
    }

    static String degrees(int c) {
        return String.format(Locale.ROOT, "%,d", c);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int xm, int ym) {
        g.text(font, title, titleLabelX, titleLabelY, TEXT, false);
        BloomeryBlockEntity.Status st = menu.status();
        Component status = switch (st) {
            case COLD -> Component.translatable("container.wrought.bloomery.cold");
            case PREHEATING -> Component.translatable("container.wrought.bloomery.preheating", degrees(menu.temperature()));
            case SMELTING -> Component.translatable("container.wrought.bloomery.smelting", degrees(menu.temperature()));
        };
        int sx = imageWidth - 8 - font.width(status);
        if (st != BloomeryBlockEntity.Status.COLD) g.fill(sx - 7, titleLabelY + 1, sx - 2, titleLabelY + 6, HEAT);
        g.text(font, status, sx, titleLabelY, TEXT, false);
        g.text(font, Component.translatable("container.wrought.bloomery.shaft"), SHAFT_X, SHAFT_Y - 11, TEXT, false);
        g.text(font, Component.translatable("container.wrought.bloomery.fuel"), FUEL_X, FUEL_Y - 11, TEXT, false);
        g.text(font, Component.translatable("container.wrought.bloomery.metal"), OUT_X, METAL_Y - 11, TEXT, false);
        g.text(font, Component.translatable("container.wrought.bloomery.slag"), OUT_X, SLAG_Y - 11, TEXT, false);
        g.text(font, Component.translatable("container.wrought.bloomery.matte"), OUT_X, MATTE_Y - 11, TEXT, false);
        // Air from the bellows (no air is what stops a hot smelt, so it is in the blocked colour) and the charge mix.
        int speed = menu.bellowsSpeed();
        Component air = speed > 0 ? Component.translatable("container.wrought.bloomery.air", speed) : Component.translatable("container.wrought.bloomery.no_air");
        g.text(font, air, OUT_X, MATTE_Y + 22, speed > 0 ? TEXT : BLOCKED, false);
        g.text(font, Component.translatable("container.wrought.bloomery.mix", String.format(Locale.ROOT, "%.2f", menu.ratio())), OUT_X, MATTE_Y + 32, TEXT, false);
        g.text(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, TEXT, false);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractBackground(g, mouseX, mouseY, a);
        int x0 = leftPos, y0 = topPos;
        g.fill(x0, y0, x0 + imageWidth, y0 + imageHeight, 0xFF000000);
        g.fill(x0 + 1, y0 + 1, x0 + imageWidth - 1, y0 + imageHeight - 1, 0xFFFFFFFF);
        g.fill(x0 + 3, y0 + 3, x0 + imageWidth - 1, y0 + imageHeight - 1, 0xFF555555);
        g.fill(x0 + 3, y0 + 3, x0 + imageWidth - 3, y0 + imageHeight - 3, 0xFFC6C6C6);
        // the shaft's clay walls around the layer column, open at the top
        int wl = x0 + SHAFT_X - 3, wr = x0 + CHARCOAL_X + 19, wb = y0 + SHAFT_Y + BloomeryBlockEntity.LAYERS * 18 + 1;
        g.fill(wl, y0 + SHAFT_Y - 1, wl + 1, wb, CLAY);
        g.fill(wr - 1, y0 + SHAFT_Y - 1, wr, wb, CLAY);
        g.fill(wl, wb - 1, wr, wb, CLAY);
        // flow: shaft bottom into the hearth gauge, hearth out to the outputs
        int ay = y0 + SHAFT_Y + (BloomeryBlockEntity.LAYERS - 1) * 18 + 8;
        g.fill(wr + 1, ay, x0 + GAUGE_X - 4, ay + 2, ARROW);
        for (int i = 0; i < 3; i++) g.fill(x0 + GAUGE_X - 4 + i, ay - 2 + i, x0 + GAUGE_X - 3 + i, ay + 4 - i, ARROW);
        int gx1 = x0 + GAUGE_X + GAUGE_W;
        int[] outs = {METAL_Y, SLAG_Y, MATTE_Y};
        for (int oy : outs) {
            int y = y0 + oy + 7;
            g.fill(gx1 + 2, y, x0 + OUT_X - 5, y + 2, ARROW);
            for (int i = 0; i < 3; i++) g.fill(x0 + OUT_X - 5 + i, y - 2 + i, x0 + OUT_X - 4 + i, y + 4 - i, ARROW);
        }
        g.fill(gx1 + 1, y0 + METAL_Y + 7, gx1 + 3, y0 + MATTE_Y + 9, ARROW);
        gauge(g, x0 + GAUGE_X, y0 + GAUGE_Y);
        for (Slot s : menu.slots) {
            slot(g, x0 + s.x, y0 + s.y);
            if (s.index < BloomeryBlockEntity.LAYER_SLOTS && !s.hasItem())
                ghost(g, x0 + s.x, y0 + s.y, s.index % BloomeryBlockEntity.PER_LAYER == 2 ? GHOST_CHARCOAL : GHOST_PIECE);
            if (s.index == BloomeryBlockEntity.FUEL && !s.hasItem()) ghost(g, x0 + s.x, y0 + s.y, GHOST_CHARCOAL);
        }
    }

    /** Hearth temperature: a clay-framed well filling from the bottom, ticks at 900 (too cold below) and every 300 °C. */
    private void gauge(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x - 1, y - 1, x + GAUGE_W + 1, y + GAUGE_H + 1, CLAY);
        g.fill(x, y, x + GAUGE_W, y + GAUGE_H, WELL);
        int t = Math.max(0, Math.min(GAUGE_MAX_C, menu.temperature()));
        int h = Math.round(GAUGE_H * t / (float) GAUGE_MAX_C);
        if (h > 0) {
            g.fill(x, y + GAUGE_H - h, x + GAUGE_W, y + GAUGE_H, HEAT);
            g.fill(x, y + GAUGE_H - h, x + GAUGE_W, y + GAUGE_H - h + 1, HEAT_TOP);
        }
        for (int c = 300; c < GAUGE_MAX_C; c += 300) {
            int ty = y + GAUGE_H - Math.round(GAUGE_H * c / (float) GAUGE_MAX_C);
            g.fill(x, ty, x + 3, ty + 1, TICKS);
        }
        int cold = y + GAUGE_H - Math.round(GAUGE_H * 900 / (float) GAUGE_MAX_C);
        g.fill(x, cold, x + GAUGE_W, cold + 1, BLOCKED);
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
