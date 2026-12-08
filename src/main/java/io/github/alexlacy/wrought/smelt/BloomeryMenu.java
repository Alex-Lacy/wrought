package io.github.alexlacy.wrought.smelt;

import static io.github.alexlacy.wrought.smelt.BloomeryBlockEntity.*;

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
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The bloomery's menu: the shaft's 6 layers (2 pieces and a charcoal each, top first), the fuel slot, and the outputs
 * (bloom, metal cake, slag, matte), which are take-only.
 */
public class BloomeryMenu extends AbstractContainerMenu {
    public static final int TEMP = 0, STATUS = 1, SPEED = 2, RATIO = 3, POOL = 4, DATA = 5;
    public static final int SHAFT_X = 8, SHAFT_Y = 30, CHARCOAL_X = SHAFT_X + 40, FUEL_X = 74, FUEL_Y = SHAFT_Y;
    public static final int OUT_X = 116, METAL_Y = SHAFT_Y, SLAG_Y = SHAFT_Y + 36, MATTE_Y = SHAFT_Y + 72;
    public static final int INVENTORY_Y = SHAFT_Y + LAYERS * 18 + 14;

    private final ContainerData data;
    private final ContainerLevelAccess access;

    public BloomeryMenu(int id, Inventory inventory) {
        this(id, inventory, new SimpleContainer(SIZE), new SimpleContainerData(DATA), ContainerLevelAccess.NULL, null);
    }

    BloomeryMenu(int id, Inventory inventory, Container items, ContainerData data, ContainerLevelAccess access, @Nullable BloomeryBlockEntity bloomery) {
        super(BloomeryContent.BLOOMERY_MENU.get(), id);
        this.data = data;
        this.access = access;
        for (int l = 0; l < LAYERS; l++) {
            int y = SHAFT_Y + l * 18;
            for (int i = 0; i < 2; i++)
                addSlot(new Slot(items, piece(l, i), SHAFT_X + i * 18, y) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return isPiece(stack);
                    }

                    @Override
                    public int getMaxStackSize() {
                        return 1;
                    }
                });
            addSlot(new Slot(items, charcoal(l), CHARCOAL_X, y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return stack.is(Items.CHARCOAL);
                }

                @Override
                public int getMaxStackSize() {
                    return BloomerySettings.get().maxCharcoalPerLayer();
                }
            });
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
        addSlot(new Output(items, OUT_MATTE, OUT_X, MATTE_Y));
        addStandardInventorySlots(inventory, 8, INVENTORY_Y);
        addDataSlots(data);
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

    public double ratio() {
        return data.get(RATIO) / 100.0;
    }

    public int poolGrams() {
        return data.get(POOL);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        if (index < SIZE) {
            if (!moveItemStackTo(stack, SIZE, slots.size(), true)) return ItemStack.EMPTY;
        } else if (stack.is(Items.CHARCOAL)) {
            // the fuel slot first, so charcoal tops the shaft up as it sinks
            int fuel = LAYER_SLOTS;
            if (!moveItemStackTo(stack, fuel, fuel + 1, false) && !moveItemStackTo(stack, 0, LAYER_SLOTS, false)) return ItemStack.EMPTY;
        } else if (isPiece(stack)) {
            if (!moveItemStackTo(stack, 0, LAYER_SLOTS, false)) return ItemStack.EMPTY;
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
