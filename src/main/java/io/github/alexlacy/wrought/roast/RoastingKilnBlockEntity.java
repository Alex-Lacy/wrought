package io.github.alexlacy.wrought.roast;

import io.github.alexlacy.wrought.chem.RoastConfig;
import io.github.alexlacy.wrought.ore.OreComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * The roasting kiln's 54 slots and its clock. While a block in {@code #wrought:kiln_heat_sources} is under it (lit, for
 * campfires), each slot keeps its own clock from when its piece went in, and every {@code kiln_ticks_per_step} heated
 * ticks the piece gets one heat step. It remembers the game time it last ran, so after its chunk was unloaded it applies the missing hours, if the heat is still there. Pieces with
 * nothing left to react are skipped. The slots are not a {@link net.minecraft.world.Container} on the block, so hoppers
 * can't reach them.
 */
public class RoastingKilnBlockEntity extends BlockEntity implements MenuProvider {
    public static final int SIZE = 54;
    public static final TagKey<Block> HEAT_SOURCES = TagKey.create(net.minecraft.core.registries.Registries.BLOCK, io.github.alexlacy.wrought.Wrought.id("kiln_heat_sources"));
    /** Most heat steps one tick applies to a slot when catching up; the rest follow on the next ticks. */
    static final int MAX_STEPS_PER_TICK = 800;

    final SimpleContainer items = new SimpleContainer(SIZE) {
        @Override
        public void setChanged() {
            super.setChanged();
            RoastingKilnBlockEntity.this.setChanged();
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            // A different piece in the slot starts its own clock; roasting changes a piece in place and keeps it.
            if (stack != getItem(slot)) clock[slot] = 0;
            super.setItem(slot, stack);
        }
    };
    private static final long NEVER = Long.MIN_VALUE;
    /** Game time this kiln last ran, or {@link #NEVER} before its first tick. */
    long lastTime = NEVER;
    /** Per slot: heated ticks since the piece went in or since its last heat step. */
    final long[] clock = new long[SIZE];

    public RoastingKilnBlockEntity(BlockPos pos, BlockState state) {
        super(RoastingContent.ROASTING_KILN_BE.get(), pos, state);
    }

    public ItemStack getItem(int slot) {
        return items.getItem(slot);
    }

    public void setItem(int slot, ItemStack stack) {
        items.setItem(slot, stack);
    }

    /** Whether the block under the kiln is a heat source, and lit if it can be. */
    public static boolean heated(Level level, BlockPos kiln) {
        BlockState under = level.getBlockState(kiln.below());
        if (!under.is(HEAT_SOURCES)) return false;
        return !under.hasProperty(BlockStateProperties.LIT) || under.getValue(BlockStateProperties.LIT);
    }

    public boolean heated() {
        return level != null && heated(level, worldPosition);
    }

    void serverTick(ServerLevel level) {
        long now = level.getGameTime();
        long elapsed = lastTime == NEVER ? 0 : Math.max(0, now - lastTime);
        lastTime = now;
        boolean heated = heated(level, worldPosition);
        BlockState state = getBlockState();
        if (state.hasProperty(RoastingKilnBlock.LIT) && state.getValue(RoastingKilnBlock.LIT) != heated)
            level.setBlock(worldPosition, state.setValue(RoastingKilnBlock.LIT, heated), Block.UPDATE_ALL);
        if (!heated) return;
        RoastConfig config = RoastingSettings.get();
        var reactions = RoastReactions.sorted(level.registryAccess());
        boolean changed = false;
        for (int i = 0; i < SIZE; i++) {
            ItemStack s = items.getItem(i);
            // Each piece keeps its own clock: nothing happens until a full step has passed since it went in.
            if (s.isEmpty() || !Roaster.active(s, reactions)) {
                clock[i] = 0;
                continue;
            }
            clock[i] += elapsed;
            long steps = Math.min(MAX_STEPS_PER_TICK, clock[i] / config.kilnTicksPerStep());
            if (steps <= 0) continue;
            clock[i] -= steps * config.kilnTicksPerStep();
            changed |= Roaster.roast(s, config.kilnTempC(), (int) steps, level.registryAccess());
        }
        if (changed) items.setChanged();
        setChanged();
    }

    /** How far slot {@code slot}'s piece is to its next heat step, 0 to {@link RoastingKilnMenu#PROGRESS_FULL}, or -1 if it isn't cooking. */
    int slotProgress(int slot) {
        if (level == null || !heated()) return -1;
        if (!Roaster.active(items.getItem(slot), RoastReactions.sorted(level.registryAccess()))) return -1;
        return (int) Math.min(RoastingKilnMenu.PROGRESS_FULL, clock[slot] * RoastingKilnMenu.PROGRESS_FULL / RoastingSettings.get().kilnTicksPerStep());
    }

    /** Moves the kiln's clock back, as if its chunk had been unloaded for this many ticks. For tests. */
    public void rewind(long ticks) {
        if (level == null) return;
        lastTime = (lastTime == NEVER ? level.getGameTime() : lastTime) - ticks;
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
        for (int i = 0; i < SIZE; i++) items.setItem(i, list.get(i));
        lastTime = in.getLongOr("last_time", NEVER);
        int[] saved = in.getIntArray("clocks").orElse(new int[0]);
        for (int i = 0; i < SIZE; i++) clock[i] = i < saved.length ? saved[i] : 0;
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        NonNullList<ItemStack> list = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        for (int i = 0; i < SIZE; i++) list.set(i, items.getItem(i));
        ContainerHelper.saveAllItems(out, list);
        out.putLong("last_time", lastTime);
        int[] clocks = new int[SIZE];
        for (int i = 0; i < SIZE; i++) clocks[i] = (int) Math.min(Integer.MAX_VALUE, clock[i]);
        out.putIntArray("clocks", clocks);
    }

    /** What the menu keeps in step: whether it is heated, and the kiln temperature. */
    final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            return switch (i) {
                case RoastingKilnMenu.HEATED -> heated() ? 1 : 0;
                case RoastingKilnMenu.TEMP -> (int) Math.round(RoastingSettings.get().kilnTempC());
                default -> i >= RoastingKilnMenu.SLOT_PROGRESS && i < RoastingKilnMenu.DATA ? slotProgress(i - RoastingKilnMenu.SLOT_PROGRESS) : 0;
            };
        }

        @Override
        public void set(int i, int value) {}

        @Override
        public int getCount() {
            return RoastingKilnMenu.DATA;
        }
    };

    @Override
    public Component getDisplayName() {
        return Component.translatable("container.wrought.roasting_kiln");
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new RoastingKilnMenu(id, inventory, items, data, ContainerLevelAccess.create(level, worldPosition));
    }
}
