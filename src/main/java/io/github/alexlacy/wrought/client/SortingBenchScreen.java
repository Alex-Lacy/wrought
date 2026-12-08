package io.github.alexlacy.wrought.client;

import static io.github.alexlacy.wrought.sort.SortingBenchMenu.*;

import io.github.alexlacy.wrought.sort.SortingBenchBlockEntity;
import io.github.alexlacy.wrought.sort.SortingBenchMenu;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * The sorting bench's screen, drawn from plain rectangles in the placeholder style (docs/placeholder-style.md): the work
 * reads left to right. Ore and water go in on the left, the wash trough under them shows the water, Sort stands in the
 * middle, and arrows lead to what comes out: the pieces above, the waste below. An empty input slot shows a ghost of
 * what belongs in it, and whatever is stopping a sort is ringed in red.
 */
public class SortingBenchScreen extends AbstractContainerScreen<SortingBenchMenu> {
    private static final int TEXT = 0xFF404040, WARN = 0xFFA02A1E;
    /** Panel, slot and line colours of the placeholder style. */
    private static final int EDGE = 0xFF000000, LIGHT = 0xFFFFFFFF, SHADE = 0xFF555555, PANEL = 0xFFC6C6C6, SLOT_DARK = 0xFF373737, SLOT = 0xFF8B8B8B,
            GHOST = 0xFF767676, ARROW = 0xFF8B8B8B, WOOD = 0xFF6B4E2E, WELL = 0xFF1E1A18, WATER_BLUE = 0xFF3F76E4, WATER_LIGHT = 0xFF7FA8F2, TICK = 0xFFE0E0E0;
    /** Ghosts, 16 by 16, one string a row: what belongs in an empty slot. */
    private static final String[] GHOST_ORE = {
            "", "", "", "      ####", "    ########", "   ##########", "   ###########", "  ############", "  ############", "  ###########",
            "   ##########", "   #########", "     ######", "", "", ""};
    private static final String[] GHOST_BUCKET = {
            "", "", "     ######", "    #      #", "   #        #", "   ##########", "   ##########", "   ##########", "    ########", "    ########",
            "    ########", "     ######", "     ######", "", "", ""};
    private static final String[] GHOST_EMPTY_BUCKET = {
            "", "", "     ######", "    #      #", "   #        #", "   #        #", "   ##      ##", "   # ###### #", "    #      #", "    #      #",
            "    #      #", "     #    #", "     ######", "", "", ""};
    private Button sort;
    /** After a refused press, the reason it was refused and until when (ms) its culprit is ringed. */
    private SortingBenchBlockEntity.Blocked refused = SortingBenchBlockEntity.Blocked.NONE;
    private long refusedUntil;
    private static final long REFUSED_MS = 1500;

    public SortingBenchScreen(SortingBenchMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 166);
    }

    @Override
    protected void init() {
        super.init();
        sort = addRenderableWidget(Button.builder(Component.translatable("container.wrought.sorting_bench.sort"), b -> {
            SortingBenchBlockEntity.Blocked why = menu.blocked();
            if (why != SortingBenchBlockEntity.Blocked.NONE) {
                // Refused: ring what is in the way for a moment, rather than all the time.
                refused = why;
                refusedUntil = System.currentTimeMillis() + REFUSED_MS;
                return;
            }
            var mc = Minecraft.getInstance();
            if (mc.gameMode != null) mc.gameMode.handleInventoryButtonClick(menu.containerId, SORT_BUTTON);
        }).bounds(leftPos + 52, topPos + 30, 42, 20).build());
        update();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        update();
    }

    private void update() {
        if (sort == null) return;
        SortingBenchBlockEntity.Blocked why = menu.blocked();
        // Always pressable: a refused press rings the culprit. The tooltip still gives the reason.
        sort.active = true;
        sort.setTooltip(why == SortingBenchBlockEntity.Blocked.NONE ? null : Tooltip.create(Component.translatable("container.wrought.sorting_bench.blocked." + why.name().toLowerCase(Locale.ROOT))));
    }

    /** What to ring and redden: the reason of a refused press, while it lasts and is still the reason. */
    private SortingBenchBlockEntity.Blocked shown() {
        if (System.currentTimeMillis() > refusedUntil || menu.blocked() != refused) return SortingBenchBlockEntity.Blocked.NONE;
        return refused;
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int xm, int ym) {
        SortingBenchBlockEntity.Blocked why = shown();
        g.text(font, title, titleLabelX, titleLabelY, TEXT, false);
        g.text(font, Component.translatable("container.wrought.sorting_bench.pieces"), PIECE_X, PIECE_Y - 11,
                why == SortingBenchBlockEntity.Blocked.PIECES_FULL ? WARN : TEXT, false);
        g.text(font, Component.translatable("container.wrought.sorting_bench.waste"), WASTE_X, WASTE_Y - 11,
                why == SortingBenchBlockEntity.Blocked.WASTE_FULL ? WARN : TEXT, false);
        // No "Inventory" label: the gauge's own label sits just above the inventory.
        g.text(font, Component.translatable("container.wrought.sorting_bench.water_label"), GAUGE_X, GAUGE_Y + GAUGE_H + 3,
                why == SortingBenchBlockEntity.Blocked.NO_WATER ? WARN : TEXT, false);
    }

    /** A slot in the vanilla manner: dark along the top and left, light along the bottom and right. */
    private static void slot(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x - 1, y - 1, x + 17, y + 17, SLOT_DARK);
        g.fill(x, y, x + 17, y + 17, LIGHT);
        g.fill(x, y, x + 16, y + 16, SLOT);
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

    /** A two pixel line that ends in an arrowhead pointing right at (x1, y). */
    private static void arrow(GuiGraphicsExtractor g, int x0, int x1, int y) {
        g.fill(x0, y, x1 - 3, y + 2, ARROW);
        for (int k = 0; k < 4; k++) g.fill(x1 - 4 + k, y - 3 + k, x1 - 3 + k, y + 5 - k, ARROW);
    }

    private static void ring(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + 1, WARN);
        g.fill(x, y + h - 1, x + w, y + h, WARN);
        g.fill(x, y, x + 1, y + h, WARN);
        g.fill(x + w - 1, y, x + w, y + h, WARN);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractBackground(g, mouseX, mouseY, a);
        int x0 = leftPos, y0 = topPos;
        g.fill(x0, y0, x0 + imageWidth, y0 + imageHeight, EDGE);
        g.fill(x0 + 1, y0 + 1, x0 + imageWidth - 1, y0 + imageHeight - 1, LIGHT);
        g.fill(x0 + 3, y0 + 3, x0 + imageWidth - 1, y0 + imageHeight - 1, SHADE);
        g.fill(x0 + 3, y0 + 3, x0 + imageWidth - 3, y0 + imageHeight - 3, PANEL);

        // the way the work runs: ore to the pieces along the top, and a branch down and across to the waste
        int top = y0 + ORE_Y + 7, low = y0 + WASTE_Y + 7, trunk = x0 + 47;
        arrow(g, x0 + ORE_X + 19, x0 + PIECE_X - 2, top);
        g.fill(trunk, top, trunk + 2, low + 2, ARROW);
        arrow(g, trunk, x0 + WASTE_X - 2, low);

        for (Slot s : menu.slots) slot(g, x0 + s.x, y0 + s.y);
        if (!menu.getSlot(0).hasItem()) ghost(g, x0 + ORE_X, y0 + ORE_Y, GHOST_ORE);
        if (!menu.getSlot(1).hasItem()) ghost(g, x0 + WATER_X, y0 + WATER_Y, GHOST_BUCKET);
        Slot bucket = menu.slots.stream().filter(s -> s.x == BUCKET_X && s.y == BUCKET_Y).findFirst().orElse(null);
        if (bucket != null && !bucket.hasItem()) ghost(g, x0 + BUCKET_X, y0 + BUCKET_Y, GHOST_EMPTY_BUCKET);

        // the wash trough under the bucket slots: a wooden tub, the water in it, a tick at every bucket's worth
        int water = menu.get(WATER), capacity = Math.max(1, menu.get(CAPACITY));
        int gx = x0 + GAUGE_X, gy = y0 + GAUGE_Y;
        g.fill(gx - 1, gy - 1, gx + GAUGE_W + 1, gy + GAUGE_H + 2, WOOD);
        g.fill(gx, gy, gx + GAUGE_W, gy + GAUGE_H, WELL);
        int filled = (int) Math.round(GAUGE_W * Math.min(1.0, water / (double) capacity));
        if (filled > 0) {
            g.fill(gx, gy, gx + filled, gy + GAUGE_H, WATER_BLUE);
            g.fill(gx, gy, gx + filled, gy + 1, WATER_LIGHT);
        }
        int buckets = capacity / 1000;
        for (int k = 1; k < buckets; k++) {
            int tx = gx + Math.round(GAUGE_W * k / (float) buckets);
            g.fill(tx, gy, tx + 1, gy + 2, TICK);
            g.fill(tx, gy + GAUGE_H - 2, tx + 1, gy + GAUGE_H, TICK);
        }

        // whatever is stopping a sort, ringed
        switch (shown()) {
            case NO_WATER -> ring(g, gx - 2, gy - 2, GAUGE_W + 4, GAUGE_H + 5);
            case PIECES_FULL -> ring(g, x0 + PIECE_X - 2, y0 + PIECE_Y - 2, 18 * SortingBenchBlockEntity.PIECE_SLOTS + 2, 20);
            case WASTE_FULL -> ring(g, x0 + WASTE_X - 2, y0 + WASTE_Y - 2, 18 * SortingBenchBlockEntity.WASTE_SLOTS + 2, 20);
            default -> { }
        }

        if (mouseX >= gx - 1 && mouseX <= gx + GAUGE_W && mouseY >= gy - 1 && mouseY <= gy + GAUGE_H) {
            int perSort = Math.max(1, menu.get(PER_SORT));
            g.setTooltipForNextFrame(font, Component.translatable("container.wrought.sorting_bench.water",
                    String.format(Locale.ROOT, "%.2f", water / 1000.0), capacity / 1000, water / perSort), mouseX, mouseY);
        }
    }
}
