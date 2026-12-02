package io.github.alexlacy.wrought.client;

import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.forge.Inlays;
import io.github.alexlacy.wrought.forge.SettingMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * The setting bench's screen: the tool in the middle, its head slots in a ring around it, the floating slots beyond.
 * A position the tool doesn't have (too small a head, or no star to open it) is drawn crossed out. An inlay laid but
 * not yet confirmed is ringed in green, one marked for the punch in red; the confirm button at the side makes both real.
 */
public class SettingScreen extends AbstractContainerScreen<SettingMenu> {
    private static final Identifier TEXTURE = Wrought.id("textures/gui/setting_bench.png");
    public static final int WIDTH = 176, HEIGHT = 212;
    /** Where the slot frames sit in the texture, below the panel: an open head slot, an open floating slot, and a crossed-out one. */
    private static final int FRAMES_V = 216, FRAME = 18;

    public SettingScreen(SettingMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, WIDTH, HEIGHT);
    }

    /** The confirm button, in the free corner right of the lower floating slots. */
    private net.minecraft.client.gui.components.Button confirm;

    @Override
    protected void init() {
        super.init();
        int x0 = (width - imageWidth) / 2, y0 = (height - imageHeight) / 2;
        confirm = addRenderableWidget(net.minecraft.client.gui.components.Button.builder(Component.literal("Confirm"), button -> {
            if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, SettingMenu.CONFIRM);
        }).bounds(x0 + 116, y0 + 102, 52, 18).build());
        confirm.active = false;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (confirm != null) confirm.active = menu.pending();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        int x0 = (width - imageWidth) / 2, y0 = (height - imageHeight) / 2;
        graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x0, y0, 0f, 0f, imageWidth, imageHeight, 256, 256);
        ItemStack piece = menu.piece();
        for (int p = 0; p < Inlays.POSITIONS; p++) {
            boolean open = menu.open(p);
            int u = !open ? 2 * FRAME : p < Inlays.HEAD_SLOTS ? 0 : FRAME;
            graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x0 + SettingMenu.AT[p][0] - 1, y0 + SettingMenu.AT[p][1] - 1, (float) u, (float) FRAMES_V, FRAME, FRAME, 256, 256);
            if (menu.laid(p) || menu.marked(p)) // nothing has happened to the tool yet: show what confirm would do
                graphics.outline(x0 + SettingMenu.AT[p][0] - 1, y0 + SettingMenu.AT[p][1] - 1, FRAME, FRAME, menu.marked(p) ? 0xFFD03A2A : 0xFF4FB04A);
        }
        if (menu.pending()) graphics.text(font, "Not set yet", x0 + 116, y0 + 92, 0xFF404040, false);
    }
}
