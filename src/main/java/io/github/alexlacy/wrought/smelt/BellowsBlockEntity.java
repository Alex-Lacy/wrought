package io.github.alexlacy.wrought.smelt;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Holds the bellows' picked speed. */
public class BellowsBlockEntity extends BlockEntity implements MenuProvider {
    public static final int DEFAULT_SPEED = 3;
    private int speed = DEFAULT_SPEED;

    public BellowsBlockEntity(BlockPos pos, BlockState state) {
        super(BloomeryContent.BELLOWS_BE.get(), pos, state);
    }

    public int maxSpeed() {
        return getBlockState().getBlock() instanceof BellowsBlock b ? b.maxSpeed() : 5;
    }

    /** The picked speed, 1 to the bellows' max. */
    public int speed() {
        return Math.max(1, Math.min(maxSpeed(), speed));
    }

    public void setSpeed(int s) {
        speed = Math.max(1, Math.min(maxSpeed(), s));
        setChanged();
    }

    final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            return i == BellowsMenu.SPEED ? speed() : i == BellowsMenu.MAX ? maxSpeed() : i == BellowsMenu.POWERED
                    ? (getBlockState().getValue(BellowsBlock.POWERED) ? 1 : 0) : 0;
        }

        @Override
        public void set(int i, int value) {}

        @Override
        public int getCount() {
            return BellowsMenu.DATA;
        }
    };

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        speed = in.getIntOr("speed", DEFAULT_SPEED);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("speed", speed);
    }

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new BellowsMenu(id, inventory, data, ContainerLevelAccess.create(level, worldPosition), this);
    }
}
