package io.github.alexlacy.wrought.forge;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * The setting bench's menu. The tool or head lies in the middle; around it are its four possible head slots and,
 * beyond each, the two floating slots a star there would open. The player puts each inlay in the slot of their
 * choice, and it is set at once. Nothing set comes back out by hand: the only way is to click it with a punch on the
 * cursor, which destroys that one inlay (and, under a star, whatever floats there).
 *
 * <p>The inlay slots are a view of the piece's {@code wrought:inlays} component, not storage: what they show is
 * written into the piece the moment it is placed, and they are emptied without dropping anything when the piece
 * leaves. That is what keeps the bench from making or losing items.
 */
public class SettingMenu extends AbstractContainerMenu {
    public static final int TOOL = 0, FIRST_INLAY = 1, FIRST_INVENTORY = FIRST_INLAY + Inlays.POSITIONS;
    /** Where the piece lies, and each position around it (left, top), for the menu and the screen alike. */
    public static final int TOOL_X = 80, TOOL_Y = 56;
    public static final int[][] AT = {
            {80, 34}, {102, 56}, {80, 78}, {58, 56},           // head slots: above, right, below, left
            {69, 14}, {91, 14}, {122, 45}, {122, 67},          // floating, under the star above and the star to the right
            {69, 98}, {91, 98}, {38, 45}, {38, 67}};           // and below, and to the left
    public static final int INVENTORY_Y = 130;

    private final ContainerLevelAccess access;
    private final Container inlays = new SimpleContainer(Inlays.POSITIONS);
    private boolean loading;
    private final Container tool = new SimpleContainer(1) {
        @Override
        public void setChanged() {
            super.setChanged();
            load();
        }
    };

    public SettingMenu(int id, Inventory inventory) {
        this(id, inventory, ContainerLevelAccess.NULL);
    }

    public SettingMenu(int id, Inventory inventory, ContainerLevelAccess access) {
        super(Forge.SETTING_MENU.get(), id);
        this.access = access;
        addSlot(new Slot(tool, 0, TOOL_X, TOOL_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return Inlays.typeOf(stack) != null;
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
        for (int p = 0; p < Inlays.POSITIONS; p++) addSlot(new InlaySlot(p));
        for (int row = 0; row < 3; row++)
            for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col + row * 9 + 9, 8 + col * 18, INVENTORY_Y + row * 18));
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, 8 + col * 18, INVENTORY_Y + 58));
    }

    /** The piece on the bench. */
    public ItemStack piece() {
        return tool.getItem(0);
    }

    /** Shows the piece's inlays in the slots around it. */
    private void load() {
        if (loading) return;
        loading = true;
        Inlays.Inlay[] now = Inlays.positions(piece());
        for (int p = 0; p < Inlays.POSITIONS; p++) inlays.setItem(p, now[p] == null || piece().isEmpty() ? ItemStack.EMPTY : new ItemStack(now[p].item()));
        loading = false;
    }

    private class InlaySlot extends Slot {
        private final int position;

        InlaySlot(int position) {
            super(inlays, position, AT[position][0], AT[position][1]);
            this.position = position;
        }

        /** Only into an empty position the piece really has; an occupied one must never accept, or vanilla would swap the old inlay onto the cursor. */
        @Override
        public boolean mayPlace(ItemStack stack) {
            Inlays.Inlay inlay = Inlays.from(stack);
            return inlay != null && !hasItem() && !piece().isEmpty() && Inlays.canSet(piece(), position, inlay);
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public void set(ItemStack stack) {
            super.set(stack);
            if (loading || stack.isEmpty()) return;
            Inlays.Inlay inlay = Inlays.from(stack);
            if (inlay == null || !Inlays.set(piece(), position, inlay)) {
                load(); // not something this position takes after all: show what is really there
                return;
            }
            if (Nothing.is(piece())) { // the last piece of the secret: it is no longer a tool with inlays
                tool.setItem(0, Nothing.sword());
                access.execute((level, pos) -> level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1f, 0.5f));
            }
            tool.setChanged();
            access.execute((level, pos) -> level.playSound(null, pos, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 0.6f, 1.4f));
        }
    }

    /** A click on a set inlay with a punch on the cursor knocks that inlay out, for good. */
    @Override
    public void clicked(int slotIndex, int button, ContainerInput input, Player player) {
        if (input == ContainerInput.PICKUP && slotIndex >= FIRST_INLAY && slotIndex < FIRST_INVENTORY && getCarried().is(Forge.PUNCH.get())
                && getSlot(slotIndex).hasItem() && !piece().isEmpty()) {
            if (!Inlays.remove(piece(), slotIndex - FIRST_INLAY).isEmpty()) {
                tool.setChanged();
                if (player.level() instanceof ServerLevel level) {
                    getCarried().hurtAndBreak(1, level, player, item -> {});
                    access.execute((l, pos) -> l.playSound(null, pos, SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.4f, 1.8f));
                }
            }
            return;
        }
        super.clicked(slotIndex, button, input, player);
    }

    /** Shift-click moves the piece on and off the bench. Inlays are placed by hand, in the slot the player chooses. */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = getSlot(index);
        if (!slot.hasItem() || (index >= FIRST_INLAY && index < FIRST_INVENTORY)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), before = stack.copy();
        if (index == TOOL) {
            if (!moveItemStackTo(stack, FIRST_INVENTORY, slots.size(), true)) return ItemStack.EMPTY;
        } else if (Inlays.typeOf(stack) == null || getSlot(TOOL).hasItem() || !moveItemStackTo(stack, TOOL, TOOL + 1, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return before;
    }

    /** The piece goes back to the player. The inlay slots only showed what is in it, so they are emptied, not dropped. */
    @Override
    public void removed(Player player) {
        super.removed(player);
        loading = true;
        inlays.clearContent();
        access.execute((level, pos) -> clearContainer(player, tool));
        loading = false;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, Forge.SETTING_BENCH.get());
    }
}
