package io.github.alexlacy.wrought.smelt;

import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.chem.BloomeryConfig;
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
        OreGameTests.add(event, env, "bloomery_charges_settle_and_fuel_stays_put", BloomeryGameTests::loading);
        OreGameTests.add(event, env, "bloomery_layer_rests_on_fuel_bed", BloomeryGameTests::restsOnFuelBed);
        OreGameTests.add(event, env, "bloomery_cools_gradually_when_fuel_runs_out", BloomeryGameTests::coolsGradually);
        OreGameTests.add(event, env, "bloomery_tap_runs_the_liquid_out", BloomeryGameTests::taps);
        OreGameTests.add(event, env, "bloomery_taps_slag_at_8_cm", BloomeryGameTests::tapsSlag);
        OreGameTests.add(event, env, "bloomery_copper_drips_from_the_shaft", BloomeryGameTests::drips);
    }

    /** One server tick, then the hearth's worker job (if one started) finished and taken in, so a test runs the same every time. */
    static void tick(BloomeryBlockEntity be, net.minecraft.server.level.ServerLevel level) {
        be.serverTick(level);
        be.finishJobForTest(level);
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
    static double ironAccounted(BloomeryBlockEntity be, net.minecraft.server.level.ServerLevel level) {
        double g = fe(be.hearthGramsForTest(level)) + feIn(be.pendingCake) + feIn(be.pendingSlag) + feIn(be.pendingMatte);
        for (int slot : new int[] {BloomeryBlockEntity.OUT_CAKE, BloomeryBlockEntity.OUT_SLAG, BloomeryBlockEntity.OUT_MATTE}) g += feIn(be.getItem(slot));
        return g;
    }

    /**
     * Speed 3, 20 bog iron layers of 1 piece + 2 charcoal, charged into the top row onto a shaft filled with charcoal:
     * one bloom in about 10 minutes (a layer drops every 2 charcoal), mostly iron, every gram of iron accounted for, and
     * taking it leaves no bloom behind.
     */
    static void smelt(GameTestHelper helper) {
        BloomeryBlockEntity be = build(helper, true);
        be.smeltLog = new java.util.ArrayList<>();
        check(helper, be.bellowsSpeed() == BellowsBlockEntity.DEFAULT_SPEED, "a powered bellows should blow at speed 3, got " + be.bellowsSpeed());
        var level = helper.getLevel();
        BloomeryConfig c = BloomerySettings.get();
        // fill the shaft with charcoal and preheat, keeping it filled
        be.setItem(BloomeryBlockEntity.FUEL, new ItemStack(Items.CHARCOAL, 64));
        check(helper, be.fillWithCharcoal(), "Fill with charcoal should fill the empty lower layers");
        for (int l = 0; l < BloomeryBlockEntity.LAYERS; l++)
            check(helper, be.getItem(BloomeryBlockEntity.charcoal(l)).getCount() == (l < BloomeryMenu.EDITABLE ? 0 : c.maxCharcoalPerLayer()),
                    "fill should put " + c.maxCharcoalPerLayer() + " charcoal in each layer below the top 2 only");
        check(helper, be.light(), "a shaft with charcoal should light");
        int preheat = 0;
        while (be.temperature() < 1100 && preheat < 20 * 60 * 10) {
            tick(be, level);
            be.setItem(BloomeryBlockEntity.FUEL, new ItemStack(Items.CHARCOAL, 64));
            be.fillWithCharcoal();
            be.setItem(BloomeryBlockEntity.FUEL, new ItemStack(Items.CHARCOAL, 64));
            preheat++;
        }
        check(helper, be.temperature() >= 1100, "the hearth should preheat past 1,100 °C, got " + Math.round(be.temperature()));
        // charge 20 layers into the top row as it empties; the fuel bed is kept stocked
        double feIn = 0;
        int charged = 0, ticks = 0, done = -1, first = -1;
        while (ticks < 20 * 60 * 40) {
            if (be.layerEmpty(0) && charged < 20) {
                ItemStack p = piece(helper, "bog_iron", 100 + charged);
                var a = p.get(OreComponents.ASSAY.get());
                feIn += a.element("Fe") * c.ingotKg() * 1000 / a.metalShare();
                be.setItem(BloomeryBlockEntity.piece(0, 0), p);
                be.setItem(BloomeryBlockEntity.charcoal(0), new ItemStack(Items.CHARCOAL, 2));
                charged++;
            }
            if (be.getItem(BloomeryBlockEntity.FUEL).getCount() < 32) be.setItem(BloomeryBlockEntity.FUEL, new ItemStack(Items.CHARCOAL, 64));
            tick(be, level);
            ticks++;
            if (first < 0 && !be.smeltLog.isEmpty()) first = ticks;
            if (charged == 20 && pieces(be) == 0) {
                done = ticks;
                break;
            }
        }
        check(helper, done > 0, "all 20 pieces should reach the hearth");
        double minutes = (done - first) / 1200.0 * 20 / 19;
        check(helper, minutes > 8.5 && minutes < 11.5, String.format("20 layers should smelt in about 10 minutes, took %.1f", minutes));
        ItemStack bloom = be.getItem(BloomeryBlockEntity.OUT_BLOOM);
        check(helper, bloom.is(BloomeryContent.BLOOM.get()), "the bloom slot should hold a bloom, got " + bloom);
        MetalStack m = bloom.get(BloomeryContent.METAL.get());
        check(helper, m != null && m.composition().getOrDefault("Fe", 0.0) > 0.9, "the bloom should be mostly iron: " + m);
        // the pieces still waiting for the worker join the hearth before the bloom is weighed
        for (int t = 0; t < 400; t++) tick(be, level);
        bloom = be.getItem(BloomeryBlockEntity.OUT_BLOOM);
        m = bloom.get(BloomeryContent.METAL.get());
        double kept = fe(be.bloomGrams()) / feIn;
        Wrought.LOGGER.info("[wrought] bloomery test pieces: {}; Fe bloom {} g, liquids {}, pending slag {} g", be.smeltLog, Math.round(fe(be.bloomGrams())),
                be.molten().stream().map(x -> x.kind() + " " + Math.round(x.totalGrams()) + " g").toList(), Math.round(feIn(be.pendingSlag)));
        check(helper, kept > 0.2 && kept < 0.98, String.format("the bloom should keep a fair share of the iron, kept %.0f%%", 100 * kept));
        double accounted = ironAccounted(be, level);
        check(helper, Math.abs(accounted - feIn) < 1e-3 * feIn,
                String.format("iron in %.1f g should all be in the hearth or its outputs, found %.1f g", feIn, accounted));
        // taking the bloom pulls it out of the hearth
        be.bloomTaken(bloom.copy());
        be.setItem(BloomeryBlockEntity.OUT_BLOOM, ItemStack.EMPTY);
        tick(be, level);
        tick(be, level);
        check(helper, be.bloomGrams().isEmpty() && be.getItem(BloomeryBlockEntity.OUT_BLOOM).isEmpty(), "taking the bloom should leave no bloom behind");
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
        for (int t = 0; t < 1200 * 10; t++) tick(be, helper.getLevel());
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
     * A charge loaded into the top row of a half-empty shaft settles onto the highest filled layer, and the fuel slot
     * never puts charcoal into a layer, lit or not.
     */
    static void loading(GameTestHelper helper) {
        BloomeryBlockEntity be = build(helper, true);
        var level = helper.getLevel();
        int bottom = BloomeryBlockEntity.LAYERS - 1;
        be.setItem(BloomeryBlockEntity.piece(bottom, 0), piece(helper, "bog_iron", 1));
        be.setItem(BloomeryBlockEntity.charcoal(bottom), new ItemStack(Items.CHARCOAL, 3));
        be.setItem(BloomeryBlockEntity.piece(bottom - 1, 0), piece(helper, "bog_iron", 2));
        be.setItem(BloomeryBlockEntity.charcoal(bottom - 1), new ItemStack(Items.CHARCOAL, 3));
        be.setItem(BloomeryBlockEntity.FUEL, new ItemStack(Items.CHARCOAL, 64));
        ItemStack charge = piece(helper, "bog_iron", 3);
        be.setItem(BloomeryBlockEntity.piece(0, 1), charge);
        be.setItem(BloomeryBlockEntity.charcoal(0), new ItemStack(Items.CHARCOAL, 2));
        for (int t = 0; t < 40; t++) tick(be, level);
        check(helper, be.layerEmpty(0) && be.getItem(BloomeryBlockEntity.piece(bottom - 2, 1)) == charge
                        && be.getItem(BloomeryBlockEntity.charcoal(bottom - 2)).getCount() == 2,
                "the charge should settle onto the highest filled layer, keeping its mix");
        check(helper, be.getItem(BloomeryBlockEntity.FUEL).getCount() == 64 && be.getItem(BloomeryBlockEntity.charcoal(bottom)).getCount() == 3,
                "unlit, the fuel slot should not touch any layer");
        // lit: the bottom layer's charcoal burns down; no layer's charcoal ever goes up while it stays in place
        check(helper, be.light(), "it should light");
        int[] before = new int[BloomeryBlockEntity.LAYERS];
        for (int t = 0; t < 1200 * 3; t++) {
            int sunk = be.smeltLog == null ? 0 : be.smeltLog.size();
            for (int l = 0; l < BloomeryBlockEntity.LAYERS; l++) before[l] = be.getItem(BloomeryBlockEntity.charcoal(l)).getCount();
            int piecesBefore = pieces(be);
            tick(be, level);
            if (pieces(be) != piecesBefore || be.layerEmpty(bottom)) continue;
            for (int l = 0; l < BloomeryBlockEntity.LAYERS; l++)
                check(helper, be.getItem(BloomeryBlockEntity.charcoal(l)).getCount() <= before[l], "the fuel slot should never add charcoal to layer " + (l + 1));
            if (be.getItem(BloomeryBlockEntity.FUEL).getCount() < 60) be.setItem(BloomeryBlockEntity.FUEL, new ItemStack(Items.CHARCOAL, 64));
        }
        helper.succeed();
    }

    /**
     * Ore with no charcoal stays in the shaft while unlit, even over a hot hearth. Lit on the fuel bed alone, the
     * ore-only bottom layer rests there while 1 charcoal burns, then sinks and smelts. With no charcoal anywhere it won't light.
     */
    static void restsOnFuelBed(GameTestHelper helper) {
        BloomeryBlockEntity be = build(helper, true);
        be.smeltLog = new java.util.ArrayList<>();
        be.temp = 1300;
        var level = helper.getLevel();
        int bottom = BloomeryBlockEntity.LAYERS - 1;
        for (int i = 0; i < 2; i++) be.setItem(BloomeryBlockEntity.piece(bottom, i), piece(helper, "bog_iron", 10 + i));
        check(helper, !be.light(), "with no charcoal anywhere it should not light");
        be.setItem(BloomeryBlockEntity.FUEL, new ItemStack(Items.CHARCOAL, 16));
        for (int t = 0; t < 200; t++) tick(be, level);
        check(helper, pieces(be) == 2 && be.smeltLog.isEmpty(), "unlit, the pieces should stay in the shaft, found " + pieces(be));
        check(helper, be.light(), "the fuel bed alone should light it");
        BloomeryConfig c = BloomerySettings.get();
        int oneCharcoal = (int) Math.ceil(c.charcoalKg() / c.burn(be.bellowsSpeed()) * c.ticksPerGameHour());
        for (int t = 0; t < oneCharcoal - 2; t++) tick(be, level);
        check(helper, pieces(be) == 2, "the ore-only bottom layer should rest 1 charcoal's burn, " + oneCharcoal + " ticks");
        for (int t = 0; t < 4; t++) tick(be, level);
        check(helper, pieces(be) == 0 && be.smeltLog.size() == 2, "then its 2 pieces should sink and smelt, found " + pieces(be) + " in the shaft");
        helper.succeed();
    }

    /**
     * The fuel runs out mid-smelt: the status reads Cooling, the hearth falls along the 4-minute lag curve, a hot piece
     * still smelts, the copper pool stays liquid until the hearth drops below its melting point and then freezes, the
     * status reads Cold once the hearth is under 100 °C, and the cold hearth's frozen copper comes out as a cake.
     */
    static void coolsGradually(GameTestHelper helper) {
        BloomeryBlockEntity be = build(helper, true);
        be.smeltLog = new java.util.ArrayList<>();
        var level = helper.getLevel();
        BloomeryConfig c = BloomerySettings.get();
        be.setItem(BloomeryBlockEntity.FUEL, new ItemStack(Items.CHARCOAL, 64));
        be.fillWithCharcoal();
        check(helper, be.light(), "it should light");
        for (int t = 0; t < 20 * 60 * 10 && be.temperature() < 1150; t++) {
            tick(be, level);
            be.setItem(BloomeryBlockEntity.FUEL, new ItemStack(Items.CHARCOAL, 64));
            be.fillWithCharcoal();
        }
        check(helper, be.temperature() >= 1150, "it should preheat past 1,150 °C, got " + Math.round(be.temperature()));
        // a liquid copper pool in the hearth
        // 3 kg: enough that a band stands clear of what the new bloom's pores soak up
        be.addToHearthForTest(Map.of("CU", 3000.0 / 63.546));
        tick(be, level);
        check(helper, be.molten().stream().anyMatch(m -> m.kind().equals("metal")), "the copper should be liquid at " + Math.round(be.temperature()) + " °C");
        // the fuel runs out: no charcoal anywhere, one piece with its own charcoal gone about to sink
        for (int s = 0; s < BloomeryBlockEntity.LAYER_SLOTS; s++) be.setItem(s, ItemStack.EMPTY);
        be.setItem(BloomeryBlockEntity.FUEL, ItemStack.EMPTY);
        tick(be, level);
        check(helper, !be.lit() && be.status() == BloomeryBlockEntity.Status.COOLING, "with no charcoal the fire should go out and the status read Cooling, got " + be.status());
        double t0 = be.temperature(), amb = c.ambientC(), tau = c.coolMinutes() * 1200;
        // a piece that reaches the hot hearth after the fire is out still smelts
        be.setItem(BloomeryBlockEntity.piece(BloomeryBlockEntity.LAYERS - 1, 0), piece(helper, "bog_iron", 7));
        be.smelt(level, be.getItem(BloomeryBlockEntity.piece(BloomeryBlockEntity.LAYERS - 1, 0)), 0, c);
        be.setItem(BloomeryBlockEntity.piece(BloomeryBlockEntity.LAYERS - 1, 0), ItemStack.EMPTY);
        check(helper, be.smeltLog.size() == 1 && be.getItem(BloomeryBlockEntity.OUT_SLAG).isEmpty(), "a piece reaching a hearth above 900 °C should smelt, not come back");
        t0 = be.temperature();
        boolean caked = false;
        for (int n = 1; n <= 20 * 60 * 20; n++) {
            tick(be, level);
            double expect = amb + (t0 - amb) * Math.exp(-n / tau);
            check(helper, Math.abs(be.temperature() - expect) < 2, String.format("after %d ticks the hearth should be at %.0f °C on the lag curve, got %.0f", n, expect, be.temperature()));
            boolean liquid = be.molten().stream().anyMatch(m -> m.kind().equals("metal") && m.grams().getOrDefault("Cu", 0.0) > 100);
            if (be.temperature() > 1100)
                check(helper, liquid && be.getItem(BloomeryBlockEntity.OUT_CAKE).isEmpty(), String.format("at %.0f °C the copper should still be liquid, molten %s, bloom %s, pores %.0f%%", be.temperature(), be.molten(), be.bloomGrams(), be.bloomSlagPct()));
            if (!liquid && !caked && be.temperature() < 1100) caked = true;
            if (!liquid && !caked)
                check(helper, false, String.format("the pool (copper with a little iron, liquidus about 1,090 °C) should freeze only below 1,100 °C, froze at %.0f °C", be.temperature()));
            if (be.temperature() >= BloomeryBlockEntity.COLD_C)
                check(helper, be.status() == BloomeryBlockEntity.Status.COOLING, "above 100 °C the status should read Cooling");
            else {
                check(helper, be.status() == BloomeryBlockEntity.Status.COLD, "below 100 °C the status should read Cold");
                check(helper, caked, "the pool should have frozen by now");
                for (int t = 0; t < 3; t++) tick(be, level);
                ItemStack cake = be.getItem(BloomeryBlockEntity.OUT_CAKE);
                MetalStack cm = cake.get(BloomeryContent.METAL.get());
                check(helper, cm != null && cm.elementGrams().getOrDefault("Cu", 0.0) > 400, "the cold hearth's copper should come out as a cake, got " + cake);
                helper.succeed();
                return;
            }
        }
        check(helper, false, "the hearth should cool below 100 °C within 20 minutes, at " + Math.round(be.temperature()));
    }

    /** A hot hearth on its fuel bed holding 5 kg of liquid copper (about 2 cm in the bed's voids): the lowest tap hole, 1 cm up, runs out what stands above it. */
    static void taps(GameTestHelper helper) {
        BloomeryBlockEntity be = build(helper, true);
        var level = helper.getLevel();
        be.temp = 1250;
        be.setItem(BloomeryBlockEntity.FUEL, new ItemStack(Items.CHARCOAL, 64));
        be.addToHearthForTest(Map.of("CU", 5000.0 / 63.546));
        tick(be, level);
        double before = be.molten().stream().filter(m -> m.kind().equals("metal")).mapToDouble(BloomeryBlockEntity.Molten::totalGrams).sum();
        check(helper, before > 4900, "5 kg of copper at 1,250 °C should be a liquid band, got " + be.molten());
        be.tap(0);
        tick(be, level);
        tick(be, level);
        ItemStack cake = be.getItem(BloomeryBlockEntity.OUT_CAKE);
        MetalStack m = cake.get(BloomeryContent.METAL.get());
        double after = be.molten().stream().filter(x -> x.kind().equals("metal")).mapToDouble(BloomeryBlockEntity.Molten::totalGrams).sum();
        double out = m == null ? 0 : m.elementGrams().getOrDefault("Cu", 0.0);
        check(helper, out > 1000 && Math.abs(before - after - out) < 10, String.format("tapping should run the copper above the hole out as a cake: %.0f g before, %.0f g after, cake %.0f g", before, after, out));
        check(helper, after > 100, "the copper below the lowest hole should stay, got " + be.molten());
        helper.succeed();
    }

    /**
     * AL's tap bug: a hot hearth on a full charcoal bed with 12 kg of fayalite slag (about 11 cm deep in the bed's
     * voids). The 8 cm hole's preview lists slag, and tapping it (queued while a job runs) gives a slag cake of that size.
     */
    static void tapsSlag(GameTestHelper helper) {
        BloomeryBlockEntity be = build(helper, true);
        var level = helper.getLevel();
        be.temp = 1280;
        be.setItem(BloomeryBlockEntity.FUEL, new ItemStack(Items.CHARCOAL, 64));
        double n = 12000 / (2 * 55.845 + 28.086 + 4 * 15.999);
        be.addToHearthForTest(Map.of("FE", 2 * n, "SI", n, "O", 4 * n));
        tick(be, level);
        var slag = be.molten().stream().filter(m -> m.kind().equals("slag")).toList();
        check(helper, !slag.isEmpty() && slag.getFirst().topCm() > 8.5, "12 kg of slag should stand above 8 cm, got " + be.molten());
        var preview = be.hearthView.tapPreview(BloomeryBlockEntity.FURNACE.holesCm().get(1));
        double want = preview.stream().filter(o -> o.kind().equals("slag") && !o.frozen()).mapToDouble(BloomeryBlockEntity.TapOut::grams).sum();
        check(helper, want > 100, "the 8 cm hole should show slag to let out, got " + preview);
        // the tap is pressed while the worker is busy: it must wait for the next job, not be lost
        be.serverTick(level);
        be.tap(1);
        be.finishJobForTest(level);
        for (int t = 0; t < 3; t++) tick(be, level);
        ItemStack cake = be.getItem(BloomeryBlockEntity.OUT_SLAG);
        MetalStack m = cake.get(BloomeryContent.METAL.get());
        check(helper, m != null && Math.abs(m.grams() - want) < 0.1 * want, String.format("tapping at 8 cm should give a slag cake of about %.0f g, got %s", want, cake));
        check(helper, be.hearthView.tapPreview(BloomeryBlockEntity.FURNACE.holesCm().get(1)).isEmpty(), "nothing should be left above the 8 cm hole");
        helper.succeed();
    }

    /** A native copper piece in the bottom layer of a 1,300 °C furnace (layer at 1,300 °C): its copper melts and drips to the hearth while the piece is still in the shaft. */
    static void drips(GameTestHelper helper) {
        BloomeryBlockEntity be = build(helper, true);
        var level = helper.getLevel();
        be.temp = 1300;
        int slot = BloomeryBlockEntity.piece(BloomeryBlockEntity.LAYERS - 1, 0);
        be.setItem(slot, piece(helper, "native_copper", 3));
        be.setItem(BloomeryBlockEntity.charcoal(BloomeryBlockEntity.LAYERS - 1), new ItemStack(Items.CHARCOAL, 4));
        be.shaftStep(level, 0.25, BloomerySettings.get());
        tick(be, level);
        tick(be, level);
        ShaftData d = be.getItem(slot).get(BloomeryContent.SHAFT.get());
        double dripped = d == null ? 0 : d.dripped().getOrDefault("CU", 0.0) * 63.546;
        check(helper, dripped > 100, "the piece's copper should melt and drip in the shaft, dripped " + Math.round(dripped) + " g");
        double cu = be.hearthGramsForTest(level).getOrDefault("Cu", 0.0);
        check(helper, Math.abs(cu - dripped) < 1, String.format("the dripped %.0f g of copper should reach the hearth, found %.0f g", dripped, cu));
        helper.succeed();
    }

    static int pieces(BloomeryBlockEntity be) {
        int n = 0;
        for (int s = 0; s < BloomeryBlockEntity.LAYER_SLOTS; s++) if (BloomeryMenu.isPiece(be.getItem(s))) n++;
        return n;
    }
}
