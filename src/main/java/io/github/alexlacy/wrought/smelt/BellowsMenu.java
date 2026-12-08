package io.github.alexlacy.wrought.smelt;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** The bellows' speed selector: no slots, one button per speed (button id = speed). */
public class BellowsMenu extends AbstractContainerMenu {
    public static final int SPEED = 0, MAX = 1, POWERED = 2, DATA = 3;

    private final ContainerData data;
    private final ContainerLevelAccess access;
    private final @Nullable BellowsBlockEntity bellows;

    public BellowsMenu(int id, Inventory inventory) {
        this(id, inventory, new SimpleContainerData(DATA), ContainerLevelAccess.NULL, null);
    }

    BellowsMenu(int id, Inventory inventory, ContainerData data, ContainerLevelAccess access, @Nullable BellowsBlockEntity bellows) {
        super(BloomeryContent.BELLOWS_MENU.get(), id);
        this.data = data;
        this.access = access;
        this.bellows = bellows;
        addDataSlots(data);
    }

    public int speed() {
        return data.get(SPEED);
    }

    public int maxSpeed() {
        return Math.max(1, data.get(MAX));
    }

    public boolean powered() {
        return data.get(POWERED) != 0;
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (bellows == null || button < 1 || button > bellows.maxSpeed()) return false;
        bellows.setSpeed(button);
        broadcastChanges();
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return access.evaluate((level, pos) -> level.getBlockState(pos).getBlock() instanceof BellowsBlock
                && player.isWithinBlockInteractionRange(pos, 4.0), true);
    }
}
