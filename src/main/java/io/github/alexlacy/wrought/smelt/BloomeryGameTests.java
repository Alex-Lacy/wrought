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
        OreGameTests.add(event, env, "bloomery_charges_through_its_mouth", BloomeryGameTests::chargesThroughMouth);
        OreGameTests.add(event, env, "bloomery_front_breaks_patches_and_taps", BloomeryGameTests::front);
        OreGameTests.add(event, env, "bellows_speed_follows_signal_strength", BloomeryGameTests::bellowsSignal);
        OreGameTests.add(event, env, "bloomery_glows_with_heat", BloomeryGameTests::glows);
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
        // bellows west of the hearth, nozzle east into it, on a signal of 9: speed 3
        helper.setBlock(lower.west(), BloomeryContent.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, Direction.EAST)
                .setValue(BellowsBlock.POWERED, powered).setValue(BellowsBlock.POWER, powered ? 9 : 0));
        return (BloomeryBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(lower));
    }

    static double fe(Map<String, Double> grams) {
        return grams.getOrDefault("Fe", 0.0);
    }

    static double feIn(ItemStack s) {
        MetalStack m = s.get(BloomeryContent.METAL.get());
        return m == null ? 0 : fe(m.elementGrams());
    }

    /** What has come out of the bloomery: items lying in the test area and those about to land. */
    static java.util.List<ItemStack> dropped(GameTestHelper helper, BloomeryBlockEntity be) {
        java.util.List<ItemStack> out = new java.util.ArrayList<>(be.drops);
        for (var e : helper.getEntities(net.minecraft.world.entity.EntityTypes.ITEM)) out.add(e.getItem());
        return out;
    }

    /** The first dropped item of this kind, or empty. */
    static ItemStack droppedOf(GameTestHelper helper, BloomeryBlockEntity be, net.minecraft.world.item.Item item) {
        return dropped(helper, be).stream().filter(x -> x.is(item)).findFirst().orElse(ItemStack.EMPTY);
    }

    /** Every gram of iron in the hearth and in what has come out of it. */
    static double ironAccounted(GameTestHelper helper, BloomeryBlockEntity be, net.minecraft.server.level.ServerLevel level) {
        double g = fe(be.hearthGramsForTest(level));
        for (ItemStack s : dropped(helper, be)) g += feIn(s);
        return g;
    }

    /**
     * Speed 3, 20 bog iron layers of 1 piece + 2 charcoal, charged into the top row onto a shaft filled with charcoal:
     * one bloom in about 10 minutes (a layer drops every 2 charcoal), mostly iron, every gram of iron accounted for, and
     * breaking the front open pops it out, hot, leaving no bloom behind.
     */
    static void smelt(GameTestHelper helper) {
        BloomeryBlockEntity be = build(helper, true);
        be.smeltLog = new java.util.ArrayList<>();
        check(helper, be.bellowsSpeed() == 3, "a bellows on a signal of 9 should blow at speed 3, got " + be.bellowsSpeed());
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
        // the pieces still waiting for the worker join the hearth before the bloom is weighed
        for (int t = 0; t < 400; t++) tick(be, level);
        double total = be.bloomGrams().values().stream().mapToDouble(Double::doubleValue).sum();
        check(helper, total > 0 && fe(be.bloomGrams()) / total > 0.9, "the bloom should be mostly iron: " + be.bloomGrams());
        double kept = fe(be.bloomGrams()) / feIn;
        Wrought.LOGGER.info("[wrought] bloomery test pieces: {}; Fe bloom {} g, liquids {}", be.smeltLog, Math.round(fe(be.bloomGrams())),
                be.molten().stream().map(x -> x.kind() + " " + Math.round(x.totalGrams()) + " g").toList());
        check(helper, kept > 0.2 && kept < 0.98, String.format("the bloom should keep a fair share of the iron, kept %.0f%%", 100 * kept));
        double accounted = ironAccounted(helper, be, level);
        check(helper, Math.abs(accounted - feIn) < 1e-3 * feIn,
                String.format("iron in %.1f g should all be in the hearth or what came out of it, found %.1f g", feIn, accounted));
        // breaking the front open pops the bloom out, hot
        be.breakFront(level);
        tick(be, level);
        tick(be, level);
        ItemStack bloom = droppedOf(helper, be, BloomeryContent.BLOOM.get());
        MetalStack m = bloom.get(BloomeryContent.METAL.get());
        check(helper, m != null && Math.abs(fe(m.elementGrams()) - kept * feIn) < 1, "the bloom should pop out in front, got " + bloom);
        check(helper, Hot.burns(bloom, level), "a bloom fresh from the hearth should be too hot to hold");
        check(helper, be.bloomGrams().isEmpty(), "pulling the bloom should leave no bloom behind");
        check(helper, !be.lit() && !be.light(), "an open front puts the fire out, and it should not light again until patched");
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
        check(helper, be.smeltLog.size() == 1 && be.drops.isEmpty(), "a piece reaching a hearth above 900 °C should smelt, not come back");
        t0 = be.temperature();
        boolean caked = false;
        for (int n = 1; n <= 20 * 60 * 20; n++) {
            tick(be, level);
            double expect = amb + (t0 - amb) * Math.exp(-n / tau);
            check(helper, Math.abs(be.temperature() - expect) < 2, String.format("after %d ticks the hearth should be at %.0f °C on the lag curve, got %.0f", n, expect, be.temperature()));
            boolean liquid = be.molten().stream().anyMatch(m -> m.kind().equals("metal") && m.grams().getOrDefault("Cu", 0.0) > 100);
            if (be.temperature() > 1100)
                check(helper, liquid, String.format("at %.0f °C the copper should still be liquid, molten %s, bloom %s, pores %.0f%%", be.temperature(), be.molten(), be.bloomGrams(), be.bloomSlagPct()));
            if (!liquid && !caked && be.temperature() < 1100) caked = true;
            if (!liquid && !caked)
                check(helper, false, String.format("the pool (copper with a little iron, liquidus about 1,090 °C) should freeze only below 1,100 °C, froze at %.0f °C", be.temperature()));
            if (be.temperature() >= BloomeryBlockEntity.COLD_C)
                check(helper, be.status() == BloomeryBlockEntity.Status.COOLING, "above 100 °C the status should read Cooling");
            else {
                check(helper, be.status() == BloomeryBlockEntity.Status.COLD, "below 100 °C the status should read Cold");
                check(helper, caked, "the pool should have frozen by now");
                for (int t = 0; t < 3; t++) tick(be, level);
                check(helper, droppedOf(helper, be, BloomeryContent.METAL_CAKE.get()).isEmpty(), "nothing should come out until the hearth is dug out");
                check(helper, be.digOut(), "a cold hearth with a frozen pool should have something to dig out");
                for (int t = 0; t < 3; t++) tick(be, level);
                ItemStack cake = droppedOf(helper, be, BloomeryContent.METAL_CAKE.get());
                MetalStack cm = cake.get(BloomeryContent.METAL.get());
                check(helper, cm != null && cm.elementGrams().getOrDefault("Cu", 0.0) > 400, "the cold hearth's copper should come out as a cake, got " + cake);
                check(helper, cake.get(BloomeryContent.HOT.get()) == null, "a cake dug from a cold hearth should not be hot");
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
        ItemStack cake = droppedOf(helper, be, BloomeryContent.METAL_CAKE.get());
        MetalStack m = cake.get(BloomeryContent.METAL.get());
        double after = be.molten().stream().filter(x -> x.kind().equals("metal")).mapToDouble(BloomeryBlockEntity.Molten::totalGrams).sum();
        double out = m == null ? 0 : m.elementGrams().getOrDefault("Cu", 0.0);
        check(helper, out > 1000 && Math.abs(before - after - out) < 10, String.format("tapping should run the copper above the hole out as a cake: %.0f g before, %.0f g after, cake %.0f g", before, after, out));
        check(helper, after > 100, "the copper below the lowest hole should stay, got " + be.molten());
        check(helper, Hot.of(cake, level) > 1000, "a tapped cake should leave at the hearth's temperature, got " + cake);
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
        ItemStack cake = droppedOf(helper, be, BloomeryContent.SLAG.get());
        MetalStack m = cake.get(BloomeryContent.METAL.get());
        check(helper, m != null && Math.abs(m.grams() - want) < 0.1 * want, String.format("tapping at 8 cm should give a slag cake of about %.0f g, got %s", want, cake));
        check(helper, be.hearthView.tapPreview(BloomeryBlockEntity.FURNACE.holesCm().get(1)).isEmpty(), "nothing should be left above the 8 cm hole");
        check(helper, Hot.burns(cake, level), "tapped slag should be hot enough to need tongs");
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

    /**
     * Charcoal and pieces used on the shaft mouth: the first lands in the empty shaft's bottom layer, the next go onto
     * that layer until it is full (2 pieces, the most charcoal a layer takes), then a new layer starts above it.
     */
    static void chargesThroughMouth(GameTestHelper helper) {
        BloomeryBlockEntity be = build(helper, false);
        int bottom = BloomeryBlockEntity.LAYERS - 1, max = BloomerySettings.get().maxCharcoalPerLayer();
        check(helper, be.charge(piece(helper, "bog_iron", 1)), "a piece should go into an empty shaft");
        check(helper, BloomeryMenu.isPiece(be.getItem(BloomeryBlockEntity.piece(bottom, 0))), "it should land in the bottom layer");
        for (int i = 0; i < max; i++) check(helper, be.charge(new ItemStack(Items.CHARCOAL)), "charcoal should go in");
        check(helper, be.getItem(BloomeryBlockEntity.charcoal(bottom)).getCount() == max, "the bottom layer should take " + max + " charcoal");
        check(helper, be.charge(piece(helper, "bog_iron", 2)) && BloomeryMenu.isPiece(be.getItem(BloomeryBlockEntity.piece(bottom, 1))),
                "a second piece should join the bottom layer");
        check(helper, be.charge(new ItemStack(Items.CHARCOAL)) && be.getItem(BloomeryBlockEntity.charcoal(bottom - 1)).getCount() == 1,
                "once the layer is full, charcoal should start the layer above");
        check(helper, be.charge(piece(helper, "bog_iron", 3)) && BloomeryMenu.isPiece(be.getItem(BloomeryBlockEntity.piece(bottom - 1, 0))),
                "and the next piece should join it");
        check(helper, !be.charge(new ItemStack(Items.STICK)), "only charcoal and pieces go in");
        helper.succeed();
    }

    /**
     * The front, worked as a player would: a pickaxe struck low taps the lowest hole and the copper lands in front; the
     * front is broken open (2 clay balls fall); it won't light until 4 clay balls patch it; a shovel at the open front
     * of a hot hearth digs nothing.
     */
    static void front(GameTestHelper helper) {
        BloomeryBlockEntity be = build(helper, true);
        var level = helper.getLevel();
        BlockPos lower = new BlockPos(1, 1, 1);
        BlockPos abs = helper.absolutePos(lower);
        Direction face = level.getBlockState(abs).getValue(BloomeryBlock.FACING);
        be.temp = 1250;
        be.setItem(BloomeryBlockEntity.FUEL, new ItemStack(Items.CHARCOAL, 64));
        be.addToHearthForTest(Map.of("CU", 5000.0 / 63.546));
        tick(be, level);
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        java.util.function.BiConsumer<ItemStack, Double> use = (stack, y) -> {
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, stack);
            var hit = new net.minecraft.world.phys.BlockHitResult(new net.minecraft.world.phys.Vec3(abs.getX() + 0.5 + 0.5 * face.getStepX(), abs.getY() + y,
                    abs.getZ() + 0.5 + 0.5 * face.getStepZ()), face, abs, false);
            helper.useBlock(lower, player, hit);
        };
        use.accept(new ItemStack(Items.IRON_PICKAXE), 0.1);
        tick(be, level);
        tick(be, level);
        tick(be, level);
        ItemStack cake = droppedOf(helper, be, BloomeryContent.METAL_CAKE.get());
        MetalStack m = cake.get(BloomeryContent.METAL.get());
        check(helper, m != null && m.elementGrams().getOrDefault("Cu", 0.0) > 1000, "a pickaxe struck low on the front should tap the copper out in front, got " + cake);
        // break the front open
        be.breakFront(level);
        tick(be, level);
        check(helper, level.getBlockState(abs).getValue(BloomeryBlock.WALL) == 0, "the front wall should be open");
        ItemStack clay = droppedOf(helper, be, Items.CLAY_BALL);
        check(helper, clay.getCount() == BloomeryBlock.WALL_DROPS, "breaking the front should drop " + BloomeryBlock.WALL_DROPS + " clay balls, got " + clay);
        check(helper, !be.light(), "it should not light with the front open");
        use.accept(new ItemStack(Items.IRON_SHOVEL), 0.5);
        check(helper, !be.digRequested, "a hot hearth should not be dug out");
        for (int i = 0; i < BloomeryBlock.WALL_WHOLE; i++) {
            check(helper, !be.wallWhole(), "the wall should not be whole after " + i + " clay balls");
            use.accept(new ItemStack(Items.CLAY_BALL, 1), 0.6);
        }
        check(helper, be.wallWhole(), BloomeryBlock.WALL_WHOLE + " clay balls should patch the front");
        check(helper, be.light(), "patched, it should light again");
        helper.succeed();
    }

    /** A plain bellows' speed follows its signal: 15 is its top speed 5, 9 gives 3, 1 gives 1, none stops it. */
    static void bellowsSignal(GameTestHelper helper) {
        BellowsBlock b = BloomeryContent.BELLOWS.get();
        check(helper, b.speed(15) == 5 && b.speed(9) == 3 && b.speed(1) == 1 && b.speed(0) == 0,
                "bellows speeds for signals 15, 9, 1, 0 should be 5, 3, 1, 0, got " + b.speed(15) + ", " + b.speed(9) + ", " + b.speed(1) + ", " + b.speed(0));
        check(helper, BloomeryContent.REINFORCED_BELLOWS.get().speed(15) == 8, "a reinforced bellows on a full signal should reach 8");
        helper.succeed();
    }

    /** The glow follows the hearth: dark when cold, dull red at 600 °C, orange at 900, yellow at 1,200, white at 1,350, on both halves. */
    static void glows(GameTestHelper helper) {
        BloomeryBlockEntity be = build(helper, false);
        var level = helper.getLevel();
        BlockPos abs = helper.absolutePos(new BlockPos(1, 1, 1));
        int[] want = {0, 1, 2, 3, 4};
        double[] at = {20, 600, 900, 1200, 1350};
        for (int i = 0; i < at.length; i++) {
            be.temp = at[i];
            be.syncState(level);
            int lo = level.getBlockState(abs).getValue(BloomeryBlock.HEAT), hi = level.getBlockState(abs.above()).getValue(BloomeryBlock.HEAT);
            check(helper, lo == want[i] && hi == want[i], "at " + at[i] + " °C the glow should be " + want[i] + ", got " + lo + " and " + hi);
        }
        helper.succeed();
    }

    static int pieces(BloomeryBlockEntity be) {
        int n = 0;
        for (int s = 0; s < BloomeryBlockEntity.LAYER_SLOTS; s++) if (BloomeryMenu.isPiece(be.getItem(s))) n++;
        return n;
    }
}
