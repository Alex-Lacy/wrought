package io.github.alexlacy.wrought.smelt;

import static io.github.alexlacy.wrought.smelt.BloomeryBlockEntity.*;

import io.github.alexlacy.wrought.ore.OreComponents;
import net.minecraft.core.BlockPos;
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
import org.jspecify.annotations.Nullable;

/**
 * The bloomery's menu: the shaft's 6 layers (2 pieces and a charcoal each, top first), of which only the top
 * {@link #EDITABLE} are loaded by hand and the rest are shown read-only; the fuel bed; and the outputs (bloom, metal
 * cake, slag, matte), which are take-only. Button {@link #FILL} fills the empty lower layers with charcoal; buttons
 * {@link #TAP} onward open the hearth's tap holes. Taking the bloom pulls it out of the hearth.
 */
public class BloomeryMenu extends AbstractContainerMenu {
    public static final int TEMP = 0, STATUS = 1, SPEED = 2, RATIO = 3, POOL = 4, DATA = 5;
    /** Buttons: fill with charcoal, and open tap hole n (lowest first) as {@code TAP + n}. */
    public static final int FILL = 0, TAP = 1;
    public static final int EDITABLE = 2;
    public static final int SHAFT_Y = 28, STRIP_X = 8, SHAFT_X = 16, CHARCOAL_X = 56, MIX_Y = SHAFT_Y + EDITABLE * 18 + 1, LOWER_Y = SHAFT_Y + EDITABLE * 18 + 12;
    public static final int GAUGE_X = 80, BAR_X = 98, BAR_W = 14;
    public static final int OUT_X = 134, METAL_Y = SHAFT_Y, SLAG_Y = SHAFT_Y + 36, MATTE_Y = SLAG_Y;
    public static final int FUEL_X = OUT_X, FUEL_Y = LOWER_Y + 3 * 18, FILL_X = FUEL_X + 19, FILL_Y = FUEL_Y + 2, FILL_W = 14;
    public static final int INVENTORY_Y = LOWER_Y + (LAYERS - EDITABLE) * 18 + 14;

    private final ContainerData data;
    private final ContainerLevelAccess access;
    private final @Nullable BloomeryBlockEntity bloomery;
    private final BlockPos pos;

    /** The client's menu: the block entity is looked up for what the screen draws from it (the molten liquids). */
    public BloomeryMenu(int id, Inventory inventory, BlockPos pos) {
        this(id, inventory, new SimpleContainer(SIZE), new SimpleContainerData(DATA), ContainerLevelAccess.NULL, null, pos);
    }

    BloomeryMenu(int id, Inventory inventory, Container items, ContainerData data, ContainerLevelAccess access, @Nullable BloomeryBlockEntity bloomery, BlockPos pos) {
        super(BloomeryContent.BLOOMERY_MENU.get(), id);
        this.data = data;
        this.access = access;
        this.bloomery = bloomery;
        this.pos = pos;
        if (bloomery != null) bloomery.viewers++;
        for (int l = 0; l < LAYERS; l++) {
            int y = rowY(l);
            boolean editable = l < EDITABLE;
            for (int i = 0; i < 2; i++)
                addSlot(editable ? new Piece(items, piece(l, i), SHAFT_X + i * 18, y) : new Shown(items, piece(l, i), SHAFT_X + i * 18, y));
            addSlot(editable ? new Slot(items, charcoal(l), CHARCOAL_X, y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return stack.is(Items.CHARCOAL);
                }

                @Override
                public int getMaxStackSize() {
                    return BloomerySettings.get().maxCharcoalPerLayer();
                }
            } : new Shown(items, charcoal(l), CHARCOAL_X, y));
        }
        addSlot(new Slot(items, FUEL, FUEL_X, FUEL_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.is(Items.CHARCOAL);
            }
        });
        addSlot(new Output(items, OUT_BLOOM, OUT_X, METAL_Y) {
            @Override
            public void onTake(Player player, ItemStack stack) {
                if (bloomery != null) bloomery.bloomTaken(stack);
                super.onTake(player, stack);
            }
        });
        addSlot(new Output(items, OUT_CAKE, OUT_X + 18, METAL_Y));
        addSlot(new Output(items, OUT_SLAG, OUT_X, SLAG_Y));
        addSlot(new Output(items, OUT_MATTE, OUT_X + 18, MATTE_Y));
        addStandardInventorySlots(inventory, 8, INVENTORY_Y);
        addDataSlots(data);
    }

    /** A layer's row on screen: the top rows, then a gap for the mix label, then the lower rows. */
    public static int rowY(int layer) {
        return layer < EDITABLE ? SHAFT_Y + layer * 18 : LOWER_Y + (layer - EDITABLE) * 18;
    }

    public BlockPos pos() {
        return pos;
    }

    /** A piece slot of the top rows. A piece taken back out forgets its shaft progress. */
    static class Piece extends Slot {
        Piece(Container c, int slot, int x, int y) {
            super(c, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return isPiece(stack);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public void onTake(Player player, ItemStack stack) {
            stack.remove(BloomeryContent.SHAFT.get());
            super.onTake(player, stack);
        }
    }

    /** A lower shaft slot: shown, but out of reach. */
    static class Shown extends Slot {
        Shown(Container c, int slot, int x, int y) {
            super(c, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }
    }

    static class Output extends Slot {
        Output(Container c, int slot, int x, int y) {
            super(c, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }
    }

    public static boolean isPiece(ItemStack stack) {
        return stack.has(OreComponents.ASSAY.get());
    }

    public int temperature() {
        return data.get(TEMP);
    }

    public BloomeryBlockEntity.Status status() {
        int s = data.get(STATUS);
        return s >= 0 && s < BloomeryBlockEntity.Status.values().length ? BloomeryBlockEntity.Status.values()[s] : BloomeryBlockEntity.Status.COLD;
    }

    public int bellowsSpeed() {
        return data.get(SPEED);
    }

    /** The effective mix in the hot zone, or NaN with no ore there. */
    public double ratio() {
        int r = data.get(RATIO);
        return r < 0 ? Double.NaN : r / 100.0;
    }

    public int poolGrams() {
        return data.get(POOL);
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id == FILL && bloomery != null) {
            bloomery.fillWithCharcoal();
            return true;
        }
        if (id >= TAP && id < TAP + BloomeryBlockEntity.FURNACE.holesCm().size() && bloomery != null) {
            bloomery.tap(id - TAP);
            return true;
        }
        return false;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (bloomery != null) bloomery.viewers = Math.max(0, bloomery.viewers - 1);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        int top = EDITABLE * PER_LAYER;
        if (index < SIZE) {
            if (index < top) stack.remove(BloomeryContent.SHAFT.get());
            if (!moveItemStackTo(stack, SIZE, slots.size(), true)) return ItemStack.EMPTY;
        } else if (stack.is(Items.CHARCOAL)) {
            // the fuel bed first, then the top rows
            if (!moveItemStackTo(stack, FUEL, FUEL + 1, false) && !moveItemStackTo(stack, 0, top, false)) return ItemStack.EMPTY;
        } else if (isPiece(stack)) {
            if (!moveItemStackTo(stack, 0, top, false)) return ItemStack.EMPTY;
        } else {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        if (stack.getCount() == before.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, before);
        return before;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, BloomeryContent.BLOOMERY.get());
    }
}
