package io.github.alexlacy.wrought.sort;

import static io.github.alexlacy.wrought.sort.SortingBenchBlockEntity.*;

import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.chem.SortingConfig;
import io.github.alexlacy.wrought.ore.Metal;
import io.github.alexlacy.wrought.ore.OreComponents;
import io.github.alexlacy.wrought.ore.OreType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/** In-game checks for the sorting bench. */
public final class SortingGameTests {
    private SortingGameTests() {}

    public static void register(RegisterGameTestsEvent event, Holder<TestEnvironmentDefinition<?>> env) {
        io.github.alexlacy.wrought.ore.OreGameTests.add(event, env, "bench_water", SortingGameTests::water);
        io.github.alexlacy.wrought.ore.OreGameTests.add(event, env, "bench_sorts", SortingGameTests::sorting);
        io.github.alexlacy.wrought.ore.OreGameTests.add(event, env, "bench_waste_hopper_style", SortingGameTests::waste);
        io.github.alexlacy.wrought.ore.OreGameTests.add(event, env, "sorted_pieces_smelt_to_nuggets", SortingGameTests::furnace);
    }

    static void check(GameTestHelper helper, boolean ok, String message) {
        if (!ok) throw helper.assertionException(Component.literal(message));
    }

    static SortingBenchBlockEntity bench(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        helper.setBlock(at, SortingContent.SORTING_BENCH.get());
        return (SortingBenchBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(at));
    }

    static ItemStack raw(String type, int count) {
        ResourceKey<OreType> key = ResourceKey.create(OreType.REGISTRY, Wrought.id(type));
        Metal metal = type.contains("gold") || type.equals("electrum") ? Metal.GOLD : type.contains("copper") || type.equals("fahlore") ? Metal.COPPER : Metal.IRON;
        ItemStack s = new ItemStack(metal.rawItem(), count);
        s.set(OreComponents.ORE_TYPE.get(), key);
        return s;
    }

    static void clearPieces(SortingBenchBlockEntity b) {
        for (int i = 0; i < PIECE_SLOTS; i++) b.setItem(FIRST_PIECE + i, ItemStack.EMPTY);
    }

    static void water(GameTestHelper helper) {
        SortingBenchBlockEntity b = bench(helper);
        SortingConfig c = SortingSettings.get();
        b.setItem(ORE, raw("bog_iron", 4));
        check(helper, b.blocked() == Blocked.NO_WATER && !b.sort(), "an empty gauge should refuse to sort");
        b.setItem(SortingBenchBlockEntity.WATER, new ItemStack(Items.WATER_BUCKET));
        check(helper, b.water() == SortingConfig.BUCKET && b.getItem(SortingBenchBlockEntity.WATER).isEmpty() && b.getItem(BUCKET).is(Items.BUCKET),
                "a water bucket should empty into the gauge and leave an empty bucket");
        for (int i = 1; i < c.gaugeBuckets(); i++) b.setItem(SortingBenchBlockEntity.WATER, new ItemStack(Items.WATER_BUCKET));
        check(helper, b.water() == c.gaugeCapacity() && b.getItem(BUCKET).getCount() == c.gaugeBuckets(), "the gauge should fill to " + c.gaugeBuckets() + " buckets");
        b.setItem(SortingBenchBlockEntity.WATER, new ItemStack(Items.WATER_BUCKET));
        check(helper, b.getItem(SortingBenchBlockEntity.WATER).is(Items.WATER_BUCKET) && b.water() == c.gaugeCapacity(), "a full gauge should not take the bucket");
        int before = b.water();
        check(helper, b.sort(), "should sort with water and ore");
        check(helper, b.water() == before - c.waterPerSort(), "a sort should use one sort's water");
        helper.succeed();
    }

    static void sorting(GameTestHelper helper) {
        SortingBenchBlockEntity b = bench(helper);
        b.fillWater();
        check(helper, b.blocked() == Blocked.NO_ORE && !b.sort(), "an empty ore slot should refuse to sort");
        b.setItem(ORE, raw("bog_iron", 2));
        check(helper, b.sort(), "should sort");
        int pieces = 0;
        for (int i = 0; i < PIECE_SLOTS; i++) {
            ItemStack s = b.getItem(FIRST_PIECE + i);
            if (s.isEmpty()) continue;
            pieces++;
            var a = s.get(OreComponents.ASSAY.get());
            check(helper, s.is(SortingContent.SORTED_IRON_ORE.get()) && a != null && a.source().identifier().getPath().equals("bog_iron"), "pieces should be sorted iron ore with a bog iron assay");
            double sum = a.elements().values().stream().mapToDouble(Double::doubleValue).sum();
            check(helper, Math.abs(sum - 1) < 1e-6, "a piece's assay should sum to 1");
        }
        check(helper, pieces >= 3 && pieces <= 4, "a sort should give 3 or 4 pieces, got " + pieces);
        check(helper, b.getItem(ORE).getCount() == 1, "a sort should use one raw ore");
        check(helper, b.blocked() == Blocked.PIECES_FULL && !b.sort(), "Sort should do nothing while a piece slot is full");
        clearPieces(b);
        check(helper, b.sort(), "should sort again once the pieces are taken");
        helper.succeed();
    }

    static void waste(GameTestHelper helper) {
        SortingBenchBlockEntity b = bench(helper);
        b.fillWater();
        b.setItem(ORE, raw("clean_hematite", 2));
        b.sort();
        clearPieces(b);
        b.sort();
        clearPieces(b);
        check(helper, b.getItem(FIRST_WASTE).is(Items.COBBLESTONE) && b.getItem(FIRST_WASTE).getCount() == 2, "cobblestone should stack in its slot");
        b.setItem(ORE, raw("ironsand", 1));
        b.sort();
        clearPieces(b);
        check(helper, b.getItem(FIRST_WASTE + 1).is(Items.SAND), "sand from the next sort should go to the next free slot");
        b.setItem(ORE, raw("laterite_copper", 1));
        b.sort();
        clearPieces(b);
        check(helper, b.getItem(FIRST_WASTE + 2).is(Items.CLAY_BALL), "laterite copper should leave a clay ball");
        b.setItem(ORE, raw("bog_copper", 1));
        b.setItem(FIRST_WASTE + 2, new ItemStack(Items.CLAY_BALL, 64));
        check(helper, b.blocked() == Blocked.WASTE_FULL && !b.sort(), "Sort should do nothing while no waste slot has room");
        helper.succeed();
    }

    static void furnace(GameTestHelper helper) {
        var level = helper.getLevel();
        int nuggets = SortingSettings.get().furnaceNuggets();
        for (Metal m : Metal.values()) {
            var input = new SingleRecipeInput(new ItemStack(Sorter.pieceItem(m)));
            for (var type : java.util.List.of(RecipeType.SMELTING, RecipeType.BLASTING)) {
                var recipe = level.getServer().getRecipeManager().getRecipeFor(type, input, level);
                check(helper, recipe.isPresent(), "sorted " + m.getSerializedName() + " ore should cook");
                ItemStack out = recipe.get().value().assemble(input);
                check(helper, out.getCount() == nuggets && out.getItem().toString().contains(m.getSerializedName() + "_nugget"),
                        "sorted " + m.getSerializedName() + " ore should give " + nuggets + " nuggets, got " + out);
            }
        }
        helper.succeed();
    }
}
