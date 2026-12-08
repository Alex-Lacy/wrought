package io.github.alexlacy.wrought.client;

import io.github.alexlacy.wrought.smelt.BellowsMenu;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * The bellows' speed selector, a placeholder per docs/placeholder-style.md: one button per preset speed, the picked one
 * inactive. Below, whether it has the redstone signal it needs to run.
 */
public class BellowsScreen extends AbstractContainerScreen<BellowsMenu> {
    private static final int TEXT = 0xFF404040, BLOCKED = 0xFFA02A1E, BUTTON = 18, GAP = 2;
    private final List<Button> buttons = new ArrayList<>();
    private int shownMax = -1;

    public BellowsScreen(BellowsMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 66);
    }

    @Override
    protected void init() {
        super.init();
        rebuild();
    }

    private void rebuild() {
        buttons.forEach(this::removeWidget);
        buttons.clear();
        int max = menu.maxSpeed();
        shownMax = max;
        int w = max * BUTTON + (max - 1) * GAP, x = leftPos + (imageWidth - w) / 2;
        for (int s = 1; s <= max; s++) {
            int speed = s;
            Button b = Button.builder(Component.literal(Integer.toString(s)), btn -> {
                var mc = Minecraft.getInstance();
                if (mc.gameMode != null) mc.gameMode.handleInventoryButtonClick(menu.containerId, speed);
            }).bounds(x + (s - 1) * (BUTTON + GAP), topPos + 30, BUTTON, 20).build();
            buttons.add(addRenderableWidget(b));
        }
        update();
    }

    private void update() {
        for (int i = 0; i < buttons.size(); i++) buttons.get(i).active = menu.speed() != i + 1;
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (menu.maxSpeed() != shownMax) rebuild();
        update();
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int xm, int ym) {
        g.text(font, title, titleLabelX, titleLabelY, TEXT, false);
        Component speed = Component.translatable("container.wrought.bellows.speed");
        g.text(font, speed, 8, 19, TEXT, false);
        Component power = menu.powered() ? Component.translatable("container.wrought.bellows.running")
                : Component.translatable("container.wrought.bellows.no_signal");
        g.text(font, power, 8, 54, menu.powered() ? TEXT : BLOCKED, false);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractBackground(g, mouseX, mouseY, a);
        int x0 = leftPos, y0 = topPos;
        g.fill(x0, y0, x0 + imageWidth, y0 + imageHeight, 0xFF000000);
        g.fill(x0 + 1, y0 + 1, x0 + imageWidth - 1, y0 + imageHeight - 1, 0xFFFFFFFF);
        g.fill(x0 + 3, y0 + 3, x0 + imageWidth - 1, y0 + imageHeight - 1, 0xFF555555);
        g.fill(x0 + 3, y0 + 3, x0 + imageWidth - 3, y0 + imageHeight - 3, 0xFFC6C6C6);
    }
}
