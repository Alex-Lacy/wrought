package io.github.alexlacy.wrought.roast;

import static io.github.alexlacy.wrought.roast.RoastingKilnBlockEntity.SIZE;

import io.github.alexlacy.wrought.ore.OreComponents;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** The roasting kiln's menu: 6 rows of 9 like a double chest, sorted pieces only, and the heat status. */
public class RoastingKilnMenu extends AbstractContainerMenu {
    public static final int HEATED = 0, TEMP = 1, SLOT_PROGRESS = 2, DATA = SLOT_PROGRESS + SIZE;
    /** A slot's progress counts to this at its next heat step. Coarse, so the screen syncs a few times per step. */
    public static final int PROGRESS_FULL = 16;
    public static final int ROWS = 6, SLOTS_X = 8, SLOTS_Y = 18, INVENTORY_Y = SLOTS_Y + ROWS * 18 + 14;

    private final ContainerLevelAccess access;
    private final ContainerData data;

    public RoastingKilnMenu(int id, Inventory inventory) {
        this(id, inventory, new SimpleContainer(SIZE), new SimpleContainerData(DATA), ContainerLevelAccess.NULL);
    }

    RoastingKilnMenu(int id, Inventory inventory, Container items, ContainerData data, ContainerLevelAccess access) {
        super(RoastingContent.ROASTING_KILN_MENU.get(), id);
        this.access = access;
        this.data = data;
        for (int r = 0; r < ROWS; r++)
            for (int c = 0; c < 9; c++)
                addSlot(new Slot(items, r * 9 + c, SLOTS_X + c * 18, SLOTS_Y + r * 18) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return roastable(stack);
                    }
                });
        addStandardInventorySlots(inventory, 8, INVENTORY_Y);
        addDataSlots(data);
    }

    /** Only sorted pieces go in. */
    public static boolean roastable(ItemStack stack) {
        return stack.has(OreComponents.ASSAY.get());
    }

    public boolean heated() {
        return data.get(HEATED) != 0;
    }

    /** Whether the piece in this kiln slot is cooking (lit kiln, something left to react). */
    public boolean cooking(int slot) {
        return slot >= 0 && slot < SIZE && data.get(SLOT_PROGRESS + slot) >= 0;
    }

    /** Share of the way to this slot's next heat step, 0 to 1. */
    public float progress(int slot) {
        return cooking(slot) ? Math.min(1f, data.get(SLOT_PROGRESS + slot) / (float) PROGRESS_FULL) : 0f;
    }

    public int temperature() {
        return data.get(TEMP);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        if (index < SIZE) {
            if (!moveItemStackTo(stack, SIZE, slots.size(), true)) return ItemStack.EMPTY;
        } else if (roastable(stack)) {
            if (!moveItemStackTo(stack, 0, SIZE, false)) return ItemStack.EMPTY;
        } else {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        if (stack.getCount() == before.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, stack);
        return before;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, RoastingContent.ROASTING_KILN.get());
    }
}
