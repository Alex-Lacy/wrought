package io.github.alexlacy.wrought.sort;

import static io.github.alexlacy.wrought.sort.SortingBenchBlockEntity.*;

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
import net.minecraft.world.item.Items;

/**
 * The sorting bench's menu, laid out like a crafting table: ore, water bucket in and empty bucket out on the left with
 * the gauge under them, the Sort button in the middle, pieces and waste on the right. Sort is button 0, sent by vanilla's
 * container button packet; the server checks the rules again before it sorts.
 */
public class SortingBenchMenu extends AbstractContainerMenu {
    public static final int WATER = 0, CAPACITY = 1, PER_SORT = 2, BLOCKED = 3, DATA = 4;
    public static final int SORT_BUTTON = 0;
    /** Slot positions, shared with the screen. */
    public static final int ORE_X = 8, ORE_Y = 17, WATER_X = 8, WATER_Y = 38, BUCKET_X = 28, BUCKET_Y = 38, PIECE_X = 98, PIECE_Y = 17, WASTE_X = 98, WASTE_Y = 57;
    /** The water gauge under the bucket slots, and its label under it. */
    public static final int GAUGE_X = 8, GAUGE_Y = 59, GAUGE_W = 36, GAUGE_H = 6;

    private final ContainerLevelAccess access;
    private final ContainerData data;
    private final SortingBenchBlockEntity bench;

    public SortingBenchMenu(int id, Inventory inventory) {
        this(id, inventory, new SimpleContainer(SIZE), new SimpleContainerData(DATA), ContainerLevelAccess.NULL, null);
    }

    SortingBenchMenu(int id, Inventory inventory, Container items, ContainerData data, ContainerLevelAccess access, SortingBenchBlockEntity bench) {
        super(SortingContent.SORTING_BENCH_MENU.get(), id);
        this.access = access;
        this.data = data;
        this.bench = bench;
        addSlot(new Slot(items, ORE, ORE_X, ORE_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return Sorter.rawMetal(stack) != null;
            }
        });
        addSlot(new Slot(items, SortingBenchBlockEntity.WATER, WATER_X, WATER_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.is(Items.WATER_BUCKET);
            }
        });
        for (int i = 0; i < PIECE_SLOTS; i++) addSlot(new TakeOnly(items, FIRST_PIECE + i, PIECE_X + 18 * i, PIECE_Y));
        for (int i = 0; i < WASTE_SLOTS; i++) addSlot(new TakeOnly(items, FIRST_WASTE + i, WASTE_X + 18 * i, WASTE_Y));
        addSlot(new TakeOnly(items, BUCKET, BUCKET_X, BUCKET_Y));
        addStandardInventorySlots(inventory, 8, 84);
        addDataSlots(data);
    }

    static final class TakeOnly extends Slot {
        TakeOnly(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }
    }

    public int get(int i) {
        return data.get(i);
    }

    public Blocked blocked() {
        int b = data.get(BLOCKED);
        return b >= 0 && b < Blocked.values().length ? Blocked.values()[b] : Blocked.NONE;
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (button != SORT_BUTTON || bench == null) return false;
        boolean sorted = bench.sort();
        if (sorted) broadcastChanges();
        return sorted;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        int playerStart = SIZE, playerEnd = slots.size();
        if (index < SIZE) {
            if (!moveItemStackTo(stack, playerStart, playerEnd, true)) return ItemStack.EMPTY;
        } else if (Sorter.rawMetal(stack) != null) {
            if (!moveItemStackTo(stack, ORE, ORE + 1, false)) return ItemStack.EMPTY;
        } else if (stack.is(Items.WATER_BUCKET)) {
            if (!moveItemStackTo(stack, SortingBenchBlockEntity.WATER, SortingBenchBlockEntity.WATER + 1, false)) return ItemStack.EMPTY;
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
        return stillValid(access, player, SortingContent.SORTING_BENCH.get());
    }
}
