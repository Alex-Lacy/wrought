package wrought.roast;

import wrought.Wrought;
import wrought.bloomery.rule.OrePiece;
import wrought.ore.OreGameTests;
import wrought.ore.OrePieces;
import wrought.ore.OreType;
import wrought.smith.Handling;
import java.util.List;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/** In-game checks for roasting. */
public final class RoastingGameTests {
    private RoastingGameTests() {}

    public static void register(RegisterGameTestsEvent event, Holder<TestEnvironmentDefinition<?>> env) {
        OreGameTests.add(event, env, "roast_reactions_load", RoastingGameTests::reactionsLoad);
        OreGameTests.add(event, env, "campfire_roasts_a_piece_in_one_step_and_drops_it", RoastingGameTests::oneStep);
        OreGameTests.add(event, env, "campfire_keeps_pyrite_on_for_three_steps", 200, RoastingGameTests::threeSteps);
        OreGameTests.add(event, env, "campfire_broken_mid_roast_drops_the_finished_steps", RoastingGameTests::brokenMidRoast);
        OreGameTests.add(event, env, "campfire_refuses_a_piece_that_is_roasted_through", RoastingGameTests::refusal);
        OreGameTests.add(event, env, "kiln_roasts_and_pauses_without_heat", RoastingGameTests::kiln);
        OreGameTests.add(event, env, "kiln_breaks_as_one", RoastingGameTests::kilnBreaks);
    }

    static void check(GameTestHelper helper, boolean ok, String message) {
        if (!ok) throw helper.assertionException(Component.literal(message));
    }

    static ItemStack piece(GameTestHelper helper, String type) {
        return OrePieces.stack(ResourceKey.create(OreType.REGISTRY, Wrought.id(type)), 0, 1);
    }

    static OrePiece read(ItemStack s) {
        return OrePieces.of(s);
    }

    static List<ItemEntity> drops(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(2), e -> e.isAlive() && OrePieces.isPiece(e.getItem()));
    }

    /** A right-click as the game makes it: the click's event first, then the block's own use unless the event took it. */
    static void click(GameTestHelper helper, Player player, BlockPos pos) {
        BlockPos abs = helper.absolutePos(pos);
        var event = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, abs,
                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(abs), net.minecraft.core.Direction.UP, abs, false));
        CampfireRoasting.onRightClick(event);
        if (!event.isCanceled()) helper.useBlock(pos, player);
    }

    static CampfireBlockEntity fire(GameTestHelper helper, BlockPos pos, boolean soul) {
        helper.setBlock(pos, soul ? Blocks.SOUL_CAMPFIRE : Blocks.CAMPFIRE);
        return helper.getBlockEntity(pos, CampfireBlockEntity.class);
    }

    static void reactionsLoad(GameTestHelper helper) {
        var all = RoastReactions.sorted(helper.getLevel().registryAccess());
        check(helper, all.size() == 24, "24 roast reactions should load, got " + all.size());
        check(helper, all.getFirst().id().equals("wrought:arsenopyrite_roasting"), "reactions should be sorted by id, first is " + all.getFirst().id());
        helper.succeed();
    }

    /** A piece without sulfur: one step of 600 ticks, the dull red glow for its last three seconds, then it drops off roasted. */
    static void oneStep(GameTestHelper helper) {
        var level = helper.getLevel();
        ItemStack bog = piece(helper, "bog_iron");
        var input = new SingleRecipeInput(bog);
        var recipe = level.getServer().getRecipeManager().getRecipeFor(RecipeType.CAMPFIRE_COOKING, input, level);
        check(helper, recipe.isPresent(), "raw iron should roast on a campfire");
        check(helper, recipe.get().value().cookingTime() == OrePieces.numbers().roastStepTicks, "a roast step should be " + OrePieces.numbers().roastStepTicks + " ticks");
        check(helper, read(bog).roastsToFinish() == 1, "bog iron should take one step, takes " + read(bog).roastsToFinish());

        BlockPos pos = new BlockPos(1, 1, 1);
        CampfireBlockEntity fire = fire(helper, pos, false);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, bog.copy());
        click(helper, player, pos);
        check(helper, OrePieces.isPiece(fire.getItems().get(0)), "the piece should lie on the fire");
        CampfireRoasting.skipTo(fire, 0, 30);
        helper.runAfterDelay(5, () -> {
            check(helper, fire.getItems().get(0).has(RoastComponents.ROAST_ENDING.get()), "the piece should glow dull red in its last three seconds");
            check(helper, drops(helper).isEmpty(), "nothing should drop before the step ends");
            CampfireRoasting.skipTo(fire, 0, 1);
            helper.runAfterDelay(4, () -> {
                check(helper, fire.getItems().get(0).isEmpty(), "a roasted piece should leave the fire");
                List<ItemEntity> out = drops(helper);
                check(helper, out.size() == 1, "one piece should drop, got " + out.size());
                ItemStack roasted = out.getFirst().getItem();
                check(helper, OrePieces.roasts(roasted) == 1, "it should have one roast, has " + OrePieces.roasts(roasted));
                check(helper, !roasted.has(RoastComponents.CAMPFIRE_ROAST.get()) && !roasted.has(RoastComponents.ROAST_ENDING.get()),
                        "the dropped piece should carry no marks of the fire");
                check(helper, OrePieces.state(read(roasted)) == OrePieces.RoastState.ROASTED, "it should read as roasted");
                check(helper, !read(roasted).mol().containsKey("water") && read(roasted).mol().getOrDefault("goethite", 0.0) < 1e-4 * read(bog).mol().getOrDefault("goethite", 1.0),
                        "bog iron should lose its water and goethite: " + read(roasted).mol());
                check(helper, level.getServer().getRecipeManager().getRecipeFor(RecipeType.CAMPFIRE_COOKING, new SingleRecipeInput(roasted), level).isEmpty(),
                        "a roasted piece has no further roast");
                helper.succeed();
            });
        });
    }

    /** Pyrite iron stays on, on a soul campfire as on a plain one, until its sulfur is gone: three steps, with no glow before the last. */
    static void threeSteps(GameTestHelper helper) {
        ItemStack pyrite = piece(helper, "pyrite_iron");
        check(helper, read(pyrite).roastsToFinish() == 3, "pyrite iron should take three steps, takes " + read(pyrite).roastsToFinish());
        check(helper, read(pyrite).sulfurous(OrePieces.numbers()), "raw pyrite iron should be sulfurous");
        BlockPos pos = new BlockPos(1, 1, 1);
        CampfireBlockEntity fire = fire(helper, pos, true);
        check(helper, fire.placeFood(helper.getLevel(), null, pyrite.copy()), "the piece should go on");
        CampfireRoasting.watch(helper.getLevel(), helper.absolutePos(pos));
        step(helper, fire, 1, () -> step(helper, fire, 2, () -> {
            CampfireRoasting.skipTo(fire, slot(fire), 30);
            helper.runAfterDelay(4, () -> {
                check(helper, fire.getItems().get(slot(fire)).has(RoastComponents.ROAST_ENDING.get()), "the last step should end with the dull red glow");
                CampfireRoasting.skipTo(fire, slot(fire), 1);
                helper.runAfterDelay(4, () -> {
                    check(helper, slot(fire) < 0, "the roasted piece should leave the fire");
                    List<ItemEntity> out = drops(helper);
                    check(helper, out.size() == 1, "one piece should drop, got " + out.size());
                    OrePiece done = read(out.getFirst().getItem());
                    check(helper, done.roasts() == 3 && !done.sulfurous(OrePieces.numbers()), "it should have three roasts and no sulfur: " + done.roasts() + ", " + done.sulfurPct() + "%");
                    check(helper, OrePieces.state(done) == OrePieces.RoastState.ROASTED, "it should read as roasted");
                    helper.succeed();
                });
            });
        }));
    }

    static int slot(CampfireBlockEntity fire) {
        for (int i = 0; i < fire.getItems().size(); i++) if (OrePieces.isPiece(fire.getItems().get(i))) return i;
        return -1;
    }

    /** Ends the running step and checks the piece is back on the fire with {@code roasts} steps, still sulfurous and not glowing. */
    static void step(GameTestHelper helper, CampfireBlockEntity fire, int roasts, Runnable then) {
        CampfireRoasting.skipTo(fire, slot(fire), 30);
        helper.runAfterDelay(4, () -> {
            check(helper, !fire.getItems().get(slot(fire)).has(RoastComponents.ROAST_ENDING.get()), "a piece with steps to go should not glow");
            CampfireRoasting.skipTo(fire, slot(fire), 1);
            helper.runAfterDelay(4, () -> {
                check(helper, drops(helper).isEmpty(), "a piece that still holds sulfur should stay on the fire");
                check(helper, slot(fire) >= 0, "the piece should be back on the fire after step " + roasts);
                ItemStack on = fire.getItems().get(slot(fire));
                check(helper, OrePieces.roasts(on) == roasts, "it should have " + roasts + " roasts, has " + OrePieces.roasts(on));
                check(helper, OrePieces.state(read(on)) == OrePieces.RoastState.HALF, "it should read as half-roasted");
                check(helper, !on.has(RoastComponents.CAMPFIRE_ROAST.get()), "the piece on the fire should not carry the drop mark");
                then.run();
            });
        });
    }

    /** A campfire broken mid-roast: a piece in its first step drops raw, and one with a finished step drops half-roasted and can go back on. */
    static void brokenMidRoast(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos pos = new BlockPos(1, 1, 1);
        CampfireBlockEntity fire = fire(helper, pos, false);
        check(helper, fire.placeFood(level, null, piece(helper, "pyrite_iron")), "the piece should go on");
        CampfireRoasting.watch(level, helper.absolutePos(pos));
        step(helper, fire, 1, () -> {
            check(helper, fire.placeFood(level, null, piece(helper, "clean_hematite")), "a second piece should go on");
            CampfireRoasting.skipTo(fire, slot(fire), 300);
            helper.runAfterDelay(2, () -> {
                level.destroyBlock(helper.absolutePos(pos), false);
                helper.runAfterDelay(2, () -> {
                    List<ItemEntity> out = drops(helper);
                    check(helper, out.size() == 2, "both pieces should drop, got " + out.size());
                    ItemStack half = out.stream().map(ItemEntity::getItem).filter(s -> OrePieces.oreId(s).endsWith("pyrite_iron")).findFirst().orElse(ItemStack.EMPTY);
                    ItemStack raw = out.stream().map(ItemEntity::getItem).filter(s -> OrePieces.oreId(s).endsWith("clean_hematite")).findFirst().orElse(ItemStack.EMPTY);
                    check(helper, !half.isEmpty() && OrePieces.roasts(half) == 1, "the pyrite should keep its one finished step");
                    check(helper, OrePieces.state(read(half)) == OrePieces.RoastState.HALF, "it should read as half-roasted");
                    check(helper, !raw.isEmpty() && OrePieces.roasts(raw) == 0, "a piece in its first step should drop raw");
                    check(helper, level.getServer().getRecipeManager().getRecipeFor(RecipeType.CAMPFIRE_COOKING, new SingleRecipeInput(half), level).isPresent(),
                            "a half-roasted piece should go back on");
                    helper.succeed();
                });
            });
        });
    }

    /** A roasted piece is refused with its line and stays in the hand. */
    static void refusal(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        CampfireBlockEntity fire = fire(helper, pos, false);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack roasted = OrePieces.stack(ResourceKey.create(OreType.REGISTRY, Wrought.id("clean_hematite")), 1, 3);
        player.setItemInHand(InteractionHand.MAIN_HAND, roasted);
        Handling.lastSaid(player);
        click(helper, player, pos);
        String said = Handling.lastSaid(player);
        check(helper, said.equals("Roasted through: more fire changes nothing."), "the campfire should refuse a roasted piece with its line, said \"" + said + "\"");
        check(helper, player.getMainHandItem().getCount() == 3 && slot(fire) < 0, "the roasted piece should stay in the hand");
        // Pyrite after its three steps is roasted through as well.
        ItemStack most = OrePieces.stack(ResourceKey.create(OreType.REGISTRY, Wrought.id("pyrite_iron")), 3, 1);
        player.setItemInHand(InteractionHand.MAIN_HAND, most);
        click(helper, player, pos);
        check(helper, Handling.lastSaid(player).equals("Roasted through: more fire changes nothing."), "roasted pyrite should be refused too");
        // The glow of the last seconds belongs to the fire: a piece that reaches the world with it loses it there.
        ItemStack glowing = OrePieces.stack(ResourceKey.create(OreType.REGISTRY, Wrought.id("clean_hematite")), 1, 1);
        glowing.set(RoastComponents.ROAST_ENDING.get(), net.minecraft.util.Unit.INSTANCE);
        var spot = helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 2.5, 1.5));
        ItemEntity dropped = new ItemEntity(helper.getLevel(), spot.x, spot.y, spot.z, glowing);
        helper.getLevel().addFreshEntity(dropped);
        check(helper, dropped.isAlive() && !dropped.getItem().has(RoastComponents.ROAST_ENDING.get()), "a piece dropped still glowing should lose the mark");
        dropped.discard();
        helper.succeed();
    }

    static RoastingKilnBlockEntity kilnAt(GameTestHelper helper, BlockPos lower) {
        helper.setBlock(lower, RoastingContent.ROASTING_KILN.get().defaultBlockState());
        helper.setBlock(lower.above(), RoastingContent.ROASTING_KILN.get().defaultBlockState().setValue(RoastingKilnBlock.HALF, DoubleBlockHalf.UPPER));
        return (RoastingKilnBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(lower));
    }

    /** The kiln is out of survival's reach in this stage but still roasts: a step for each roast step's worth of heat, and none without it. */
    static void kiln(GameTestHelper helper) {
        BlockPos fire = new BlockPos(1, 0, 1);
        helper.setBlock(fire, Blocks.CAMPFIRE);
        RoastingKilnBlockEntity kiln = kilnAt(helper, fire.above());
        ItemStack pyrite = piece(helper, "pyrite_iron");
        kiln.setItem(0, pyrite.copy());
        check(helper, kiln.heated(), "a lit campfire under the kiln should heat it");
        long stepTicks = OrePieces.numbers().roastStepTicks;
        helper.runAfterDelay(1, () -> {
            // Just short of one step since it went in: no change yet.
            kiln.rewind(stepTicks - 10);
            helper.runAfterDelay(1, () -> {
                check(helper, OrePieces.roasts(kiln.getItem(0)) == 0, "a piece should not change before its first full step");
                check(helper, kiln.clock[0] > 0, "the slot's clock should be running");
                kiln.setItem(2, piece(helper, "bog_iron"));
                check(helper, kiln.clock[2] == 0, "a new piece should start its own clock");
                // As if the chunk had been away for ten steps with the fire burning.
                kiln.rewind(10 * stepTicks);
                helper.runAfterDelay(1, () -> {
                    ItemStack roasted = kiln.getItem(0);
                    check(helper, OrePieces.roastedThrough(read(roasted)) && !read(roasted).sulfurous(OrePieces.numbers()),
                            "ten steps should roast pyrite through: " + OrePieces.roasts(roasted) + " roasts, " + read(roasted).sulfurPct() + "% sulfur");
                    check(helper, OrePieces.roasts(kiln.getItem(2)) == 1, "bog iron should stop at one roast, has " + OrePieces.roasts(kiln.getItem(2)));
                    // Fire out: it pauses.
                    helper.setBlock(fire, Blocks.AIR);
                    check(helper, !kiln.heated(), "no heat without the fire");
                    kiln.setItem(1, pyrite.copy());
                    helper.runAfterDelay(1, () -> {
                        kiln.rewind(10 * stepTicks);
                        helper.runAfterDelay(1, () -> {
                            check(helper, OrePieces.roasts(kiln.getItem(1)) == 0, "a cold kiln should not roast");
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
        boolean piece = items.stream().anyMatch(e -> OrePieces.isPiece(e.getItem()));
        check(helper, kilns == 1, "one kiln should drop, got " + kilns);
        check(helper, piece, "the kiln's contents should drop");
        helper.succeed();
    }
}
