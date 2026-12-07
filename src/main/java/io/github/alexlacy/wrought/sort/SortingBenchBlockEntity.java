package io.github.alexlacy.wrought.sort;

import io.github.alexlacy.wrought.chem.SortingConfig;
import io.github.alexlacy.wrought.ore.OreTypes;
import java.util.List;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * A sorting bench's slots and stored water. The slots are not a {@link net.minecraft.world.Container} on the block, so
 * hoppers can't reach them: sorting needs a press. Breaking the bench drops the items and loses the water.
 */
public class SortingBenchBlockEntity extends BlockEntity implements MenuProvider {
    /** Piece slots: the most pieces one sort gives at the start values. Players clear and review every sort. */
    public static final int PIECE_SLOTS = 4;
    public static final int WASTE_SLOTS = 3;
    public static final int ORE = 0, WATER = 1, FIRST_PIECE = 2, FIRST_WASTE = FIRST_PIECE + PIECE_SLOTS, BUCKET = FIRST_WASTE + WASTE_SLOTS, SIZE = BUCKET + 1;

    /** Why the Sort button is greyed out: nothing (it can sort) or the first rule that stops it. */
    public enum Blocked { NONE, PIECES_FULL, WASTE_FULL, NO_WATER, NO_ORE }

    final SimpleContainer items = new SimpleContainer(SIZE) {
        @Override
        public void setChanged() {
            super.setChanged();
            SortingBenchBlockEntity.this.contentsChanged();
        }
    };
    int water;
    private boolean filling;

    public SortingBenchBlockEntity(BlockPos pos, BlockState state) {
        super(SortingContent.SORTING_BENCH_BE.get(), pos, state);
    }

    public int water() {
        return water;
    }

    /** Fills the gauge, for the test command. */
    public void fillWater() {
        water = SortingSettings.get().gaugeCapacity();
        setChanged();
    }

    public ItemStack getItem(int slot) {
        return items.getItem(slot);
    }

    public void setItem(int slot, ItemStack stack) {
        items.setItem(slot, stack);
    }

    private void contentsChanged() {
        if (!filling) emptyBucket();
        setChanged();
    }

    /** A water bucket in the water slot empties into the gauge if there's room; the empty bucket goes to the bucket slot. */
    void emptyBucket() {
        ItemStack in = items.getItem(WATER);
        ItemStack out = items.getItem(BUCKET);
        SortingConfig config = SortingSettings.get();
        if (!in.is(Items.WATER_BUCKET) || water + SortingConfig.BUCKET > config.gaugeCapacity()) return;
        if (!out.isEmpty() && (!out.is(Items.BUCKET) || out.getCount() >= out.getMaxStackSize())) return;
        filling = true;
        try {
            water += SortingConfig.BUCKET;
            items.setItem(WATER, ItemStack.EMPTY);
            items.setItem(BUCKET, out.isEmpty() ? new ItemStack(Items.BUCKET) : out.copyWithCount(out.getCount() + 1));
        } finally {
            filling = false;
        }
    }

    public Blocked blocked() {
        for (int i = 0; i < PIECE_SLOTS; i++) if (!items.getItem(FIRST_PIECE + i).isEmpty()) return Blocked.PIECES_FULL;
        ItemStack ore = items.getItem(ORE);
        if (!ore.isEmpty() && level != null) {
            var type = OreTypes.of(ore, level.registryAccess());
            if (type.isPresent() && wasteSlot(Sorter.waste(type.get().value())) < 0) return Blocked.WASTE_FULL;
        } else if (wasteSlot(new ItemStack(Items.COBBLESTONE)) < 0 && wasteSlot(new ItemStack(Items.SAND)) < 0 && wasteSlot(new ItemStack(Items.CLAY_BALL)) < 0) {
            return Blocked.WASTE_FULL;
        }
        if (water < SortingSettings.get().waterPerSort()) return Blocked.NO_WATER;
        if (ore.isEmpty() || Sorter.rawMetal(ore) == null) return Blocked.NO_ORE;
        return Blocked.NONE;
    }

    /** Where the waste goes, hopper style: the first slot holding the same item with room, else the first empty slot. -1 if none. */
    int wasteSlot(ItemStack waste) {
        for (int i = FIRST_WASTE; i < FIRST_WASTE + WASTE_SLOTS; i++) {
            ItemStack s = items.getItem(i);
            if (ItemStack.isSameItemSameComponents(s, waste) && s.getCount() + waste.getCount() <= s.getMaxStackSize()) return i;
        }
        for (int i = FIRST_WASTE; i < FIRST_WASTE + WASTE_SLOTS; i++) if (items.getItem(i).isEmpty()) return i;
        return -1;
    }

    /** One press: if nothing blocks it, uses one raw ore and one sort's water, and fills the piece and waste slots. */
    public boolean sort() {
        if (level == null || level.isClientSide() || blocked() != Blocked.NONE) return false;
        ItemStack ore = items.getItem(ORE);
        var type = OreTypes.of(ore, level.registryAccess()).orElse(null);
        if (type == null) return false;
        SortingConfig config = SortingSettings.get();
        // Rolled now, at the press: taking the ore out and back can't reroll anything.
        List<ItemStack> pieces = Sorter.pieces(type, new Random(level.getRandom().nextLong()), config);
        ItemStack waste = Sorter.waste(type.value());
        int wasteAt = wasteSlot(waste);
        filling = true;
        try {
            ore.shrink(1);
            items.setItem(ORE, ore.isEmpty() ? ItemStack.EMPTY : ore);
            water -= config.waterPerSort();
            for (int i = 0; i < Math.min(PIECE_SLOTS, pieces.size()); i++) items.setItem(FIRST_PIECE + i, pieces.get(i));
            ItemStack there = items.getItem(wasteAt);
            items.setItem(wasteAt, there.isEmpty() ? waste : there.copyWithCount(there.getCount() + waste.getCount()));
        } finally {
            filling = false;
        }
        setChanged();
        return true;
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level != null) Containers.dropContents(level, pos, items);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        NonNullList<ItemStack> list = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(in, list);
        filling = true;
        try {
            for (int i = 0; i < SIZE; i++) items.setItem(i, list.get(i));
        } finally {
            filling = false;
        }
        water = in.getIntOr("water", 0);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        NonNullList<ItemStack> list = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        for (int i = 0; i < SIZE; i++) list.set(i, items.getItem(i));
        ContainerHelper.saveAllItems(out, list);
        out.putInt("water", water);
    }

    /** The numbers the menu keeps in step: water, gauge size, water per sort, and why Sort is greyed out. */
    final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            SortingConfig c = SortingSettings.get();
            return switch (i) {
                case SortingBenchMenu.WATER -> water;
                case SortingBenchMenu.CAPACITY -> c.gaugeCapacity();
                case SortingBenchMenu.PER_SORT -> c.waterPerSort();
                case SortingBenchMenu.BLOCKED -> blocked().ordinal();
                default -> 0;
            };
        }

        @Override
        public void set(int i, int value) {}

        @Override
        public int getCount() {
            return SortingBenchMenu.DATA;
        }
    };

    @Override
    public Component getDisplayName() {
        return Component.translatable("container.wrought.sorting_bench");
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new SortingBenchMenu(id, inventory, items, data, ContainerLevelAccess.create(level, worldPosition), this);
    }
}
