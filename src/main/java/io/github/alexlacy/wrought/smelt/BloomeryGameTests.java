package io.github.alexlacy.wrought.smelt;

import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.chem.BloomeryConfig;
import io.github.alexlacy.wrought.metal.HearthSplit;
import io.github.alexlacy.wrought.ore.OreComponents;
import io.github.alexlacy.wrought.ore.OreGameTests;
import io.github.alexlacy.wrought.ore.OreType;
import io.github.alexlacy.wrought.sort.Sorter;
import io.github.alexlacy.wrought.sort.SortingSettings;
import java.util.Map;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/** In-game checks for the bloomery and bellows. */
public final class BloomeryGameTests {
    private BloomeryGameTests() {}

    public static void register(RegisterGameTestsEvent event, Holder<TestEnvironmentDefinition<?>> env) {
        OreGameTests.add(event, env, "bloomery_smelts_bog_iron_into_a_bloom", BloomeryGameTests::smelt);
        OreGameTests.add(event, env, "bloomery_needs_powered_bellows", BloomeryGameTests::bellowsPower);
        OreGameTests.add(event, env, "roasting_opens_pores", BloomeryGameTests::porosity);
        OreGameTests.add(event, env, "bloomery_shaft_holds_until_lit", BloomeryGameTests::holdsUntilLit);
    }

    static void check(GameTestHelper helper, boolean ok, String message) {
        if (!ok) throw helper.assertionException(Component.literal(message));
    }

    static ItemStack piece(GameTestHelper helper, String type, int seed) {
        var holder = helper.getLevel().registryAccess().lookupOrThrow(OreType.REGISTRY).getOrThrow(ResourceKey.create(OreType.REGISTRY, Wrought.id(type)));
        return Sorter.pieces(holder, new Random(seed), SortingSettings.get()).getFirst().copyWithCount(1);
    }

    static BloomeryBlockEntity build(GameTestHelper helper, boolean powered) {
        BlockPos lower = new BlockPos(1, 1, 1);
        helper.setBlock(lower, BloomeryContent.BLOOMERY.get().defaultBlockState());
        helper.setBlock(lower.above(), BloomeryContent.BLOOMERY.get().defaultBlockState().setValue(BloomeryBlock.HALF, DoubleBlockHalf.UPPER));
        // bellows west of the hearth, nozzle east into it
        helper.setBlock(lower.west(), BloomeryContent.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, Direction.EAST)
                .setValue(BellowsBlock.POWERED, powered));
        return (BloomeryBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(lower));
    }

    static double fe(Map<String, Double> grams) {
        return grams.getOrDefault("Fe", 0.0);
    }

    static double feIn(ItemStack s) {
        MetalStack m = s.get(BloomeryContent.METAL.get());
        return m == null ? 0 : fe(m.elementGrams());
    }

    /** Every gram of iron in the hearth, its pending frozen products and its output slots (the bloom slot mirrors the bloom). */
    static double ironAccounted(BloomeryBlockEntity be) {
        double g = fe(be.bloom) + fe(be.pool) + fe(be.slag) + fe(be.matte) + feIn(be.pendingCake) + feIn(be.pendingSlag) + feIn(be.pendingMatte);
        for (int slot : new int[] {BloomeryBlockEntity.OUT_CAKE, BloomeryBlockEntity.OUT_SLAG, BloomeryBlockEntity.OUT_MATTE}) g += feIn(be.getItem(slot));
        return g;
    }

    /** Speed 3, 20 bog iron layers of 1 piece + 2 charcoal: one bloom, in about 10 minutes, with every gram of iron accounted for. */
    static void smelt(GameTestHelper helper) {
        BloomeryConfig c = BloomerySettings.get();
        BloomeryBlockEntity be = build(helper, true);
        be.smeltLog = new java.util.ArrayList<>();
        check(helper, be.bellowsSpeed() == BellowsBlockEntity.DEFAULT_SPEED, "a powered bellows should blow at speed 3, got " + be.bellowsSpeed());
        var level = helper.getLevel();
        // preheat on a shaft of charcoal, the fuel slot keeping it full
        for (int l = 0; l < BloomeryBlockEntity.LAYERS; l++) be.setItem(BloomeryBlockEntity.charcoal(l), new ItemStack(Items.CHARCOAL, 4));
        be.setItem(BloomeryBlockEntity.FUEL, new ItemStack(Items.CHARCOAL, 64));
        check(helper, be.light(), "a shaft with charcoal should light");
        int preheat = 0;
        while (be.temperature() < 1100 && preheat < 20 * 60 * 10) {
            be.serverTick(level);
            preheat++;
        }
        check(helper, be.temperature() >= 1100, "the hearth should preheat past 1,100 °C, got " + Math.round(be.temperature()));
        be.setItem(BloomeryBlockEntity.FUEL, ItemStack.EMPTY);
        // charge 20 layers as the top empties, then burn down
        double feIn = 0;
        int charged = 0, ticks = 0, done = -1, first = -1;
        while (ticks < 20 * 60 * 30) {
            boolean topEmpty = true;
            for (int i = 0; i < BloomeryBlockEntity.PER_LAYER; i++) topEmpty &= be.getItem(i).isEmpty();
            if (topEmpty && charged < 20) {
                ItemStack p = piece(helper, "bog_iron", 100 + charged);
                var a = p.get(OreComponents.ASSAY.get());
                feIn += a.element("Fe") * c.ingotKg() * 1000 / a.metalShare();
                be.setItem(BloomeryBlockEntity.piece(0, 0), p);
                be.setItem(BloomeryBlockEntity.charcoal(0), new ItemStack(Items.CHARCOAL, 2));
                charged++;
            }
            be.serverTick(level);
            ticks++;
            if (first < 0 && !be.smeltLog.isEmpty()) first = ticks;
            if (charged == 20 && done < 0) {
                boolean empty = true;
                for (int s = 0; s < BloomeryBlockEntity.LAYER_SLOTS; s++)
                    if (BloomeryMenu.isPiece(be.getItem(s))) empty = false;
                if (empty) done = ticks;
            }
            if (done >= 0) break;
        }
        check(helper, done > 0, "all 20 pieces should reach the hearth");
        // once the shaft is full of charge, a layer reaches the hearth every 2 charcoal at speed 3: 20 in about 10 minutes
        double minutes = (done - first) / 1200.0 * 20 / 19;
        check(helper, minutes > 8.5 && minutes < 11.5, String.format("20 layers should smelt in about 10 minutes, took %.1f", minutes));
        ItemStack bloom = be.getItem(BloomeryBlockEntity.OUT_BLOOM);
        check(helper, bloom.is(BloomeryContent.BLOOM.get()), "the bloom slot should hold a bloom, got " + bloom);
        MetalStack m = bloom.get(BloomeryContent.METAL.get());
        check(helper, m != null && m.composition().getOrDefault("Fe", 0.0) > 0.9, "the bloom should be mostly iron: " + m);
        double kept = fe(be.bloom) / feIn;
        Wrought.LOGGER.info("[wrought] bloomery test pieces: {}; Fe bloom {} pool {} pending cake {} cake slot {}", be.smeltLog, Math.round(fe(be.bloom)), Math.round(fe(be.pool)), Math.round(feIn(be.pendingCake)), Math.round(feIn(be.getItem(BloomeryBlockEntity.OUT_CAKE))));
        check(helper, kept > 0.3 && kept < 0.95, String.format("the bloom should keep a fair share of the iron, kept %.0f%%", 100 * kept));
        double accounted = ironAccounted(be);
        check(helper, Math.abs(accounted - feIn) < 1e-3 * feIn,
                String.format("iron in %.1f g should all be in bloom, pool, slag or matte, found %.1f g", feIn, accounted));
        // taking the bloom empties the hearth's solid metal
        be.bloomTaken(bloom.copy());
        be.setItem(BloomeryBlockEntity.OUT_BLOOM, ItemStack.EMPTY);
        check(helper, HearthSplit.total(be.bloom) < 1, "taking the bloom should leave no bloom behind");
        Wrought.LOGGER.info("[wrought] bloomery test: {} min, bloom {} g, iron kept {}%, slag in bloom {}%", String.format("%.1f", minutes),
                Math.round(m.grams()), Math.round(100 * kept), Math.round(m.slagPct()));
        helper.succeed();
    }

    /** No signal, no air: the bellows is idle and the hearth only smoulders toward its no-air heat. */
    static void bellowsPower(GameTestHelper helper) {
        BloomeryBlockEntity be = build(helper, false);
        check(helper, be.bellowsSpeed() == 0, "an unpowered bellows should not blow");
        be.setItem(BloomeryBlockEntity.charcoal(5), new ItemStack(Items.CHARCOAL, 4));
        be.light();
        for (int t = 0; t < 1200 * 10; t++) be.serverTick(helper.getLevel());
        check(helper, be.temperature() < BloomerySettings.get().tooColdC(), "without air the hearth should stay below 900 °C, got " + Math.round(be.temperature()));
        helper.succeed();
    }

    /** Sorting sets a piece's porosity; roasting off its water raises it. */
    static void porosity(GameTestHelper helper) {
        ItemStack p = piece(helper, "bog_iron", 3);
        Float before = p.get(OreComponents.POROSITY.get());
        check(helper, before != null && before > 0.05 && before < 0.5, "a sorted bog iron piece should be porous, got " + before);
        io.github.alexlacy.wrought.roast.Roaster.roast(p, 750, 20, helper.getLevel().registryAccess());
        float after = p.get(OreComponents.POROSITY.get());
        check(helper, after > before + 0.05, "roasting should open pores: " + before + " -> " + after);
        helper.succeed();
    }

    /**
     * Ore with no charcoal stays in the shaft while the bloomery is unlit, even with a hot hearth. Lit, an ore-only
     * bottom layer waits 1 charcoal's burn before it sinks; its own charcoal counts as 0 in the mix.
     */
    static void holdsUntilLit(GameTestHelper helper) {
        BloomeryBlockEntity be = build(helper, true);
        be.smeltLog = new java.util.ArrayList<>();
        be.temp = 1300;
        var level = helper.getLevel();
        for (int l = 0; l < BloomeryBlockEntity.LAYERS; l++)
            for (int i = 0; i < 2; i++) {
                be.setItem(BloomeryBlockEntity.piece(l, i), piece(helper, "bog_iron", 10 * l + i));
                be.serverTick(level);
            }
        for (int t = 0; t < 200; t++) be.serverTick(level);
        check(helper, pieces(be) == 12 && be.smeltLog.isEmpty(), "unlit, all 12 pieces should stay in the shaft, found " + pieces(be));
        // charcoal in the upper layers only: light it, and the ore-only bottom layer sinks after 1 charcoal's burn
        for (int l = 0; l < BloomeryBlockEntity.LAYERS - 1; l++) be.setItem(BloomeryBlockEntity.charcoal(l), new ItemStack(Items.CHARCOAL, 4));
        check(helper, be.light(), "it should light");
        BloomeryConfig c = BloomerySettings.get();
        int oneCharcoal = (int) Math.ceil(c.charcoalKg() / c.burn(be.bellowsSpeed()) * c.ticksPerGameHour());
        for (int t = 0; t < oneCharcoal - 2; t++) be.serverTick(level);
        check(helper, pieces(be) == 12, "the ore-only bottom layer should wait 1 charcoal's burn, " + oneCharcoal + " ticks");
        for (int t = 0; t < 4; t++) be.serverTick(level);
        check(helper, pieces(be) == 10 && be.smeltLog.size() == 2, "then its 2 pieces should sink and smelt, found " + pieces(be) + " in the shaft");
        helper.succeed();
    }

    static int pieces(BloomeryBlockEntity be) {
        int n = 0;
        for (int s = 0; s < BloomeryBlockEntity.LAYER_SLOTS; s++) if (BloomeryMenu.isPiece(be.getItem(s))) n++;
        return n;
    }
}
