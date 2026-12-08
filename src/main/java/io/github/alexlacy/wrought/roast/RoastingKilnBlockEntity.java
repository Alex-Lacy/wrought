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
 * campfires), every {@code kiln_ticks_per_hour} ticks it applies one heat step to every piece. It remembers the game time
 * it last ran, so after its chunk was unloaded it applies the missing hours, if the heat is still there. Pieces with
 * nothing left to react are skipped. The slots are not a {@link net.minecraft.world.Container} on the block, so hoppers
 * can't reach them.
 */
public class RoastingKilnBlockEntity extends BlockEntity implements MenuProvider {
    public static final int SIZE = 54;
    public static final TagKey<Block> HEAT_SOURCES = TagKey.create(net.minecraft.core.registries.Registries.BLOCK, io.github.alexlacy.wrought.Wrought.id("kiln_heat_sources"));
    /** Most hours one tick applies when catching up; the rest follow on the next ticks. */
    static final int MAX_HOURS_PER_TICK = 200;

    final SimpleContainer items = new SimpleContainer(SIZE) {
        @Override
        public void setChanged() {
            super.setChanged();
            RoastingKilnBlockEntity.this.setChanged();
        }
    };
    private static final long NEVER = Long.MIN_VALUE;
    /** Game time this kiln last ran, or {@link #NEVER} before its first tick. */
    long lastTime = NEVER;
    /** Heated ticks not yet turned into a heat step. */
    long progress;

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
        progress += elapsed;
        long hours = Math.min(MAX_HOURS_PER_TICK, progress / config.kilnTicksPerHour());
        if (hours <= 0) {
            setChanged();
            return;
        }
        progress -= hours * config.kilnTicksPerHour();
        roastAll(level, (int) hours, config);
        setChanged();
    }

    void roastAll(ServerLevel level, int hours, RoastConfig config) {
        boolean changed = false;
        for (int i = 0; i < SIZE; i++) {
            ItemStack s = items.getItem(i);
            if (s.isEmpty() || !s.has(OreComponents.ASSAY.get())) continue;
            changed |= Roaster.roast(s, config.kilnTempC(), hours, level.registryAccess());
        }
        if (changed) items.setChanged();
    }

    /** Bit n set when slot 16 * group + n holds a piece that still has something to react. */
    int activeBits(int group) {
        if (level == null) return 0;
        var reactions = RoastReactions.sorted(level.registryAccess());
        int bits = 0;
        for (int n = 0; n < 16; n++) {
            int slot = group * 16 + n;
            if (slot < SIZE && Roaster.active(items.getItem(slot), reactions)) bits |= 1 << n;
        }
        return (short) bits;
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
        progress = in.getLongOr("progress", 0L);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        NonNullList<ItemStack> list = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        for (int i = 0; i < SIZE; i++) list.set(i, items.getItem(i));
        ContainerHelper.saveAllItems(out, list);
        out.putLong("last_time", lastTime);
        out.putLong("progress", progress);
    }

    /** What the menu keeps in step: whether it is heated, and the kiln temperature. */
    final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            return switch (i) {
                case RoastingKilnMenu.HEATED -> heated() ? 1 : 0;
                case RoastingKilnMenu.TEMP -> (int) Math.round(RoastingSettings.get().kilnTempC());
                case RoastingKilnMenu.PROGRESS -> (int) Math.min(RoastingKilnMenu.PROGRESS_FULL,
                        progress * RoastingKilnMenu.PROGRESS_FULL / RoastingSettings.get().kilnTicksPerHour());
                default -> i >= RoastingKilnMenu.ACTIVE && i < RoastingKilnMenu.DATA ? activeBits(i - RoastingKilnMenu.ACTIVE) : 0;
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
