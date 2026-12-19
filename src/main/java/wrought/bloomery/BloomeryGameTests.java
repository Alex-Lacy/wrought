package wrought.bloomery;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import wrought.Wrought;
import wrought.bloomery.rule.Burn;
import wrought.bloomery.rule.BurnNumbers;
import wrought.bloomery.rule.OreTable;
import wrought.ore.OreGameTests;
import wrought.ore.OrePieces;
import wrought.ore.OreType;
import wrought.smith.BellowsBlock;
import wrought.smith.HaftRecipe;
import wrought.smith.Handling;
import wrought.smith.MetalRecord;
import wrought.smith.PieceBlockEntity;
import wrought.smith.Pieces;
import wrought.smith.SmithContent;
import wrought.smith.TongsItem;
import wrought.smith.rule.Heat;
import wrought.smith.rule.MetalWorth;
import wrought.smith.rule.Piece;

/**
 * In-game checks for the bloomery's live burn (burn feel-check spec, section 8). The furnace stands in the middle of
 * the test area with its arch to the north, the shaft on top, and a bellows on its west side that a redstone block
 * above it sets blowing.
 * <p>
 * Every click goes the whole way a player's click goes, so the sneaking tap is tested as a player makes it. A burn is
 * run by stepping the furnace, never by waiting it out. Where a test needs a fire or a bloom in a certain state it sets
 * the burn's numbers and takes one step, which is how the rule itself would have come there.
 */
public final class BloomeryGameTests {
    private BloomeryGameTests() {}

    static final BlockPos HEARTH = new BlockPos(1, 1, 1), SHAFT = HEARTH.above(), BELLOWS = new BlockPos(0, 1, 1), POWER = BELLOWS.above();

    public static void register(RegisterGameTestsEvent event, Holder<TestEnvironmentDefinition<?>> env) {
        OreGameTests.add(event, env, "bloomery_a_burn_by_clicks_makes_what_the_rule_makes", BloomeryGameTests::road);
        OreGameTests.add(event, env, "bloomery_lighting_and_the_lines_of_a_cold_furnace", BloomeryGameTests::lighting);
        OreGameTests.add(event, env, "bloomery_feeding_room_the_bellows_and_what_is_refused", BloomeryGameTests::feeding);
        OreGameTests.add(event, env, "bloomery_tap_with_a_full_hand_and_an_empty_one", BloomeryGameTests::tap);
        OreGameTests.add(event, env, "bloomery_drowned_fire_refuses_a_piece_and_a_tap_rescues_it", BloomeryGameTests::drowned);
        OreGameTests.add(event, env, "bloomery_drowned_fire_dies_and_tongs_lift_its_bloom", BloomeryGameTests::drownedDies);
        OreGameTests.add(event, env, "bloomery_guttering_fire_takes_charcoal_with_a_full_shaft_or_burns_out", BloomeryGameTests::guttering);
        OreGameTests.add(event, env, "bloomery_drips_start_and_stop_and_nuggets_drop_with_the_bloom", 200, BloomeryGameTests::drips);
        OreGameTests.add(event, env, "bloomery_bloom_that_melted_away_leaves_its_nuggets", BloomeryGameTests::meltedAway);
        OreGameTests.add(event, env, "bloomery_pull_mid_burn_full_tongs_and_no_bloom_yet", BloomeryGameTests::pullMidBurn);
        OreGameTests.add(event, env, "bloomery_the_pull_says_what_was_made_then_one_more_sentence", 1100, BloomeryGameTests::pullSentences);
        OreGameTests.add(event, env, "bloomery_broken_mid_burn_drops_the_bloom_hot", BloomeryGameTests::broken);
        OreGameTests.add(event, env, "bloomery_bellows_pause_stops_the_burn_where_it_stands", 200, BloomeryGameTests::bellowsPause);
        OreGameTests.add(event, env, "bloomery_unloaded_mid_burn_goes_on_step_for_step", 200, BloomeryGameTests::unloaded);
        OreGameTests.add(event, env, "bloomery_scrap_goes_back_in_and_comes_back_its_own_size", BloomeryGameTests::scrap);
        OreGameTests.add(event, env, "bloomery_two_players_feed_one_furnace", BloomeryGameTests::twoPlayers);
        OreGameTests.add(event, env, "bloomery_warnings_say_at_once_and_every_five_seconds", 300, BloomeryGameTests::warnings);
        OreGameTests.add(event, env, "bloomery_warnings_show_in_every_burn_they_apply_to", BloomeryGameTests::warningsEveryBurn);
        OreGameTests.add(event, env, "bloomery_a_warning_and_a_hint_never_take_turns", 400, BloomeryGameTests::warningThenHint);
        OreGameTests.add(event, env, "bloomery_white_tips_hint_is_not_spent_behind_a_warning", 400, BloomeryGameTests::tipsBehindWarning);
        OreGameTests.add(event, env, "bloomery_hints_each_shows_ends_and_is_remembered", 300, BloomeryGameTests::hints);
        OreGameTests.add(event, env, "bloomery_hint_short_of_the_notch_shows_twice_in_one_burn", BloomeryGameTests::shortTwice);
        OreGameTests.add(event, env, "bloomery_stall_hint_outlasts_a_shimmer_that_returns_by_itself", BloomeryGameTests::stallHint);
        OreGameTests.add(event, env, "bloomery_no_line_or_hint_is_longer_than_80_characters", BloomeryGameTests::lineLengths);
        OreGameTests.add(event, env, "bloomery_forged_pick_stats_follow_its_carbon", BloomeryGameTests::pickStats);
        OreGameTests.add(event, env, "bloomery_stage_1_furnace_drops_its_blooms_and_is_cold", BloomeryGameTests::stageOne);
        OreGameTests.add(event, env, "bloomery_furnace_takes_nothing_until_its_table_is_ready", BloomeryGameTests::notReady);
        OreGameTests.add(event, env, "bloomery_table_is_still_ready_after_the_client_copy_replaces_the_ore_table", BloomeryGameTests::syncedCopy);
        OreGameTests.add(event, env, "bloomery_pull_in_the_tick_its_hint_was_shown_keeps_its_sentence", BloomeryGameTests::pullOverHint);
        OreGameTests.add(event, env, "bloomery_lit_with_the_bellows_off_says_so_in_place_of_any_hint", BloomeryGameTests::bellowsOffLine);
        OreGameTests.add(event, env, "bloomery_the_pull_line_does_not_come_back_over_a_newer_line", BloomeryGameTests::pullLineNotOverNewer);
        OreGameTests.add(event, env, "bloomery_first_pull_says_where_the_bloom_is_until_it_leaves_the_tongs", BloomeryGameTests::tongsHint);
        OreGameTests.add(event, env, "bloomery_bellows_keep_the_slow_breath_with_no_burn", 300, BloomeryGameTests::bellowsIdle);
        OreGameTests.add(event, env, "bloomery_bellows_stroke_at_each_breath_of_a_lit_furnace", 600, BloomeryGameTests::bellowsStroke);
    }

    // ---- helpers ----

    static void check(GameTestHelper helper, boolean ok, String message) {
        if (!ok) throw helper.assertionException(Component.literal(message));
    }

    static BlockState at(GameTestHelper helper, BlockPos pos) {
        return helper.getLevel().getBlockState(helper.absolutePos(pos));
    }

    /** Calls {@code then} on the first tick {@code cond} holds. The test's own time limit bounds the wait. */
    static void await(GameTestHelper helper, BooleanSupplier cond, Runnable then) {
        if (cond.getAsBoolean()) then.run();
        else helper.runAfterDelay(1, () -> await(helper, cond, then));
    }

    static BurnNumbers k() {
        return OrePieces.burn();
    }

    /** Builds the furnace on a stone floor, with its bellows blowing, and its charcoal worth exactly 1 a piece. */
    static HearthBlockEntity furnace(GameTestHelper helper, boolean shaft, boolean bellows) {
        BurnTables.makeNow();
        for (int x = 0; x < 3; x++)
            for (int z = 0; z < 3; z++) helper.setBlock(x, 0, z, Blocks.STONE);
        helper.setBlock(HEARTH, Blocks.AIR);
        helper.setBlock(HEARTH, BloomeryContent.HEARTH.get().defaultBlockState().setValue(HearthBlock.FACING, Direction.NORTH));
        helper.setBlock(SHAFT, shaft ? BloomeryContent.SHAFT.get() : Blocks.AIR);
        helper.setBlock(BELLOWS, bellows ? SmithContent.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, Direction.EAST) : Blocks.AIR.defaultBlockState());
        blow(helper, bellows);
        HearthBlockEntity be = helper.getBlockEntity(HEARTH, HearthBlockEntity.class);
        be.fixedWorth = 1.0;
        return be;
    }

    static HearthBlockEntity furnace(GameTestHelper helper) {
        return furnace(helper, true, true);
    }

    static void blow(GameTestHelper helper, boolean on) {
        helper.setBlock(POWER, on ? Blocks.REDSTONE_BLOCK : Blocks.AIR);
    }

    /** A survival player in front of the arch, who hears the furnace's lines as a player near it does. */
    static FakePlayer smith(GameTestHelper helper, HearthBlockEntity be) {
        FakePlayer player = new FakePlayer(helper.getLevel(), new com.mojang.authlib.GameProfile(UUID.randomUUID(), "wrought-test"));
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, -0.5));
        player.setPos(at.x, at.y, at.z);
        be.watchers.add(player);
        return player;
    }

    /** A right-click the whole way a player's click goes. Returns what the furnace said to it, or nothing. */
    static String click(GameTestHelper helper, FakePlayer player, BlockPos pos, ItemStack main, boolean sneak) {
        player.setShiftKeyDown(sneak);
        player.setItemInHand(InteractionHand.MAIN_HAND, main);
        Handling.lastSaid(player);
        BlockPos abs = helper.absolutePos(pos);
        player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(abs), Direction.NORTH, abs, false));
        player.setShiftKeyDown(false);
        return Handling.lastSaid(player);
    }

    static String click(GameTestHelper helper, FakePlayer player, BlockPos pos, ItemStack main) {
        return click(helper, player, pos, main, false);
    }

    static ItemStack hematite(int roasts, int count) {
        return OrePieces.stack(ResourceKey.create(OreType.REGISTRY, Wrought.id("clean_hematite")), roasts, count);
    }

    static ItemStack charcoal(int count) {
        return new ItemStack(Items.CHARCOAL, count);
    }

    /** Whether one piece of this went in, and what was said if not. */
    static String feed(GameTestHelper helper, FakePlayer player, ItemStack stack) {
        int before = stack.getCount();
        String said = click(helper, player, SHAFT, stack);
        return player.getMainHandItem().getCount() == before - 1 ? null : said.isEmpty() ? "(nothing said)" : said;
    }

    /** Two charcoal and a torch: the furnace is alight with room for one piece. */
    static void light(GameTestHelper helper, HearthBlockEntity be, FakePlayer player) {
        ItemStack coal = charcoal(2);
        click(helper, player, SHAFT, coal);
        click(helper, player, SHAFT, player.getMainHandItem());
        String said = click(helper, player, HEARTH, new ItemStack(Items.TORCH));
        check(helper, be.burning(), "two charcoal and a torch should light the furnace, said \"" + said + "\"");
    }

    /** A lit furnace with a grown bloom in a fire of this bed: the state a burn would have come to. */
    static Burn grown(GameTestHelper helper, HearthBlockEntity be, FakePlayer player, int units, double carbon, double bed) {
        light(helper, be, player);
        Burn b = be.burn();
        b.coming.clear();
        b.litSteps = 40;
        b.metalG = units * b.k.unitG;
        b.carbon = b.mark = carbon;
        b.bed = bed;
        b.c = b.k.bedRichness(bed);
        b.bestG = b.wonG = b.metalG;
        b.slagMadeG = 120;
        return b;
    }

    static List<ItemEntity> items(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(4), ItemEntity::isAlive);
    }

    static int itemsOf(GameTestHelper helper, Item item) {
        return items(helper).stream().filter(e -> e.getItem().is(item)).mapToInt(e -> e.getItem().getCount()).sum();
    }

    static int metalIn(ItemStack stack) {
        if (stack.is(SmithContent.TONGS.get())) return metalIn(TongsItem.held(stack));
        Piece p = Pieces.isPiece(stack) ? Pieces.view(stack) : null;
        return p == null ? 0 : p.g.metal() * stack.getCount();
    }

    /** Units of bloomed metal in and around the test area and in these hands: in the fire, set down, lying as items, held. */
    static int metal(GameTestHelper helper, Player... players) {
        int n = 0;
        AABB box = helper.getBounds().inflate(4);
        for (BlockPos pos : BlockPos.betweenClosed((int) box.minX, (int) box.minY, (int) box.minZ, (int) box.maxX, (int) box.maxY, (int) box.maxZ)) {
            BlockEntity be = helper.getLevel().getBlockEntity(pos);
            if (be instanceof HearthBlockEntity h && h.burn() != null) n += h.burn().units();
            else if (be instanceof PieceBlockEntity p) n += metalIn(p.piece());
        }
        for (ItemEntity e : items(helper)) n += metalIn(e.getItem());
        for (Player p : players) n += metalIn(p.getMainHandItem());
        return n;
    }

    // ---- a script, played on the furnace by clicks and on the bare rule ----

    record Act(double at, String what) {}

    /** Two charcoal and a light at the start, then these pieces one each 4 seconds: the reference's own patterns. */
    static List<Act> seq(String pieces) {
        String p = pieces.replace(" ", "");
        List<Act> out = new ArrayList<>(List.of(new Act(0, "C"), new Act(0, "C"), new Act(0, "light")));
        for (int i = 2; i < p.length(); i++) out.add(new Act(4.0 * (i - 2), String.valueOf(p.charAt(i))));
        return out;
    }

    interface Fire {
        boolean charcoal();

        boolean ore();

        boolean light();

        void tap();

        boolean pull();

        void step();

        boolean over();
    }

    /** Plays the script as the reference does: a feed the furnace will not take yet is tried again every step. */
    static void play(List<Act> script, Fire fire, double untilS) {
        List<Act> todo = new ArrayList<>(script);
        todo.sort((a, b) -> Double.compare(a.at, b.at));
        List<String> waiting = new ArrayList<>();
        for (int n = 0; n * 0.25 < untilS; n++) {
            while (!todo.isEmpty() && todo.get(0).at <= n * 0.25 + 1e-9) waiting.add(todo.remove(0).what);
            List<String> rest = new ArrayList<>();
            for (String a : waiting) {
                boolean ok = switch (a) {
                    case "C" -> fire.charcoal();
                    case "O" -> fire.ore();
                    case "light" -> fire.light();
                    case "pull" -> fire.pull();
                    default -> {
                        fire.tap();
                        yield true;
                    }
                };
                if (!ok) rest.add(a);
            }
            waiting = rest;
            if (fire.over()) return;
            fire.step();
            if (fire.over()) return;
        }
    }

    static Fire rule(Burn b) {
        return new Fire() {
            public boolean charcoal() {
                return b.feedCharcoal(1.0);
            }

            public boolean ore() {
                return b.feedOre();
            }

            public boolean light() {
                return b.light();
            }

            public void tap() {
                b.tap();
            }

            public boolean pull() {
                return b.pull();
            }

            public void step() {
                b.step();
            }

            public boolean over() {
                return b.dead;
            }
        };
    }

    /** The same on the furnace in the world, every action a click. The tongs end up holding what was pulled. */
    static Fire world(GameTestHelper helper, HearthBlockEntity be, FakePlayer player, ItemStack tongs, ItemStack coal, ItemStack ore) {
        boolean[] pulled = {false};
        return new Fire() {
            public boolean charcoal() {
                if (feed(helper, player, coal) != null) return false;
                return true;
            }

            public boolean ore() {
                return feed(helper, player, ore) == null;
            }

            public boolean light() {
                click(helper, player, HEARTH, new ItemStack(Items.TORCH));
                return be.burning();
            }

            public void tap() {
                click(helper, player, HEARTH, ItemStack.EMPTY, true);
            }

            public boolean pull() {
                click(helper, player, HEARTH, tongs);
                return pulled[0] = be.burn() == null;
            }

            public void step() {
                be.run(1);
            }

            public boolean over() {
                return pulled[0] || be.out();
            }
        };
    }

    // ---- the tests ----

    /**
     * The reference's sound burn with a finishing hold (two charcoal to each ore, tapped twice, four more charcoal,
     * pulled), played by clicks alone. The bloom on the tongs is what the bare rule makes of the same script, at the
     * furnace's heat, named and told by its carbon, and nothing else is left: the metal is counted before and after.
     */
    static void road(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        String sound = "CC C O CC O CC O CC";
        double t0 = 4.0 * (sound.replace(" ", "").length() - 3) + 14.0;
        List<Act> script = seq(sound);
        script.add(new Act(24.0, "tap"));
        script.add(new Act(t0, "tap"));
        for (int i = 0; i < 4; i++) script.add(new Act(t0 + 2.0 + 8.0 * i, "C"));
        script.add(new Act(t0 + 36.0, "pull"));
        Burn want = new Burn(k(), BurnTables.makeNow());
        play(script, rule(want), 300);
        Burn.Result r = want.result();
        check(helper, r.ended() == Burn.Ended.PULLED && r.units() >= k().pickMark && r.carbonHundredths() >= 12, "the rule should make a mild steel bloom of this script: " + r);

        ItemStack tongs = new ItemStack(SmithContent.TONGS.get()), coal = charcoal(64), ore = hematite(0, 12);
        check(helper, metal(helper, player) == 0, "no metal before the burn");
        play(script, world(helper, be, player, tongs, coal, ore), 300);
        ItemStack bloom = TongsItem.held(tongs);
        check(helper, be.burn() == null && !at(helper, HEARTH).getValue(HearthBlock.LIT) && !at(helper, SHAFT).getValue(ShaftBlock.LIT), "after the pull the furnace is cold and ready");
        check(helper, Pieces.isWorkpiece(bloom) && metalIn(bloom) == r.units(), "the bloom should have the rule's " + r.units() + " units, got " + metalIn(bloom));
        MetalRecord metal = Pieces.metal(bloom);
        check(helper, metal.c() == r.carbonHundredths() && metal.source().equals(BurnTables.ORE) && metal.smelt() == 0 && metal.traits().isEmpty(),
                "its record: the rule's carbon " + r.carbonHundredths() + ", its ore and no smelt number, got " + metal);
        check(helper, Pieces.view(bloom).g.slagTotal() == Math.min(r.slagUnits(), Pieces.view(bloom).g.slagTotal()) && Pieces.slaggy(bloom) == r.slaggy(), "its slag follows the rule");
        check(helper, Math.abs(Pieces.temp(bloom, helper.getLevel().getGameTime()) - OrePieces.numbers().bloomC) < 1, "it comes out at the furnace's heat");
        check(helper, bloom.getHoverName().getString().equals("Bloom of mild steel"), "it is named by its carbon: " + bloom.getHoverName().getString());
        check(helper, coal.getCount() == 64 - 13 && ore.getCount() == 12 - 3, "13 charcoal and 3 ore went in, one a click: " + coal.getCount() + " charcoal and " + ore.getCount() + " ore left");
        check(helper, metal(helper, player) == r.units() && items(helper).isEmpty(), "the bloom on the tongs is all the metal there is, and nothing lies about");
        helper.succeed();
    }

    /** What lights a furnace, what it needs first, and what a cold one says. */
    static void lighting(GameTestHelper helper) {
        // No shaft, then no bellows.
        HearthBlockEntity be = furnace(helper, false, true);
        FakePlayer player = smith(helper, be);
        check(helper, click(helper, player, HEARTH, charcoal(2)).equals("Set the shaft on the hearth first."), "no shaft: charcoal is refused");
        check(helper, click(helper, player, HEARTH, new ItemStack(Items.TORCH)).equals("Set the shaft on the hearth first."), "no shaft: a torch is refused");
        be = furnace(helper, true, false);
        player = smith(helper, be);
        check(helper, click(helper, player, SHAFT, hematite(0, 1)).equals("Two charcoal, then light it."), "ore offered cold");
        check(helper, click(helper, player, HEARTH, new ItemStack(Items.TORCH)).equals("It needs a bellows at its side, nozzle to the hearth."), "no bellows");
        // Fewer than two charcoal, then a third.
        for (ItemStack lighter : List.of(new ItemStack(Items.TORCH), new ItemStack(Items.SOUL_TORCH), new ItemStack(Items.FLINT_AND_STEEL), new ItemStack(Items.FIRE_CHARGE))) {
            be = furnace(helper);
            player = smith(helper, be);
            check(helper, click(helper, player, HEARTH, lighter.copy()).equals("Two charcoal in the shaft first."), "a lighter with no charcoal in");
            ItemStack coal = charcoal(4);
            check(helper, feed(helper, player, coal) == null, "the first charcoal goes in");
            check(helper, click(helper, player, SHAFT, lighter.copy()).equals("Two charcoal in the shaft first.") && !be.burning(), "a lighter with one charcoal in");
            check(helper, feed(helper, player, coal) == null && be.look().cold() == 2, "the second charcoal goes in, and both show");
            check(helper, "Two charcoal, then light it.".equals(feed(helper, player, coal)) && coal.getCount() == 2, "a third charcoal is refused cold");
            check(helper, click(helper, player, HEARTH, new ItemStack(SmithContent.TONGS.get())).equals("No bloom yet."), "tongs on a cold arch");
            String said = click(helper, player, lighter.is(Items.TORCH) ? SHAFT : HEARTH, lighter.copy());
            ItemStack after = player.getMainHandItem();
            check(helper, be.burning() && said.isEmpty(), lighter.getItem() + " should light it, said \"" + said + "\"");
            check(helper, lighter.is(Items.FLINT_AND_STEEL) ? after.getDamageValue() == 1 : after.isEmpty(), "a torch or fire charge is used up and flint and steel wears");
            check(helper, at(helper, HEARTH).getValue(HearthBlock.LIT) && at(helper, SHAFT).getValue(ShaftBlock.LIT), "hearth and shaft are alight");
            check(helper, be.hintUp(Hint.LIGHT) && be.burn().room == 1 && be.look().flame() == Burn.Flame.STARVED.ordinal(), "the fire catches low and orange, with room for one piece");
            // A second torch does nothing and is not used up.
            click(helper, player, HEARTH, new ItemStack(Items.TORCH, 3));
            check(helper, player.getMainHandItem().getCount() == 3, "a torch on a lit furnace is kept");
        }
        // Breaking a cold furnace gives the charcoal back.
        be = furnace(helper);
        player = smith(helper, be);
        ItemStack coal = charcoal(2);
        feed(helper, player, coal);
        feed(helper, player, player.getMainHandItem());
        helper.setBlock(HEARTH, Blocks.AIR);
        check(helper, itemsOf(helper, Items.CHARCOAL) == 2, "a cold furnace broken gives its two charcoal back, got " + itemsOf(helper, Items.CHARCOAL));
        items(helper).forEach(ItemEntity::discard);
        helper.succeed();
    }

    /** Room in the shaft, the bellows off, other ores, roasted ore, an ore too many, and what is not a piece at all. */
    static void feeding(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        light(helper, be, player);
        Burn b = be.burn();
        ItemStack coal = charcoal(8);
        check(helper, feed(helper, player, coal) == null && b.room == 0, "lit, there is room for one piece");
        check(helper, "No room yet. Wait for the next breath of the bellows.".equals(feed(helper, player, coal)), "a second at once finds no room");
        blow(helper, false);
        check(helper, !be.blowing() && "The bellows are off. Pull the lever to start them.".equals(feed(helper, player, coal)), "the same with the bellows off");
        b.room = 1;
        check(helper, feed(helper, player, coal) == null, "with room, a piece goes in while the bellows are off");
        blow(helper, true);
        be.run(b.k.breathSteps);
        check(helper, b.room == 1, "a breath makes room for one");
        be.run(3 * b.k.breathSteps);
        check(helper, b.room == b.k.shaftRoom, "and the shaft keeps room for " + b.k.shaftRoom);
        ItemStack bog = OrePieces.stack(ResourceKey.create(OreType.REGISTRY, Wrought.id("bog_iron")), 0, 2);
        check(helper, "This test build smelts clean hematite only.".equals(feed(helper, player, bog)), "any other ore is refused");
        // A roasted piece of clean hematite is taken, and smelts as an unroasted one.
        b.bed = 3.0;
        check(helper, feed(helper, player, hematite(1, 2)) == null && b.smelting.size() == 1 && b.smelting.get(0).ore, "roasted clean hematite is taken as ore");
        // Sneaking still feeds on the shaft.
        ItemStack more = charcoal(2);
        click(helper, player, SHAFT, more, true);
        check(helper, player.getMainHandItem().getCount() == 1, "a sneaking click on the shaft feeds");
        // What is no piece at all goes by: a stick is not eaten, a finished pick is not scrap.
        b.room = 2;
        click(helper, player, SHAFT, new ItemStack(Items.STICK, 3));
        check(helper, player.getMainHandItem().getCount() == 3, "a stick is not a piece");
        click(helper, player, SHAFT, new ItemStack(SmithContent.FORGED_PICK.get()));
        check(helper, player.getMainHandItem().is(SmithContent.FORGED_PICK.get()) && b.smelting.size() == 1, "a finished pick is a tool, not scrap");
        // Ore is taken exactly while the bloom is short of the notch: at the notch it is refused, one unit under it is not.
        b.metalG = b.k.pickMark * b.k.unitG;
        b.smelting.clear();
        check(helper, "The furnace has all the ore it can hold.".equals(feed(helper, player, hematite(0, 2))), "an ore too many: the bloom is at the notch");
        b.metalG = (b.k.pickMark - 1) * b.k.unitG;
        check(helper, feed(helper, player, hematite(0, 2)) == null, "one unit short of the notch, the ore is taken");
        helper.succeed();
    }

    /** Sneak and right-click on the arch taps, whatever the player holds, and nothing held is used or placed. */
    static void tap(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        light(helper, be, player);
        Burn b = be.burn();
        check(helper, click(helper, player, HEARTH, ItemStack.EMPTY, true).equals("Nothing to tap yet."), "nothing pooled, an empty hand");
        b.poolG = b.k.tapMinG - 0.5;
        check(helper, click(helper, player, HEARTH, new ItemStack(Items.COBBLESTONE, 64), true).equals("Nothing to tap yet.") && b.poolG > 0, "under the least to tap, a full hand");
        b.poolG = 40;
        String said = click(helper, player, HEARTH, new ItemStack(Items.COBBLESTONE, 64), true);
        check(helper, b.poolG == 0 && said.isEmpty(), "a full hand taps the slag, said \"" + said + "\"");
        check(helper, player.getMainHandItem().getCount() == 64 && at(helper, HEARTH.north()).isAir(), "and the block in hand is neither used nor placed");
        b.poolG = 6;
        click(helper, player, HEARTH, ItemStack.EMPTY, true);
        check(helper, b.poolG == 0, "an empty hand taps");
        b.poolG = 30;
        b.room = 1;
        click(helper, player, HEARTH, charcoal(5), true);
        check(helper, b.poolG == 0 && player.getMainHandItem().getCount() == 5, "sneaking with charcoal on the arch taps, and feeds nothing");
        b.poolG = 30;
        click(helper, player, HEARTH, new ItemStack(SmithContent.TONGS.get()), true);
        check(helper, b.poolG == 0 && be.burning(), "sneaking with tongs taps, and does not pull");
        // A tap works with the bellows off.
        blow(helper, false);
        b.poolG = 30;
        click(helper, player, HEARTH, ItemStack.EMPTY, true);
        check(helper, b.poolG == 0, "a tap works while the bellows are off");
        helper.succeed();
    }

    /** At 70 grams the fire drowns: it takes nothing and says why, until a tap. */
    static void drowned(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        Burn b = grown(helper, be, player, 60, 0.05, 2.5);
        b.poolG = b.k.poolFullG;
        b.room = 2;
        Handling.lastSaid(player);
        be.run(1);
        String warn = "Slag is drowning the fire. Sneak and right-click the arch.";
        check(helper, b.choked && be.look().drowned() && be.warning() == 1 && Handling.lastSaid(player).equals(warn), "the drowned fire warns at once");
        ItemStack coal = charcoal(4), ore = hematite(0, 2);
        check(helper, warn.equals(feed(helper, player, coal)) && warn.equals(feed(helper, player, ore)), "charcoal and ore are refused with the same line");
        check(helper, warn.equals(feed(helper, player, Pieces.bloom(20, 0, MetalRecord.PLAIN))), "and so is scrap");
        double metalBefore = b.metalG;
        be.run(10);
        check(helper, b.metalG == metalBefore && b.chokedSteps == 11, "nothing burns or smelts while it is drowned");
        check(helper, click(helper, player, HEARTH, ItemStack.EMPTY, true).isEmpty() && !b.choked && b.poolG == 0, "a tap rescues it");
        check(helper, feed(helper, player, coal) == null, "and it takes charcoal again");
        be.run(1);
        check(helper, be.warning() == 0 && !be.look().drowned(), "the warning is over");
        helper.succeed();
    }

    /** Untapped, a drowned fire dies after 20 seconds. The dead furnace keeps its bloom and takes nothing until tongs lift it. */
    static void drownedDies(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        Burn b = grown(helper, be, player, 60, 0.05, 2.5);
        b.poolG = b.k.poolFullG + 5;
        be.run(b.k.chokeDeathSteps - 1);
        check(helper, be.burning(), "not yet dead a step before its time");
        Handling.lastSaid(player);
        be.run(1);
        check(helper, be.out() && b.whyDead == Burn.Ended.DROWNED, "it dies drowned");
        check(helper, Handling.lastSaid(player).equals("The slag drowned the fire. Lift the bloom with tongs."), "and says why and what to do");
        check(helper, !at(helper, HEARTH).getValue(HearthBlock.LIT) && be.look().out() && be.look().units() == 60, "the fire is out and the bloom still shows");
        String out = "The fire is out. Lift the bloom with tongs.";
        check(helper, out.equals(feed(helper, player, charcoal(2))) && out.equals(feed(helper, player, hematite(0, 1))), "a dead furnace takes no charcoal or ore");
        check(helper, click(helper, player, HEARTH, new ItemStack(Items.TORCH)).equals(out) && click(helper, player, HEARTH, ItemStack.EMPTY, true).equals(out)
                && click(helper, player, HEARTH, ItemStack.EMPTY).equals(out), "nor a torch, a tap or a bare hand");
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        String said = click(helper, player, HEARTH, tongs);
        ItemStack bloom = TongsItem.held(tongs);
        check(helper, metalIn(bloom) == 60 && Pieces.slaggy(bloom) && be.burn() == null, "tongs lift the bloom from the dead furnace, slaggy: it sat in its slag");
        check(helper, said.equals("Soft iron, 0.05% carbon. Mines like stone."), "and the line says what was made, with no uses promised for 60 units: \"" + said + "\"");
        check(helper, feed(helper, player, charcoal(2)) == null, "the furnace is ready again");
        check(helper, metal(helper) + metalIn(tongs) == 60, "the bloom is all the metal there is");
        helper.succeed();
    }

    /** Under 1 piece the fire gutters: it warns after 2 seconds, takes charcoal even with no room, and dies after 6. */
    static void guttering(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        light(helper, be, player);
        Burn b = be.burn();
        be.run(b.k.rampSteps + 1);
        b.bed = 0.5;
        b.room = 0;
        be.run(b.k.gutterWarnSteps - 1);
        check(helper, b.guttering() && !b.dying() && be.warning() == 0, "guttering, and no warning for the first 2 seconds");
        Handling.lastSaid(player);
        be.run(1);
        check(helper, be.warning() == 2 && be.look().dying() && Handling.lastSaid(player).equals("The fire is dying. Feed it charcoal."), "then the dying fire warns");
        ItemStack coal = charcoal(4);
        check(helper, b.room == 0 && feed(helper, player, coal) == null, "a dying fire takes charcoal with a full shaft");
        check(helper, "No room yet. Wait for the next breath of the bellows.".equals(feed(helper, player, coal)), "one piece: with charcoal coming in it is no longer dying");
        be.run(b.k.rampSteps);
        check(helper, be.burning() && !b.guttering() && be.warning() == 0 && b.lowSteps == 0, "and is rescued");
        // Left alone it burns out. With no bloom the furnace is cold at once and ready again.
        b.bed = 0.2;
        Handling.lastSaid(player);
        be.run(b.k.gutterSteps);
        check(helper, be.burn() == null && !at(helper, HEARTH).getValue(HearthBlock.LIT), "it burns out, and with nothing under the arch it is cold at once");
        check(helper, Handling.lastSaid(player).equals("The fire has burnt out."), "the line leaves the bloom off when there is none");
        check(helper, feed(helper, player, coal) == null && be.look().cold() == 1, "ready again");
        // With a bloom the line says to lift it.
        be = furnace(helper);
        player = smith(helper, be);
        b = grown(helper, be, player, 40, 0.05, 0.3);
        Handling.lastSaid(player);
        be.run(b.k.gutterSteps);
        check(helper, be.out() && Handling.lastSaid(player).equals("The fire has burnt out. Lift the bloom with tongs."), "burnt out with a bloom under the arch");
        helper.succeed();
    }

    /** Over 1.5% carbon the bloom melts: drips show, cooling the fire stops them, and the melted iron drops as nuggets at the pull. */
    static void drips(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        Burn b = grown(helper, be, player, 98, 1.45, 7.0);
        check(helper, !be.look().drips(), "no drips under the melting point's carbon");
        for (int i = 0; i < 60 && !b.dripping(); i++) {
            b.bed = 7.0;
            be.run(1);
        }
        check(helper, b.dripping() && be.look().drips() && be.hintUp(Hint.DRIPS), "a roaring fire takes it over 1.5% carbon and it drips");
        for (int i = 0; i < 40; i++) {
            b.bed = 7.0;
            be.run(1);
        }
        int ran = b.ranUnits();
        check(helper, ran >= 14 && b.units() < 98, "iron runs out of it: " + ran + " units so far");
        // Cooling the fire stops it.
        for (int i = 0; i < 200 && b.dripping(); i++) {
            b.bed = 2.0;
            be.run(1);
        }
        check(helper, !b.dripping() && !be.look().drips() && !be.hintUp(Hint.DRIPS) && be.burning(), "a cooler fire stops the drips");
        Burn.Result r = b.result();
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        String said = click(helper, player, HEARTH, tongs);
        check(helper, r.nuggets() == r.ranUnits() / b.k.nuggetUnits && r.nuggets() >= 2 && itemsOf(helper, Items.IRON_NUGGET) == r.nuggets(),
                "one nugget for every 7 units that ran drops with the bloom: " + itemsOf(helper, Items.IRON_NUGGET) + " for " + r.ranUnits() + " units");
        check(helper, metalIn(tongs) == r.units() && said.contains("% carbon. Mines like "), "and the bloom is lifted: \"" + said + "\"");
        helper.runAfterDelay(HearthBlockEntity.PULL_LINE_TICKS + 2, () -> {
            String second = Handling.lastSaid(player);
            String want = r.units() < b.k.pickLeast ? "Too little iron for a pick head. Cool it, then feed it to a lit furnace by hand."
                    : "Some of it melted and ran. " + r.nuggets() + " nuggets set under the arch.";
            check(helper, second.equals(want), "the second sentence, once the first has had its time: \"" + second + "\"");
            items(helper).forEach(ItemEntity::discard);
            helper.succeed();
        });
    }

    /** If the whole bloom melted, the nuggets wait under the arch as a bloom would, and tongs rake them out. */
    static void meltedAway(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        Burn b = grown(helper, be, player, 0, 0, 2.5);
        b.metalG = 0.2;
        b.ranG = 22 * b.k.unitG;
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        String said = click(helper, player, HEARTH, tongs);
        check(helper, said.equals("The bloom melted away. 3 nuggets set under the arch."), "the line for a bloom that melted away: \"" + said + "\"");
        check(helper, TongsItem.held(tongs).isEmpty() && itemsOf(helper, Items.IRON_NUGGET) == 3 && be.burn() == null, "the nuggets are raked out and the furnace is cold");
        items(helper).forEach(ItemEntity::discard);
        // A fire that dies over nuggets alone keeps them for the tongs.
        be = furnace(helper);
        player = smith(helper, be);
        b = grown(helper, be, player, 0, 0, 0.3);
        b.metalG = 0.2;
        b.ranG = 8 * b.k.unitG;
        Handling.lastSaid(player);
        be.run(b.k.gutterSteps);
        check(helper, be.out() && itemsOf(helper, Items.IRON_NUGGET) == 0, "the dead furnace keeps its nugget");
        said = Handling.lastSaid(player);
        check(helper, said.equals("The fire has burnt out. Rake out the nuggets with tongs."), "with only nuggets under the arch it says to rake them out: \"" + said + "\"");
        said = feed(helper, player, charcoal(2));
        check(helper, "The fire is out. Rake out the nuggets with tongs.".equals(said), "and it takes nothing till they are out: \"" + said + "\"");
        said = click(helper, player, HEARTH, tongs);
        check(helper, said.equals("The bloom melted away. 1 nugget set under the arch.") && itemsOf(helper, Items.IRON_NUGGET) == 1 && be.burn() == null, "tongs rake it out: \"" + said + "\"");
        items(helper).forEach(ItemEntity::discard);
        helper.succeed();
    }

    /** Tongs end a burn as it stands. Full tongs and an empty arch do not. */
    static void pullMidBurn(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        light(helper, be, player);
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        check(helper, click(helper, player, HEARTH, tongs).equals("No bloom yet.") && be.burning(), "no bloom yet, and the burn goes on");
        // The reference's early pull: the sound pattern, tapped, pulled at 30 seconds with ore still smelting.
        be = furnace(helper);
        FakePlayer smith = smith(helper, be);
        List<Act> script = seq("CC C O CC O CC O CC");
        script.add(new Act(24.0, "tap"));
        Burn want = new Burn(k(), BurnTables.makeNow());
        play(script, rule(want), 30);
        play(script, world(helper, be, smith, tongs, charcoal(64), hematite(0, 12)), 30);
        check(helper, BurnTag.write(be.burn()).equals(BurnTag.write(want)), "thirty seconds of clicks leave the furnace exactly where the rule stands");
        check(helper, !be.burn().smelting.isEmpty(), "ore is still smelting");
        ItemStack full = new ItemStack(SmithContent.TONGS.get());
        TongsItem.setHeld(full, Pieces.newBloom());
        check(helper, click(helper, smith, HEARTH, full).equals("The tongs already hold a piece.") && be.burning(), "full tongs pull nothing, and the burn goes on");
        want.pull();
        Burn.Result r = want.result();
        click(helper, smith, HEARTH, tongs);
        check(helper, metalIn(tongs) == r.units() && Pieces.metal(TongsItem.held(tongs)).c() == r.carbonHundredths() && be.burn() == null,
                "the pull ends the burn as it stands: " + metalIn(tongs) + " units for the rule's " + r.units());
        check(helper, metal(helper, smith) == r.units(), "what had not smelted yet is lost, and nothing is copied");
        helper.succeed();
    }

    /** The pull's line, and the one sentence that may follow it once the line has had its 3 seconds. */
    static void pullSentences(GameTestHelper helper) {
        // {units, carbon, pool, best over won in units, ran units, the second sentence or null}
        Object[][] cases = {
                {96, 0.36, 0.0, 0, 0, null},
                {96, 0.36, 0.0, 0, 6, "Some of it melted and ran."},
                {50, 0.05, 0.0, 0, 0, "Too little iron for a pick head. Cool it, then feed it to a lit furnace by hand."},
                {70, 0.05, 0.0, 20, 0, "The fire ran orange and starved: iron went out with the slag."},
                {90, 0.05, 60.0, 0, 0, "Slaggy: it sat in its slag."},
                // The first that fits: too little iron, melted, brittle, starved, slaggy.
                {50, 0.05, 60.0, 20, 9, "Too little iron for a pick head. Cool it, then feed it to a lit furnace by hand."},
                {96, 1.10, 0.0, 0, 0, "Past its best: this much carbon makes it brittle."},
                {96, 1.10, 60.0, 20, 9, "Some of it melted and ran. 1 nugget set under the arch."},
                {96, 1.10, 60.0, 20, 0, "Past its best: this much carbon makes it brittle."},
        };
        pullCase(helper, cases, 0);
    }

    private static void pullCase(GameTestHelper helper, Object[][] cases, int i) {
        if (i == cases.length) {
            items(helper).forEach(ItemEntity::discard);
            helper.succeed();
            return;
        }
        Object[] c = cases[i];
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        Burn b = grown(helper, be, player, (int) c[0], (double) c[1], 2.5);
        b.poolG = (double) c[2];
        b.bestG = b.wonG + (int) c[3] * b.k.unitG;
        b.ranG = (int) c[4] * b.k.unitG;
        int carbon = (int) Math.round((double) c[1] * 100);
        // A bloom under 64 units cannot make a pick: its line stops after the mining level and promises no uses.
        String first = (carbon >= 92 ? "Brittle steel, 1.10% carbon. Mines like iron." : carbon >= 35 ? "Steel, 0.36% carbon. Mines like iron." : "Soft iron, 0.05% carbon. Mines like stone.")
                + ((int) c[0] < b.k.pickLeast ? "" : " A fine pick: about " + MetalWorth.usesFine(carbon / 100.0, b.k) + " uses.");
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        String said = click(helper, player, HEARTH, tongs);
        check(helper, said.equals(first), "case " + i + ": the pull should say \"" + first + "\", said \"" + said + "\"");
        // The line holds for 5 seconds: the bar keeps a line for 3, so it is put up once more after 2, and nothing
        // else is said until its time is up.
        helper.runAfterDelay(HearthBlockEntity.HINT_TICKS - 5, () -> {
            check(helper, Handling.lastSaid(player).isEmpty(), "case " + i + ": nothing is said over the line in its first 2 seconds");
            helper.runAfterDelay(8, () -> {
                String again = Handling.lastSaid(player);
                check(helper, again.equals(first), "case " + i + ": the line is put up again to hold, said \"" + again + "\"");
                helper.runAfterDelay(HearthBlockEntity.PULL_LINE_TICKS - HearthBlockEntity.HINT_TICKS - 8, () -> {
                    check(helper, Handling.lastSaid(player).isEmpty(), "case " + i + ": the line has its 5 seconds to itself");
                    helper.runAfterDelay(8, () -> {
                        String second = Handling.lastSaid(player);
                        check(helper, second.equals(c[5] == null ? "" : c[5]), "case " + i + ": the second sentence should be \"" + c[5] + "\", said \"" + second + "\"");
                        pullCase(helper, cases, i + 1);
                    });
                });
            });
        });
    }

    /** Breaking the hearth or the shaft mid-burn ends the burn as a pull and sets the bloom down hot. */
    static void broken(GameTestHelper helper) {
        for (BlockPos broken : List.of(HEARTH, SHAFT)) {
            HearthBlockEntity be = furnace(helper);
            FakePlayer player = smith(helper, be);
            Burn b = grown(helper, be, player, 80, 0.2, 2.5);
            b.ranG = 15 * b.k.unitG;
            helper.setBlock(broken, Blocks.AIR);
            BlockPos front = HEARTH.north();
            PieceBlockEntity rest = helper.getLevel().getBlockEntity(helper.absolutePos(front)) instanceof PieceBlockEntity p ? p : null;
            check(helper, rest != null && metalIn(rest.piece()) == 80 && Pieces.metal(rest.piece()).c() == 20, "the bloom is set down in front of the arch as it stood");
            check(helper, Math.abs(Pieces.temp(rest.piece(), helper.getLevel().getGameTime()) - OrePieces.numbers().bloomC) < 1 && Pieces.tooHot(rest.piece(), helper.getLevel().getGameTime()),
                    "at the furnace's heat");
            check(helper, itemsOf(helper, Items.IRON_NUGGET) == 2, "and its nuggets drop with it");
            if (broken.equals(SHAFT)) {
                check(helper, be.burn() == null && !at(helper, HEARTH).getValue(HearthBlock.LIT), "the hearth stands, cold");
                check(helper, metal(helper) == 80, "one bloom, counted once");
            }
            helper.setBlock(front, Blocks.AIR);
            helper.setBlock(HEARTH, Blocks.AIR);
            items(helper).forEach(ItemEntity::discard);
        }
        helper.succeed();
    }

    /** With the bellows off everything stops where it stands; with them on again it goes on. One step each 5 ticks. */
    static void bellowsPause(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        light(helper, be, player);
        Burn b = be.burn();
        feed(helper, player, charcoal(1));
        int n0 = b.n;
        helper.runAfterDelay(4 * b.k.stepTicks + 1, () -> {
            int stepped = b.n - n0;
            check(helper, stepped == 4, "four steps in 20 ticks with the bellows on, took " + stepped);
            blow(helper, false);
            check(helper, !be.blowing() && be.look().bellowsOff(), "the lever off: the furnace knows, and shows it");
            CompoundTag stood = BurnTag.write(b);
            helper.runAfterDelay(30, () -> {
                check(helper, BurnTag.write(b).equals(stood) && be.burning(), "nothing moves and nothing is lost while the bellows are off");
                blow(helper, true);
                int n1 = b.n;
                helper.runAfterDelay(2 * b.k.stepTicks + 1, () -> {
                    check(helper, b.n - n1 == 2 && !be.look().bellowsOff(), "and it goes on with the bellows on");
                    helper.succeed();
                });
            });
        });
    }

    /** A furnace saved mid-burn and loaded again goes on exactly as one that never left memory. */
    static void unloaded(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        blow(helper, false);
        List<Act> script = seq("CC C O CC O CC");
        play(script, world(helper, be, player, new ItemStack(SmithContent.TONGS.get()), charcoal(64), hematite(0, 12)), 24.75);
        Burn before = be.burn();
        check(helper, before.burning() && !before.smelting.isEmpty() && !before.coming.isEmpty() && before.metalG > 0, "saved in the thick of it: ore smelting and charcoal coming in");
        CompoundTag saved = BurnTag.write(before);
        Burn twin = BurnTag.read(saved, before.k, before.table);
        boolean slagHint = be.hintUp(Hint.BLUE);
        be.reload(helper.getLevel().registryAccess());
        check(helper, be.waiting() && be.burn() == null, "a loaded burn waits for the first tick");
        await(helper, () -> be.burn() != null, () -> {
            Burn after = be.burn();
            check(helper, after != before && BurnTag.write(after).equals(saved), "every number of the burn comes back as it was saved");
            check(helper, be.hintUp(Hint.BLUE) == slagHint, "and the hints in play");
            for (int i = 0; i < 200; i++) {
                if (i % 16 == 3) {
                    twin.feedCharcoal(1.0);
                    after.feedCharcoal(1.0);
                }
                if (i % 40 == 20) {
                    twin.tap();
                    after.tap();
                }
                twin.step();
                be.run(1);
            }
            check(helper, be.burning() && twin.n == 200 + before.n, "both burn on for 200 steps");
            check(helper, be.burn() != null && BurnTag.write(be.burn()).equals(BurnTag.write(twin)),
                    "200 steps on, it stands exactly where a burn that never left memory stands: " + (be.burn() == null ? "no burn" : BurnTag.write(be.burn())) + " against " + BurnTag.write(twin));
            helper.succeed();
        });
    }

    /** A cold bloom goes back in, keeps all its iron, and comes back its own size. A hot one, or one too big, does not go in. */
    static void scrap(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        light(helper, be, player);
        Burn b = be.burn();
        b.bed = 3.0;
        check(helper, metal(helper, player) == 0, "nothing in the fire yet");
        ItemStack hot = Pieces.bloom(60, 12, MetalRecord.iron(30, BurnTables.ORE));
        Pieces.setTemp(hot, Heat.TOO_HOT_C + 100, helper.getLevel().getGameTime());
        check(helper, "Too hot to touch. Use tongs.".equals(feed(helper, player, hot)) && b.smelting.isEmpty(), "a hot piece is not fed by hand");
        ItemStack cold = Pieces.bloom(60, 12, MetalRecord.iron(30, BurnTables.ORE));
        player.setItemInHand(InteractionHand.MAIN_HAND, cold);
        check(helper, metal(helper, player) == 60, "sixty units in the hand");
        check(helper, feed(helper, player, cold) == null && b.smelting.size() == 1 && !b.smelting.get(0).ore, "a cold bloom is taken as scrap");
        check(helper, Math.abs(b.poolG) < 1e-9, "its slag comes back over the 16 seconds it takes to join");
        for (int i = 0; i < b.k.smeltSteps + 4; i++) {
            b.bed = 3.0;
            be.run(1);
        }
        check(helper, b.units() == 60 && Math.abs(b.slagMadeG - 12 * b.k.slagUnitG) < 1e-6, "it joins the bloom with all its iron, and its slag is back in the pool: " + b.units() + " units");
        check(helper, metal(helper, player) == 60, "sixty units before, sixty in the fire: nothing is copied");
        // A piece that would not fit beside the bloom is refused.
        b.room = 1;
        check(helper, "That piece will not fit beside the bloom.".equals(feed(helper, player, Pieces.bloom(70, 0, MetalRecord.PLAIN))), "seventy more would not fit: the furnace holds 126");
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        click(helper, player, HEARTH, tongs);
        check(helper, metalIn(tongs) == 60 && metal(helper, player) == 60, "and it comes back its own size");
        helper.succeed();
    }

    /** Two players feed one furnace: each click is its own, the room is shared, and both hear what the furnace says. */
    static void twoPlayers(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer anna = smith(helper, be), ben = smith(helper, be);
        light(helper, be, anna);
        Burn b = be.burn();
        Handling.forgetSaidAt(anna);
        Handling.forgetSaidAt(ben);
        be.run(0);
        String hint = "Feed charcoal until the flame turns blue.";
        check(helper, Handling.lastHint(anna).equals(hint) && Handling.lastHint(ben).equals(hint), "both see the hint, whoever lit it");
        ItemStack annas = charcoal(8), bens = charcoal(8);
        check(helper, feed(helper, anna, annas) == null, "the first takes the room there is");
        check(helper, "No room yet. Wait for the next breath of the bellows.".equals(feed(helper, ben, bens)) && Handling.lastSaid(anna).isEmpty(), "the second is refused, and only they are told");
        for (int i = 0; i < 6 && b.flame().ordinal() < Burn.Flame.IRON.ordinal(); i++) {
            be.run(b.k.breathSteps);
            feed(helper, i % 2 == 0 ? ben : anna, i % 2 == 0 ? bens : annas);
        }
        be.run(b.k.rampSteps);
        check(helper, b.flame().ordinal() >= Burn.Flame.IRON.ordinal() && annas.getCount() + bens.getCount() == 16 - b.n / b.k.breathSteps - 1, "fed by both, it turns blue: one piece a breath between them");
        check(helper, Hint.LIGHT.finishedBy(anna) && Hint.LIGHT.finishedBy(ben), "the hint is done for both of them");
        // A warning goes to both.
        b.poolG = b.k.poolFullG;
        Handling.lastSaid(anna);
        Handling.lastSaid(ben);
        be.run(1);
        String warn = "Slag is drowning the fire. Sneak and right-click the arch.";
        check(helper, Handling.lastSaid(anna).equals(warn) && Handling.lastSaid(ben).equals(warn), "both are warned");
        helper.succeed();
    }

    /** A warning is said when it starts and every 5 seconds while it lasts. */
    static void warnings(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        blow(helper, false);
        Burn b = grown(helper, be, player, 60, 0.2, 4.5);
        String slag = "Slag is holding the carbon back. Tap it.";
        // It shows from the slag that halves the bloom's uptake, not only from the half mark.
        b.poolG = b.k.slagWarnG;
        Handling.lastSaid(player);
        be.run(1);
        check(helper, be.warning() == 3 && Handling.lastSaid(player).equals(slag), "white tips over a bloom with 17.5 grams of slag");
        // No hint shows while a warning stands.
        b.poolG = b.k.slagHalfG + 1;
        be.run(1);
        check(helper, be.hintUp(Hint.SLAG) && Handling.lastHint(player).isEmpty(), "a warning outranks the hint");
        helper.runAfterDelay(HearthBlockEntity.WARN_TICKS - 10, () -> {
            check(helper, Handling.lastSaid(player).isEmpty(), "not again before its 5 seconds");
            helper.runAfterDelay(15, () -> {
                check(helper, Handling.lastSaid(player).equals(slag), "again after 5 seconds");
                click(helper, player, HEARTH, ItemStack.EMPTY, true);
                helper.runAfterDelay(HearthBlockEntity.WARN_TICKS + 5, () -> {
                    check(helper, be.warning() == 0 && Handling.lastSaid(player).isEmpty(), "tapped, it is over");
                    helper.succeed();
                });
            });
        });
    }

    /**
     * Warnings are never used up. The same player at the same furnace is told of slag holding the carbon back, of a
     * dying fire and of a drowning one in a first burn, and of each again in the next.
     */
    static void warningsEveryBurn(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        blow(helper, false);
        for (int burn = 1; burn <= 3; burn++) {
            Burn b = grown(helper, be, player, 60, 0.2, 4.5);
            b.poolG = b.k.slagWarnG - 0.5;
            Handling.lastSaid(player);
            be.run(1);
            check(helper, be.warning() == 0 && Handling.lastSaid(player).isEmpty() && b.k.slagWarnG == 17.5 && b.k.slagWarnG < b.k.slagHalfG, "burn " + burn + ": no warning under 17.5 grams of slag");
            b.poolG = b.k.slagWarnG + 1;
            be.run(1);
            String said = Handling.lastSaid(player);
            check(helper, be.warning() == 3 && said.equals("Slag is holding the carbon back. Tap it."), "burn " + burn + ": the slag warning, said \"" + said + "\"");
            b.poolG = 0;
            b.bed = 0.5;
            b.lowSteps = b.k.gutterWarnSteps;
            be.run(1);
            said = Handling.lastSaid(player);
            check(helper, be.warning() == 2 && said.equals("The fire is dying. Feed it charcoal."), "burn " + burn + ": the dying warning, said \"" + said + "\"");
            b.bed = 2.5;
            b.lowSteps = 0;
            b.poolG = b.k.poolFullG;
            be.run(1);
            said = Handling.lastSaid(player);
            check(helper, be.warning() == 1 && said.equals("Slag is drowning the fire. Sneak and right-click the arch."), "burn " + burn + ": the drowning warning, said \"" + said + "\"");
            click(helper, player, HEARTH, new ItemStack(SmithContent.TONGS.get()));
            check(helper, !be.burning() && be.warning() == 0, "burn " + burn + " is pulled");
        }
        items(helper).forEach(ItemEntity::discard);
        helper.succeed();
    }

    /**
     * While a warning's cause lasts no hint shows, and a cause that goes and is back within seconds does not let a
     * hint in between: a fire fed one charcoal at the edge of dying warned, showed the blue hint and warned again.
     * The hint returns once the warning has stayed away for as long as it takes to be said again.
     */
    static void warningThenHint(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        be.held = true;
        light(helper, be, player);
        Burn b = be.burn();
        b.coming.clear();
        b.litSteps = 40;
        b.bed = 2.5;
        b.c = b.k.bedRichness(2.5);
        be.run(1);
        expectHint(helper, be, player, Hint.BLUE, "blue");
        String dying = "The fire is dying. Feed it charcoal.";
        Runnable low = () -> {
            b.bed = 0.5;
            b.lowSteps = b.k.gutterWarnSteps;
        };
        Runnable fed = () -> {
            b.bed = 2.5;
            b.lowSteps = 0;
        };
        low.run();
        Handling.lastSaid(player);
        be.run(0);
        check(helper, be.warning() == 2 && Handling.lastSaid(player).equals(dying) && Handling.lastHint(player).isEmpty(), "the fire is dying: the warning has the bar");
        helper.runAfterDelay(20, () -> {
            fed.run();
            be.run(0);
            check(helper, be.warning() == 0, "one charcoal: the cause is gone for now");
            helper.runAfterDelay(HearthBlockEntity.LINE_TICKS + 10, () -> {
                check(helper, Handling.lastHint(player).isEmpty(), "the hint does not come back at once: \"" + Handling.lastHint(player) + "\"");
                low.run();
                Handling.lastSaid(player);
                be.run(0);
                check(helper, be.warning() == 2 && Handling.lastSaid(player).equals(dying), "the fire is dying again: the warning is said at once");
                helper.runAfterDelay(20, () -> {
                    fed.run();
                    be.run(0);
                    helper.runAfterDelay(HearthBlockEntity.WARN_TICKS - 10, () -> {
                        check(helper, Handling.lastHint(player).isEmpty(), "still no hint before the warning would have been due again");
                        helper.runAfterDelay(15, () -> {
                            String hint = Handling.lastHint(player);
                            check(helper, hint.equals(Hint.BLUE.line().getString()), "with the warning away for 5 seconds the hint returns: \"" + hint + "\"");
                            helper.succeed();
                        });
                    });
                });
            });
        });
    }

    /**
     * White tips come over a bloom whose slag already holds the carbon back: the warning has the bar, and the
     * white-tips hint, which stays 5 seconds, is not used up behind it. It shows once the slag is tapped.
     */
    static void tipsBehindWarning(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        be.held = true;
        Burn b = grown(helper, be, player, 60, 0.2, 4.5);
        b.poolG = b.k.slagWarnG + 1;
        be.run(1);
        check(helper, be.warning() == 3 && be.hintUp(Hint.TIPS) && Handling.lastHint(player).isEmpty(), "white tips with slag over 17.5 grams: the warning shows, the hint waits");
        helper.runAfterDelay(Hint.TIPS_TICKS + 40, () -> {
            check(helper, be.warning() == 3 && be.hintUp(Hint.TIPS) && Handling.lastHint(player).isEmpty(), "7 seconds on the hint is still waiting, not spent");
            b.poolG = 0;
            be.run(0);
            check(helper, be.warning() == 0, "tapped");
            helper.runAfterDelay(HearthBlockEntity.WARN_TICKS + 5, () -> {
                String hint = Handling.lastHint(player);
                check(helper, hint.equals(Hint.TIPS.line().getString()), "and then it shows: \"" + hint + "\"");
                helper.runAfterDelay(Hint.TIPS_TICKS + 5, () -> {
                    check(helper, !be.hintUp(Hint.TIPS), "for its 5 seconds");
                    helper.succeed();
                });
            });
        });
    }

    private static void expectHint(GameTestHelper helper, HearthBlockEntity be, FakePlayer player, Hint hint, String why) {
        Handling.forgetSaidAt(player);
        be.run(0);
        String want = hint == null ? "" : hint.line().getString();
        check(helper, Handling.lastHint(player).equals(want), why + ": the bar should show \"" + want + "\", shows \"" + Handling.lastHint(player) + "\"");
    }

    /**
     * Each of the ten hints: what brings it up, what takes it down, and that the nine are then never shown that player
     * again while "short of the notch" is. The burn is stood where each hint belongs, as the rule would have come there.
     */
    static void hints(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        be.held = true;
        light(helper, be, player);
        Burn b = be.burn();
        BurnNumbers k = b.k;
        expectHint(helper, be, player, Hint.LIGHT, "lit");
        // Blue: the first hint is done and the second is up, until two charcoal after the first ore.
        b.coming.clear();
        b.litSteps = 40;
        b.bed = 2.5;
        b.c = k.bedRichness(2.5);
        be.run(1);
        check(helper, !be.hintUp(Hint.LIGHT) && Hint.LIGHT.finishedBy(player), "the flame is blue: the lighting hint is done");
        expectHint(helper, be, player, Hint.BLUE, "blue");
        ItemStack coal = charcoal(32), ore = hematite(0, 8);
        b.room = 2;
        feed(helper, player, coal);
        check(helper, be.hintUp(Hint.BLUE), "charcoal before the first ore does not end it");
        b.room = 2;
        feed(helper, player, ore);
        b.room = 2;
        feed(helper, player, coal);
        check(helper, be.hintUp(Hint.BLUE), "nor one charcoal after it");
        feed(helper, player, coal);
        check(helper, !be.hintUp(Hint.BLUE) && Hint.BLUE.finishedBy(player), "two charcoal after the first ore end it");
        expectHint(helper, be, player, null, "nothing up");
        // The slag line at its half mark, until a tap.
        b.poolG = k.slagHalfG;
        be.run(1);
        expectHint(helper, be, player, Hint.SLAG, "slag at the half mark");
        click(helper, player, HEARTH, ItemStack.EMPTY, true);
        check(helper, !be.hintUp(Hint.SLAG) && Hint.SLAG.finishedBy(player), "a tap ends it");
        // The bloom stops growing at the notch or over: full grown, until white tips.
        b.smelting.clear();
        b.smelting.add(new Burn.Smelting(1, false, 0, 0, 0));
        b.metalG = 90 * k.unitG;
        b.bed = 2.5;
        b.c = k.bedRichness(2.5);
        b.coming.clear();
        b.drawing.clear();
        be.run(0);
        be.run(1);
        expectHint(helper, be, player, Hint.FULL, "the bloom stops growing over the notch");
        b.bed = 4.5;
        b.c = k.bedRichness(4.5);
        be.run(1);
        check(helper, !be.hintUp(Hint.FULL) && Hint.FULL.finishedBy(player), "white tips end it");
        // White tips over a bloom that can take carbon: for 5 seconds.
        expectHint(helper, be, player, Hint.TIPS, "white tips");
        helper.runAfterDelay(Hint.TIPS_TICKS - 10, () -> {
            check(helper, be.hintUp(Hint.TIPS), "it stays for 5 seconds");
            helper.runAfterDelay(15, () -> {
                check(helper, !be.hintUp(Hint.TIPS) && Hint.TIPS.finishedBy(player), "and then it is done");
                expectHint(helper, be, player, null, "its 5 seconds over");
                // Steady sparks, until a roaring flame.
                b.carbon = b.mark = 0.40;
                be.run(1);
                expectHint(helper, be, player, Hint.STEADY, "steady sparks");
                b.bed = 6.5;
                b.c = k.bedRichness(6.5);
                be.run(1);
                check(helper, !be.hintUp(Hint.STEADY) && Hint.STEADY.finishedBy(player), "a roaring flame ends it");
                // Bursting sparks, until the drips.
                b.carbon = b.mark = 0.75;
                be.run(1);
                expectHint(helper, be, player, Hint.BURST, "bursting sparks");
                b.carbon = 1.9;
                be.run(1);
                check(helper, b.dripping() && !be.hintUp(Hint.BURST) && Hint.BURST.finishedBy(player), "the drips end it");
                expectHint(helper, be, player, Hint.DRIPS, "drips");
                // The pull ends the melting hint, and it is done.
                ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
                click(helper, player, HEARTH, tongs);
                check(helper, Hint.DRIPS.finishedBy(player) && be.burn() == null, "the pull ends it");
                expectHint(helper, be, player, null, "after the pull");
                items(helper).forEach(ItemEntity::discard);
                // A second burn shows this player none of them again.
                light(helper, be, player);
                Burn second = be.burn();
                check(helper, be.hintUp(Hint.LIGHT), "the hint is up for anyone who has not seen it");
                expectHint(helper, be, player, null, "but not for a player who has finished it");
                // A newcomer is shown it, and the reset brings it back for the first player too.
                FakePlayer newcomer = smith(helper, be);
                expectHint(helper, be, newcomer, Hint.LIGHT, "a newcomer");
                Hint.reset(player);
                check(helper, !Hint.LIGHT.finishedBy(player) && !Hint.DRIPS.finishedBy(player), "the reset forgets them all");
                expectHint(helper, be, player, Hint.LIGHT, "after the reset");
                // A fire that dies takes its hints down without marking them done.
                second.coming.clear();
                second.litSteps = 40;
                second.bed = 0.2;
                be.run(k.gutterSteps);
                check(helper, be.burn() == null && !be.hintUp(Hint.LIGHT) && !Hint.LIGHT.finishedBy(player), "a hint the fire died under is not done: it shows next time");
                expectHint(helper, be, player, null, "the fire is out");
                helper.succeed();
            });
        });
    }

    /** "Short of the notch" shows each time the bloom stops growing under the notch with room for another ore. */
    static void shortTwice(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        be.held = true;
        Burn b = grown(helper, be, player, 0, 0, 2.5);
        ItemStack ore = hematite(0, 8);
        int shown = 0;
        for (int piece = 0; piece < 3; piece++) {
            b.room = 1;
            check(helper, feed(helper, player, ore) == null, "ore " + (piece + 1) + " goes in");
            check(helper, !be.hintUp(Hint.SHORT), "the ore takes the hint down");
            for (int i = 0; i < b.k.smeltSteps + 2; i++) {
                b.bed = 2.6;
                b.poolG = 0;
                be.run(1);
            }
            check(helper, b.smelting.isEmpty(), "the ore has given up its iron");
            if (b.units() < b.k.pickMark) {
                check(helper, be.hintUp(Hint.SHORT) && !be.hintUp(Hint.FULL), "under the notch at " + b.units() + " units: the hint is up");
                expectHint(helper, be, player, Hint.SHORT, "short of the notch");
                check(helper, !Hint.SHORT.finishedBy(player), "and it is never finished");
                shown++;
            } else {
                check(helper, be.hintUp(Hint.FULL) && !be.hintUp(Hint.SHORT), "at the notch at " + b.units() + " units: full grown, not short");
            }
        }
        check(helper, shown == 2 && b.units() >= b.k.pickMark, "it showed after the first ore and after the second, and three ore reach the notch: showed " + shown + ", " + b.units() + " units");
        // Seeing "short of the notch" never uses up "full grown".
        expectHint(helper, be, player, Hint.FULL, "full grown");
        // The pull ends "short" too.
        be = furnace(helper);
        FakePlayer other = smith(helper, be);
        be.held = true;
        b = grown(helper, be, other, 0, 0, 2.5);
        b.room = 1;
        check(helper, feed(helper, other, Pieces.bloom(40, 0, MetalRecord.PLAIN)) == null, "a cold bloom of 40 units goes in");
        for (int i = 0; i < b.k.smeltSteps + 2; i++) {
            b.bed = 2.6;
            be.run(1);
        }
        check(helper, b.units() == 40 && be.hintUp(Hint.SHORT), "a bloom of 40 units that has stopped growing is short");
        click(helper, other, HEARTH, new ItemStack(SmithContent.TONGS.get()));
        check(helper, be.burn() == null && !be.hintUp(Hint.SHORT), "the pull takes it down");
        helper.succeed();
    }

    /**
     * The stall hint ends on a charcoal fed after it showed, or on the pull. The rule's flag can drop by itself for a
     * few seconds when a last sliver of carbon arrives and the bloom shimmers again: the hint does not follow it down.
     */
    static void stallHint(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        be.held = true;
        Burn b = grown(helper, be, player, 97, 0.30, 4.0);
        b.mark = 0.30;
        // A held flame at white tips: the bloom takes what this flame gives, then stops shimmering, and 8 seconds later it has stalled.
        for (int i = 0; i < 400 && !b.stalled(); i++) {
            b.bed = 4.0;
            be.run(1);
        }
        check(helper, b.stalled() && be.hintUp(Hint.STALL), "the held flame stalls");
        expectHint(helper, be, player, Hint.STALL, "stalled");
        // The shimmer comes back by itself: the flag drops, the hint stays.
        b.carbon = b.mark + b.k.riseGain + 0.001;
        b.bed = 4.0;
        be.run(1);
        check(helper, b.rising() && !b.stalled(), "a sliver of carbon: the bloom shimmers and the flag is down");
        check(helper, be.hintUp(Hint.STALL), "the hint does not follow the flag down");
        expectHint(helper, be, player, Hint.STALL, "still stalled, as far as the player is told");
        check(helper, !Hint.STALL.finishedBy(player), "and it is not done");
        // A charcoal fed after it showed ends it.
        b.room = 1;
        check(helper, feed(helper, player, charcoal(1)) == null && !be.hintUp(Hint.STALL) && Hint.STALL.finishedBy(player), "a charcoal ends it");
        // With it gone the bar falls back to the newest hint still up. In this test no time passes, so that is "white tips".
        expectHint(helper, be, player, Hint.TIPS, "fed");
        helper.succeed();
    }

    /** No line or hint is longer than 80 characters, with the longest things it can name. */
    static void lineLengths(GameTestHelper helper) {
        List<String> lines = new ArrayList<>();
        for (Hint h : Hint.values()) lines.add(h.line().getString());
        for (String key : List.of("light.no_shaft", "light.no_bellows", "light.charcoal", "cold", "no_room", "bellows_off", "ore_full", "scrap_full", "tap.nothing", "fire_out",
                "no_bloom", "hematite_only", "not_ready", "warn.drowned", "warn.dying", "warn.slag", "dead.burnt_out", "dead.burnt_out.bloom", "dead.drowned", "dead.drowned.bloom",
                "dead.burnt_out.nuggets", "dead.drowned.nuggets", "fire_out.nuggets",
                "pulled.ran", "pulled.too_little", "pulled.brittle", "pulled.lean", "pulled.slaggy", "tongs_full"))
            lines.add(Component.translatable("smith.wrought.bloomery." + key).getString());
        lines.add(Component.translatable("smith.wrought.too_hot").getString());
        lines.add(Component.translatable("smith.wrought.cauldron_dry").getString());
        lines.add(Component.translatable("smith.wrought.bloomery.pulled.small", "Brittle steel", "1.50", "diamond").getString());
        lines.add(Component.translatable("smith.wrought.bloomery.pulled", "Brittle steel", "1.50", "diamond", 1234).getString());
        for (String key : List.of("pulled.ran.nugget", "pulled.ran.nuggets", "melted_away.nugget", "melted_away.nuggets"))
            lines.add(Component.translatable("smith.wrought.bloomery." + key, 16).getString());
        check(helper, lines.size() == 11 + 29 + 2 + 2 + 4, "every line is counted");
        for (String line : lines) {
            check(helper, !line.isEmpty() && !line.startsWith("smith.wrought.") && !line.startsWith("hint.wrought."), "a line has no words: " + line);
            check(helper, line.length() <= 80, line.length() + " characters is over 80: " + line);
        }
        helper.succeed();
    }

    /** A pick's uses, speed and what it can mine are worked out from its own carbon and set on its own stack. */
    static void pickStats(GameTestHelper helper) {
        BurnNumbers k = k();
        int last = 0;
        for (int carbon : new int[] {5, 36, 77}) {
            ItemStack head = new ItemStack(SmithContent.PICK_HEAD.get());
            head.set(SmithContent.WORKPIECE.get(), Pieces.record(Pieces.newBloom()).withMetal(MetalRecord.iron(carbon, BurnTables.ORE)));
            ItemStack pick = HaftRecipe.pick(head);
            double c = carbon / 100.0;
            var tool = pick.get(DataComponents.TOOL);
            check(helper, tool != null && pick.is(SmithContent.FORGED_PICK.get()), "a forged pick carries its own tool rules");
            float speed = pick.getDestroySpeed(Blocks.STONE.defaultBlockState());
            check(helper, Math.abs(speed - MetalWorth.miningSpeedTenths(c, k) / 10f) < 1e-4, "at " + carbon + " its speed on stone is the rule's, got " + speed);
            boolean iron = MetalWorth.miningLevel(c, k) == MetalWorth.Level.IRON;
            check(helper, iron == (carbon >= 35), "0.35% carbon and over mines like iron");
            check(helper, pick.isCorrectToolForDrops(Blocks.IRON_ORE.defaultBlockState()), "every pick mines iron ore");
            check(helper, pick.isCorrectToolForDrops(Blocks.DIAMOND_ORE.defaultBlockState()) == iron, "at " + carbon + " diamond ore drops only for a pick that mines like iron");
            check(helper, !pick.isCorrectToolForDrops(Blocks.OBSIDIAN.defaultBlockState()), "no carbon steel mines like diamond");
            String name = pick.getHoverName().getString();
            check(helper, name.equals(carbon == 5 ? "Soft iron pick" : carbon == 36 ? "Steel pick" : "Hard steel pick"), "it is named by its metal's label: " + name);
            int uses = MetalWorth.usesFine(c, k);
            check(helper, uses > last, "more carbon, more uses, up to the best steel: " + uses);
            last = uses;
        }
        check(helper, MetalWorth.usesFine(0.05, k) == 256 && MetalWorth.usesFine(0.36, k) == 433 && MetalWorth.usesFine(0.77, k) == 613, "the spec's own figures: 256, 433 and 613 uses");
        helper.succeed();
    }

    /** A stage 1 furnace with saved blooms drops them and is cold when it first ticks. */
    static void stageOne(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        CompoundTag old = new CompoundTag();
        old.putInt("state", 3);
        old.putInt("clock", 1234);
        old.store("blooms", ItemStack.CODEC.listOf(), List.of(Pieces.bloom(98, 20, MetalRecord.PLAIN), Pieces.bloom(30, 5, MetalRecord.PLAIN)));
        be.loadCustomOnly(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), old));
        helper.runAfterDelay(3, () -> {
            int out = items(helper).stream().mapToInt(e -> metalIn(e.getItem())).sum();
            check(helper, out == 128 && be.burn() == null && !be.waiting(), "both blooms come out, 128 units, and the furnace is cold: " + out);
            FakePlayer player = smith(helper, be);
            be.fixedWorth = 1.0;
            check(helper, feed(helper, player, charcoal(2)) == null, "and it takes charcoal as a new one does");
            items(helper).forEach(ItemEntity::discard);
            helper.succeed();
        });
    }

    /** Until the ore's table is made the furnace takes nothing, and says so. No solve runs on the server thread. */
    static void notReady(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        BurnTables.forget();
        String said = feed(helper, player, charcoal(2));
        OreTable table = BurnTables.makeNow();
        check(helper, "The furnace is not ready yet.".equals(said) && be.burn() == null, "no table, no piece: \"" + said + "\"");
        check(helper, feed(helper, player, charcoal(2)) == null && be.burn().table == table, "with the table made, it takes charcoal");
        helper.succeed();
    }

    /**
     * In single player the client's copy of the ore table, decoded from the server's own message, replaces the one
     * the server loaded. The table made before that is still the furnace's table after it.
     */
    static void syncedCopy(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        OreTable made = BurnTables.makeNow();
        OrePieces.Table loaded = OrePieces.table();
        try {
            OrePieces.set(OrePieces.decode(OrePieces.encode(loaded)));
            check(helper, OrePieces.numbers() != loaded.k(), "the copy is a new object");
            check(helper, BurnTables.table() == made, "the table made from the first copy is found from the second");
            String said = feed(helper, player, charcoal(2));
            check(helper, said == null && be.burn() != null, "and the furnace takes charcoal: \"" + said + "\"");
        } finally {
            OrePieces.set(loaded);
        }
        helper.succeed();
    }

    /**
     * A hint is shown again every two seconds. A pull in the very tick of one of those showings says its sentence
     * after the hint, and taking the hint down must not wipe the sentence off the bar.
     */
    static void pullOverHint(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        be.held = true;
        Burn b = grown(helper, be, player, 96, 0.05, 2.5);
        b.poolG = b.k.slagHalfG + 5;
        Handling.forgetSaidAt(player);
        be.run(1);
        String hint = Hint.SLAG.line().getString();
        check(helper, be.hintUp(Hint.SLAG) && Handling.lastHint(player).equals(hint), "the slag hint is on the bar: \"" + Handling.lastHint(player) + "\"");
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        String said = click(helper, player, HEARTH, tongs);
        check(helper, said.startsWith("Soft iron, 0.05% carbon.") && be.burn() == null, "the pull says its sentence: \"" + said + "\"");
        be.run(0);
        check(helper, Handling.onBar(player).equals(said) && Handling.lastHint(player).isEmpty(),
                "the hint is gone and the sentence is still what the bar shows: \"" + Handling.onBar(player) + "\"");
        helper.succeed();
    }

    /**
     * A furnace lit with the lever off says so at once, in place of the hint that would show, for as long as the
     * bellows are off. With the bellows on, the hint that is up shows.
     */
    static void bellowsOffLine(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        blow(helper, false);
        String off = "The bellows are off. Pull the lever to start them.";
        check(helper, !be.blowing() && feed(helper, player, charcoal(2)) == null && feed(helper, player, charcoal(2)) == null, "two charcoal go in cold with the bellows off");
        check(helper, click(helper, player, HEARTH, new ItemStack(Items.TORCH)).isEmpty() && be.burning(), "and it lights");
        check(helper, be.hintUp(Hint.LIGHT), "the first hint is up");
        Handling.forgetSaidAt(player);
        be.run(0);
        check(helper, Handling.lastHint(player).equals(off), "but the bar says the bellows are off: \"" + Handling.lastHint(player) + "\"");
        check(helper, !Hint.LIGHT.finishedBy(player), "and the hint it stands in for is not used up");
        blow(helper, true);
        check(helper, be.blowing(), "the lever starts them");
        be.run(0);
        check(helper, Handling.lastHint(player).equals(Hint.LIGHT.line().getString()), "with the bellows on the hint shows: \"" + Handling.lastHint(player) + "\"");
        // With no hint up, turning the bellows on clears the line.
        be = furnace(helper);
        player = smith(helper, be);
        grown(helper, be, player, 30, 0.05, 2.5);
        for (Hint h : Hint.values()) h.finish(player);
        blow(helper, false);
        Handling.forgetSaidAt(player);
        be.run(0);
        check(helper, Handling.lastHint(player).equals(off), "a player with no hint to be shown is told too: \"" + Handling.lastHint(player) + "\"");
        blow(helper, true);
        be.run(0);
        check(helper, Handling.lastHint(player).isEmpty(), "and the line goes when the bellows are on: \"" + Handling.lastHint(player) + "\"");
        helper.succeed();
    }

    /** The pull line is put up again after 2 seconds to hold for 5, but never over a line said since. */
    static void pullLineNotOverNewer(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        grown(helper, be, player, 96, 0.36, 2.5);
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        check(helper, click(helper, player, HEARTH, tongs).startsWith("Steel, 0.36% carbon."), "the pull says what was made");
        helper.runAfterDelay(10, () -> {
            String cold = feed(helper, player, hematite(0, 1));
            check(helper, "Two charcoal, then light it.".equals(cold), "ore offered to the cold furnace is refused: \"" + cold + "\"");
            helper.runAfterDelay(HearthBlockEntity.HINT_TICKS, () -> {
                check(helper, Handling.lastSaid(player).isEmpty(), "the pull line did not come back over the refusal");
                helper.succeed();
            });
        });
    }

    /**
     * A player's first pull: once the pull's own line has had its time, the bar says where the bloom is and how to set
     * it down, and goes on saying it until the bloom has left the tongs. That player is never told again.
     */
    static void tongsHint(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        grown(helper, be, player, 96, 0.36, 2.5);
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        String hint = "The bloom is in your tongs. Right-click the anvil with them to set it down.";
        check(helper, click(helper, player, HEARTH, tongs).startsWith("Steel, 0.36% carbon.") && !TongsItem.held(tongs).isEmpty(), "the bloom is lifted");
        helper.runAfterDelay(3, () -> {
            check(helper, !Handling.lastHint(player).equals(hint), "the hint waits for the line that says what was made");
            Handling.forgetSaidAt(player);
            helper.runAfterDelay(2, () -> {
                check(helper, Handling.lastHint(player).equals(hint) && !Hint.TONGS.finishedBy(player), "then it shows: \"" + Handling.lastHint(player) + "\"");
                // Set down: the bloom leaves the tongs.
                TongsItem.setHeld(tongs, ItemStack.EMPTY);
                helper.runAfterDelay(2, () -> {
                    check(helper, Handling.lastHint(player).isEmpty() && Hint.TONGS.finishedBy(player), "with the bloom out of the tongs the hint is gone and done");
                    // The next bloom this player pulls comes with no hint.
                    HearthBlockEntity next = furnace(helper);
                    next.watchers.add(player);
                    grown(helper, next, player, 96, 0.36, 2.5);
                    check(helper, click(helper, player, HEARTH, tongs).startsWith("Steel, 0.36% carbon."), "a second pull");
                    Handling.forgetSaidAt(player);
                    helper.runAfterDelay(3, () -> {
                        check(helper, Handling.lastHint(player).isEmpty(), "and no hint the second time: \"" + Handling.lastHint(player) + "\"");
                        helper.succeed();
                    });
                });
            });
        });
    }

    /**
     * With no burn in the furnace the bellows keep the furnace's 4-second breath: they do not go back to the quick
     * stroke of a forge's bellows, before lighting or after the pull.
     */
    static void bellowsIdle(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        grown(helper, be, player, 96, 0.36, 2.5);
        check(helper, click(helper, player, HEARTH, new ItemStack(SmithContent.TONGS.get())).startsWith("Steel"), "pulled: no burn in the furnace");
        int breath = k().breathSteps * k().stepTicks;
        int[] presses = {0};
        boolean[] was = {at(helper, BELLOWS).getValue(BellowsBlock.PRESSED)};
        long start = helper.getLevel().getGameTime();
        Runnable[] watch = new Runnable[1];
        watch[0] = () -> {
            boolean pressed = at(helper, BELLOWS).getValue(BellowsBlock.PRESSED);
            if (pressed && !was[0]) presses[0]++;
            was[0] = pressed;
            if (helper.getLevel().getGameTime() - start < 3 * breath) helper.runAfterDelay(1, () -> watch[0].run());
            else {
                check(helper, be.burn() == null && presses[0] >= 2 && presses[0] <= 4, "three breaths' time, about three strokes: " + presses[0]);
                helper.succeed();
            }
        };
        watch[0].run();
    }

    /** While its fire is alight the furnace works its bellows: one stroke at each breath, and none between. */
    static void bellowsStroke(GameTestHelper helper) {
        HearthBlockEntity be = furnace(helper);
        FakePlayer player = smith(helper, be);
        light(helper, be, player);
        Burn b = be.burn();
        int[] presses = {0};
        boolean[] was = {false};
        int breath = b.k.breathSteps * b.k.stepTicks;
        long start = helper.getLevel().getGameTime();
        Runnable[] watch = new Runnable[1];
        watch[0] = () -> {
            // Keep the fire alive without feeding it.
            if (be.burn() != null) be.burn().bed = 2.5;
            boolean pressed = at(helper, BELLOWS).getValue(BellowsBlock.PRESSED);
            if (pressed && !was[0]) presses[0]++;
            was[0] = pressed;
            // A fresh callback each tick: the framework keys its schedule by the callback itself.
            if (helper.getLevel().getGameTime() - start < 2 * breath + 12) helper.runAfterDelay(1, () -> watch[0].run());
            else {
                check(helper, be.burning() && presses[0] == 2, "two breaths in " + (2 * breath + 12) + " ticks, two strokes: counted " + presses[0]);
                helper.succeed();
            }
        };
        helper.runAfterDelay(1, () -> watch[0].run());
    }
}
