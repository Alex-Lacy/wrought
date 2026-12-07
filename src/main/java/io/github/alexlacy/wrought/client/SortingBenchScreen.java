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
 * The sorting bench's screen, drawn from plain rectangles (placeholder: Visual designs the real look). Ore and both
 * bucket slots on the left with the water gauge under them, the Sort button in the middle, pieces and waste on the right.
 */
public class SortingBenchScreen extends AbstractContainerScreen<SortingBenchMenu> {
    private static final int TEXT = 0xFF404040;
    private Button sort;

    public SortingBenchScreen(SortingBenchMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 166);
    }

    @Override
    protected void init() {
        super.init();
        sort = addRenderableWidget(Button.builder(Component.translatable("container.wrought.sorting_bench.sort"), b -> {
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
        sort.active = why == SortingBenchBlockEntity.Blocked.NONE;
        sort.setTooltip(sort.active ? null : Tooltip.create(Component.translatable("container.wrought.sorting_bench.blocked." + why.name().toLowerCase(Locale.ROOT))));
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int xm, int ym) {
        g.text(font, title, titleLabelX, titleLabelY, TEXT, false);
        // No "Inventory" label: the gauge's own label sits just above the inventory.
        g.text(font, Component.translatable("container.wrought.sorting_bench.water_label"), GAUGE_X, GAUGE_Y + GAUGE_H + 2, TEXT, false);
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
        for (Slot s : menu.slots) slot(g, x0 + s.x, y0 + s.y);

        // water gauge under the water slot
        int water = menu.get(WATER), capacity = Math.max(1, menu.get(CAPACITY));
        int gx = x0 + GAUGE_X, gy = y0 + GAUGE_Y;
        g.fill(gx - 1, gy - 1, gx + GAUGE_W + 1, gy + GAUGE_H + 1, 0xFF373737);
        g.fill(gx, gy, gx + GAUGE_W, gy + GAUGE_H, 0xFF1E1A18);
        int filled = (int) Math.round(GAUGE_W * Math.min(1.0, water / (double) capacity));
        if (filled > 0) g.fill(gx, gy, gx + filled, gy + GAUGE_H, 0xFF3F76E4);
        // a tick at every bucket's worth
        int buckets = capacity / 1000;
        for (int k = 1; k < buckets; k++) {
            int tx = gx + Math.round(GAUGE_W * k / (float) buckets);
            g.fill(tx, gy, tx + 1, gy + 2, 0xFFE0E0E0);
            g.fill(tx, gy + GAUGE_H - 2, tx + 1, gy + GAUGE_H, 0xFFE0E0E0);
        }
        if (mouseX >= gx - 1 && mouseX <= gx + GAUGE_W && mouseY >= gy - 1 && mouseY <= gy + GAUGE_H) {
            int perSort = Math.max(1, menu.get(PER_SORT));
            g.setTooltipForNextFrame(font, Component.translatable("container.wrought.sorting_bench.water",
                    String.format(Locale.ROOT, "%.2f", water / 1000.0), capacity / 1000, water / perSort), mouseX, mouseY);
        }
    }
}
