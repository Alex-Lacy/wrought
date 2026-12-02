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
 * The setting bench's menu. A finished tool lies in the middle (a bare head is refused: only a finished tool is
 * inlaid); around it are its four possible head slots and, beyond each, the two floating slots a star there would open.
 *
 * <p>Nothing done here touches the tool until the confirm button is pressed. An inlay put in a slot only lies there,
 * and can be picked up again; a set inlay clicked with a punch on the cursor is only marked. Confirm sets every laid
 * inlay and knocks out every marked one, which destroys it (and, under a star, whatever floats there) and wears the
 * punch. Taking the tool away or closing the bench first gives the laid inlays back and forgets the marks, so a
 * misplaced nether star costs nothing.
 *
 * <p>The slots of inlays already set are a view of the tool's {@code wrought:inlays} component, not storage: they are
 * emptied without dropping anything when the tool leaves. Only the laid, unconfirmed inlays are real items.
 */
public class SettingMenu extends AbstractContainerMenu {
    public static final int TOOL = 0, FIRST_INLAY = 1, FIRST_INVENTORY = FIRST_INLAY + Inlays.POSITIONS;
    /** The confirm button's id (see {@link #clickMenuButton}). */
    public static final int CONFIRM = 0;
    /** Where the piece lies, and each position around it (left, top), for the menu and the screen alike. */
    public static final int TOOL_X = 80, TOOL_Y = 56;
    public static final int[][] AT = {
            {80, 34}, {102, 56}, {80, 78}, {58, 56},           // head slots: above, right, below, left
            {69, 14}, {91, 14}, {122, 45}, {122, 67},          // floating, under the star above and the star to the right
            {69, 98}, {91, 98}, {38, 45}, {38, 67}};           // and below, and to the left
    public static final int INVENTORY_Y = 130;

    private final ContainerLevelAccess access;
    private final Player owner;
    private final Container inlays = new SimpleContainer(Inlays.POSITIONS);
    /** One bit a position: an inlay laid there and not yet confirmed, and a set inlay marked for the punch. Kept in step with the screen. */
    private final net.minecraft.world.inventory.DataSlot laid = net.minecraft.world.inventory.DataSlot.standalone(), marked = net.minecraft.world.inventory.DataSlot.standalone();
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
        this.owner = inventory.player;
        addDataSlot(laid);
        addDataSlot(marked);
        addSlot(new Slot(tool, 0, TOOL_X, TOOL_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.getItem() instanceof ForgedToolItem;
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

    /** Whether an inlay lies in this position waiting for confirm. */
    public boolean laid(int position) {
        return (laid.get() >> position & 1) != 0;
    }

    /** Whether the set inlay in this position is marked to be punched out on confirm. */
    public boolean marked(int position) {
        return (marked.get() >> position & 1) != 0;
    }

    /** Whether the tool has this position, counting a star that is laid but not yet confirmed. */
    public boolean open(int position) {
        return !piece().isEmpty() && Inlays.usable(preview(), position);
    }

    /** Whether confirm would do anything. */
    public boolean pending() {
        return laid.get() != 0 || marked.get() != 0;
    }

    private boolean server() {
        return !owner.level().isClientSide();
    }

    /** The tool as it would be with everything laid on the bench set: what a further inlay is judged against. */
    private ItemStack preview() {
        ItemStack preview = piece().copy();
        for (int p = 0; p < Inlays.POSITIONS; p++) {
            Inlays.Inlay inlay = laid(p) ? Inlays.from(inlays.getItem(p)) : null;
            if (inlay != null) Inlays.force(preview, p, inlay);
        }
        return preview;
    }

    /** Hands the laid inlays back and forgets the marks: nothing was confirmed. */
    private void giveBack() {
        if (!server()) return;
        for (int p = 0; p < Inlays.POSITIONS; p++) {
            if (!laid(p)) continue;
            ItemStack back = inlays.removeItemNoUpdate(p);
            if (!back.isEmpty() && server()) owner.getInventory().placeItemBackInInventory(back, net.minecraft.util.Prediction.SERVER_ONLY);
        }
        laid.set(0);
        marked.set(0);
    }

    /** Shows the piece's inlays in the slots around it. A change of piece gives back whatever was laid for the last one. */
    private void load() {
        if (loading || !server()) return; // the screen's side is told what lies where
        loading = true;
        giveBack();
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

        /** Only into an empty position the tool would really have; an occupied one must never accept, or vanilla would swap the old inlay onto the cursor. */
        @Override
        public boolean mayPlace(ItemStack stack) {
            Inlays.Inlay inlay = Inlays.from(stack);
            return inlay != null && !hasItem() && !piece().isEmpty() && Inlays.canSet(preview(), position, inlay);
        }

        /** Only what was laid and not confirmed comes back out; a laid star stays while something is laid in the slots it would open. */
        @Override
        public boolean mayPickup(Player player) {
            if (!laid(position)) return false;
            if (position < Inlays.HEAD_SLOTS && Inlays.from(getItem()) == Inlays.Inlay.NETHER_STAR)
                for (int f = Inlays.HEAD_SLOTS + position * Inlays.PER_STAR; f < Inlays.HEAD_SLOTS + (position + 1) * Inlays.PER_STAR; f++) if (laid(f)) return false;
            return true;
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public void set(ItemStack stack) {
            super.set(stack);
            if (!loading && !stack.isEmpty() && server()) laid.set(laid.get() | 1 << position); // it lies there; the tool is not touched
        }
    }

    /** A slot emptied by hand is no longer laid. */
    @Override
    public void broadcastChanges() {
        if (server()) {
            int still = laid.get();
            for (int p = 0; p < Inlays.POSITIONS; p++) if (laid(p) && inlays.getItem(p).isEmpty()) still &= ~(1 << p);
            if (still != laid.get()) laid.set(still);
        }
        super.broadcastChanges();
    }

    /** A click on a set inlay with a punch on the cursor marks it to be knocked out (or takes the mark off again). */
    @Override
    public void clicked(int slotIndex, int button, ContainerInput input, Player player) {
        if (input == ContainerInput.PICKUP && slotIndex >= FIRST_INLAY && slotIndex < FIRST_INVENTORY && getCarried().is(Forge.PUNCH.get())
                && getSlot(slotIndex).hasItem() && !piece().isEmpty() && !laid(slotIndex - FIRST_INLAY)) {
            if (server()) {
                marked.set(marked.get() ^ 1 << slotIndex - FIRST_INLAY);
                access.execute((l, pos) -> l.playSound(null, pos, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 0.4f, 1.6f));
            }
            return;
        }
        super.clicked(slotIndex, button, input, player);
        if (server()) broadcastChanges(); // keeps the laid bits right between clicks, not only once a tick
    }

    /** The punch that will do the knocking out: on the cursor, or anywhere in the player's inventory. */
    private ItemStack punch(Player player) {
        if (getCarried().is(Forge.PUNCH.get())) return getCarried();
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) if (inventory.getItem(i).is(Forge.PUNCH.get())) return inventory.getItem(i);
        return ItemStack.EMPTY;
    }

    /** Confirm: only now is the tool changed. Marked inlays are punched out first, then every laid inlay is set. */
    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (id != CONFIRM || piece().isEmpty() || !pending()) return false;
        if (!server()) return true;
        ItemStack piece = piece();
        boolean punched = false, set = false;
        for (int p = 0; p < Inlays.POSITIONS; p++) {
            if (!marked(p)) continue;
            ItemStack punch = punch(player);
            if (punch.isEmpty()) {
                Forge.say(player, net.minecraft.network.chat.Component.literal("Knocking an inlay out takes a punch"), true);
                break;
            }
            if (Inlays.remove(piece, p).isEmpty()) continue;
            if (player.level() instanceof ServerLevel level) punch.hurtAndBreak(1, level, player, item -> {});
            punched = true;
        }
        marked.set(0);
        int charmAt = -1;
        for (int p = 0; p < Inlays.POSITIONS; p++) { // head slots come first, so a star is set before what floats under it
            if (!laid(p)) continue;
            if (Inlays.from(inlays.getItem(p)) == Inlays.Inlay.BEDROCK_CHARM) { // judged last, on the tool as everything else leaves it
                charmAt = p;
                continue;
            }
            ItemStack item = inlays.removeItemNoUpdate(p);
            Inlays.Inlay inlay = Inlays.from(item);
            if (inlay != null && Inlays.set(piece, p, inlay)) set = true;
            else if (!item.isEmpty()) player.getInventory().placeItemBackInInventory(item, net.minecraft.util.Prediction.SERVER_ONLY); // it no longer fits (its star was punched out): back to the player
        }
        if (charmAt >= 0) {
            ItemStack item = inlays.removeItemNoUpdate(charmAt);
            if (Bedrock.worthy(piece) && Inlays.set(piece, charmAt, Inlays.Inlay.BEDROCK_CHARM)) set = true;
            else {
                player.getInventory().placeItemBackInInventory(item, net.minecraft.util.Prediction.SERVER_ONLY);
                if (!Bedrock.worthy(piece)) Bedrock.unworthy(player);
            }
        }
        laid.set(0);
        if (Nothing.is(piece)) { // the last piece of the secret: it is no longer a tool with inlays
            tool.setItem(0, Nothing.sword());
            access.execute((level, pos) -> level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 1f, 0.5f));
        }
        tool.setChanged();
        if (punched) access.execute((l, pos) -> l.playSound(null, pos, SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.4f, 1.8f));
        if (set) access.execute((l, pos) -> l.playSound(null, pos, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 0.6f, 1.4f));
        broadcastChanges();
        return true;
    }

    /** Shift-click moves the tool on and off the bench, and a laid inlay back to the inventory. Inlays are laid by hand, in the slot the player chooses. */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = getSlot(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        if (index >= FIRST_INLAY && index < FIRST_INVENTORY && !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), before = stack.copy();
        if (index < FIRST_INVENTORY) {
            if (!moveItemStackTo(stack, FIRST_INVENTORY, slots.size(), true)) return ItemStack.EMPTY;
        } else if (!(stack.getItem() instanceof ForgedToolItem) || getSlot(TOOL).hasItem() || !moveItemStackTo(stack, TOOL, TOOL + 1, false)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return before;
    }

    /** The piece and anything laid but not confirmed go back to the player. The other inlay slots only showed what is in the tool, so they are emptied, not dropped. */
    @Override
    public void removed(Player player) {
        super.removed(player);
        loading = true;
        giveBack();
        inlays.clearContent();
        access.execute((level, pos) -> clearContainer(player, tool));
        loading = false;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, Forge.SETTING_BENCH.get());
    }
}
