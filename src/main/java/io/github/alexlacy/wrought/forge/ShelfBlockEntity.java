package io.github.alexlacy.wrought.forge;

import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;

/**
 * Two pieces by the fire. Twice a second each is driven towards its place's temperature (a share of the hearth's:
 * 85% in the fire, 22% on the ledge) and takes what that heat does to it ({@link Thermal#soak}): temper, anneal, lose
 * a quench, or, past its solidus, slump into a cake. The pieces are shown as item displays lying on the shelf, which
 * glow by the same tint as items in the hand.
 */
public class ShelfBlockEntity extends BlockEntity {
    static final String TAG = "wrought_shelf_piece";
    static final double[] SHARE = {0.85, 0.22};
    /** Seconds for a piece to come up to its place's heat. */
    static final double[] TAU = {6, 12};

    final ItemStack[] items = {ItemStack.EMPTY, ItemStack.EMPTY};
    private int tick;

    public ShelfBlockEntity(BlockPos pos, BlockState state) {
        super(Forge.SHELF_BE.get(), pos, state);
    }

    /** Pieces of metal: heads, ingots, cakes. */
    static boolean heatable(ItemStack s) {
        return s.getItem() instanceof PartItem && s.has(Forge.METAL.get());
    }

    void put(int slot, ItemStack stack) {
        items[slot] = stack;
        setChanged();
        show();
    }

    ItemStack take(int slot) {
        ItemStack s = items[slot];
        items[slot] = ItemStack.EMPTY;
        setChanged();
        show();
        return s;
    }

    /** The hottest hearth beside the shelf (C), or air. */
    double hearthTemperature() {
        double t = Heat.AIR;
        if (level != null) for (Direction d : Direction.Plane.HORIZONTAL)
            if (level.getBlockEntity(worldPosition.relative(d)) instanceof HearthBlockEntity h) t = Math.max(t, h.temperature());
        return t;
    }

    double placeTemperature(int slot) {
        return Heat.AIR + (hearthTemperature() - Heat.AIR) * SHARE[slot];
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ShelfBlockEntity be) {
        if (++be.tick % 10 != 0) return;
        long now = level.getGameTime();
        boolean changed = false;
        for (int i = 0; i < 2; i++) {
            ItemStack s = be.items[i];
            if (s.isEmpty()) continue;
            Metal m = s.get(Forge.METAL.get());
            if (m == null) continue;
            Heat h = s.get(Forge.HEAT.get());
            double current = h == null ? Heat.AIR : h.at(now);
            double target = be.placeTemperature(i);
            // the fire slot follows the fire both ways, so an overshoot settles within seconds of easing off; the ledge only
            // ever heats, and keeps the hottest heat (what tempering goes by)
            double next = i == 0 || target > current ? target + (current - target) * Math.exp(-0.5 / TAU[i]) : current;
            if (h == null && target < Heat.COLD) continue; // cold piece by a cold hearth: nothing happens
            if (s.is(Forge.PACKED_POT.get())) { // a cementation pot bakes; what is inside is not worked by the heat
                Cementation.bake(s, next);
                if (next >= Heat.COLD || target >= Heat.COLD) s.set(Forge.HEAT.get(), new Heat((float) next, now));
                else s.remove(Forge.HEAT.get());
                changed = true;
                continue;
            }
            Metal soaked = Thermal.soak(m, next, 0.5);
            double solidus = m.meltingRange()[0];
            if (!Double.isNaN(solidus) && next >= solidus) {
                // too hot: it loses its shape and runs into a cake of the same metal
                int nuggets = MetalSources.of(s).map(MetalSources.Charge::nuggets).orElse(9);
                be.items[i] = Forge.cake(Metal.cast(soaked.composition(), soaked.inclusions()), nuggets, next, now);
                level.playSound(null, pos, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.8f, 0.6f);
            } else {
                if (!soaked.equals(m)) s.set(Forge.METAL.get(), soaked);
                Polish.heated(s, next);
                // while it is warming, keep the heat even below "cold" so that it can climb
                if (next >= Heat.COLD || target >= Heat.COLD) s.set(Forge.HEAT.get(), new Heat((float) next, now));
                else s.remove(Forge.HEAT.get());
            }
            changed = true;
        }
        if (changed) be.setChanged();
        if (changed || be.tick % 100 == 0) be.show(); // the periodic look only repairs the displays: nothing to save
    }

    public Component status() {
        return Component.literal(String.format(Locale.ROOT, "Forge shelf: in the fire %.0f C (%s), on the ledge %.0f C", placeTemperature(0),
                Heat.describe(placeTemperature(0)), placeTemperature(1)));
    }

    // ----- the pieces as displays -----

    private Display.ItemDisplay find(ServerLevel level, int slot) {
        List<Display.ItemDisplay> found = level.getEntitiesOfClass(Display.ItemDisplay.class, new AABB(worldPosition).inflate(0.1),
                d -> d.entityTags().contains(TAG) && d.entityTags().contains(TAG + slot));
        for (int i = 1; i < found.size(); i++) found.get(i).discard();
        return found.isEmpty() ? null : found.getFirst();
    }

    /** Makes the displays match the stored pieces. */
    void show() {
        if (!(level instanceof ServerLevel sl)) return;
        Direction f = getBlockState().getValue(ShelfBlock.FACING);
        for (int i = 0; i < 2; i++) {
            Display.ItemDisplay d = find(sl, i);
            if (items[i].isEmpty()) {
                if (d != null) d.discard();
                continue;
            }
            if (d == null) {
                double off = i == 0 ? 0.24 : -0.24;
                d = spawn(sl, worldPosition.getX() + 0.5 + off * f.getStepX(), worldPosition.getY() + 0.52, worldPosition.getZ() + 0.5 + off * f.getStepZ(), 0.42f);
                if (d == null) continue;
                d.addTag(TAG);
                d.addTag(TAG + i);
                sl.addFreshEntity(d);
            }
            d.getSlot(0).set(items[i].copy());
        }
    }

    /** An item display lying flat. */
    static Display.ItemDisplay spawn(ServerLevel level, double x, double y, double z, float scale) {
        CompoundTag tag = new CompoundTag();
        CompoundTag tr = new CompoundTag();
        tr.put("left_rotation", floats(-0.7071068f, 0, 0, 0.7071068f));
        tr.put("right_rotation", floats(0, 0, 0, 1));
        tr.put("translation", floats(0, 0, 0));
        tr.put("scale", floats(scale, scale, scale));
        tag.put("transformation", tr);
        tag.putString("item_display", "fixed");
        var e = EntityType.create(EntityTypes.ITEM_DISPLAY, TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag), level, EntitySpawnReason.COMMAND).orElse(null);
        if (!(e instanceof Display.ItemDisplay d)) return null;
        d.setPos(x, y, z);
        return d;
    }

    private static ListTag floats(float... v) {
        ListTag l = new ListTag();
        for (float f : v) l.add(FloatTag.valueOf(f));
        return l;
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (level == null) return;
        for (int i = 0; i < 2; i++) {
            if (!items[i].isEmpty()) Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, items[i]);
            items[i] = ItemStack.EMPTY;
        }
        if (level instanceof ServerLevel sl) for (int i = 0; i < 2; i++) {
            var d = find(sl, i);
            if (d != null) d.discard();
        }
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        items[0] = in.read("inner", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        items[1] = in.read("outer", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.store("inner", ItemStack.OPTIONAL_CODEC, items[0]);
        out.store("outer", ItemStack.OPTIONAL_CODEC, items[1]);
    }
}
