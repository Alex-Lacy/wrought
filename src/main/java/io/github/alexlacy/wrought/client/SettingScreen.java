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
 * The setting bench's screen: the piece in the middle, its head slots in a ring around it, the floating slots beyond.
 * A position the piece doesn't have (too small a head, or no star to open it) is drawn crossed out.
 */
public class SettingScreen extends AbstractContainerScreen<SettingMenu> {
    private static final Identifier TEXTURE = Wrought.id("textures/gui/setting_bench.png");
    public static final int WIDTH = 176, HEIGHT = 212;
    /** Where the slot frames sit in the texture, below the panel: an open head slot, an open floating slot, and a crossed-out one. */
    private static final int FRAMES_V = 216, FRAME = 18;

    public SettingScreen(SettingMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, WIDTH, HEIGHT);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        int x0 = (width - imageWidth) / 2, y0 = (height - imageHeight) / 2;
        graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x0, y0, 0f, 0f, imageWidth, imageHeight, 256, 256);
        ItemStack piece = menu.piece();
        for (int p = 0; p < Inlays.POSITIONS; p++) {
            boolean open = !piece.isEmpty() && Inlays.usable(piece, p);
            int u = !open ? 2 * FRAME : p < Inlays.HEAD_SLOTS ? 0 : FRAME;
            graphics.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, x0 + SettingMenu.AT[p][0] - 1, y0 + SettingMenu.AT[p][1] - 1, (float) u, (float) FRAMES_V, FRAME, FRAME, 256, 256);
        }
    }
}
