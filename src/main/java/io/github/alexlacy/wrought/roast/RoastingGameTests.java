package io.github.alexlacy.wrought.roast;

import io.github.alexlacy.wrought.Wrought;
import io.github.alexlacy.wrought.chem.RoastConfig;
import io.github.alexlacy.wrought.ore.OreComponents;
import io.github.alexlacy.wrought.ore.OreGameTests;
import io.github.alexlacy.wrought.ore.OreType;
import io.github.alexlacy.wrought.ore.PieceAssay;
import io.github.alexlacy.wrought.sort.Sorter;
import io.github.alexlacy.wrought.sort.SortingSettings;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/** In-game checks for roasting. */
public final class RoastingGameTests {
    private RoastingGameTests() {}

    public static void register(RegisterGameTestsEvent event, Holder<TestEnvironmentDefinition<?>> env) {
        OreGameTests.add(event, env, "roast_reactions_load", RoastingGameTests::reactionsLoad);
        OreGameTests.add(event, env, "campfire_roasts_pieces", RoastingGameTests::campfire);
        OreGameTests.add(event, env, "kiln_roasts_and_pauses_without_heat", RoastingGameTests::kiln);
        OreGameTests.add(event, env, "kiln_breaks_as_one", RoastingGameTests::kilnBreaks);
    }

    static void check(GameTestHelper helper, boolean ok, String message) {
        if (!ok) throw helper.assertionException(Component.literal(message));
    }

    static ItemStack piece(GameTestHelper helper, String type) {
        var holder = helper.getLevel().registryAccess().lookupOrThrow(OreType.REGISTRY).getOrThrow(ResourceKey.create(OreType.REGISTRY, Wrought.id(type)));
        return Sorter.pieces(holder, new Random(7), SortingSettings.get()).getFirst();
    }

    static PieceAssay assay(ItemStack s) {
        return s.get(OreComponents.ASSAY.get());
    }

    /** Grams of an element per gram of metal: unchanged metal makes this a fair before/after measure. */
    static double perMetal(PieceAssay a, String element) {
        return a.element(element) / a.metalShare();
    }

    static void reactionsLoad(GameTestHelper helper) {
        var all = RoastReactions.sorted(helper.getLevel().registryAccess());
        check(helper, all.size() == 24, "24 roast reactions should load, got " + all.size());
        check(helper, all.getFirst().id().equals("wrought:arsenopyrite_roasting"), "reactions should be sorted by id, first is " + all.getFirst().id());
        helper.succeed();
    }

    static void campfire(GameTestHelper helper) {
        var level = helper.getLevel();
        RoastConfig c = RoastingSettings.get();
        ItemStack bog = piece(helper, "bog_iron");
        var input = new SingleRecipeInput(bog);
        var recipe = level.getServer().getRecipeManager().getRecipeFor(RecipeType.CAMPFIRE_COOKING, input, level);
        check(helper, recipe.isPresent(), "a sorted piece should cook on a campfire");
        check(helper, recipe.get().value().cookingTime() == c.campfireCookTicks(), "campfire cook time should be " + c.campfireCookTicks());
        ItemStack cooked = recipe.get().value().assemble(input);
        check(helper, cooked.has(RoastComponents.CAMPFIRE_ROAST.get()), "the cooked piece should carry the roast mark until it lands");

        // Dropped beside a campfire, as the campfire drops it: water and goethite gone, iron share up.
        BlockPos fire = new BlockPos(1, 1, 1);
        helper.setBlock(fire, Blocks.CAMPFIRE);
        BlockPos abs = helper.absolutePos(fire);
        ItemEntity drop = new ItemEntity(level, abs.getX() + 0.5, abs.getY() + 0.2, abs.getZ() + 0.5, cooked);
        level.addFreshEntity(drop);
        ItemStack out = drop.getItem();
        check(helper, !out.has(RoastComponents.CAMPFIRE_ROAST.get()), "the mark should be gone once the piece lands");
        PieceAssay before = assay(bog), after = assay(out);
        check(helper, !after.minerals().containsKey("water") && after.minerals().getOrDefault("goethite", 0.0) < 0.001,
                "bog iron should lose its water and goethite on a campfire: " + after.minerals());
        check(helper, after.metalShare() > before.metalShare(), "the iron share should rise");

        // Limestone needs a soul campfire's heat.
        ItemStack hematite = piece(helper, "clean_hematite");
        double calcite = perMetal(assay(hematite), "Ca");
        ItemStack plain = hematite.copy(), soul = hematite.copy();
        CampfireRoasting.finish(plain, level, abs);
        helper.setBlock(fire, Blocks.SOUL_CAMPFIRE);
        CampfireRoasting.finish(soul, level, abs);
        check(helper, assay(plain).minerals().containsKey("calcite") && !assay(plain).minerals().containsKey("lime"), "calcite should not burn at 550 °C");
        check(helper, assay(soul).minerals().containsKey("lime"), "calcite should start to burn on a soul campfire");
        check(helper, Math.abs(perMetal(assay(soul), "Ca") - calcite) < 1e-6, "calcium stays in the piece");
        // Back on: a roasted piece still cooks.
        check(helper, level.getServer().getRecipeManager().getRecipeFor(RecipeType.CAMPFIRE_COOKING, new SingleRecipeInput(soul), level).isPresent(),
                "a roasted piece should go back on the fire");
        helper.succeed();
    }

    static RoastingKilnBlockEntity kilnAt(GameTestHelper helper, BlockPos lower) {
        helper.setBlock(lower, RoastingContent.ROASTING_KILN.get().defaultBlockState());
        helper.setBlock(lower.above(), RoastingContent.ROASTING_KILN.get().defaultBlockState().setValue(RoastingKilnBlock.HALF, DoubleBlockHalf.UPPER));
        return (RoastingKilnBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(lower));
    }

    static void kiln(GameTestHelper helper) {
        BlockPos fire = new BlockPos(1, 0, 1);
        helper.setBlock(fire, Blocks.CAMPFIRE);
        RoastingKilnBlockEntity kiln = kilnAt(helper, fire.above());
        ItemStack pyrite = piece(helper, "pyrite_iron");
        double sulfur = perMetal(assay(pyrite), "S");
        kiln.setItem(0, pyrite.copy());
        check(helper, kiln.heated(), "a lit campfire under the kiln should heat it");
        // A sorted piece has more sulfide for the front to burn through than raw ore; the kiln's pace puts the
        // slowest sorted pieces at about 20 minutes.
        long kilnTime = 21 * 60 * 20;
        long almostAStep = RoastingSettings.get().kilnTicksPerStep() - 10;
        helper.runAfterDelay(1, () -> {
            // Just short of one step since it went in: no change yet.
            kiln.rewind(almostAStep);
            helper.runAfterDelay(1, () -> {
            check(helper, assay(kiln.getItem(0)).equals(assay(pyrite)), "a piece should not change before its first full step");
            check(helper, kiln.clock[0] > 0, "the slot's clock should be running");
            ItemStack other = piece(helper, "bog_iron");
            kiln.setItem(2, other);
            check(helper, kiln.clock[2] == 0, "a new piece should start its own clock");
            // As if the chunk had been away for 21 minutes with the fire burning.
            kiln.rewind(kilnTime);
            helper.runAfterDelay(1, () -> {
                ItemStack roasted = kiln.getItem(0);
                double left = perMetal(assay(roasted), "S");
                check(helper, left < 0.01 * sulfur, "21 kiln minutes should leave under 1% of the sulfur, left " + (100 * left / sulfur) + "%");
                check(helper, roasted.getOrDefault(RoastComponents.ROAST_FRONT.get(), 0f) > 0.5f, "the roast front should have moved");
                // Fire out: it pauses.
                helper.setBlock(fire, Blocks.AIR);
                check(helper, !kiln.heated(), "no heat without the fire");
                PieceAssay paused = assay(roasted);
                ItemStack fresh = pyrite.copy();
                kiln.setItem(1, fresh);
                helper.runAfterDelay(1, () -> {
                    kiln.rewind(kilnTime);
                    helper.runAfterDelay(1, () -> {
                        check(helper, assay(kiln.getItem(0)).equals(paused), "a cold kiln should not roast");
                        check(helper, assay(kiln.getItem(1)).equals(assay(pyrite)), "a cold kiln should not roast new pieces");
                        helper.succeed();
                    });
                });
            });
            });
        });
    }

    static void kilnBreaks(GameTestHelper helper) {
        BlockPos lower = new BlockPos(1, 0, 1);
        RoastingKilnBlockEntity kiln = kilnAt(helper, lower);
        kiln.setItem(5, piece(helper, "bog_iron"));
        var level = helper.getLevel();
        level.destroyBlock(helper.absolutePos(lower.above()), true);
        check(helper, level.getBlockState(helper.absolutePos(lower)).isAir(), "breaking the top should take the bottom too");
        var items = level.getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(lower)).inflate(3));
        long kilns = items.stream().filter(e -> e.getItem().is(RoastingContent.ROASTING_KILN_ITEM.get())).mapToInt(e -> e.getItem().getCount()).sum();
        boolean piece = items.stream().anyMatch(e -> e.getItem().has(OreComponents.ASSAY.get()));
        check(helper, kilns == 1, "one kiln should drop, got " + kilns);
        check(helper, piece, "the kiln's contents should drop");
        helper.succeed();
    }
}
