package io.github.alexlacy.wrought.client;

import static io.github.alexlacy.wrought.roast.RoastingKilnMenu.*;

import io.github.alexlacy.wrought.roast.RoastingKilnMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * The roasting kiln's screen, drawn from plain rectangles (placeholder: Visual designs the real look). Six rows of
 * slots like a double chest, with the heat status in small text at the top. Follows docs/placeholder-style.md, except
 * that 54 slots push the player inventory below the usual (8, 84).
 */
public class RoastingKilnScreen extends AbstractContainerScreen<RoastingKilnMenu> {
    private static final int TEXT = 0xFF404040, BLOCKED = 0xFFA02A1E, HEAT = 0xFFE0762A, GHOST = 0xFF767676, HEAT_FILL = 0xFFB8825A;
    /** Ghost of a sorted piece (a handful of small pieces), shown in each empty slot. */
    private static final String[] GHOST_PIECES = {
            "", "", "", "   ###", "  #####   ###", "  #####  #####", "   ###   #####", "          ###", "     ###", "    #####",
            "    #####", "     ###", "", "", "", ""};

    public RoastingKilnScreen(RoastingKilnMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, INVENTORY_Y + 82);
        inventoryLabelY = INVENTORY_Y - 10;
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int xm, int ym) {
        g.text(font, title, titleLabelX, titleLabelY, TEXT, false);
        Component status = menu.heated()
                ? Component.translatable("container.wrought.roasting_kiln.cooking", menu.temperature())
                : Component.translatable("container.wrought.roasting_kiln.no_heat");
        // Cold is what stops the kiln, so "No heat" is in the blocked colour; lit shows a small ember before the text.
        int sx = imageWidth - 8 - font.width(status);
        if (menu.heated()) g.fill(sx - 7, titleLabelY + 1, sx - 2, titleLabelY + 6, HEAT);
        g.text(font, status, sx, titleLabelY, menu.heated() ? TEXT : BLOCKED, false);
        g.text(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, TEXT, false);
    }

    private static void ghost(GuiGraphicsExtractor g, int x, int y) {
        for (int r = 0; r < GHOST_PIECES.length; r++) {
            String row = GHOST_PIECES[r];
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

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractBackground(g, mouseX, mouseY, a);
        int x0 = leftPos, y0 = topPos;
        g.fill(x0, y0, x0 + imageWidth, y0 + imageHeight, 0xFF000000);
        g.fill(x0 + 1, y0 + 1, x0 + imageWidth - 1, y0 + imageHeight - 1, 0xFFFFFFFF);
        g.fill(x0 + 3, y0 + 3, x0 + imageWidth - 1, y0 + imageHeight - 1, 0xFF555555);
        g.fill(x0 + 3, y0 + 3, x0 + imageWidth - 3, y0 + imageHeight - 3, 0xFFC6C6C6);
        float progress = menu.progress();
        for (Slot s : menu.slots) {
            slot(g, x0 + s.x, y0 + s.y);
            // A piece still cooking in a lit kiln: heat fills its square from the bottom, full at the next heat step.
            if (menu.heated() && s.index < io.github.alexlacy.wrought.roast.RoastingKilnBlockEntity.SIZE && s.hasItem() && menu.cooking(s.index)) {
                int h = Math.max(1, Math.round(16 * progress));
                int sx = x0 + s.x, sy = y0 + s.y;
                g.fill(sx, sy + 16 - h, sx + 16, sy + 16, HEAT_FILL);
                g.fill(sx, sy + 16 - h, sx + 16, sy + 17 - h, HEAT);
            }
            if (s.index < io.github.alexlacy.wrought.roast.RoastingKilnBlockEntity.SIZE && !s.hasItem()) ghost(g, x0 + s.x, y0 + s.y);
        }
    }
}
