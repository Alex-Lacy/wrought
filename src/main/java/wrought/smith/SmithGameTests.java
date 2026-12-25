package wrought.smith;

import wrought.ore.OreGameTests;
import wrought.smith.BellowsBlock;
import wrought.smith.rule.AnvilRule;
import wrought.smith.rule.Makeup;
import wrought.smith.rule.WorthRule;
import wrought.smith.rule.BlowEvent;
import wrought.smith.rule.Finish;
import wrought.smith.rule.ForgeBot;
import wrought.smith.rule.ForgeRule;
import wrought.smith.rule.Grade;
import wrought.smith.rule.Grid;
import wrought.smith.rule.Heat;
import wrought.smith.rule.HeatState;
import wrought.smith.rule.Pattern;
import wrought.smith.rule.Piece;
import wrought.smith.rule.Reference;
import wrought.smith.rule.WorkingTable;
import wrought.smith.rule.Worth;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * In-game checks for the smithy (spec section 13), run by {@code ./gradlew runGameTestServer} in CI. The rule itself
 * and the heat law are checked against the reference in the unit tests; these drive the real blocks and items with
 * scripted players, calling the strike handler as a client's message would.
 */
public final class SmithGameTests {
    private SmithGameTests() {}

    public static void register(RegisterGameTestsEvent event, Holder<TestEnvironmentDefinition<?>> env) {
        OreGameTests.add(event, env, "smith_walkthrough_through_the_real_blocks", 9000, SmithGameTests::walkthrough);
        OreGameTests.add(event, env, "smith_two_smiths_alternate_at_one_anvil", 400, SmithGameTests::twoSmiths);
        OreGameTests.add(event, env, "smith_heat_times_hold_in_the_world", 900, SmithGameTests::heatTimes);
        OreGameTests.add(event, env, "smith_bloom_struck_at_orange_crumbles", SmithGameTests::crumble);
        OreGameTests.add(event, env, "smith_cold_blows_crack_and_white_mends", SmithGameTests::crack);
        OreGameTests.add(event, env, "smith_strike_is_checked_by_the_server", SmithGameTests::strikeChecks);
        OreGameTests.add(event, env, "smith_too_hot_pieces_need_tongs", SmithGameTests::tooHot);
        OreGameTests.add(event, env, "smith_resting_piece_drops_when_its_support_goes", SmithGameTests::supportBroken);
        OreGameTests.add(event, env, "smith_explosion_drops_each_piece_once", SmithGameTests::explosion);
        OreGameTests.add(event, env, "smith_broken_anvil_and_forge_drop_their_piece", SmithGameTests::broken);
        OreGameTests.add(event, env, "smith_holders_and_tongs_survive_save_and_load", SmithGameTests::saveLoad);
        OreGameTests.add(event, env, "smith_death_drops_loaded_tongs_once", SmithGameTests::death);
        OreGameTests.add(event, env, "smith_hoppers_cannot_reach_into_holders", 200, SmithGameTests::hoppers);
        OreGameTests.add(event, env, "smith_pick_block_copies_no_piece", SmithGameTests::pickBlock);
        OreGameTests.add(event, env, "smith_resting_piece_cannot_be_broken_or_struck", SmithGameTests::restingRules);
        OreGameTests.add(event, env, "smith_quench_rules", SmithGameTests::quench);
        OreGameTests.add(event, env, "smith_forge_fuel_fire_and_burning", 400, SmithGameTests::forgeFire);
        OreGameTests.add(event, env, "smith_head_is_made_when_it_leaves_the_tongs", SmithGameTests::becomingAHead);
        OreGameTests.add(event, env, "smith_free_punch_needs_the_punch_and_sneaking", SmithGameTests::freePunch);
        OreGameTests.add(event, env, "smith_forward_follows_the_smith_round_the_anvil", SmithGameTests::forwardRoundTheAnvil);
        OreGameTests.add(event, env, "smith_action_bar_says_where_the_head_stands", SmithGameTests::whereTheHeadStands);
        OreGameTests.add(event, env, "smith_a_bloom_stands_taller_by_its_slag", SmithGameTests::slagHeight);
        OreGameTests.add(event, env, "smith_only_a_hammer_blow_can_punch", SmithGameTests::onlyAHammerPunches);
        OreGameTests.add(event, env, "smith_a_head_graded_clean_reads_as_sound", SmithGameTests::oldCleanGrade);
        OreGameTests.add(event, env, "smith_kit_and_layout", SmithGameTests::kit);
        OreGameTests.add(event, env, "smith_a_bloom_has_no_grade_and_cannot_be_punched", SmithGameTests::rawBloom);
        OreGameTests.add(event, env, "smith_fire_does_not_chill_a_hotter_piece", SmithGameTests::hotterThanTheFire);
        OreGameTests.add(event, env, "smith_creative_stow_with_a_full_inventory_drops_the_piece", SmithGameTests::creativeStow);
        OreGameTests.add(event, env, "smith_forge_lights_from_a_torch_which_is_used_up", SmithGameTests::forgeTorch);
        OreGameTests.add(event, env, "smith_hot_short_and_red_as_dark_blows_on_the_anvil", SmithGameTests::metalBlows);
        OreGameTests.add(event, env, "smith_anvil_names_the_metal_once", SmithGameTests::metalNamedOnce);
    }

    // ---- helpers ----

    static void check(GameTestHelper helper, boolean ok, String message) {
        if (!ok) throw helper.assertionException(Component.literal(message));
    }

    static long now(GameTestHelper helper) {
        return helper.getLevel().getGameTime();
    }

    static void floor(GameTestHelper helper) {
        for (int x = 0; x < 3; x++)
            for (int z = 0; z < 3; z++) helper.setBlock(x, 0, z, Blocks.STONE);
    }

    /** A survival player standing at this spot of the test area, facing east. */
    static Player smith(GameTestHelper helper, double x, double y, double z) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        Vec3 at = helper.absoluteVec(new Vec3(x, y, z));
        player.setPos(at.x, at.y, at.z);
        player.setYRot(-90f);
        return player;
    }

    static PieceBlockEntity anvil(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, SmithContent.STONE_ANVIL.get());
        return helper.getBlockEntity(pos, PieceBlockEntity.class);
    }

    static ForgeBlockEntity forge(GameTestHelper helper, BlockPos pos) {
        helper.setBlock(pos, SmithContent.FORGE.get());
        return helper.getBlockEntity(pos, ForgeBlockEntity.class);
    }

    static ItemStack bloomAt(GameTestHelper helper, double tempC) {
        ItemStack bloom = Pieces.newBloom();
        Pieces.setTemp(bloom, tempC, now(helper));
        return bloom;
    }

    /** A billet: the feel-check bloom with its slag gone. */
    static ItemStack billetAt(GameTestHelper helper, double tempC) {
        Piece p = Piece.bloom();
        for (int y = 0; y < Grid.H; y++)
            for (int x = 0; x < Grid.W; x++) p.g.set(x, y, p.g.h(x, y), 0, false);
        ItemStack billet = new ItemStack(SmithContent.WORKPIECE_ITEM.get());
        Pieces.write(billet, p);
        Pieces.setTemp(billet, tempC, now(helper));
        return billet;
    }

    /** A billet that meets the pick-head pattern at every cell: two units on each pattern cell, both eyes punched. */
    static ItemStack fineBilletAt(GameTestHelper helper, double tempC) {
        Pattern pattern = Pattern.PICK_HEAD;
        Piece p = new Piece(new Grid(), 45);
        for (int y = 0; y < Grid.H; y++)
            for (int x = 0; x < Grid.W; x++) {
                char mark = pattern.mark(x, y);
                if (mark != '.') p.g.set(x, y, mark == 'E' ? 0 : 2, 0, mark == 'E');
            }
        ForgeRule.setPattern(p, pattern);
        ItemStack billet = new ItemStack(SmithContent.WORKPIECE_ITEM.get());
        Pieces.write(billet, p);
        Pieces.setTemp(billet, tempC, now(helper));
        return billet;
    }

    /** Sets the temperature of the piece lying on an anvil or resting block, as if it had just reached it. */
    static void setTemp(GameTestHelper helper, PieceBlockEntity be, double tempC) {
        ItemStack piece = be.piece().copy();
        Pieces.setTemp(piece, tempC, now(helper));
        be.update(piece);
    }

    /** Right-click on a block with this stack in the main hand. Returns what the hand holds afterwards. */
    static ItemStack use(GameTestHelper helper, Player player, BlockPos pos, ItemStack main) {
        player.setItemInHand(InteractionHand.MAIN_HAND, main);
        helper.useBlock(pos, player);
        return player.getMainHandItem();
    }

    /** Right-click on the top face of a block. */
    static ItemStack useTop(GameTestHelper helper, Player player, BlockPos pos, ItemStack main) {
        player.setItemInHand(InteractionHand.MAIN_HAND, main);
        BlockPos abs = helper.absolutePos(pos);
        helper.useBlock(pos, player, new BlockHitResult(Vec3.atCenterOf(abs).add(0, 0.5, 0), Direction.UP, abs, false));
        return player.getMainHandItem();
    }

    static Striking.Outcome strike(GameTestHelper helper, Player player, BlockPos anvil, int cx, int cy, boolean peen, ForgeRule.Dir fwd, boolean punch) {
        return strike(helper, player, anvil, cx, cy, peen, fwd, punch, false);
    }

    static Striking.Outcome strike(GameTestHelper helper, Player player, BlockPos anvil, int cx, int cy, boolean peen, ForgeRule.Dir fwd, boolean punch, boolean sneak) {
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SmithContent.STONE_HAMMER.get()));
        player.setItemInHand(InteractionHand.OFF_HAND, punch ? new ItemStack(SmithContent.PUNCH.get()) : ItemStack.EMPTY);
        return Striking.strike(player, helper.absolutePos(anvil), cx, cy, peen, fwd.index(), sneak);
    }

    static boolean has(List<BlowEvent> events, BlowEvent.Kind kind) {
        return events.stream().anyMatch(e -> e.kind() == kind);
    }

    static int amount(List<BlowEvent> events, BlowEvent.Kind kind) {
        return events.stream().filter(e -> e.kind() == kind).mapToInt(BlowEvent::amount).sum();
    }

    /** How many pieces this stack is or carries: a piece itself, or tongs holding one. */
    static int piecesIn(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        if (Pieces.isPiece(stack)) return stack.getCount();
        return stack.is(SmithContent.TONGS.get()) && !TongsItem.held(stack).isEmpty() ? 1 : 0;
    }

    static List<ItemEntity> items(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(2.5), e -> e.isAlive());
    }

    /** Every piece in and around the test area: in holders, in containers, in tongs, and lying as items. */
    static int pieces(GameTestHelper helper) {
        int n = 0;
        AABB box = helper.getBounds();
        for (BlockPos pos : BlockPos.betweenClosed((int) box.minX, (int) box.minY, (int) box.minZ, (int) box.maxX - 1, (int) box.maxY - 1, (int) box.maxZ - 1)) {
            BlockEntity be = helper.getLevel().getBlockEntity(pos);
            if (be instanceof PieceBlockEntity p) n += piecesIn(p.piece());
            else if (be instanceof ForgeBlockEntity f) n += piecesIn(f.piece());
            else if (be instanceof Container c) for (int i = 0; i < c.getContainerSize(); i++) n += piecesIn(c.getItem(i));
        }
        for (ItemEntity e : items(helper)) n += piecesIn(e.getItem());
        return n;
    }

    /** No fire block anywhere in or just round the test area. */
    static boolean noFire(GameTestHelper helper) {
        AABB box = helper.getBounds().inflate(1);
        for (BlockPos pos : BlockPos.betweenClosed((int) box.minX, (int) box.minY, (int) box.minZ, (int) box.maxX, (int) box.maxY, (int) box.maxZ))
            if (helper.getLevel().getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.BaseFireBlock) return false;
        return true;
    }

    static int itemsOf(GameTestHelper helper, net.minecraft.world.item.Item item) {
        return items(helper).stream().filter(e -> e.getItem().is(item)).mapToInt(e -> e.getItem().getCount()).sum();
    }

    /** Steps run in order, one tick at a time; a step with a condition waits for it. The test succeeds after the last. */
    static final class Script {
        private final GameTestHelper helper;
        private final ArrayDeque<BooleanSupplier> steps = new ArrayDeque<>();
        private boolean done;

        Script(GameTestHelper helper) {
            this.helper = helper;
        }

        Script then(Runnable action) {
            return when(() -> true, action);
        }

        Script when(BooleanSupplier ready, Runnable action) {
            steps.add(() -> {
                if (!ready.getAsBoolean()) return false;
                action.run();
                return true;
            });
            return this;
        }

        Script after(int ticks, Runnable action) {
            long[] at = {-1};
            return when(() -> {
                if (at[0] < 0) at[0] = now(helper) + ticks;
                return now(helper) >= at[0];
            }, action);
        }

        void start() {
            helper.onEachTick(() -> {
                if (done) return;
                try {
                    while (!steps.isEmpty() && steps.peek().getAsBoolean()) steps.poll();
                } catch (RuntimeException e) {
                    // The first failure is the one to report: a failed step must not run again on the next tick.
                    done = true;
                    throw e;
                }
                if (steps.isEmpty()) {
                    done = true;
                    helper.succeed();
                }
            });
        }
    }

    // ---- test 3: the walkthrough, through the real blocks ----

    /**
     * A scripted smith forges the bot's recorded walkthrough ({@link ForgeBot#walkthrough}) with the real blocks:
     * charcoal and flint in the forge, the lever on the bellows, tongs between fire and anvil, a white heat to hammer the
     * slag out, the pattern, a second heat for the head, each blow waited for until the piece shows that step's heat
     * state, then the quench, the grindstone and the crafting grid. After every blow the piece on the anvil must equal
     * the rule's. The head is Fine and the pick mines iron ore.
     */
    static void walkthrough(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        BlockPos forgePos = new BlockPos(0, 1, 1), bellowsPos = new BlockPos(0, 1, 0), anvilPos = new BlockPos(2, 1, 1);
        BlockPos cauldronPos = new BlockPos(2, 1, 0), grindPos = new BlockPos(2, 1, 2), orePos = new BlockPos(0, 1, 2);
        ForgeBlockEntity forge = forge(helper, forgePos);
        helper.setBlock(bellowsPos, SmithContent.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, Direction.SOUTH));
        helper.setBlock(bellowsPos.above(), Blocks.LEVER.defaultBlockState().setValue(FaceAttachedHorizontalDirectionalBlock.FACE, AttachFace.FLOOR));
        PieceBlockEntity anvil = anvil(helper, anvilPos);
        helper.setBlock(cauldronPos, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
        helper.setBlock(grindPos, Blocks.GRINDSTONE.defaultBlockState().setValue(FaceAttachedHorizontalDirectionalBlock.FACE, AttachFace.FLOOR));
        helper.setBlock(orePos, Blocks.IRON_ORE);
        Player player = smith(helper, 1.5, 1, 1.5);
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        ItemStack pattern = new ItemStack(SmithContent.PICK_HEAD_PATTERN.get());
        List<ForgeBot.Step> steps = ForgeBot.walkthrough();
        Piece want = steps.getLast().after();
        int wantUses = AnvilRule.headUses(want, Makeup.SOFT_IRON);
        Script script = new Script(helper);

        script.then(() -> {
            check(helper, level.getBlockState(helper.absolutePos(bellowsPos.above())).is(Blocks.LEVER), "the lever should stay on the bellows");
            for (int i = 0; i < ForgeBlockEntity.MAX_CHARCOAL; i++) use(helper, player, forgePos, new ItemStack(Items.CHARCOAL));
            check(helper, forge.fuel() == ForgeBlockEntity.MAX_CHARCOAL * ForgeBlockEntity.FUEL_PER_CHARCOAL, "16 charcoal should fill the forge, fuel " + forge.fuel());
            use(helper, player, forgePos, new ItemStack(Items.FLINT_AND_STEEL));
            check(helper, forge.fire() == ForgeBlock.Fire.GENTLE, "flint and steel should light the forge, fire " + forge.fire());
            // The cold bloom goes on the anvil first; a bare hand takes it back and puts it in the fire.
            ItemStack left = use(helper, player, anvilPos, Pieces.newBloom());
            check(helper, left.isEmpty() && anvil.hasPiece(), "a bare hand should set a cold bloom on the anvil");
            ItemStack bloom = use(helper, player, anvilPos, ItemStack.EMPTY);
            check(helper, Pieces.isWorkpiece(bloom) && !anvil.hasPiece(), "a bare hand takes the cold bloom back, got " + bloom);
            left = use(helper, player, forgePos, bloom);
            check(helper, left.isEmpty() && forge.hasPiece(), "a bare hand should put a cold bloom in the fire");
            helper.pullLever(bellowsPos.above());
        });
        script.after(2, () -> check(helper, forge.fire() == ForgeBlock.Fire.BLOWN, "the lever on the bellows should blow the fire, fire " + forge.fire()));

        int n = 0;
        for (ForgeBot.Step step : steps) {
            int index = n++;
            switch (step.op()) {
                case PATTERN -> script.then(() -> {
                    use(helper, player, anvilPos, pattern);
                    check(helper, player.getMainHandItem().is(SmithContent.PICK_HEAD_PATTERN.get()), "the pattern item is not used up");
                    check(helper, Pieces.read(anvil.piece()).equals(step.after()), "step " + index + " (the pattern): the piece is not the bot's");
                });
                case HEAT -> {
                    script.then(() -> {
                        if (!anvil.hasPiece()) return;
                        use(helper, player, anvilPos, tongs);
                        use(helper, player, forgePos, tongs);
                        check(helper, forge.hasPiece() && !anvil.hasPiece() && TongsItem.held(tongs).isEmpty(), "step " + index + ": the tongs should carry the piece back to the fire");
                    });
                    // A smith lets it go a little past the colour change, so the heat lasts for the first blows.
                    script.when(() -> forge.pieceTemp(now(helper)) >= HeatState.WHITE.fromC + 50, () -> {
                        use(helper, player, forgePos, tongs);
                        check(helper, !TongsItem.held(tongs).isEmpty() && Pieces.isWorkpiece(TongsItem.held(tongs)), "step " + index + ": the tongs should lift the piece out of the fire");
                        use(helper, player, anvilPos, tongs);
                        check(helper, anvil.hasPiece() && TongsItem.held(tongs).isEmpty(), "step " + index + ": the tongs should set the piece on the anvil");
                        check(helper, Pieces.read(anvil.piece()).equals(step.after()), "step " + index + " (out of the fire): the piece is not the bot's");
                    });
                }
                case BLOW -> script.when(() -> {
                    HeatState state = Pieces.state(anvil.piece(), now(helper));
                    check(helper, state.ordinal() >= step.blow().state().ordinal(), "step " + index + ": the piece cooled to " + state + " before its " + step.blow().state() + " blow");
                    return state == step.blow().state() && Striking.ready(player, now(helper));
                }, () -> {
                    ForgeBot.Blow b = step.blow();
                    Striking.Outcome out = strike(helper, player, anvilPos, b.cx(), b.cy(), b.kind() == ForgeRule.Kind.PEEN, b.fwd(), step.punchHeld());
                    check(helper, out.result() == Striking.Result.STRUCK, "step " + index + ": the blow should land, got " + out.result());
                    check(helper, Reference.json(out.events()).equals(Reference.json(step.events())), "step " + index + ": events " + Reference.json(out.events()) + " want " + Reference.json(step.events()));
                    Piece now = Pieces.read(anvil.piece());
                    check(helper, now.equals(step.after()), "step " + index + ": heights " + String.join("/", now.g.rows()) + " slag " + String.join("/", now.g.slagRows())
                            + " want " + String.join("/", step.after().g.rows()) + " slag " + String.join("/", step.after().g.slagRows()));
                });
                default -> throw new IllegalStateException(step.op().toString());
            }
        }

        script.then(() -> {
            Piece made = Pieces.view(anvil.piece());
            check(helper, made.grade == Grade.FINE && made.blows == want.blows && made.heats == 2 && made.g.metal() == want.g.metal(),
                    "the walkthrough should end Fine with " + want.blows + " blows, 2 heats and " + want.g.metal() + " units, got " + made.grade + ", " + made.blows + ", " + made.heats + ", " + made.g.metal());
            // Lifted hot in the tongs it is still a workpiece; the quench makes it a rough head.
            use(helper, player, anvilPos, tongs);
            check(helper, Pieces.isWorkpiece(TongsItem.held(tongs)), "lifted hot, it stays a workpiece");
            boolean orange = Pieces.state(TongsItem.held(tongs), now(helper)).atLeast(HeatState.ORANGE);
            use(helper, player, cauldronPos, tongs);
            ItemStack rough = TongsItem.held(tongs);
            check(helper, rough.is(SmithContent.ROUGH_PICK_HEAD.get()), "quenched, it should be a rough pick head, got " + rough);
            check(helper, Math.abs(Pieces.temp(rough, now(helper)) - Handling.QUENCHED_C) < 1, "the quench should leave it at 40 °C");
            int water = level.getBlockState(helper.absolutePos(cauldronPos)).getValue(LayeredCauldronBlock.LEVEL);
            check(helper, water == (orange ? 2 : 3), "the cauldron should lose a level only for an orange or hotter piece, level " + water);
            // Sneak-right-click moves it to the inventory.
            player.setShiftKeyDown(true);
            player.setItemInHand(InteractionHand.MAIN_HAND, tongs);
            tongs.use(level, player, InteractionHand.MAIN_HAND);
            player.setShiftKeyDown(false);
            check(helper, TongsItem.held(tongs).isEmpty() && player.getInventory().countItem(SmithContent.ROUGH_PICK_HEAD.get()) == 1, "sneak-use should move the head to the inventory");
            int slot = player.getInventory().findSlotMatchingItem(rough);
            ItemStack head = player.getInventory().removeItemNoUpdate(slot);

            // Grinding: hold use on the grindstone for 30 ticks.
            player.setItemInHand(InteractionHand.MAIN_HAND, head);
            BlockPos grindAbs = helper.absolutePos(grindPos);
            player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(grindAbs));
            var first = head.onItemUseFirst(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(grindAbs), Direction.UP, grindAbs, false)));
            check(helper, first.consumesAction() && player.isUsingItem(), "a rough head should start grinding on a grindstone");
            for (int i = 0; i < RoughHeadItem.GRIND_TICKS; i++) head.onUseTick(level, player, RoughHeadItem.GRIND_TICKS - i);
            check(helper, player.isUsingItem(), "grinding should go on while the smith looks at the grindstone");
            Handling.lastSaid(player);
            ItemStack ground = head.finishUsingItem(level, player);
            String next = Handling.lastSaid(player);
            check(helper, next.equals("Pick head. Craft it over two sticks."), "the grind says what comes next, said \"" + next + "\"");
            check(helper, ground.is(SmithContent.PICK_HEAD.get()), "30 ticks on the grindstone should give a pick head, got " + ground);
            // Grinding takes the thin flash outside the outline off the kept grid and leaves the rest as forged.
            Piece roughGrid = Pieces.view(head), groundGrid = Pieces.view(ground);
            int flash = 0;
            for (int y = 0; y < Grid.H; y++)
                for (int x = 0; x < Grid.W; x++) {
                    boolean thin = Pattern.PICK_HEAD.mark(x, y) == '.' && roughGrid.g.h(x, y) == 1;
                    if (thin) flash++;
                    int left = thin ? 0 : roughGrid.g.h(x, y);
                    check(helper, groundGrid.g.h(x, y) == left, "ground head cell " + x + "," + y + " should be " + left + ", got " + groundGrid.g.h(x, y));
                }
            check(helper, groundGrid.g.metal() == want.g.metal() - flash, "grinding should take off the " + flash + " thin squares only, left " + groundGrid.g.metal());

            // Hafting: the head and two sticks, any arrangement.
            CraftingInput input = CraftingInput.of(2, 2, List.of(new ItemStack(Items.STICK), ground, ItemStack.EMPTY, new ItemStack(Items.STICK)));
            var recipe = level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level);
            check(helper, recipe.isPresent(), "a pick head and two sticks should craft");
            ItemStack pick = recipe.get().value().assemble(input);
            check(helper, pick.is(SmithContent.FORGED_PICK.get()), "hafting should give a forged pick, got " + pick);
            check(helper, Finish.of(Pieces.view(ground)) == Finish.BRIGHT, "a head forged in 2 heats has a bright finish");
            check(helper, pick.getMaxDamage() == wantUses && wantUses == 288 && pick.getDamageValue() == 0, "a Fine soft iron pick with a clean skin should have the 288 uses head_uses gives, got " + pick.getMaxDamage());
            Piece record = Pieces.view(pick);
            check(helper, record != null && record.grade == Grade.FINE && record.heats == 2 && record.blows == want.blows && !record.crack && record.g.equals(groundGrid.g),
                    "the pick should keep the head's record");
            Workpiece kept = Pieces.record(pick);
            check(helper, kept.kept() == want.g.metal() && kept.metal0() == 98, "the record should say " + want.g.metal() + " of 98 iron kept, got " + kept.kept() + " of " + kept.metal0());

            // The pick mines iron ore.
            BlockPos oreAbs = helper.absolutePos(orePos);
            BlockState ore = level.getBlockState(oreAbs);
            check(helper, pick.isCorrectToolForDrops(ore), "the pick should be the right tool for iron ore");
            check(helper, Math.abs(pick.getDestroySpeed(ore) - 5.7f) < 1e-4, "a soft iron pick digs at 5.7, the speed its hardness gives, got " + pick.getDestroySpeed(ore));
            player.setItemInHand(InteractionHand.MAIN_HAND, pick);
            List<ItemStack> drops = Block.getDrops(ore, level, oreAbs, null, player, pick);
            check(helper, drops.stream().anyMatch(d -> d.is(Items.RAW_IRON)), "mining iron ore with the pick should drop raw iron, got " + drops);
            pick.mineBlock(level, ore, oreAbs, player);
            check(helper, pick.getDamageValue() == 1, "mining a block should wear the pick by 1, got " + pick.getDamageValue());
            check(helper, pieces(helper) == 0, "the piece left the smithy as a pick: none should remain in it, found " + pieces(helper));
            wrought.Wrought.LOGGER.info("[wrought] walkthrough forged through the real blocks in {} s of game time: Fine, {} blows, 2 heats, {} units, {} fuel left",
                    helper.getTick() / 20, want.blows, want.g.metal(), forge.fuel());
        });
        script.start();
    }

    // ---- test 9: two smiths ----

    /**
     * Two scripted smiths take turns at one anvil, blow by blow through the walkthrough, each from their own client's
     * message; the piece is kept at each step's heat by hand. After every blow the server's piece equals the
     * reference's.
     */
    static void twoSmiths(GameTestHelper helper) {
        floor(helper);
        BlockPos anvilPos = new BlockPos(1, 1, 1);
        PieceBlockEntity anvil = anvil(helper, anvilPos);
        Player[] smiths = {smith(helper, 0.5, 1, 1.5), smith(helper, 2.5, 1, 1.5)};
        anvil.put(Pieces.newBloom(), now(helper));
        List<ForgeBot.Step> steps = ForgeBot.walkthrough();
        Piece want = steps.getLast().after();
        Script script = new Script(helper);
        int blows = 0, n = 0;
        for (ForgeBot.Step step : steps) {
            int index = n++;
            if (step.op() != ForgeBot.Step.Op.BLOW) {
                // The heats and the pattern are set by hand here: this test is about the two hammers.
                script.then(() -> {
                    ItemStack stack = anvil.piece().copy();
                    Pieces.write(stack, step.after());
                    anvil.update(stack);
                });
                continue;
            }
            Player smith = smiths[blows++ % 2];
            ForgeBot.Blow b = step.blow();
            script.when(() -> Striking.ready(smith, now(helper)), () -> {
                setTemp(helper, anvil, b.state().fromC + 20);
                Striking.Outcome out = strike(helper, smith, anvilPos, b.cx(), b.cy(), b.kind() == ForgeRule.Kind.PEEN, b.fwd(), step.punchHeld(), false);
                check(helper, out.result() == Striking.Result.STRUCK, "step " + index + ": the blow should land, got " + out.result());
                check(helper, Reference.json(out.events()).equals(Reference.json(step.events())), "step " + index + ": events " + Reference.json(out.events()) + " want " + Reference.json(step.events()));
                check(helper, Pieces.read(anvil.piece()).equals(step.after()), "step " + index + ": the piece is not the bot's");
            });
        }
        script.then(() -> {
            Piece made = Pieces.view(anvil.piece());
            check(helper, made.grade == Grade.FINE && made.blows == want.blows, "two smiths should reach the same Fine head in " + want.blows + " blows");
            check(helper, helper.getLevel().getBlockState(helper.absolutePos(anvilPos)).getValue(PieceHolderBlock.OCCUPIED), "the anvil should show it holds a piece");
        });
        script.start();
    }

    // ---- test 4: heat, in the world ----

    /**
     * The reference times hold in the world within a second: a cold bloom in a blown fire reaches White in 16.0 s, and
     * a piece at 1300 °C on the anvil falls to Yellow's lower edge (1150 °C) in 15 s, its glow following it.
     */
    static void heatTimes(GameTestHelper helper) {
        floor(helper);
        BlockPos forgePos = new BlockPos(0, 1, 1), anvilPos = new BlockPos(2, 1, 1);
        ForgeBlockEntity forge = forge(helper, forgePos);
        helper.setBlock(forgePos.north(), SmithContent.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, Direction.SOUTH));
        helper.setBlock(forgePos.north().above(), Blocks.REDSTONE_BLOCK);
        PieceBlockEntity anvil = anvil(helper, anvilPos);
        forge.setCharcoal(16);
        forge.light();
        long[] t0 = new long[2];
        Script script = new Script(helper);
        script.after(2, () -> {
            check(helper, forge.fire() == ForgeBlock.Fire.BLOWN, "a powered bellows should blow the fire, fire " + forge.fire());
            forge.put(Pieces.newBloom(), now(helper));
            t0[0] = now(helper);
            anvil.put(bloomAt(helper, 1300), now(helper));
            t0[1] = now(helper);
            BlockState state = helper.getLevel().getBlockState(helper.absolutePos(anvilPos));
            check(helper, state.getValue(PieceHolderBlock.GLOW) == 4 && state.getLightEmission(helper.getLevel(), helper.absolutePos(anvilPos)) == 15,
                    "a white piece should glow 4 and light 15");
        });
        script.when(() -> helper.getLevel().getBlockState(helper.absolutePos(anvilPos)).getValue(PieceHolderBlock.GLOW) < 3, () -> {
            double seconds = (now(helper) - t0[1]) / 20.0;
            double law = Heat.ticksToCool(1300, 1150) / 20.0;
            check(helper, Math.abs(law - 15.0) <= 0.1, "1300 °C to 1150 °C should be 15.0 s by the law, got " + law);
            check(helper, Math.abs(seconds - law) <= 1, "the anvil's glow should leave Yellow after " + law + " s, took " + seconds);
        });
        script.when(() -> forge.pieceTemp(now(helper)) >= 1300, () -> {
            double seconds = (now(helper) - t0[0]) / 20.0;
            check(helper, Math.abs(seconds - 16.0) <= 1, "cold to White in a blown fire should take 16.0 s, took " + seconds);
        });
        script.start();
    }

    // ---- tests 7 and 8, through the strike handler ----

    /** A bloom struck at Orange loses metal and no slag. */
    static void crumble(GameTestHelper helper) {
        floor(helper);
        BlockPos pos = new BlockPos(1, 1, 1);
        PieceBlockEntity anvil = anvil(helper, pos);
        Player player = smith(helper, 0.5, 1, 1.5);
        anvil.put(bloomAt(helper, 900), now(helper));
        Piece before = Pieces.read(anvil.piece());
        Striking.Outcome out = strike(helper, player, pos, 5, 4, false, ForgeRule.Dir.PX, false);
        Piece after = Pieces.read(anvil.piece());
        int lost = amount(out.events(), BlowEvent.Kind.LOST);
        check(helper, has(out.events(), BlowEvent.Kind.CRUMBLE) && lost > 0, "an orange bloom should crumble, events " + Reference.json(out.events()));
        check(helper, after.g.metal() == before.g.metal() - lost, "the bloom should lose exactly the " + lost + " units reported");
        check(helper, after.g.slagTotal() == before.g.slagTotal(), "a crumbling bloom should lose no slag");
        helper.succeed();
    }

    /** Two dark blows crack a billet, a red blow between them resets the count, and a white blow mends the crack. */
    static void crack(GameTestHelper helper) {
        floor(helper);
        BlockPos pos = new BlockPos(1, 1, 1);
        PieceBlockEntity anvil = anvil(helper, pos);
        Player[] smiths = new Player[6];
        // A fresh smith for each blow, so no cooldown stands between them.
        for (int i = 0; i < smiths.length; i++) smiths[i] = smith(helper, 0.5, 1, 1.5);
        anvil.put(billetAt(helper, 300), now(helper));
        List<BlowEvent> ev = strike(helper, smiths[0], pos, 5, 4, false, ForgeRule.Dir.PX, false).events();
        check(helper, has(ev, BlowEvent.Kind.COLD) && !has(ev, BlowEvent.Kind.CRACK) && Pieces.view(anvil.piece()).cold == 1, "the first dark blow should only warn");
        setTemp(helper, anvil, 600);
        strike(helper, smiths[1], pos, 5, 4, false, ForgeRule.Dir.PX, false);
        check(helper, Pieces.view(anvil.piece()).cold == 0 && !Pieces.view(anvil.piece()).crack, "a red blow should reset the cold count");
        setTemp(helper, anvil, 300);
        ev = strike(helper, smiths[2], pos, 5, 4, false, ForgeRule.Dir.PX, false).events();
        check(helper, !has(ev, BlowEvent.Kind.CRACK), "after a red blow, one dark blow should not crack it");
        ev = strike(helper, smiths[3], pos, 5, 4, false, ForgeRule.Dir.PX, false).events();
        check(helper, has(ev, BlowEvent.Kind.CRACK) && Pieces.view(anvil.piece()).crack, "the second dark blow in a row should crack it");
        setTemp(helper, anvil, 1320);
        ev = strike(helper, smiths[4], pos, 5, 4, false, ForgeRule.Dir.PX, false).events();
        check(helper, has(ev, BlowEvent.Kind.HEAL) && !Pieces.view(anvil.piece()).crack, "a white blow should mend the crack");
        helper.succeed();
    }

    /** The server's checks on a strike: reach, the hammer, the cooldown, a workpiece on a stone anvil; and a miss changes nothing. */
    static void strikeChecks(GameTestHelper helper) {
        floor(helper);
        BlockPos pos = new BlockPos(1, 1, 1);
        PieceBlockEntity anvil = anvil(helper, pos);
        BlockPos abs = helper.absolutePos(pos);
        Player player = smith(helper, 0.5, 1, 1.5);
        check(helper, strike(helper, player, pos, 5, 4, false, ForgeRule.Dir.PX, false).result() == Striking.Result.NO_WORKPIECE, "an empty anvil gives no blow");
        anvil.put(bloomAt(helper, 1200), now(helper));
        Piece before = Pieces.read(anvil.piece());
        check(helper, strike(helper, player, pos, 5, 4, false, ForgeRule.Dir.PX, false).result() == Striking.Result.IGNORED, "a second click inside the cooldown is ignored");
        Player far = smith(helper, 0.5, 1, 1.5);
        far.setPos(far.getX() + 12, far.getY(), far.getZ());
        check(helper, strike(helper, far, pos, 5, 4, false, ForgeRule.Dir.PX, false).result() == Striking.Result.IGNORED, "a smith out of reach cannot strike");
        Player bare = smith(helper, 0.5, 1, 1.5);
        check(helper, Striking.strike(bare, abs, 5, 4, false, 0, false).result() == Striking.Result.IGNORED, "no hammer, no blow");
        check(helper, before.equals(Pieces.read(anvil.piece())), "ignored clicks should not change the piece");
        Player misser = smith(helper, 0.5, 1, 1.5);
        Striking.Outcome miss = strike(helper, misser, pos, Striking.OFF, Striking.OFF, false, ForgeRule.Dir.PX, false);
        check(helper, miss.result() == Striking.Result.STRUCK && has(miss.events(), BlowEvent.Kind.MISS) && before.equals(Pieces.read(anvil.piece())), "a miss changes nothing");
        check(helper, !Striking.ready(misser, now(helper)), "a miss still starts the hammer's cooldown");
        // A hammer never mines an anvil, whatever the game mode.
        ItemStack hammer = new ItemStack(SmithContent.STONE_HAMMER.get());
        check(helper, !hammer.canDestroyBlock(helper.getLevel().getBlockState(abs), helper.getLevel(), abs, helper.makeMockPlayer(GameType.CREATIVE)), "a hammer must not break an anvil");
        // A finished head on the anvil cannot be struck.
        anvil.take(now(helper));
        anvil.put(new ItemStack(SmithContent.PICK_HEAD.get()), now(helper));
        check(helper, strike(helper, smith(helper, 0.5, 1, 1.5), pos, 5, 4, false, ForgeRule.Dir.PX, false).result() == Striking.Result.NO_WORKPIECE, "a head is not struck");
        helper.succeed();
    }

    // ---- test 6: too hot ----

    /** A bare hand never takes a too-hot piece from a holder, and a too-hot dropped piece is only picked up into empty tongs in the main hand. */
    static void tooHot(GameTestHelper helper) {
        floor(helper);
        BlockPos anvilPos = new BlockPos(0, 1, 0), forgePos = new BlockPos(2, 1, 0), restPos = new BlockPos(2, 1, 2);
        PieceBlockEntity anvil = anvil(helper, anvilPos);
        ForgeBlockEntity forge = forge(helper, forgePos);
        Player player = smith(helper, 1.5, 1, 1.5);
        anvil.put(bloomAt(helper, 160), now(helper));
        forge.put(bloomAt(helper, 160), now(helper));
        check(helper, Handling.rest(helper.getLevel(), helper.absolutePos(restPos.below()), Direction.UP, player, bloomAt(helper, 160)), "a piece should rest on stone");
        PieceBlockEntity rest = helper.getBlockEntity(restPos, PieceBlockEntity.class);
        for (BlockPos pos : List.of(anvilPos, forgePos, restPos)) {
            ItemStack hand = use(helper, player, pos, ItemStack.EMPTY);
            check(helper, hand.isEmpty(), "a bare hand must not take a piece at 160 °C from " + pos);
        }
        check(helper, anvil.hasPiece() && forge.hasPiece() && rest.hasPiece() && pieces(helper) == 3, "all three pieces should still lie in their holders");
        // Just under 150 °C the hand may take them.
        setTemp(helper, anvil, 149);
        ItemStack hand = use(helper, player, anvilPos, ItemStack.EMPTY);
        check(helper, Pieces.isWorkpiece(hand) && !anvil.hasPiece(), "a bare hand should take a piece at 149 °C");
        check(helper, pieces(helper) == 2, "two pieces should remain in the world");

        // Dropped: bare hands, loaded tongs and tongs in the off hand leave it lying; empty tongs in the main hand take it.
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1.1, 1.5));
        ItemEntity dropped = new ItemEntity(helper.getLevel(), at.x, at.y, at.z, bloomAt(helper, 400));
        helper.getLevel().addFreshEntity(dropped);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        dropped.playerTouch(player);
        check(helper, dropped.isAlive() && player.getInventory().isEmpty(), "bare hands must not pick up a hot piece");
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(SmithContent.TONGS.get()));
        dropped.playerTouch(player);
        check(helper, dropped.isAlive() && TongsItem.held(player.getOffhandItem()).isEmpty(), "tongs in the off hand must not pick it up");
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        ItemStack loaded = new ItemStack(SmithContent.TONGS.get());
        TongsItem.setHeld(loaded, bloomAt(helper, 20));
        player.setItemInHand(InteractionHand.MAIN_HAND, loaded);
        dropped.playerTouch(player);
        check(helper, dropped.isAlive(), "loaded tongs must not pick up a second piece");
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, tongs);
        dropped.playerTouch(player);
        check(helper, !dropped.isAlive() && Pieces.isWorkpiece(TongsItem.held(tongs)), "empty tongs in the main hand should pick the hot piece up");
        check(helper, Math.abs(Pieces.temp(TongsItem.held(tongs), now(helper)) - 400) < 5, "the piece keeps its heat in the tongs");
        // A cool dropped piece is picked up by hand as any item is.
        ItemEntity cool = new ItemEntity(helper.getLevel(), at.x, at.y, at.z, bloomAt(helper, 100));
        helper.getLevel().addFreshEntity(cool);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        cool.playerTouch(player);
        check(helper, !cool.isAlive() && player.getInventory().countItem(SmithContent.WORKPIECE_ITEM.get()) == 1, "a piece under 150 °C is picked up by hand");
        helper.succeed();
    }

    // ---- test 5: a piece is never duplicated or lost ----

    /** Breaking the block under a resting piece drops the piece, once. */
    static void supportBroken(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 0.5, 1, 0.5);
        BlockPos support = new BlockPos(1, 1, 1);
        helper.setBlock(support, Blocks.STONE);
        ItemStack left = useTop(helper, player, support, bloomAt(helper, 700));
        check(helper, left.isEmpty() && helper.getLevel().getBlockState(helper.absolutePos(support.above())).is(SmithContent.RESTING_PIECE.get()), "a piece in the hand should rest on a sturdy top");
        check(helper, pieces(helper) == 1, "one piece should lie there");
        check(helper, helper.getLevel().getBlockState(helper.absolutePos(support.above())).getValue(PieceHolderBlock.GLOW) == 1, "a red piece should glow 1");
        helper.getLevel().destroyBlock(helper.absolutePos(support), false);
        helper.runAfterDelay(2, () -> {
            check(helper, helper.getLevel().getBlockState(helper.absolutePos(support.above())).isAir(), "the resting piece should go with its support");
            check(helper, itemsOf(helper, SmithContent.WORKPIECE_ITEM.get()) == 1 && pieces(helper) == 1, "exactly one piece should drop, found " + pieces(helper));
            helper.succeed();
        });
    }

    /** An explosion that takes the anvil, the forge and a resting piece leaves each piece as one item. */
    static void explosion(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 1.5, 1, 1.5);
        PieceBlockEntity anvil = anvil(helper, new BlockPos(1, 1, 0));
        ForgeBlockEntity forge = forge(helper, new BlockPos(1, 1, 2));
        anvil.put(bloomAt(helper, 900), now(helper));
        forge.put(bloomAt(helper, 900), now(helper));
        check(helper, Handling.rest(helper.getLevel(), helper.absolutePos(new BlockPos(0, 0, 1)), Direction.UP, player, bloomAt(helper, 900)), "a piece should rest on the floor");
        check(helper, pieces(helper) == 3, "three pieces to start with");
        Vec3 centre = helper.absoluteVec(new Vec3(1.5, 1.5, 1.5));
        helper.getLevel().explode(null, centre.x, centre.y, centre.z, 3.0f, Level.ExplosionInteraction.TNT);
        helper.runAfterDelay(5, () -> {
            check(helper, helper.getLevel().getBlockState(helper.absolutePos(new BlockPos(0, 1, 1))).isAir(), "the explosion should reach the resting piece");
            check(helper, helper.getLevel().getBlockState(helper.absolutePos(new BlockPos(1, 1, 0))).isAir(), "the explosion should take the anvil");
            check(helper, pieces(helper) == 3, "three pieces should survive the explosion as items or in holders, found " + pieces(helper));
            helper.succeed();
        });
    }

    /** Breaking the anvil or the forge drops its piece once, with the forge's unburnt charcoal; the piece from the fire keeps its heat. */
    static void broken(GameTestHelper helper) {
        floor(helper);
        BlockPos anvilPos = new BlockPos(0, 1, 1), forgePos = new BlockPos(2, 1, 1);
        PieceBlockEntity anvil = anvil(helper, anvilPos);
        ForgeBlockEntity forge = forge(helper, forgePos);
        anvil.put(bloomAt(helper, 700), now(helper));
        forge.setCharcoal(5);
        forge.light();
        forge.put(bloomAt(helper, 20), now(helper));
        helper.runAfterDelay(60, () -> {
            double inFire = forge.pieceTemp(now(helper));
            check(helper, inFire > 200, "the piece should have heated in the fire, " + inFire);
            // A survival break drops the block; a creative break does not, but the piece always drops.
            helper.getLevel().destroyBlock(helper.absolutePos(anvilPos), false);
            helper.getLevel().destroyBlock(helper.absolutePos(forgePos), true);
            helper.runAfterDelay(2, () -> {
                check(helper, pieces(helper) == 2 && itemsOf(helper, SmithContent.WORKPIECE_ITEM.get()) == 2, "each broken holder should drop its piece once, found " + pieces(helper));
                check(helper, itemsOf(helper, SmithContent.STONE_ANVIL_ITEM.get()) == 0 && itemsOf(helper, SmithContent.FORGE_ITEM.get()) == 1, "only the survival break drops the block");
                int charcoal = itemsOf(helper, Items.CHARCOAL);
                check(helper, charcoal == 4, "5 charcoal less 3 seconds of burning should leave 4 whole pieces, got " + charcoal);
                boolean hot = items(helper).stream().anyMatch(e -> Pieces.isWorkpiece(e.getItem()) && Math.abs(Pieces.temp(e.getItem(), now(helper)) - inFire) < 30);
                check(helper, hot, "the piece from the fire should keep its heat");
                helper.succeed();
            });
        });
    }

    static ItemStack roundTrip(GameTestHelper helper, ItemStack stack) {
        var ops = helper.getLevel().registryAccess().createSerializationContext(NbtOps.INSTANCE);
        Tag tag = ItemStack.CODEC.encodeStart(ops, stack).getOrThrow();
        return ItemStack.CODEC.parse(ops, tag).getOrThrow();
    }

    /**
     * A save and load round trip of each holder's block entity, as a chunk unload and reload does it, and of loaded
     * tongs: the piece comes back identical, once, and the reloaded holder goes on cooling and glowing.
     */
    static void saveLoad(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        Player player = smith(helper, 1.5, 1, 1.5);
        BlockPos anvilPos = new BlockPos(0, 1, 0), forgePos = new BlockPos(2, 1, 0), restPos = new BlockPos(2, 1, 2);
        PieceBlockEntity anvil = anvil(helper, anvilPos);
        ForgeBlockEntity forge = forge(helper, forgePos);
        ItemStack worked = bloomAt(helper, 1200);
        Piece p = Pieces.read(worked);
        ForgeRule.setPattern(p, Pattern.PICK_HEAD);
        ForgeRule.blow(p, ForgeRule.Kind.FACE, 5, 4, ForgeRule.Dir.PX, HeatState.YELLOW, false, false, Pieces.table(worked));
        Pieces.write(worked, p);
        anvil.put(worked.copy(), now(helper));
        forge.setCharcoal(3);
        forge.light();
        forge.put(bloomAt(helper, 500), now(helper));
        check(helper, Handling.rest(level, helper.absolutePos(restPos.below()), Direction.UP, player, bloomAt(helper, 900)), "a piece should rest on the floor");
        for (BlockPos rel : List.of(anvilPos, forgePos, restPos)) {
            BlockPos pos = helper.absolutePos(rel);
            BlockEntity be = level.getBlockEntity(pos);
            BlockState state = level.getBlockState(pos);
            ItemStack before = be instanceof ForgeBlockEntity f ? f.piece().copy() : ((PieceBlockEntity) be).piece().copy();
            double temp = ((PieceHolder) be).pieceTemp(now(helper));
            CompoundTag saved = be.saveWithFullMetadata(level.registryAccess());
            BlockEntity loaded = BlockEntity.loadStatic(pos, state, saved, level.registryAccess());
            check(helper, loaded != null && loaded.getClass() == be.getClass(), "the holder at " + rel + " should load again");
            ItemStack after = loaded instanceof ForgeBlockEntity f ? f.piece() : ((PieceBlockEntity) loaded).piece();
            check(helper, ItemStack.matches(before, after), "the piece at " + rel + " should come back identical");
            check(helper, Math.abs(((PieceHolder) loaded).pieceTemp(now(helper)) - temp) < 0.01, "the piece at " + rel + " should come back at the same heat");
            // The reloaded block entity takes the live one's place, as after a chunk reload.
            level.getBlockTicks().clearArea(new net.minecraft.world.level.levelgen.structure.BoundingBox(pos));
            level.setBlockEntity(loaded);
        }
        check(helper, pieces(helper) == 3, "three pieces after the reload, found " + pieces(helper));
        check(helper, Pieces.read(((PieceBlockEntity) level.getBlockEntity(helper.absolutePos(anvilPos))).piece()).equals(p), "the worked piece keeps its grid and record");

        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        TongsItem.setHeld(tongs, worked.copy());
        ItemStack back = roundTrip(helper, tongs);
        check(helper, ItemStack.matches(tongs, back) && ItemStack.matches(TongsItem.held(back), worked), "loaded tongs should come back holding the same piece");
        check(helper, Pieces.read(TongsItem.held(back)).equals(p), "the piece in the tongs keeps its grid and record");
        // A workpiece with no grid, such as one from /give, is the feel-check bloom when first read.
        check(helper, Pieces.read(new ItemStack(SmithContent.WORKPIECE_ITEM.get())).equals(Piece.bloom()), "a bare workpiece should read as the feel-check bloom");
        // On load, a holder with a warm piece schedules its next glow change if none is waiting.
        helper.runAfterDelay(2, () -> {
            check(helper, level.getBlockTicks().hasScheduledTick(helper.absolutePos(restPos), SmithContent.RESTING_PIECE.get()), "a reloaded resting piece should schedule its next glow change");
            check(helper, level.getBlockTicks().hasScheduledTick(helper.absolutePos(anvilPos), SmithContent.STONE_ANVIL.get()), "a reloaded anvil should schedule its next glow change");
            check(helper, pieces(helper) == 3, "still three pieces, found " + pieces(helper));
            helper.succeed();
        });
    }

    /** A smith who dies holding loaded tongs drops them, with the piece still inside, once. */
    static void death(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 1.5, 1, 1.5);
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        ItemStack piece = bloomAt(helper, 900);
        TongsItem.setHeld(tongs, piece);
        player.setItemInHand(InteractionHand.MAIN_HAND, tongs);
        player.die(helper.getLevel().damageSources().genericKill());
        helper.runAfterDelay(2, () -> {
            check(helper, player.getInventory().isEmpty(), "a dead smith keeps nothing");
            List<ItemEntity> dropped = items(helper).stream().filter(e -> e.getItem().is(SmithContent.TONGS.get())).toList();
            check(helper, dropped.size() == 1 && ItemStack.matches(TongsItem.held(dropped.getFirst().getItem()), piece), "the tongs should drop once, still holding the piece");
            check(helper, pieces(helper) == 1, "one piece after the death, found " + pieces(helper));
            helper.succeed();
        });
    }

    /**
     * Hoppers under and beside the anvil and the forge move nothing in or out; a hot piece dropped onto a hopper may be
     * taken in (hoppers are not gated), but it is still one piece.
     */
    static void hoppers(GameTestHelper helper) {
        floor(helper);
        BlockPos anvilPos = new BlockPos(0, 2, 0), forgePos = new BlockPos(2, 2, 2);
        helper.setBlock(anvilPos.below(), Blocks.HOPPER);
        helper.setBlock(forgePos.below(), Blocks.HOPPER);
        PieceBlockEntity anvil = anvil(helper, anvilPos);
        ForgeBlockEntity forge = forge(helper, forgePos);
        anvil.put(bloomAt(helper, 900), now(helper));
        forge.put(bloomAt(helper, 900), now(helper));
        BlockPos besideAnvil = new BlockPos(1, 2, 0), besideForge = new BlockPos(1, 2, 2), loose = new BlockPos(1, 1, 1);
        helper.setBlock(besideAnvil, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.WEST));
        helper.setBlock(besideForge, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.EAST));
        for (BlockPos pos : List.of(besideAnvil, besideForge)) ((Container) helper.getLevel().getBlockEntity(helper.absolutePos(pos))).setItem(0, Pieces.newBloom());
        helper.setBlock(loose, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 2.2, 1.5));
        helper.getLevel().addFreshEntity(new ItemEntity(helper.getLevel(), at.x, at.y, at.z, bloomAt(helper, 900), 0, 0, 0));
        check(helper, pieces(helper) == 5, "five pieces to start with, found " + pieces(helper));
        ItemStack onAnvil = anvil.piece().copy(), inForge = forge.piece().copy();
        helper.runAfterDelay(80, () -> {
            check(helper, ItemStack.matches(anvil.piece(), onAnvil), "hoppers must not move the anvil's piece");
            check(helper, ItemStack.matches(forge.piece(), inForge), "hoppers must not move the forge's piece");
            for (BlockPos pos : List.of(anvilPos.below(), forgePos.below()))
                check(helper, ((Container) helper.getLevel().getBlockEntity(helper.absolutePos(pos))).isEmpty(), "the hopper under " + pos.above() + " should pull nothing out");
            for (BlockPos pos : List.of(besideAnvil, besideForge))
                check(helper, piecesIn(((Container) helper.getLevel().getBlockEntity(helper.absolutePos(pos))).getItem(0)) == 1, "the hopper at " + pos + " should push nothing in");
            check(helper, pieces(helper) == 5, "still five pieces, found " + pieces(helper));
            helper.succeed();
        });
    }

    /** Pick-block on each holder gives the block's own item at most, never the piece or its data. */
    static void pickBlock(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        BlockPos anvilPos = new BlockPos(0, 1, 0), forgePos = new BlockPos(2, 1, 0), restPos = new BlockPos(2, 1, 2);
        anvil(helper, anvilPos).put(bloomAt(helper, 900), now(helper));
        ForgeBlockEntity forge = forge(helper, forgePos);
        forge.setCharcoal(4);
        forge.put(bloomAt(helper, 900), now(helper));
        check(helper, Handling.rest(level, helper.absolutePos(restPos.below()), Direction.UP, player, bloomAt(helper, 900)), "a piece should rest on the floor");
        for (BlockPos rel : List.of(anvilPos, forgePos, restPos)) {
            BlockPos pos = helper.absolutePos(rel);
            BlockState state = level.getBlockState(pos);
            BlockEntity be = level.getBlockEntity(pos);
            ItemStack clone = state.getCloneItemStack(pos, level, true, player);
            check(helper, piecesIn(clone) == 0, "pick-block at " + rel + " must not give a piece, got " + clone);
            // What the server adds to a pick-block with data: the block entity's own data, less what it withholds.
            TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
            be.saveCustomOnly(out);
            be.removeComponentsFromTag(out);
            CompoundTag data = out.buildResult();
            check(helper, !data.contains("piece") && !data.toString().contains("workpiece"), "pick-block data at " + rel + " must hold no piece: " + data);
            if (rel.equals(restPos)) check(helper, clone.isEmpty(), "pick-block on a resting piece gives nothing, got " + clone);
        }
        check(helper, pieces(helper) == 3, "the three pieces stay where they are");
        helper.succeed();
    }

    /** A resting piece: unbreakable by players, not struck ("It needs an anvil"), immovable by pistons, and it takes only one piece. */
    static void restingRules(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        Player player = smith(helper, 1.5, 1, 1.5);
        BlockPos restPos = new BlockPos(1, 1, 0);
        check(helper, Handling.rest(level, helper.absolutePos(restPos.below()), Direction.UP, player, bloomAt(helper, 1200)), "a piece should rest on the floor");
        BlockPos abs = helper.absolutePos(restPos);
        BlockState state = level.getBlockState(abs);
        check(helper, state.getDestroySpeed(level, abs) < 0, "a resting piece cannot be mined");
        var breaking = new net.neoforged.neoforge.event.level.block.BreakBlockEvent(level, abs, state, player);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(breaking);
        check(helper, breaking.isCanceled(), "no player breaks a resting piece, in any game mode");
        check(helper, state.getPistonPushReaction() == net.minecraft.world.level.material.PushReaction.IMMOVEABLE, "pistons cannot move a resting piece");
        check(helper, state.getValue(PieceHolderBlock.GLOW) == 3 && state.getLightEmission(level, abs) == 12, "a yellow piece should glow 3 and light 12");
        Piece before = Pieces.read(helper.getBlockEntity(restPos, PieceBlockEntity.class).piece());
        check(helper, strike(helper, player, restPos, 5, 4, false, ForgeRule.Dir.PX, false).result() == Striking.Result.IGNORED, "a resting piece is not struck");
        use(helper, player, restPos, new ItemStack(SmithContent.STONE_HAMMER.get()));
        check(helper, before.equals(Pieces.read(helper.getBlockEntity(restPos, PieceBlockEntity.class).piece())), "a hammer does nothing to a resting piece");
        // A second piece cannot be put on it, and a piece cannot rest on a block that is not sturdy on top.
        ItemStack second = use(helper, player, restPos, Pieces.newBloom());
        check(helper, Pieces.isWorkpiece(second) && pieces(helper) == 1, "a resting piece takes no second piece");
        helper.setBlock(new BlockPos(1, 1, 2), Blocks.OAK_FENCE);
        check(helper, !Handling.rest(level, helper.absolutePos(new BlockPos(1, 1, 2)), Direction.UP, player, Pieces.newBloom()), "a piece cannot rest on a fence");
        // Tongs lift it; the block goes with the piece.
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        use(helper, player, restPos, tongs);
        check(helper, Pieces.isWorkpiece(TongsItem.held(tongs)) && level.getBlockState(abs).isAir(), "tongs should lift a resting piece and leave nothing behind");
        check(helper, itemsOf(helper, SmithContent.WORKPIECE_ITEM.get()) == 0, "lifting it must not also drop it");
        helper.succeed();
    }

    // ---- quench, forge and finishing ----

    /** Quench: any piece too hot to touch drops to 40 °C; a cauldron loses a level only for Orange or hotter; a cool piece is refused. */
    static void quench(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        Player player = smith(helper, 1.5, 1, 1.5);
        BlockPos cauldron = new BlockPos(1, 1, 0);
        helper.setBlock(cauldron, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        double[] temps = {100, 300, 600, 900};
        int[] levels = {3, 3, 3, 2};
        for (int i = 0; i < temps.length; i++) {
            TongsItem.setHeld(tongs, billetAt(helper, temps[i]));
            use(helper, player, cauldron, tongs);
            double after = Pieces.temp(TongsItem.held(tongs), now(helper));
            double want = temps[i] < Heat.TOO_HOT_C ? temps[i] : Handling.QUENCHED_C;
            check(helper, Math.abs(after - want) < 1, "a piece at " + temps[i] + " °C should be at " + want + " after the water, got " + after);
            int water = level.getBlockState(helper.absolutePos(cauldron)).getValue(LayeredCauldronBlock.LEVEL);
            check(helper, water == levels[i], "after a piece at " + temps[i] + " °C the cauldron should be at level " + levels[i] + ", got " + water);
            check(helper, Pieces.isWorkpiece(TongsItem.held(tongs)), "a billet with no pattern stays a billet");
        }
        // A water source block quenches too, and loses nothing.
        helper.setBlock(new BlockPos(1, 1, 2), Blocks.WATER);
        TongsItem.setHeld(tongs, billetAt(helper, 900));
        use(helper, player, new BlockPos(1, 1, 2), tongs);
        check(helper, Math.abs(Pieces.temp(TongsItem.held(tongs), now(helper)) - Handling.QUENCHED_C) < 1, "a water source should quench");
        // A dry cauldron says so to tongs with a hot piece. Three quenches at orange or hotter empty a full one.
        helper.setBlock(cauldron, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 1));
        TongsItem.setHeld(tongs, billetAt(helper, 900));
        use(helper, player, cauldron, tongs);
        check(helper, level.getBlockState(helper.absolutePos(cauldron)).is(Blocks.CAULDRON), "the last level is spent by a quench at 900 °C");
        TongsItem.setHeld(tongs, billetAt(helper, 900));
        Handling.lastSaid(player);
        use(helper, player, cauldron, tongs);
        String dry = Handling.lastSaid(player);
        check(helper, dry.equals("The cauldron is dry. Fill it with water."), "a hot piece on a dry cauldron: said \"" + dry + "\"");
        check(helper, Math.abs(Pieces.temp(TongsItem.held(tongs), now(helper)) - 900) < 5, "and the piece is still hot in the tongs");
        TongsItem.setHeld(tongs, billetAt(helper, 30));
        use(helper, player, cauldron, tongs);
        String cool = Handling.lastSaid(player);
        check(helper, cool.equals("It cannot lie there. Set it on a flat top."), "a cool piece has no use for water: said \"" + cool + "\"");
        helper.succeed();
    }

    /**
     * The forge: only workpieces go in the fire; the fire is out, gentle or blown; fuel burns once a second, three
     * times as fast when blown; a piece above its burn point loses 1 unit for each full second there; taking a piece
     * out of a lit fire at Red or hotter counts a heat and owes scale. A refused click is used up: flint and steel in
     * either hand never sets a real fire.
     */
    static void forgeFire(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        Player player = smith(helper, 1.5, 1, 1.5);
        BlockPos forgePos = new BlockPos(1, 1, 1), bellowsPos = new BlockPos(1, 1, 0);
        ForgeBlockEntity forge = forge(helper, forgePos);
        ItemStack head = use(helper, player, forgePos, new ItemStack(SmithContent.PICK_HEAD.get()));
        check(helper, !forge.hasPiece() && head.is(SmithContent.PICK_HEAD.get()), "a finished head is refused by the forge");
        ItemStack flint = use(helper, player, forgePos, new ItemStack(Items.FLINT_AND_STEEL));
        check(helper, forge.fire() == ForgeBlock.Fire.OUT, "a forge with no fuel does not light");
        check(helper, noFire(helper) && flint.getDamageValue() == 0, "a refused flint and steel must not set a real fire beside the forge");
        // An unlit forge is only a place to lie: a piece taken out of it has had no heat, however hot it is.
        ItemStack counter = new ItemStack(SmithContent.TONGS.get());
        forge.put(billetAt(helper, 600), now(helper));
        use(helper, player, forgePos, counter);
        check(helper, Pieces.view(TongsItem.held(counter)).heats == 0 && !Pieces.view(TongsItem.held(counter)).scaleDue, "a red piece taken out of an unlit forge has had no heat and owes no scale");
        TongsItem.setHeld(counter, ItemStack.EMPTY);
        use(helper, player, forgePos, new ItemStack(Items.CHARCOAL, 3));
        check(helper, forge.fuel() == ForgeBlockEntity.FUEL_PER_CHARCOAL && player.getMainHandItem().getCount() == 2, "one click adds one charcoal");
        forge.setCharcoal(6);
        use(helper, player, forgePos, new ItemStack(Items.FLINT_AND_STEEL));
        BlockPos abs = helper.absolutePos(forgePos);
        check(helper, forge.fire() == ForgeBlock.Fire.GENTLE && level.getBlockState(abs).getLightEmission(level, abs) == 10, "a lit forge burns gently with light 10");
        flint = use(helper, player, forgePos, new ItemStack(Items.FLINT_AND_STEEL));
        check(helper, noFire(helper) && flint.getDamageValue() == 0, "flint and steel on a lit forge must not set a real fire beside it");
        // The same from the off hand, when the main hand's item has nothing to do with the forge.
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SmithContent.STONE_HAMMER.get()));
        ItemStack offFlint = new ItemStack(Items.FLINT_AND_STEEL);
        player.setItemInHand(InteractionHand.OFF_HAND, offFlint);
        BlockHitResult side = new BlockHitResult(Vec3.atCenterOf(abs), Direction.NORTH, abs, false);
        check(helper, !level.getBlockState(abs).useItemOn(player.getMainHandItem(), level, player, InteractionHand.MAIN_HAND, side).consumesAction(),
                "a hammer in the main hand passes on a forge, so the off hand is tried");
        check(helper, level.getBlockState(abs).useItemOn(offFlint, level, player, InteractionHand.OFF_HAND, side).consumesAction() && noFire(helper) && offFlint.getDamageValue() == 0,
                "flint and steel in the off hand on a lit forge is used up by the forge and sets no fire");
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        // A heat is counted, and scale owed, from Red, out of a lit fire; a piece taken out dark has had no heat.
        forge.put(billetAt(helper, 600), now(helper));
        use(helper, player, forgePos, counter);
        check(helper, Pieces.view(TongsItem.held(counter)).heats == 1 && Pieces.view(TongsItem.held(counter)).scaleDue, "a piece taken out of the fire red has had a heat and owes scale");
        forge.put(billetAt(helper, 500), now(helper));
        TongsItem.setHeld(counter, ItemStack.EMPTY);
        use(helper, player, forgePos, counter);
        check(helper, Pieces.view(TongsItem.held(counter)).heats == 0 && !Pieces.view(TongsItem.held(counter)).scaleDue, "a piece taken out dark has had no heat");
        // Loaded tongs on a full forge are refused, and the piece stays in the tongs.
        forge.put(billetAt(helper, 20), now(helper));
        ItemStack loaded = new ItemStack(SmithContent.TONGS.get());
        TongsItem.setHeld(loaded, billetAt(helper, 20));
        useTop(helper, player, forgePos, loaded);
        check(helper, !TongsItem.held(loaded).isEmpty() && pieces(helper) == 1, "loaded tongs on a full forge keep their piece and set nothing down");
        forge.take(now(helper));
        int fuel0 = forge.fuel();
        long t0 = now(helper);
        Script script = new Script(helper);
        script.after(100, () -> {
            int used = fuel0 - forge.fuel();
            check(helper, used == 5, "a gentle fire should use 1 fuel a second: 5 in 100 ticks, used " + used);
            helper.setBlock(bellowsPos, SmithContent.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, Direction.SOUTH));
            helper.setBlock(bellowsPos.above(), Blocks.REDSTONE_BLOCK);
        });
        int[] fuel1 = new int[1];
        script.after(2, () -> {
            check(helper, forge.fire() == ForgeBlock.Fire.BLOWN && level.getBlockState(abs).getLightEmission(level, abs) == 15, "a working bellows blows the fire, light 15");
            fuel1[0] = forge.fuel();
            // A bloom already past its burn point (1,479 °C for soft iron): it loses a unit for each full second it stays there.
            forge.put(bloomAt(helper, 1490), now(helper));
        });
        script.after(100, () -> {
            int used = fuel1[0] - forge.fuel();
            check(helper, used >= 14 && used <= 16, "a blown fire should use 3 fuel a second: 15 in 100 ticks, used " + used);
            int metal = Pieces.view(forge.piece()).g.metal();
            check(helper, metal >= 93 && metal <= 95, "5 seconds of burning should take 4 or 5 units off 98, left " + metal);
            ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
            use(helper, player, forgePos, tongs);
            Piece out = Pieces.view(TongsItem.held(tongs));
            check(helper, out.heats == 1 && out.scaleDue, "a piece taken out white has had one heat and owes scale");
            check(helper, Pieces.temp(TongsItem.held(tongs), now(helper)) > 1450, "it comes out with its heat");
            // Taking the bellows away drops the fire back to gentle.
            helper.setBlock(bellowsPos.above(), Blocks.AIR);
        });
        script.after(4, () -> check(helper, forge.fire() == ForgeBlock.Fire.GENTLE, "with the bellows still, the fire is gentle again, fire " + forge.fire()));
        script.then(() -> {
            // A piece burnt down to nothing is gone.
            Piece sliver = new Piece(new Grid(), 0);
            sliver.g.set(5, 4, 1, 0, false);
            ItemStack stack = new ItemStack(SmithContent.WORKPIECE_ITEM.get());
            Pieces.write(stack, sliver);
            Pieces.setTemp(stack, 1490, now(helper));
            helper.setBlock(bellowsPos.above(), Blocks.REDSTONE_BLOCK);
            forge.put(stack, now(helper));
        });
        script.after(60, () -> check(helper, !forge.hasPiece() && pieces(helper) == 0, "a sliver burnt to nothing should be gone"));
        script.start();
    }

    /**
     * Becoming a head: a workpiece that meets its pattern stays a workpiece while tongs hold it hot, and becomes a rough
     * head when a bare hand takes it; a cracked one is Rough at best, with three quarters of the durability.
     */
    static void becomingAHead(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 1.5, 1, 1.5);
        BlockPos pos = new BlockPos(1, 1, 0);
        PieceBlockEntity anvil = anvil(helper, pos);
        anvil.put(fineBilletAt(helper, 900), now(helper));
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        use(helper, player, pos, tongs);
        check(helper, Pieces.isWorkpiece(TongsItem.held(tongs)), "lifted hot in the tongs it stays a workpiece");
        check(helper, TongsItem.held(tongs).getHoverName().getString().equals("Unfinished pick head"), "a billet with a pattern is an unfinished pick head, got " + TongsItem.held(tongs).getHoverName().getString());
        player.setShiftKeyDown(true);
        tongs.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        check(helper, !TongsItem.held(tongs).isEmpty() && player.getInventory().countItem(SmithContent.ROUGH_PICK_HEAD.get()) == 0, "a hot piece does not go from tongs to the inventory");
        player.setShiftKeyDown(false);
        use(helper, player, pos, tongs);
        setTemp(helper, anvil, 100);
        ItemStack head = use(helper, player, pos, ItemStack.EMPTY);
        check(helper, head.is(SmithContent.ROUGH_PICK_HEAD.get()) && Pieces.view(head).grade == Grade.FINE, "a bare hand takes it as a rough head, Fine, got " + head);
        check(helper, Pieces.durability(head) == 298, "Fine soft iron (256 uses) forged with no heat counted is 256 x 56 / 48 = 298, got " + Pieces.durability(head));
        // The skin is a slope (AL, 25 Dec): a forty-eighth of the uses for each heat up to 8. The finish's names are looks only.
        for (int[] c : new int[][] {{1, 293}, {2, 288}, {3, 282}, {4, 277}, {8, 256}, {9, 256}}) {
            ItemStack billet = fineBilletAt(helper, 100);
            Piece heated = Pieces.read(billet);
            heated.heats = c[0];
            Pieces.write(billet, heated);
            int got = Pieces.durability(Pieces.finish(billet));
            check(helper, got == c[1], "a Fine head forged in " + c[0] + " heats should give " + c[1] + ", got " + got);
        }
        Pattern pk = Pattern.PICK_HEAD;
        check(helper, Finish.of(3, pk) == Finish.BRIGHT && Finish.of(4, pk) == Finish.PLAIN && Finish.of(8, pk) == Finish.PLAIN && Finish.of(9, pk) == Finish.SCALED, "the finish by heats");
        // Cracked: Rough at best, times 0.75.
        ItemStack cracked = fineBilletAt(helper, 100);
        Piece p = Pieces.read(cracked);
        p.crack = true;
        Pieces.write(cracked, p);
        ItemStack rough = Pieces.finish(cracked);
        check(helper, Pieces.view(rough).grade == Grade.ROUGH && Pieces.durability(rough) == 120, "a cracked head is Rough with 120 durability, got " + Pieces.durability(rough));
        ItemStack pick = HaftRecipe.pick(rough.transmuteCopy(SmithContent.PICK_HEAD.get()));
        check(helper, pick.getMaxDamage() == 120, "its pick has 120 durability");
        // The names by state, and a piece that does not meet its pattern stays a workpiece.
        check(helper, Pieces.newBloom().getHoverName().getString().equals("Bloom of soft iron") && billetAt(helper, 20).getHoverName().getString().equals("Billet of soft iron"), "a bloom and a billet are named by their metal");
        check(helper, Pieces.isWorkpiece(Pieces.finish(billetAt(helper, 20))), "a billet with no pattern does not become a head");
        helper.succeed();
    }

    /**
     * A bloom has no grade and cannot be punched: a punch aimed at a red ring on a bloom is refused and not counted,
     * and a bloom that fills its pattern, eyes and all, does not become a head by quenching or by hand. With the slag
     * out it does.
     */
    static void rawBloom(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 0.5, 1, 1.5);
        BlockPos pos = new BlockPos(1, 1, 1), cauldron = new BlockPos(1, 1, 0);
        PieceBlockEntity anvil = anvil(helper, pos);
        helper.setBlock(cauldron, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
        ItemStack bloom = bloomAt(helper, 1350);
        Piece p = Pieces.read(bloom);
        ForgeRule.setPattern(p, Pattern.PICK_HEAD);
        Pieces.write(bloom, p);
        anvil.put(bloom, now(helper));
        Piece before = Pieces.read(anvil.piece());
        Striking.Outcome raw = strike(helper, player, pos, 5, 4, false, ForgeRule.Dir.PX, true);
        check(helper, raw.result() == Striking.Result.STRUCK && raw.events().size() == 1 && has(raw.events(), BlowEvent.Kind.RAW), "a punch on a bloom should be refused as raw, got " + Reference.json(raw.events()));
        check(helper, before.equals(Pieces.read(anvil.piece())) && Pieces.view(anvil.piece()).blows == 0, "a refused punch changes nothing and is not counted");
        anvil.take(now(helper));

        // The reviewer's piece: every pattern cell filled and both eyes open, but still full of slag.
        ItemStack slaggy = fineBilletAt(helper, 900);
        Piece q = Pieces.read(slaggy);
        for (int x = 2; x <= 9; x++) q.g.set(x, 3, 2, 1, false);
        check(helper, q.isBloom() && Pattern.PICK_HEAD.grade(q.g) == Grade.FINE, "the test piece should fill the pattern and still be a bloom");
        ForgeRule.setPattern(q, Pattern.PICK_HEAD);
        check(helper, q.grade == null, "a bloom has no grade, got " + q.grade);
        Pieces.write(slaggy, q);
        check(helper, Pieces.isWorkpiece(Pieces.finish(slaggy)), "a bloom does not become a head");
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        TongsItem.setHeld(tongs, slaggy);
        use(helper, player, cauldron, tongs);
        check(helper, Pieces.isWorkpiece(TongsItem.held(tongs)) && Math.abs(Pieces.temp(TongsItem.held(tongs), now(helper)) - Handling.QUENCHED_C) < 1,
                "quenched, a slag-filled bloom cools but stays a workpiece, got " + TongsItem.held(tongs));
        anvil.put(TongsItem.held(tongs).copy(), now(helper));
        ItemStack taken = use(helper, player, pos, ItemStack.EMPTY);
        check(helper, Pieces.isWorkpiece(taken), "a bare hand takes a cool bloom as a bloom, got " + taken);
        // The same piece with the slag out is a Fine head.
        for (int x = 2; x <= 9; x++) q.g.set(x, 3, 2, 0, false);
        Pieces.write(taken, q);
        ItemStack head = Pieces.finish(taken);
        check(helper, head.is(SmithContent.ROUGH_PICK_HEAD.get()) && Pieces.view(head).grade == Grade.FINE, "with the slag out it is a Fine rough head, got " + head);
        check(helper, Pieces.record(head).kept() == 64, "a head's iron kept is fixed when it is made, got " + Pieces.record(head).kept());
        helper.succeed();
    }

    /**
     * Sneaking with the punch in the other hand can never punch by itself: a punch is a hammer blow. Sneak-right-click
     * with an empty hand takes the piece whole, a strike without the hammer is no strike, and a sneaking hammer blow
     * without the punch is an ordinary blow.
     */
    static void onlyAHammerPunches(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 0.5, 1, 1.5);
        BlockPos pos = new BlockPos(1, 1, 1);
        PieceBlockEntity anvil = anvil(helper, pos);
        anvil.put(fineBilletAt(helper, 1000), now(helper));
        Piece before = Pieces.read(anvil.piece());
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(SmithContent.PUNCH.get()));
        player.setShiftKeyDown(true);
        // No hammer: the strike message is ignored, whatever it claims.
        for (ItemStack main : new ItemStack[] {ItemStack.EMPTY, new ItemStack(SmithContent.PUNCH.get()), new ItemStack(SmithContent.TONGS.get())}) {
            player.setItemInHand(InteractionHand.MAIN_HAND, main);
            Striking.Outcome out = Striking.strike(player, helper.absolutePos(pos), 3, 3, false, ForgeRule.Dir.PX.index(), true);
            check(helper, out.result() == Striking.Result.IGNORED && before.equals(Pieces.read(anvil.piece())), "a strike without the hammer should do nothing, with " + main);
        }
        // The hammer, sneaking, but no punch in the other hand: an ordinary blow.
        Striking.Outcome plain = strike(helper, player, pos, 3, 3, false, ForgeRule.Dir.PX, false, true);
        check(helper, plain.result() == Striking.Result.STRUCK && !has(plain.events(), BlowEvent.Kind.PUNCH) && !Pieces.read(anvil.piece()).g.eye(3, 3),
                "sneaking without the punch should not punch, got " + Reference.json(plain.events()));
        // Sneak-right-click with tongs and the punch in the other hand takes the piece, holes as they were.
        Piece lying = Pieces.read(anvil.piece());
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(SmithContent.PUNCH.get()));
        ItemStack tongs = use(helper, player, pos, new ItemStack(SmithContent.TONGS.get()));
        check(helper, !anvil.hasPiece() && lying.g.equals(Pieces.read(TongsItem.held(tongs)).g), "sneaking to take the piece should take it unchanged");
        player.setShiftKeyDown(false);
        helper.succeed();
    }

    /** A head from the first build, whose middle grade was called Clean, is Sound: it keeps a grade, a record and its durability. */
    static void oldCleanGrade(GameTestHelper helper) {
        ItemStack head = Pieces.finish(fineBilletAt(helper, 20));
        Workpiece made = head.get(SmithContent.WORKPIECE.get());
        com.google.gson.JsonObject json = Workpiece.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, made).getOrThrow().getAsJsonObject();
        check(helper, json.get("grade").getAsString().equals("fine"), "the test head should be written as fine, got " + json.get("grade"));
        json.addProperty("grade", "clean");
        Workpiece old = Workpiece.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).getOrThrow();
        check(helper, old.view().grade == Grade.SOUND, "an old Clean head should read as Sound, got " + old.view().grade);
        head.set(SmithContent.WORKPIECE.get(), old);
        check(helper, Pieces.durability(head) == AnvilRule.headUses(old.view(), Pieces.metal(head).makeup()) && Pieces.durability(head) > 0, "an old Clean head should keep a durability");
        json.addProperty("grade", "nonsense");
        check(helper, Workpiece.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).getOrThrow().view().grade == null, "an unknown grade is no grade");
        helper.succeed();
    }

    /** Every cell's drawn height, summed, and the tallest of them, in units. */
    private static int[] drawn(Grid g) {
        int sum = 0, tallest = 0;
        for (int y = 0; y < Grid.H; y++)
            for (int x = 0; x < Grid.W; x++) {
                int h = Geometry.drawnHeight(g, x, y);
                sum += h;
                tallest = Math.max(tallest, h);
            }
        return new int[] {sum, tallest};
    }

    /**
     * Slag as the smith sees it: a cell is drawn as tall as its metal and its slag together, so a blow that drives
     * slag out makes the lump sink by exactly that slag. All through the walkthrough the piece stays inside the box
     * the anvil gives it for aiming.
     */
    static void slagHeight(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 0.5, 1, 1.5);
        BlockPos pos = new BlockPos(1, 1, 1);
        PieceBlockEntity anvil = anvil(helper, pos);
        anvil.put(bloomAt(helper, 1300), now(helper));
        Piece before = Pieces.read(anvil.piece());
        check(helper, drawn(before.g)[0] == before.g.metal() + before.g.slagTotal(), "a bloom is drawn as tall as its metal and slag together");
        Striking.Outcome blow = strike(helper, player, pos, 5, 3, false, ForgeRule.Dir.PX, false);
        int slag = 0;
        for (BlowEvent e : blow.events()) if (e.kind() == BlowEvent.Kind.SLAG) slag += e.amount();
        Piece after = Pieces.read(anvil.piece());
        check(helper, slag > 0, "a white blow on a fresh bloom should drive out slag, got " + Reference.json(blow.events()));
        check(helper, drawn(after.g)[0] == drawn(before.g)[0] - slag, "the lump should sink by the slag that left: " + drawn(before.g)[0] + " to " + drawn(after.g)[0] + " for " + slag);

        int box = (int) Math.round(Geometry.MAX_DRAWN_PIXELS * 2);
        // The tallest cell a grid can hold, under the most slag, is still inside the box.
        Grid tall = new Grid();
        tall.set(0, 0, Grid.HMAX, Geometry.SLAG_MAX, false);
        check(helper, drawn(tall)[1] == box, "the box should be sized for the tallest cell, " + drawn(tall)[1] + " units against " + box);
        Piece p = Piece.bloom();
        int tallest = drawn(p.g)[1];
        for (Reference.Step step : Reference.walkthrough().steps()) {
            Reference.apply(p, step, WorkingTable.SOFT_IRON);
            tallest = Math.max(tallest, drawn(p.g)[1]);
        }
        check(helper, tallest <= box, "the piece should never stand taller than " + box + " units, got " + tallest);
        double top = helper.getBlockState(pos).getShape(helper.getLevel(), helper.absolutePos(pos)).max(Direction.Axis.Y);
        check(helper, Math.abs(top - (10 + Geometry.MAX_DRAWN_PIXELS) / 16.0) < 1e-6, "the anvil's outline should reach the top of the tallest piece, got " + top);
        helper.succeed();
    }

    /**
     * The free punch: with the punch in the other hand and sneaking, a blow on any square that holds metal punches a
     * hole there. Without sneaking the same blow is an ordinary one. A bloom refuses it. A hole in a square of the
     * outline leaves that square empty for good and lowers the grade.
     */
    static void freePunch(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 0.5, 1, 1.5);
        BlockPos pos = new BlockPos(1, 1, 1);
        PieceBlockEntity anvil = anvil(helper, pos);
        anvil.put(fineBilletAt(helper, 1000), now(helper));
        int px = -1, py = -1;
        for (int y = 0; y < Grid.H && px < 0; y++)
            for (int x = 0; x < Grid.W && px < 0; x++)
                if (Pattern.PICK_HEAD.mark(x, y) == 'X') {
                    px = x;
                    py = y;
                }
        Piece before = Pieces.read(anvil.piece());
        check(helper, before.grade == Grade.FINE && before.g.h(px, py) == 2, "the test piece should be Fine");
        Striking.Outcome plain = strike(helper, player, pos, px, py, false, ForgeRule.Dir.PX, true, false);
        check(helper, plain.result() == Striking.Result.STRUCK && !has(plain.events(), BlowEvent.Kind.PUNCH) && !Pieces.read(anvil.piece()).g.eye(px, py),
                "without sneaking, the punch works on the red rings only, got " + Reference.json(plain.events()));
        int fx = px, fy = py;
        Script script = new Script(helper);
        script.when(() -> Striking.ready(player, now(helper)), () -> {
            Piece was = Pieces.read(anvil.piece());
            Striking.Outcome free = strike(helper, player, pos, fx, fy, false, ForgeRule.Dir.PX, true, true);
            Piece now = Pieces.read(anvil.piece());
            check(helper, free.result() == Striking.Result.STRUCK && has(free.events(), BlowEvent.Kind.PUNCH), "sneaking with the punch should punch any metal square, got " + Reference.json(free.events()));
            check(helper, now.g.eye(fx, fy) && now.g.h(fx, fy) == 0, "the square should be a hole");
            check(helper, now.g.metal() == was.g.metal() - 1, "a punch loses 1 unit, " + was.g.metal() + " to " + now.g.metal());
            check(helper, now.grade != Grade.FINE && Pattern.PICK_HEAD.grade(now.g) != Grade.FINE, "a hole in the outline lowers the grade, got " + now.grade);
        });
        script.when(() -> Striking.ready(player, now(helper)), () -> {
            // Without the punch, sneaking changes nothing about a blow.
            Piece was = Pieces.read(anvil.piece());
            Striking.Outcome noPunch = strike(helper, player, pos, fx + 1, fy, false, ForgeRule.Dir.PX, false, true);
            check(helper, !has(noPunch.events(), BlowEvent.Kind.PUNCH) && Pieces.read(anvil.piece()).g.eye(fx + 1, fy) == was.g.eye(fx + 1, fy), "no punch in the other hand, no hole");
            // A bloom refuses it.
            ItemStack bloom = bloomAt(helper, 1350);
            anvil.update(bloom);
        });
        script.when(() -> Striking.ready(player, now(helper)), () -> {
            Piece was = Pieces.read(anvil.piece());
            int bx = -1, by = -1;
            for (int y = 0; y < Grid.H && bx < 0; y++)
                for (int x = 0; x < Grid.W && bx < 0; x++)
                    if (was.g.h(x, y) > 0) {
                        bx = x;
                        by = y;
                    }
            Striking.Outcome raw = strike(helper, player, pos, bx, by, false, ForgeRule.Dir.PX, true, true);
            check(helper, has(raw.events(), BlowEvent.Kind.RAW) && was.equals(Pieces.read(anvil.piece())), "a free punch on a bloom should be refused as raw, got " + Reference.json(raw.events()));
        });
        script.start();
    }

    /** A Fine billet at Yellow with some of its outline's squares thinned to height 1, a lump of 4 on (3, 4), and spare metal off the outline. */
    static ItemStack thinnedBilletAt(GameTestHelper helper, int[][] thin, int spare) {
        ItemStack billet = fineBilletAt(helper, 1200);
        Piece p = Pieces.read(billet);
        for (int[] c : thin) p.g.set(c[0], c[1], 1, 0, false);
        p.g.set(3, 4, 4, 0, false);
        // Well away from the blow.
        for (int i = 0; i < spare; i++) p.g.set(11 - i, 0, 2, 0, false);
        ForgeRule.setPattern(p, Pattern.PICK_HEAD);
        Pieces.write(billet, p);
        return billet;
    }

    /**
     * The action bar when the grade changes: where the head stands with the real count of empty squares, what a fall
     * lost, the one warning that iron is low, and the bright finish named when the piece becomes a head.
     */
    static void whereTheHeadStands(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 0.5, 1, 1.5);
        BlockPos pos = new BlockPos(1, 1, 1), cauldron = new BlockPos(1, 1, 0);
        PieceBlockEntity anvil = anvil(helper, pos);
        helper.setBlock(cauldron, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
        // Each case: the squares thinned to start with, and the line a flatten on (3, 4) brings, which fills (2, 4).
        int[][][] thin = {
                {{2, 4}, {9, 3}, {9, 5}, {8, 5}, {7, 5}},
                {{2, 4}, {9, 3}, {9, 5}},
                {{2, 4}}};
        String[] want = {
                "Rough head: 4 squares empty. Fill them for a tougher pick, or quench it.",
                "Sound head: 2 squares empty. Fill them for a Fine head, or quench it.",
                "Fine head: every square filled. Quench it."};
        Script script = new Script(helper);
        for (int i = 0; i < want.length; i++) {
            int n = i;
            script.when(() -> Striking.ready(player, now(helper)), () -> {
                anvil.update(thinnedBilletAt(helper, thin[n], 8));
                Grade was = Pieces.view(anvil.piece()).grade;
                Striking.Outcome out = strike(helper, player, pos, 3, 4, false, ForgeRule.Dir.PX, false);
                Piece now = Pieces.view(anvil.piece());
                check(helper, now.g.h(2, 4) == 2 && now.grade != was, "case " + n + ": the blow should fill (2, 4) and raise the grade from " + was + ", got "
                        + now.grade + " " + Reference.json(out.events()));
                String said = Handling.lastSaid(player);
                check(helper, said.equals(want[n]), "case " + n + ": the action bar should say \"" + want[n] + "\", said \"" + said + "\"");
            });
        }
        // A fall: a free punch through a square of a Fine head's outline.
        script.when(() -> Striking.ready(player, now(helper)), () -> {
            anvil.update(fineBilletAt(helper, 1200));
            strike(helper, player, pos, 2, 4, false, ForgeRule.Dir.PX, true, true);
            String said = Handling.lastSaid(player);
            check(helper, said.equals("A square was lost. Now Sound: 1 square empty."), "a fall should say what was lost, said \"" + said + "\"");
        });
        // A fall below the pattern: a free punch through a square of a Rough head with 4 squares empty already.
        script.when(() -> Striking.ready(player, now(helper)), () -> {
            anvil.update(thinnedBilletAt(helper, new int[][] {{9, 3}, {9, 5}, {8, 5}, {7, 5}}, 8));
            check(helper, Pieces.view(anvil.piece()).grade == Grade.ROUGH, "the test piece should be Rough, is " + Pieces.view(anvil.piece()).grade);
            strike(helper, player, pos, 2, 4, false, ForgeRule.Dir.PX, true, true);
            String said = Handling.lastSaid(player);
            check(helper, Pieces.view(anvil.piece()).grade == null && said.equals("A square was lost. No longer a pick head: 5 squares empty."),
                    "a fall below Rough should say so, said \"" + said + "\"");
        });
        // A cracked piece is never promised more than Rough: the blow that would make it Sound says it is cracked.
        script.when(() -> Striking.ready(player, now(helper)), () -> {
            ItemStack billet = thinnedBilletAt(helper, thin[1], 8);
            Piece p = Pieces.read(billet);
            p.crack = true;
            Pieces.write(billet, p);
            anvil.update(billet);
            strike(helper, player, pos, 3, 4, false, ForgeRule.Dir.PX, false);
            String said = Handling.lastSaid(player);
            check(helper, Pieces.view(anvil.piece()).grade == Grade.SOUND && Pieces.view(anvil.piece()).crack, "the piece should be Sound by shape and still cracked");
            check(helper, said.equals("Rough head: it is cracked. Weld it shut at white heat, or quench it."), "a cracked head should be told so, said \"" + said + "\"");
        });
        // A white blow welds the crack shut and names the true grade at once.
        script.when(() -> Striking.ready(player, now(helper)), () -> {
            setTemp(helper, anvil, 1320);
            Striking.Outcome out = strike(helper, player, pos, 9, 4, false, ForgeRule.Dir.PX, false);
            String said = Handling.lastSaid(player);
            check(helper, has(out.events(), BlowEvent.Kind.HEAL) && !Pieces.view(anvil.piece()).crack, "a white blow should weld the crack, got " + Reference.json(out.events()));
            check(helper, said.equals("Sound head: 2 squares empty. Fill them for a Fine head, or quench it."), "mending should name the true grade, said \"" + said + "\"");
        });
        // Low iron, once: the first blow of a heat burns 2 units as scale and leaves 70, within 6 of the 64 a Fine head needs.
        script.when(() -> Striking.ready(player, now(helper)), () -> {
            ItemStack billet = thinnedBilletAt(helper, new int[0][], 3);
            Piece p = Pieces.read(billet);
            p.scaleDue = true;
            Pieces.write(billet, p);
            check(helper, p.g.metal() == 72 && !Worth.lowIron(p), "the test piece should hold 72 units, not yet low, holds " + p.g.metal());
            anvil.update(billet);
            strike(helper, player, pos, 9, 4, false, ForgeRule.Dir.PX, false);
            Piece now = Pieces.view(anvil.piece());
            check(helper, now.g.metal() == 70, "scale should leave 70 units, left " + now.g.metal());
            String said = Handling.lastSaid(player);
            check(helper, said.equals("Little spare metal left. Each heat burns a flake."), "low iron should be told, said \"" + said + "\"");
        });
        script.when(() -> Striking.ready(player, now(helper)), () -> {
            strike(helper, player, pos, 9, 4, false, ForgeRule.Dir.PX, false);
            String said = Handling.lastSaid(player);
            check(helper, !said.startsWith("Little spare iron"), "low iron is told once, said again: \"" + said + "\"");
        });
        // The quench names the head and its grade, whatever its finish.
        script.then(() -> {
            anvil.take(now(helper));
            for (int[] c : new int[][] {{1, 1}, {3, 1}, {4, 0}}) {
                ItemStack billet = fineBilletAt(helper, 900);
                Piece p = Pieces.read(billet);
                p.heats = c[0];
                Pieces.write(billet, p);
                ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
                TongsItem.setHeld(tongs, billet);
                use(helper, player, cauldron, tongs);
                check(helper, TongsItem.held(tongs).is(SmithContent.ROUGH_PICK_HEAD.get()), "quenched, it should be a head");
                String said = Handling.lastSaid(player);
                // The quench says what the piece now is (spec 18.5); the finish's words are on the tooltip.
                check(helper, said.equals("Rough pick head, Fine. Take it in your hand and grind it."), c[0] + " heats: said \"" + said + "\"");
                helper.setBlock(cauldron, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
            }
        });
        script.start();
    }

    /**
     * Forward is the way the smith faces, on the grid: for both ways an anvil can lie and all four quarters of yaw, a
     * step forward on the grid is a step the way the player looks in the world, by the same mapping the renderer and
     * the aim use. So a draw's marks, and the draw, run away from the smith wherever they stand.
     */
    static void forwardRoundTheAnvil(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 1.5, 1, 1.5);
        int combinations = 0;
        for (Direction.Axis axis : new Direction.Axis[] {Direction.Axis.X, Direction.Axis.Z}) {
            // The middle of each quarter and close to both of its ends.
            for (float yaw : new float[] {0, 40, -40, 90, 50, 130, 180, 140, -140, 270, 230, 310}) {
                player.setYRot(yaw);
                Direction facing = player.getDirection();
                // The way the player looks, flattened to the nearest of the four ways.
                double lx = -Math.sin(Math.toRadians(yaw)), lz = Math.cos(Math.toRadians(yaw));
                int wx = Math.abs(lx) > Math.abs(lz) ? (int) Math.signum(lx) : 0, wz = wx == 0 ? (int) Math.signum(lz) : 0;
                check(helper, facing.getStepX() == wx && facing.getStepZ() == wz, "yaw " + yaw + " should face " + wx + "," + wz + ", got " + facing);
                ForgeRule.Dir fwd = Geometry.forward(axis, facing);
                // A grid step forward, as the renderer places it in the world.
                double sx = Geometry.localX(axis, 5 + fwd.x(), 4 + fwd.y()) - Geometry.localX(axis, 5, 4);
                double sz = Geometry.localZ(axis, 5 + fwd.x(), 4 + fwd.y()) - Geometry.localZ(axis, 5, 4);
                check(helper, Math.abs(sx * 16 - wx) < 1e-9 && Math.abs(sz * 16 - wz) < 1e-9,
                        axis + " anvil, yaw " + yaw + ": forward " + fwd + " lies " + sx * 16 + "," + sz * 16 + " in the world, want " + wx + "," + wz);
                // And a world step that way, as the aim reads it on the grid.
                check(helper, Math.abs(Geometry.gridDx(axis, wx, wz) / 16 - fwd.x()) < 1e-9 && Math.abs(Geometry.gridDy(axis, wx, wz) / 16 - fwd.y()) < 1e-9,
                        axis + " anvil, yaw " + yaw + ": the aim reads forward as " + Geometry.gridDx(axis, wx, wz) / 16 + "," + Geometry.gridDy(axis, wx, wz) / 16 + ", want " + fwd);
                combinations++;
            }
        }
        check(helper, combinations == 24, "both axes, four quarters, three yaws each");
        helper.succeed();
    }

    /** A piece hotter than the fire cools toward it at the open-air pace: switching the bellows off does not chill a white piece in a second. */
    static void hotterThanTheFire(GameTestHelper helper) {
        floor(helper);
        ForgeBlockEntity forge = forge(helper, new BlockPos(1, 1, 1));
        forge.setCharcoal(4);
        forge.light();
        check(helper, forge.fire() == ForgeBlock.Fire.GENTLE, "the fire should be gentle, fire " + forge.fire());
        forge.put(billetAt(helper, 1400), now(helper));
        helper.runAfterDelay(20, () -> {
            double temp = forge.pieceTemp(now(helper));
            check(helper, temp > 1385 && temp < 1400, "a white piece in a gentle fire should have hardly cooled in a second, at " + temp);
            check(helper, Pieces.view(forge.piece()).g.metal() == 98, "and it does not burn");
            helper.succeed();
        });
    }

    /** Sneak-use with loaded tongs in creative mode and a full inventory drops the piece at the feet. It is never swallowed. */
    static void creativeStow(GameTestHelper helper) {
        floor(helper);
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.setPos(at.x, at.y, at.z);
        player.getAbilities().instabuild = true;
        for (int i = 0; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.STONE, 64));
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        TongsItem.setHeld(tongs, fineBilletAt(helper, 40));
        player.setItemInHand(InteractionHand.MAIN_HAND, tongs);
        player.setShiftKeyDown(true);
        tongs.use(helper.getLevel(), player, InteractionHand.MAIN_HAND);
        player.setShiftKeyDown(false);
        check(helper, TongsItem.held(tongs).isEmpty(), "the tongs should let the piece go");
        helper.runAfterDelay(2, () -> {
            check(helper, itemsOf(helper, SmithContent.ROUGH_PICK_HEAD.get()) == 1 && pieces(helper) == 1, "with no room, the head should drop at the feet, found " + pieces(helper) + " pieces");
            helper.succeed();
        });
    }

    /** The kit holds what the spec lists, and the smithy's layout leaves the anvil open on all four sides, two blocks from the forge. */
    static void kit(GameTestHelper helper) {
        List<ItemStack> kit = SmithyCommand.kit();
        long blooms = kit.stream().filter(s -> Pieces.isWorkpiece(s) && Pieces.read(s).equals(Piece.bloom())).count();
        check(helper, blooms == 0 && kit.stream().noneMatch(Pieces::isWorkpiece), "the kit holds no bloom: the first one forged is one the player smelted, got " + blooms);
        for (var item : List.of(SmithContent.STONE_HAMMER.get(), SmithContent.PUNCH.get(), SmithContent.PICK_HEAD_PATTERN.get(), Items.FLINT_AND_STEEL,
                wrought.bloomery.BloomeryContent.SMITHS_NOTES.get(), wrought.bloomery.BloomeryContent.HEARTH_ITEM.get(), wrought.bloomery.BloomeryContent.SHAFT_ITEM.get()))
            check(helper, kit.stream().filter(s -> s.is(item)).count() == 1, "the kit should hold one " + item);
        check(helper, kit.stream().filter(s -> s.is(SmithContent.TONGS.get())).count() == 2, "the kit should hold two tongs");
        check(helper, kit.stream().filter(s -> s.is(Items.STONE_PICKAXE)).count() == 1, "the kit should hold a stone pickaxe, to take a furnace down");
        check(helper, kit.stream().anyMatch(s -> s.is(Items.CHARCOAL) && s.getCount() == 16) && kit.stream().anyMatch(s -> s.is(Items.STICK) && s.getCount() == 8), "16 charcoal and 8 sticks");
        check(helper, kit.stream().anyMatch(s -> s.is(Items.CHARCOAL) && s.getCount() == 64) && kit.stream().anyMatch(s -> s.is(Items.TORCH) && s.getCount() == 4),
                "64 charcoal and 4 torches for the furnace");
        check(helper, kit.stream().filter(s -> s.is(Items.WATER_BUCKET)).count() == 1, "a bucket of water, to fill the cauldron again");
        check(helper, kit.stream().noneMatch(s -> s.is(Items.CAMPFIRE) || s.is(Items.WHEAT)), "roasting and pit packing are not part of this build: no campfire, no wheat");
        List<ItemStack> ores = kit.stream().filter(wrought.ore.OrePieces::isPiece).toList();
        check(helper, ores.size() == 1 && ores.get(0).getCount() == 12 && wrought.ore.OrePieces.oreId(ores.get(0)).equals(wrought.bloomery.BurnTables.ORE)
                && wrought.ore.OrePieces.roasts(ores.get(0)) == 0, "12 raw clean hematite should be the kit's only ore");
        check(helper, kit.stream().noneMatch(s -> s.isDamageableItem() && s.is(SmithContent.TONGS.get())), "tongs have no durability in this build");
        // The kit's forge is full of fuel and not lit: the tester lights it, and nothing burns while they read.
        floor(helper);
        ForgeBlockEntity kitForge = forge(helper, new BlockPos(1, 1, 1));
        SmithyCommand.stock(kitForge);
        check(helper, kitForge.fuel() == ForgeBlockEntity.MAX_CHARCOAL * ForgeBlockEntity.FUEL_PER_CHARCOAL && !kitForge.lit() && kitForge.fire() == ForgeBlock.Fire.OUT,
                "the kit's forge should be fuelled and unlit, fuel " + kitForge.fuel() + ", fire " + kitForge.fire());

        BlockPos origin = BlockPos.ZERO;
        for (Direction ahead : Direction.Plane.HORIZONTAL) {
            var layout = SmithyCommand.layout(origin, ahead);
            BlockPos anvilAt = null, forgeAt = null, bellowsAt = null;
            for (var e : layout.entrySet()) {
                if (e.getValue().is(SmithContent.STONE_ANVIL.get())) anvilAt = e.getKey();
                if (e.getValue().is(SmithContent.FORGE.get())) forgeAt = e.getKey();
                if (e.getValue().getBlock() instanceof BellowsBlock && layout.get(e.getKey().relative(e.getValue().getValue(BellowsBlock.FACING))).is(SmithContent.FORGE.get()))
                    bellowsAt = e.getKey();
            }
            // The furnace: the shaft on the hearth, the arch toward the player and clear, its own bellows on a side that is not the arch.
            BlockPos hearthAt = layout.entrySet().stream().filter(e -> e.getValue().is(wrought.bloomery.BloomeryContent.HEARTH.get())).map(Map.Entry::getKey).findFirst().orElse(null);
            check(helper, hearthAt != null, "the layout should hold a bloomery hearth");
            BlockState hearth = layout.get(hearthAt);
            Direction arch = hearth.getValue(wrought.bloomery.HearthBlock.FACING);
            check(helper, arch == ahead.getOpposite(), "the arch faces the player");
            check(helper, layout.get(hearthAt.above()).is(wrought.bloomery.BloomeryContent.SHAFT.get()) && !layout.containsKey(hearthAt.below()), "the shaft on the hearth, and nothing dug under it");
            check(helper, !layout.containsKey(hearthAt.relative(arch)) && !layout.containsKey(hearthAt.relative(arch).below()), "the arch is clear, and no step is dug in front of it");
            long blowing = Direction.Plane.HORIZONTAL.stream().filter(d -> d != arch).map(hearthAt::relative)
                    .filter(p -> layout.containsKey(p) && layout.get(p).getBlock() instanceof BellowsBlock && p.relative(layout.get(p).getValue(BellowsBlock.FACING)).equals(hearthAt)).count();
            check(helper, blowing == 1, "the furnace has its own bellows");
            check(helper, anvilAt != null && forgeAt != null && bellowsAt != null, "the layout should hold an anvil, a forge and a bellows");
            for (Direction d : Direction.Plane.HORIZONTAL) check(helper, !layout.containsKey(anvilAt.relative(d)), "the anvil needs open ground on its " + d + " side");
            check(helper, anvilAt.distManhattan(forgeAt) == 2, "the anvil stands two blocks from the forge");
            check(helper, bellowsAt.relative(layout.get(bellowsAt).getValue(BellowsBlock.FACING)).equals(forgeAt), "the bellows faces the forge");
            // The bellows' lever is on the side that faces the anvil (spec 20.3), and stands on none of the anvil's four sides.
            Direction toAnvil = ahead.getClockWise();
            BlockPos leverAt = bellowsAt.relative(toAnvil);
            check(helper, layout.containsKey(leverAt) && layout.get(leverAt).is(Blocks.LEVER) && layout.get(leverAt).getValue(FaceAttachedHorizontalDirectionalBlock.FACING) == toAnvil
                    && anvilAt.getX() * toAnvil.getStepX() + anvilAt.getZ() * toAnvil.getStepZ() > bellowsAt.getX() * toAnvil.getStepX() + bellowsAt.getZ() * toAnvil.getStepZ(),
                    "the bellows' lever is on the side that faces the anvil");
            // The anvil's long side runs left to right as the player sees it.
            check(helper, layout.get(anvilAt).getValue(PieceHolderBlock.AXIS) != ahead.getAxis(), "the anvil's long side should run across the player's view");
            long stone = layout.values().stream().filter(s -> s.is(Blocks.STONE)).count(), ore = layout.values().stream().filter(s -> s.is(Blocks.IRON_ORE)).count();
            check(helper, stone == 6 && ore == 3, "6 stone and 3 iron ore to mine");
        }
        helper.succeed();
    }

    // ---- metals of different carbon and traits at the forge and the anvil ----

    /** A torch, a soul torch or a fire charge lights the forge and is used up; one that cannot light it is kept. */
    static void forgeTorch(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 1.5, 1, 1.5);
        BlockPos forgePos = new BlockPos(1, 1, 1);
        ForgeBlockEntity forge = forge(helper, forgePos);
        ItemStack torch = use(helper, player, forgePos, new ItemStack(Items.TORCH, 4));
        check(helper, forge.fire() == ForgeBlock.Fire.OUT && torch.getCount() == 4 && noFire(helper), "a torch on a forge with no fuel lights nothing and is kept");
        check(helper, helper.getLevel().getBlockState(helper.absolutePos(forgePos).above()).isAir(), "and it is not stuck on the forge as a torch");
        for (ItemStack fire : List.of(new ItemStack(Items.TORCH, 4), new ItemStack(Items.SOUL_TORCH, 4), new ItemStack(Items.FIRE_CHARGE, 4))) {
            forge.setCharcoal(2);
            ItemStack left = use(helper, player, forgePos, fire);
            check(helper, forge.lit() && left.getCount() == 3, fire.getItem() + " should light the forge and one be used up");
            left = use(helper, player, forgePos, left);
            check(helper, left.getCount() == 3 && noFire(helper), fire.getItem() + " on a lit forge is kept and sets no fire");
            helper.setBlock(forgePos, Blocks.AIR);
            forge = forge(helper, forgePos);
        }
        helper.succeed();
    }

    /** A billet of 98 units of this makeup at this heat. */
    static ItemStack billetOf(GameTestHelper helper, double tempC, Makeup makeup) {
        ItemStack billet = Pieces.bloom(98, 0, MetalRecord.of(makeup, MetalRecord.MIXED));
        Pieces.setTemp(billet, tempC, now(helper));
        return billet;
    }

    /** Iron with free sulfur, hard steel that is stiff at red, and soft iron: the three metals the blow tests use. */
    static final Makeup SULFUROUS_IRON = new Makeup(50, 0, 90, 0, 0), STIFF_STEEL = Makeup.carbon(1200);

    /**
     * A billet with free sulfur struck in one of its crumble states crumbles as a bloom does: the blow counts, moves
     * nothing and loses metal. Above them it moves as iron does. A metal too stiff for a glowing heat rings dead there:
     * nothing moves, nothing is lost and it is not a cold blow. Only a dark blow is cold.
     */
    static void metalBlows(GameTestHelper helper) {
        floor(helper);
        BlockPos pos = new BlockPos(1, 1, 1);
        PieceBlockEntity anvil = anvil(helper, pos);
        Player[] smiths = new Player[8];
        for (int i = 0; i < smiths.length; i++) smiths[i] = smith(helper, 0.5, 1, 1.5);
        int n = 0;
        List<HeatState> crumbles = WorthRule.crumbleStates(SULFUROUS_IRON);
        check(helper, crumbles.contains(HeatState.RED) && !crumbles.contains(HeatState.WHITE), "the test's sulfurous iron should crumble at red and not at white, crumbles at " + crumbles);
        for (HeatState state : crumbles) {
            anvil.put(billetOf(helper, state.fromC + 20, SULFUROUS_IRON), now(helper));
            Piece before = Pieces.read(anvil.piece());
            List<BlowEvent> ev = strike(helper, smiths[n++], pos, 5, 4, false, ForgeRule.Dir.PX, false).events();
            Piece after = Pieces.read(anvil.piece());
            check(helper, has(ev, BlowEvent.Kind.CRUMBLE) && !has(ev, BlowEvent.Kind.FACE), "sulfurous metal at " + state + " should crumble, events " + Reference.json(ev));
            check(helper, after.g.metal() == before.g.metal() - AnvilRule.crumbleUnits(state) && after.blows == before.blows + 1,
                    "a crumbling blow counts and loses metal: " + after.g.metal() + " for " + before.g.metal());
            String told = Handling.lastSaid(smiths[n - 1]);
            check(helper, told.equals("It crumbles under the hammer: too much sulfur for this heat."), "a crumbling blow says why, said \"" + told + "\"");
        }
        anvil.put(billetOf(helper, HeatState.WHITE.fromC + 20, SULFUROUS_IRON), now(helper));
        int metal = Pieces.read(anvil.piece()).g.metal();
        List<BlowEvent> ev = strike(helper, smiths[n++], pos, 5, 4, false, ForgeRule.Dir.PX, false).events();
        check(helper, !has(ev, BlowEvent.Kind.CRUMBLE) && has(ev, BlowEvent.Kind.FACE) && Pieces.read(anvil.piece()).g.metal() >= metal - 2, "at white it moves as iron does, events " + Reference.json(ev));
        // Hard steel: a dead blow at red, not a cold one; it moves at orange.
        check(helper, WorthRule.stiffStates(STIFF_STEEL).contains(HeatState.RED) && !WorthRule.stiffStates(STIFF_STEEL).contains(HeatState.ORANGE), "the test's steel should be stiff at red only, stiff at " + WorthRule.stiffStates(STIFF_STEEL));
        anvil.put(billetOf(helper, 600, STIFF_STEEL), now(helper));
        Grid g0 = Pieces.read(anvil.piece()).g;
        ev = strike(helper, smiths[n], pos, 5, 4, false, ForgeRule.Dir.PX, false).events();
        Piece dead = Pieces.read(anvil.piece());
        check(helper, !has(ev, BlowEvent.Kind.COLD) && dead.cold == 0 && dead.g.equals(g0), "steel of 1.2% carbon at red rings dead and is not a cold blow, events " + Reference.json(ev));
        String told = Handling.lastSaid(smiths[n++]);
        check(helper, told.equals("It thuds and does not move: too stiff at this heat."), "a dead blow says why, said \"" + told + "\"");
        anvil.put(billetOf(helper, 900, STIFF_STEEL), now(helper));
        ev = strike(helper, smiths[n++], pos, 5, 4, false, ForgeRule.Dir.PX, false).events();
        check(helper, has(ev, BlowEvent.Kind.FACE) && !has(ev, BlowEvent.Kind.COLD), "and it moves at orange, events " + Reference.json(ev));
        // The same red blow moves plain iron, and a dark blow is cold.
        anvil.put(billetOf(helper, 600, Makeup.SOFT_IRON), now(helper));
        ev = strike(helper, smiths[n++], pos, 5, 4, false, ForgeRule.Dir.PX, false).events();
        check(helper, has(ev, BlowEvent.Kind.FACE) && !has(ev, BlowEvent.Kind.COLD), "soft iron moves at red");
        anvil.put(billetOf(helper, 300, Makeup.SOFT_IRON), now(helper));
        ev = strike(helper, smiths[n++], pos, 5, 4, false, ForgeRule.Dir.PX, false).events();
        check(helper, has(ev, BlowEvent.Kind.COLD) && Pieces.view(anvil.piece()).cold == 1, "a dark blow is a cold blow");
        helper.succeed();
    }

    /** Set on an anvil for the first time, a piece is told how it forges: where it crumbles and where it is too stiff. After that it says nothing, and soft iron never does. */
    static void metalNamedOnce(GameTestHelper helper) {
        floor(helper);
        BlockPos pos = new BlockPos(1, 1, 1);
        PieceBlockEntity anvil = anvil(helper, pos);
        Player player = smith(helper, 0.5, 1, 1.5);
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        TongsItem.setHeld(tongs, billetOf(helper, 900, STIFF_STEEL));
        Handling.lastSaid(player);
        use(helper, player, pos, tongs);
        check(helper, anvil.hasPiece(), "the tongs should set the piece on the anvil");
        String told = Handling.lastSaid(player);
        check(helper, told.equals("Too stiff to move at red heat."), "the anvil should say how the metal forges, said \"" + told + "\"");
        use(helper, player, pos, tongs);
        check(helper, !anvil.hasPiece() && !TongsItem.held(tongs).isEmpty(), "the tongs should lift it again");
        Handling.lastSaid(player);
        use(helper, player, pos, tongs);
        told = Handling.lastSaid(player);
        check(helper, anvil.hasPiece() && told.isEmpty(), "set down a second time it says nothing, said \"" + told + "\"");
        use(helper, player, pos, tongs);
        check(helper, Handling.metalLines(MetalRecord.of(SULFUROUS_IRON, MetalRecord.MIXED)).get(0).startsWith("behaviour.wrought.crumbles."), "a metal with free sulfur says where it crumbles");
        TongsItem.setHeld(tongs, billetOf(helper, 900, Makeup.SOFT_IRON));
        use(helper, player, pos, tongs);
        told = Handling.lastSaid(player);
        check(helper, anvil.hasPiece() && told.isEmpty(), "soft iron needs no line, said \"" + told + "\"");
        helper.succeed();
    }
}
