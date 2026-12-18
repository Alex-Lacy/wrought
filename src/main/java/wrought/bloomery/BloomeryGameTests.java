package wrought.bloomery;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.TriState;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import wrought.Wrought;
import wrought.bloomery.rule.Numbers;
import wrought.bloomery.rule.OrePiece;
import wrought.bloomery.rule.Outcome;
import wrought.bloomery.rule.Smelt;
import wrought.ore.OreGameTests;
import wrought.ore.OrePieces;
import wrought.ore.OreType;
import wrought.smith.BellowsBlock;
import wrought.smith.Handling;
import wrought.smith.MetalRecord;
import wrought.smith.PieceBlockEntity;
import wrought.smith.Pieces;
import wrought.smith.SmithContent;
import wrought.smith.TongsItem;
import wrought.smith.rule.Heat;
import wrought.smith.rule.HeatState;
import wrought.smith.rule.MetalKind;
import wrought.smith.rule.Pattern;
import wrought.smith.rule.Piece;

/**
 * In-game checks for the bloomery (spec section 16). The furnace stands in the middle of the test area with its arch to
 * the north: the pit at the bottom, the hearth over it, the shaft on top, and a bellows on its west side that a redstone
 * block above it sets blowing. A burn is run by moving the furnace's clock on, never by waiting it out.
 */
public final class BloomeryGameTests {
    private BloomeryGameTests() {}

    static final BlockPos HEARTH = new BlockPos(1, 1, 1), PIT = HEARTH.below(), SHAFT = HEARTH.above(), BELLOWS = new BlockPos(0, 1, 1), POWER = BELLOWS.above();

    public static void register(RegisterGameTestsEvent event, Holder<TestEnvironmentDefinition<?>> env) {
        OreGameTests.add(event, env, "bloomery_road_from_raw_ore_to_a_bloom_on_the_anvil_without_vanilla_iron", 600, BloomeryGameTests::road);
        OreGameTests.add(event, env, "bloomery_packing_refusals", BloomeryGameTests::packingRefusals);
        OreGameTests.add(event, env, "bloomery_charging_rules_and_refusals", BloomeryGameTests::chargingRefusals);
        OreGameTests.add(event, env, "bloomery_lighting_refusals_and_what_lights_it", BloomeryGameTests::lightingRefusals);
        OreGameTests.add(event, env, "bloomery_door_refusals_settling_hot_door_and_full_tongs", 600, BloomeryGameTests::doorRefusals);
        OreGameTests.add(event, env, "bloomery_broken_cold_returns_the_charge", BloomeryGameTests::brokenCold);
        OreGameTests.add(event, env, "bloomery_broken_while_burning_loses_the_smelt_and_leaves_sinter", 300, BloomeryGameTests::brokenBurning);
        OreGameTests.add(event, env, "bloomery_broken_when_burnt_out_sets_the_blooms_down_hot", 600, BloomeryGameTests::brokenBurntOut);
        OreGameTests.add(event, env, "bloomery_shaft_broken_when_burnt_out_changes_nothing", 600, BloomeryGameTests::shaftBrokenBurntOut);
        OreGameTests.add(event, env, "bloomery_explosion_cold_returns_the_charge_once", 300, BloomeryGameTests::explodedCold);
        OreGameTests.add(event, env, "bloomery_explosion_while_burning_loses_the_smelt", 300, BloomeryGameTests::explodedBurning);
        OreGameTests.add(event, env, "bloomery_explosion_when_burnt_out_keeps_every_bloom_once", 600, BloomeryGameTests::explodedBurntOut);
        OreGameTests.add(event, env, "bloomery_topping_up_turns_the_drips_on_and_off", 900, BloomeryGameTests::toppingUp);
        OreGameTests.add(event, env, "bloomery_bellows_pause_stops_the_clock", 200, BloomeryGameTests::bellowsPause);
        OreGameTests.add(event, env, "bloomery_unloaded_mid_burn_carries_on", 600, BloomeryGameTests::unloadedMidBurn);
        OreGameTests.add(event, env, "bloomery_unloaded_while_settling_is_applied_once", 600, BloomeryGameTests::unloadedSettling);
        OreGameTests.add(event, env, "bloomery_server_stopped_between_burn_out_and_result_loses_nothing", 600, BloomeryGameTests::stoppedBeforeResult);
        OreGameTests.add(event, env, "bloomery_answer_for_a_broken_and_replaced_hearth_is_dropped", 600, BloomeryGameTests::replacedHearth);
        OreGameTests.add(event, env, "bloomery_dropped_answer_is_asked_for_again", 400, BloomeryGameTests::droppedAnswer);
        OreGameTests.add(event, env, "bloomery_shaft_gone_unheard_loses_the_smelt_at_burn_out", 300, BloomeryGameTests::shaftGoneUnheard);
        OreGameTests.add(event, env, "bloomery_blocked_pit_keeps_the_slag_in_the_bloom", 600, BloomeryGameTests::blockedPit);
        OreGameTests.add(event, env, "bloomery_flooded_pit_takes_the_slag", 600, BloomeryGameTests::floodedPit);
        OreGameTests.add(event, env, "bloomery_two_blooms_are_lifted_largest_first", 600, BloomeryGameTests::twoBlooms);
        OreGameTests.add(event, env, "bloomery_closed_door_keeps_the_bloom_hot_and_a_cool_one_is_taken_by_hand", 600, BloomeryGameTests::doorHeat);
        OreGameTests.add(event, env, "bloomery_log_for_an_offline_lighter_its_limit_and_numbering", 600, BloomeryGameTests::log);
        OreGameTests.add(event, env, "bloomery_scrap_goes_back_in_and_scrap_alone_is_refused", 600, BloomeryGameTests::scrap);
        OreGameTests.add(event, env, "bloomery_raw_pyrite_gives_sulfide_slag_and_no_bloom", 600, BloomeryGameTests::sulfide);
        OreGameTests.add(event, env, "bloomery_slag_block_glows_then_goes_dark_and_drops_itself", 200, BloomeryGameTests::slagBlock);
        OreGameTests.add(event, env, "bloomery_bloom_spots_run_from_the_arch_outward", BloomeryGameTests::restOrder);
    }

    // ---- helpers ----

    static void check(GameTestHelper helper, boolean ok, String message) {
        if (!ok) throw helper.assertionException(Component.literal(message));
    }

    static long now(GameTestHelper helper) {
        return helper.getLevel().getGameTime();
    }

    static BlockState at(GameTestHelper helper, BlockPos pos) {
        return helper.getLevel().getBlockState(helper.absolutePos(pos));
    }

    /** Calls {@code then} on the first tick {@code cond} holds. The test's own time limit bounds the wait. */
    static void await(GameTestHelper helper, BooleanSupplier cond, Runnable then) {
        if (cond.getAsBoolean()) then.run();
        else helper.runAfterDelay(1, () -> await(helper, cond, then));
    }

    static Player smith(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, -0.5));
        player.setPos(at.x, at.y, at.z);
        return player;
    }

    /** Right-click on a block with this stack in the main hand. Returns what the hand holds afterwards. */
    static ItemStack use(GameTestHelper helper, Player player, BlockPos pos, ItemStack main) {
        player.setItemInHand(InteractionHand.MAIN_HAND, main);
        Handling.lastSaid(player);
        SAID.remove(player);
        helper.useBlock(pos, player);
        return player.getMainHandItem();
    }

    /** What the last click said to this player; reading it does not forget it. */
    static String said(Player player) {
        String fresh = Handling.lastSaid(player);
        if (!fresh.isEmpty()) SAID.put(player, fresh);
        return SAID.getOrDefault(player, "");
    }

    private static final java.util.Map<Player, String> SAID = new java.util.WeakHashMap<>();

    /** A creative mock player: the mock's game mode alone does not give it a creative player's abilities. */
    static Player creative(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        player.getAbilities().instabuild = true;
        return player;
    }

    static ItemStack ore(String type, int roasts, int count) {
        return OrePieces.stack(ResourceKey.create(OreType.REGISTRY, Wrought.id(type)), roasts, count);
    }

    /** A stone floor round the pit, so pieces can be set down and blocks stand on something. */
    static void floor(GameTestHelper helper) {
        for (int x = 0; x < 3; x++)
            for (int z = 0; z < 3; z++) if (x != PIT.getX() || z != PIT.getZ()) helper.setBlock(x, 0, z, Blocks.STONE);
    }

    /** Builds the furnace: packed or not, with or without its shaft and bellows. The bellows is not blowing. */
    static HearthBlockEntity furnace(GameTestHelper helper, boolean packed, boolean shaft, boolean bellows) {
        floor(helper);
        if (packed) helper.setBlock(PIT, BloomeryContent.PACKING.get());
        helper.setBlock(HEARTH, BloomeryContent.HEARTH.get().defaultBlockState().setValue(HearthBlock.FACING, Direction.NORTH).setValue(HearthBlock.PACKED, packed));
        if (shaft) helper.setBlock(SHAFT, BloomeryContent.SHAFT.get());
        if (bellows) helper.setBlock(BELLOWS, SmithContent.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, Direction.EAST));
        return helper.getBlockEntity(HEARTH, HearthBlockEntity.class);
    }

    static HearthBlockEntity furnace(GameTestHelper helper) {
        return furnace(helper, true, true, true);
    }

    static void blow(GameTestHelper helper, boolean on) {
        helper.setBlock(POWER, on ? Blocks.REDSTONE_BLOCK : Blocks.AIR);
    }

    /** Charges the shaft one click at a time, as a player does. */
    static void charge(GameTestHelper helper, Player player, ItemStack stack, int clicks) {
        ItemStack hand = stack.copy();
        for (int i = 0; i < clicks; i++) {
            int before = hand.getCount();
            hand = use(helper, player, SHAFT, hand);
            check(helper, hand.getCount() == before - 1, "a click on the shaft should put one " + stack.getItem() + " in, said \"" + said(player) + "\"");
        }
    }

    /** Charges ore and charcoal, lights the furnace with a torch and starts the bellows. */
    static void lightWith(GameTestHelper helper, HearthBlockEntity hearth, Player player, ItemStack oreStack, int ore, int charcoal) {
        charge(helper, player, oreStack.copyWithCount(Math.max(ore, 1)), ore);
        charge(helper, player, new ItemStack(Items.CHARCOAL, charcoal), charcoal);
        use(helper, player, HEARTH, new ItemStack(Items.TORCH));
        check(helper, hearth.state() == HearthBlockEntity.State.BURNING, "the furnace should light, said \"" + said(player) + "\"");
        blow(helper, true);
    }

    /** Runs the burn to its end and waits for the result to be applied. */
    static void burnOut(GameTestHelper helper, HearthBlockEntity hearth, Runnable then) {
        await(helper, hearth::blowing, () -> {
            hearth.skip(hearth.burnLength());
            await(helper, () -> hearth.state() == HearthBlockEntity.State.BURNT_OUT && !hearth.settling(), then);
        });
    }

    /** The live hearth, which a reload replaces. */
    static HearthBlockEntity hearth(GameTestHelper helper) {
        return helper.getBlockEntity(HEARTH, HearthBlockEntity.class);
    }

    /** Saves the hearth and loads it again in place, as a chunk unload and reload or a server restart does. */
    static HearthBlockEntity reload(GameTestHelper helper, HearthBlockEntity be) {
        ServerLevel level = helper.getLevel();
        CompoundTag saved = be.saveWithFullMetadata(level.registryAccess());
        BlockEntity loaded = BlockEntity.loadStatic(be.getBlockPos(), be.getBlockState(), saved, level.registryAccess());
        check(helper, loaded instanceof HearthBlockEntity, "the hearth should load again");
        level.setBlockEntity(loaded);
        return (HearthBlockEntity) loaded;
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
        return p == null ? 0 : p.g.metal();
    }

    /** Units of forged or bloomed metal in and around the test area: in the hearth, in holders, and lying as items. */
    static int metal(GameTestHelper helper) {
        int n = 0;
        AABB box = helper.getBounds().inflate(4);
        for (BlockPos pos : BlockPos.betweenClosed((int) box.minX, (int) box.minY, (int) box.minZ, (int) box.maxX, (int) box.maxY, (int) box.maxZ)) {
            BlockEntity be = helper.getLevel().getBlockEntity(pos);
            if (be instanceof HearthBlockEntity h) for (ItemStack b : h.blooms()) n += metalIn(b);
            else if (be instanceof PieceBlockEntity p) n += metalIn(p.piece());
        }
        for (ItemEntity e : items(helper)) n += metalIn(e.getItem());
        return n;
    }

    /** Pieces of ore lying as items in and around the test area. */
    static int oreItems(GameTestHelper helper) {
        return items(helper).stream().filter(e -> OrePieces.isPiece(e.getItem())).mapToInt(e -> e.getItem().getCount()).sum();
    }

    static Outcome expected(HearthBlockEntity hearth, boolean pitBlocked) {
        Numbers k = OrePieces.numbers();
        return Outcome.of(SmeltWorker.solveNow(hearth.snapshot(), k), k, pitBlocked);
    }

    // ---- the road ----

    /**
     * From three raw ore to a bloom on the anvil, by clicks alone and with nothing made of vanilla iron: every recipe of
     * the road is there and takes no iron, the pit is packed with sticks, the shaft is charged, a torch lights it, the
     * bloom comes out in green-wood tongs and takes the pick pattern. From the bloom to the pick is the smith walkthrough.
     */
    static void road(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var recipes = level.getServer().getRecipeManager();
        List<Item> iron = List.of(Items.IRON_INGOT, Items.IRON_NUGGET, Items.IRON_BLOCK, Items.FLINT_AND_STEEL, Items.BUCKET, Items.SHEARS);
        for (String name : List.of("bloomery_hearth", "bloomery_shaft", "bellows", "tongs", "forge", "stone_anvil", "stone_hammer", "punch", "pick_head_pattern", "smiths_notes")) {
            var recipe = recipes.byKey(ResourceKey.create(Registries.RECIPE, Wrought.id(name)));
            check(helper, recipe.isPresent(), "there should be a recipe for " + name);
            for (var ingredient : recipe.get().value().placementInfo().ingredients())
                check(helper, ingredient.items().noneMatch(i -> iron.contains(i.value())), "the recipe for " + name + " should need no vanilla iron");
            check(helper, level.getServer().getAdvancements().get(Wrought.id("recipes/" + name)) != null, "the recipe for " + name + " should have its unlock");
        }

        HearthBlockEntity hearth = furnace(helper, false, true, true);
        helper.setBlock(new BlockPos(2, 1, 1), SmithContent.STONE_ANVIL.get());
        PieceBlockEntity anvil = helper.getBlockEntity(new BlockPos(2, 1, 1), PieceBlockEntity.class);
        Player player = smith(helper);
        Numbers k = OrePieces.numbers();

        // Packing: four sticks, and a packing block under the hearth.
        ItemStack sticks = use(helper, player, HEARTH, new ItemStack(Items.STICK, 16));
        check(helper, sticks.getCount() == 16 - k.packingSticks && at(helper, PIT).is(BloomeryContent.PACKING.get()), "four sticks should pack the pit, said \"" + said(player) + "\"");
        check(helper, at(helper, HEARTH).getValue(HearthBlock.PACKED), "the hearth should know its pit is packed");
        use(helper, player, HEARTH, ItemStack.EMPTY);
        check(helper, said(player).equals("Empty. Charge the shaft with charcoal and ore."), "a packed, empty furnace should say so");

        // Charging: the plains' ore, three pieces and six charcoal, one click each.
        charge(helper, player, ore("limonite", 0, 3), 3);
        charge(helper, player, new ItemStack(Items.CHARCOAL, 6), 6);
        check(helper, said(player).equals("Charge: 3 ore, 6 charcoal."), "the furnace should count the charge, said something else");
        check(helper, hearth.charge().size() == 9 && hearth.flame() == Outcome.Flame.REDUCING, "nine measures at two charcoal per ore: a reducing fire");
        Outcome want = expected(hearth, false);

        // Lighting with a torch closes the door.
        ItemStack torches = use(helper, player, HEARTH, new ItemStack(Items.TORCH, 8));
        check(helper, hearth.state() == HearthBlockEntity.State.BURNING && torches.getCount() == 7, "a torch should light the furnace and be used up, said \"" + said(player) + "\"");
        check(helper, !at(helper, HEARTH).getValue(HearthBlock.OPEN) && at(helper, HEARTH).getValue(HearthBlock.LIT) && at(helper, SHAFT).getValue(ShaftBlock.LIT),
                "lighting should close the door and light hearth and shaft");
        check(helper, ShaftBlock.light(at(helper, SHAFT)) == 13 && at(helper, SHAFT).getLightEmission(level, helper.absolutePos(SHAFT)) == 13, "a burning shaft should give light level 13");
        check(helper, hearth.burnLength() == 20 * (k.heatSeconds + 9 * k.measureSeconds), "nine measures should burn for 60 s and 10 s each, got " + hearth.burnLength() + " ticks");
        use(helper, player, HEARTH, ItemStack.EMPTY);
        check(helper, said(player).equals("The fire is sinking. Flip the lever on the bellows."), "a lit furnace with no blast should say so");
        blow(helper, true);
        burnOut(helper, hearth, () -> {
            check(helper, !at(helper, HEARTH).getValue(HearthBlock.LIT) && !at(helper, SHAFT).getValue(ShaftBlock.LIT), "a burnt-out furnace is not lit");
            BlockState slag = at(helper, PIT);
            check(helper, slag.is(BloomeryContent.SLAG.get()) && slag.getValue(SlagBlock.GLOW), "glowing slag should fill the pit, found " + slag);
            check(helper, slag.getValue(SlagBlock.KIND).ordinal() == want.slag().ordinal() && slag.getValue(SlagBlock.BEADS) == want.beads() && slag.getValue(SlagBlock.LUMPS) == want.lumps(),
                    "the slag block should be the smelt's: " + want.slag() + ", found " + slag);
            int count = want.blooms().size();
            check(helper, count >= 1 && hearth.blooms().size() == count, "three limonite at two charcoal per ore should give " + count + " blooms, got " + hearth.blooms().size());
            use(helper, player, HEARTH, ItemStack.EMPTY);
            check(helper, said(player).equals("The door is too hot. Use tongs."), "a bare hand on the hot door should be refused");
            ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
            use(helper, player, HEARTH, tongs);
            check(helper, hearth.state() == HearthBlockEntity.State.OPEN && at(helper, HEARTH).getValue(HearthBlock.OPEN), "tongs should open the door, said \"" + said(player) + "\"");
            use(helper, player, HEARTH, ItemStack.EMPTY);
            check(helper, said(player).equals("Too hot to touch. Use tongs."), "a bare hand should not lift a hot bloom");
            use(helper, player, SHAFT, ItemStack.EMPTY);
            check(helper, said(player).equals(count == 1 ? "1 bloom in the hearth. Lift it with tongs." : count + " blooms in the hearth. Lift them with tongs."), "the open furnace should count its blooms, said \"" + said(player) + "\"");
            use(helper, player, HEARTH, tongs);
            ItemStack bloom = TongsItem.held(tongs);
            check(helper, Pieces.isWorkpiece(bloom) && Pieces.view(bloom).isBloom(), "the tongs should lift the bloom out, got " + bloom);
            // The largest comes first; a second pair of tongs lifts whatever is left, and then the furnace is cold.
            ItemStack spare = new ItemStack(SmithContent.TONGS.get());
            for (int i = 1; i < count; i++) {
                check(helper, hearth.state() == HearthBlockEntity.State.OPEN, "the furnace stays open while a bloom is in it");
                use(helper, player, HEARTH, spare);
                check(helper, metalIn(spare) > 0 && metalIn(spare) <= metalIn(tongs), "the smaller bloom comes out after the larger");
                TongsItem.setHeld(spare, ItemStack.EMPTY);
            }
            check(helper, hearth.state() == HearthBlockEntity.State.COLD && hearth.blooms().isEmpty(), "with the last bloom out the furnace is cold");
            check(helper, Pieces.state(bloom, now(helper)) == HeatState.YELLOW, "a bloom fresh from the furnace is yellow, it is " + Pieces.state(bloom, now(helper)));
            Piece piece = Pieces.view(bloom);
            Outcome.Bloom b = want.blooms().getFirst();
            check(helper, piece.g.metal() == b.metal() && piece.g.slagTotal() == b.slag(), "the bloom should hold " + b.metal() + " metal and " + b.slag() + " slag, holds " + piece.g.metal() + " and " + piece.g.slagTotal());
            check(helper, piece.g.metal() >= Pattern.PICK_HEAD.minMetal(), "three ore should give the metal for a pick, gave " + piece.g.metal());
            MetalRecord metal = Pieces.metal(bloom);
            check(helper, metal.kind() == want.kind() && metal.traits().equals(want.traits()) && metal.source().equals("wrought:limonite") && metal.smelt() == 1,
                    "the bloom should carry its metal record: " + metal);
            // The log: one entry, under the lighter's name.
            List<LogEntry> log = SmeltLog.get(level.getServer()).entries(player.getUUID());
            check(helper, log.size() == 1 && log.getFirst().number() == 1, "the smelt should be written once in the lighter's log");
            check(helper, LogEntry.fromJson(log.getFirst().toJson()).equals(log.getFirst()), "an entry should read back from its saved form as it was written");
            List<String> lines = LogText.lines(log.getFirst()).stream().map(Component::getString).toList();
            check(helper, lines.get(0).equals("Smelt 1") && lines.get(1).equals("3 limonite, 6 charcoal") && lines.get(2).equals("Fire: 2.0 charcoal per ore, lazy and blue"),
                    "the entry should give the charge and the fire: " + lines);
            check(helper, lines.get(3).startsWith("Iron: " + want.ironIn() + " in. " + want.ironOut() + " in the bloom"), "the entry should say where the iron went: " + lines.get(3));
            check(helper, lines.get(4).startsWith("Metal: ") && lines.get(5).startsWith("Slag: " + want.slag().key()), "the entry should name the metal and the slag: " + lines);
            // On the anvil it is the workpiece the smithy knows.
            use(helper, player, new BlockPos(2, 1, 1), tongs);
            check(helper, anvil.hasPiece() && TongsItem.held(tongs).isEmpty(), "the tongs should set the bloom on the anvil, said \"" + said(player) + "\"");
            use(helper, player, new BlockPos(2, 1, 1), new ItemStack(SmithContent.PICK_HEAD_PATTERN.get()));
            check(helper, Pieces.view(anvil.piece()).pattern == Pattern.PICK_HEAD, "the bloom should take the pick pattern");
            // The furnace will not take packing until the slag is dug out.
            use(helper, player, HEARTH, new ItemStack(Items.WHEAT, 8));
            check(helper, said(player).equals("The pit is full of slag. Dig it out first."), "packing over slag should be refused");
            helper.succeed();
        });
    }

    // ---- refusals ----

    static void packingRefusals(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper, false, true, true);
        Player player = smith(helper);
        ItemStack few = use(helper, player, HEARTH, new ItemStack(Items.STICK, 3));
        check(helper, few.getCount() == 3 && at(helper, PIT).isAir() && said(player).equals("Packing the pit takes 4 sticks or 2 wheat."), "three sticks should not pack the pit");
        helper.setBlock(PIT, Blocks.STONE);
        use(helper, player, HEARTH, new ItemStack(Items.STICK, 8));
        check(helper, said(player).equals("Dig a pit under the hearth first."), "a hearth on solid ground should ask for a pit");
        helper.setBlock(PIT, Blocks.WATER);
        use(helper, player, HEARTH, new ItemStack(Items.STICK, 8));
        check(helper, said(player).equals("The pit is flooded. Drain it first."), "a flooded pit should be refused");
        helper.setBlock(PIT, SlagBlock.state(Outcome.SlagKind.STONY, false, false, false));
        use(helper, player, HEARTH, new ItemStack(Items.STICK, 8));
        check(helper, said(player).equals("The pit is full of slag. Dig it out first."), "a pit full of slag should be refused");
        helper.setBlock(PIT, Blocks.AIR);
        ItemStack wheat = use(helper, player, HEARTH, new ItemStack(Items.WHEAT, 8));
        check(helper, wheat.getCount() == 6 && at(helper, PIT).is(BloomeryContent.PACKING.get()), "two wheat should pack the pit");
        ItemStack again = use(helper, player, HEARTH, new ItemStack(Items.STICK, 8));
        check(helper, again.getCount() == 8 && said(player).equals("The pit is packed."), "a packed pit takes no more");
        check(helper, hearth.packed(), "the hearth should follow the block under it");
        // The packing drops nothing, and the hearth follows it going.
        helper.getLevel().destroyBlock(helper.absolutePos(PIT), true);
        check(helper, !hearth.packed() && items(helper).isEmpty(), "broken packing drops nothing and leaves the pit unpacked");
        // Creative: nothing is used up.
        Player creative = creative(helper);
        ItemStack kept = use(helper, creative, HEARTH, new ItemStack(Items.STICK, 1));
        check(helper, kept.getCount() == 1 && at(helper, PIT).is(BloomeryContent.PACKING.get()), "in creative, packing uses nothing up");
        helper.succeed();
    }

    static void chargingRefusals(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        Numbers k = OrePieces.numbers();
        ItemStack coal = use(helper, player, SHAFT, new ItemStack(Items.COAL, 4));
        check(helper, coal.getCount() == 4 && said(player).equals("Coal fouls the iron with sulfur. Use charcoal."), "coal should be refused");
        use(helper, player, SHAFT, new ItemStack(Items.RAW_COPPER, 4));
        check(helper, said(player).equals("Copper and gold melt. They want a crucible."), "raw copper should be refused");
        use(helper, player, SHAFT, new ItemStack(Items.RAW_GOLD, 4));
        check(helper, said(player).equals("Copper and gold melt. They want a crucible."), "raw gold should be refused");
        check(helper, hearth.charge().isEmpty(), "nothing refused goes in");
        // No shaft, no charging: the click passes the hearth by.
        // Sneaking puts in four, or as many as fit.
        player.setShiftKeyDown(true);
        var event = new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, helper.absolutePos(SHAFT),
                new BlockHitResult(Vec3.atCenterOf(helper.absolutePos(SHAFT)), Direction.UP, helper.absolutePos(SHAFT), false));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CHARCOAL, 16));
        ShaftBlock.onRightClick(event);
        check(helper, event.getUseBlock() == TriState.TRUE, "a sneaking click with charcoal should still reach the shaft");
        ItemStack charcoal = use(helper, player, SHAFT, new ItemStack(Items.CHARCOAL, 16));
        check(helper, charcoal.getCount() == 12 && hearth.charge().size() == 4, "sneaking should put in four");
        charcoal = use(helper, player, SHAFT, charcoal);
        ItemStack ores = use(helper, player, SHAFT, ore("clean_hematite", 0, 8));
        check(helper, hearth.charge().size() == 12 && ores.getCount() == 4, "sneaking should fill the shaft to twelve");
        ores = use(helper, player, SHAFT, ores);
        check(helper, ores.getCount() == 4 && said(player).equals("The shaft is full."), "a thirteenth measure should be refused");
        player.setShiftKeyDown(false);
        check(helper, hearth.room(0) == 0 && k.shaftRoom == 12, "a full shaft has no room");
        // A bare hand takes the last piece back while the furnace is cold.
        ItemStack back = use(helper, player, SHAFT, ItemStack.EMPTY);
        check(helper, OrePieces.isPiece(back) && back.getCount() == 1 && hearth.charge().size() == 11, "a bare hand should take the last piece back, got " + back);
        use(helper, player, SHAFT, back);
        // Lit: nothing comes back out, and the smelt takes 24 measures at most.
        use(helper, player, HEARTH, new ItemStack(Items.TORCH));
        check(helper, hearth.state() == HearthBlockEntity.State.BURNING, "the furnace should light, said \"" + said(player) + "\"");
        back = use(helper, player, SHAFT, ItemStack.EMPTY);
        check(helper, back.isEmpty() && hearth.charge().size() == 12, "once lit, nothing comes back out");
        hearth.skip(hearth.burnLength());
        check(helper, hearth.inShaft(hearth.clock(now(helper))) == 1, "at the end of the burn one step should stand, stand " + hearth.inShaft(hearth.clock(now(helper))));
        charge(helper, player, new ItemStack(Items.CHARCOAL, 11), 11);
        check(helper, said(player).startsWith("The fire is sinking"), "the bellows are off, so the furnace should say the fire is sinking");
        ItemStack more = use(helper, player, SHAFT, new ItemStack(Items.CHARCOAL, 4));
        check(helper, more.getCount() == 4 && said(player).equals("The shaft is full."), "the shaft holds twelve at a time");
        hearth.skip(hearth.burnLength());
        more = use(helper, player, SHAFT, more);
        check(helper, more.getCount() == 3 && hearth.charge().size() == k.smeltLimit, "the twenty-fourth measure should go in");
        more = use(helper, player, SHAFT, more);
        check(helper, more.getCount() == 3 && said(player).equals("This smelt can take no more."), "a twenty-fifth measure should be refused");
        // Anything that is not a charge is not the shaft's business.
        use(helper, player, SHAFT, new ItemStack(Items.DIRT, 4));
        check(helper, said(player).isEmpty() && hearth.charge().size() == k.smeltLimit, "dirt is not a charge");
        helper.succeed();
    }

    static void lightingRefusals(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper, false, false, false);
        Player player = smith(helper);
        ItemStack torch = use(helper, player, HEARTH, new ItemStack(Items.TORCH, 4));
        check(helper, torch.getCount() == 4 && said(player).equals("Set the shaft on the hearth first."), "no shaft: said \"" + said(player) + "\"");
        helper.setBlock(SHAFT, BloomeryContent.SHAFT.get());
        use(helper, player, HEARTH, torch);
        check(helper, said(player).equals("Pack the pit first: click the hearth with sticks or wheat."), "no packing");
        use(helper, player, HEARTH, new ItemStack(Items.STICK, 4));
        use(helper, player, HEARTH, torch);
        check(helper, said(player).equals("It needs a bellows at its side, nozzle to the hearth."), "no bellows");
        // A bellows on the arch side does not count, nor one that faces away.
        helper.setBlock(HEARTH.north(), SmithContent.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, Direction.SOUTH));
        use(helper, player, HEARTH, torch);
        check(helper, said(player).equals("It needs a bellows at its side, nozzle to the hearth."), "a bellows at the arch does not blow the hearth");
        helper.setBlock(HEARTH.north(), Blocks.AIR);
        helper.setBlock(BELLOWS, SmithContent.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, Direction.WEST));
        use(helper, player, HEARTH, torch);
        check(helper, said(player).equals("It needs a bellows at its side, nozzle to the hearth."), "a bellows facing away does not blow the hearth");
        helper.setBlock(BELLOWS, SmithContent.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, Direction.EAST));
        use(helper, player, HEARTH, torch);
        check(helper, said(player).equals("Nothing to smelt: it needs charcoal and ore."), "nothing in it");
        charge(helper, player, new ItemStack(Items.CHARCOAL, 2), 2);
        use(helper, player, HEARTH, torch);
        check(helper, said(player).equals("Nothing to smelt: it needs charcoal and ore."), "charcoal alone");
        charge(helper, player, Pieces.newBloom(), 1);
        use(helper, player, HEARTH, torch);
        check(helper, said(player).equals("Scrap alone will not smelt. It needs ore beside it."), "scrap alone");
        use(helper, player, SHAFT, ItemStack.EMPTY);
        use(helper, player, SHAFT, ItemStack.EMPTY);
        use(helper, player, SHAFT, ItemStack.EMPTY);
        check(helper, hearth.charge().isEmpty(), "three bare hands should empty it");
        charge(helper, player, ore("clean_hematite", 0, 1), 1);
        use(helper, player, HEARTH, torch);
        check(helper, said(player).equals("Nothing to smelt: it needs charcoal and ore."), "ore alone");
        check(helper, hearth.state() == HearthBlockEntity.State.COLD && torch.getCount() == 4, "no torch is used while it will not light");
        charge(helper, player, new ItemStack(Items.CHARCOAL, 2), 2);
        // A soul torch, a fire charge and flint and steel light it too; the bellows need not be running.
        for (ItemStack fire : List.of(new ItemStack(Items.SOUL_TORCH), new ItemStack(Items.FIRE_CHARGE), new ItemStack(Items.FLINT_AND_STEEL))) {
            HearthBlockEntity fresh = hearth(helper);
            ItemStack left = use(helper, player, HEARTH, fire);
            check(helper, fresh.state() == HearthBlockEntity.State.BURNING && !fresh.blowing(), fire.getItem() + " should light the furnace, said \"" + said(player) + "\"");
            check(helper, fire.is(Items.FLINT_AND_STEEL) ? left.getDamageValue() == 1 : left.isEmpty(), fire.getItem() + " should be used");
            // Break and rebuild for the next one: the smelt is lost and leaves its sinter.
            helper.getLevel().destroyBlock(helper.absolutePos(HEARTH), false);
            check(helper, at(helper, PIT).is(BloomeryContent.SLAG.get()) && at(helper, PIT).getValue(SlagBlock.KIND) == SlagBlock.Kind.SINTER, "a furnace broken while burning leaves a sinter");
            helper.setBlock(PIT, BloomeryContent.PACKING.get());
            helper.setBlock(HEARTH, BloomeryContent.HEARTH.get().defaultBlockState().setValue(HearthBlock.FACING, Direction.NORTH).setValue(HearthBlock.PACKED, true));
            charge(helper, player, ore("clean_hematite", 0, 1), 1);
            charge(helper, player, new ItemStack(Items.CHARCOAL, 2), 2);
        }
        // A torch on the shaft lights the furnace under it, and is used up the same.
        ItemStack onShaft = use(helper, player, SHAFT, new ItemStack(Items.TORCH, 2));
        check(helper, hearth(helper).state() == HearthBlockEntity.State.BURNING && onShaft.getCount() == 1, "a torch on the shaft should light the furnace, said \"" + said(player) + "\"");
        helper.getLevel().destroyBlock(helper.absolutePos(HEARTH), false);
        helper.setBlock(PIT, BloomeryContent.PACKING.get());
        helper.setBlock(HEARTH, BloomeryContent.HEARTH.get().defaultBlockState().setValue(HearthBlock.FACING, Direction.NORTH).setValue(HearthBlock.PACKED, true));
        charge(helper, player, ore("clean_hematite", 0, 1), 1);
        charge(helper, player, new ItemStack(Items.CHARCOAL, 2), 2);
        // Creative: the torch is not used up.
        Player creative = creative(helper);
        ItemStack kept = use(helper, creative, HEARTH, new ItemStack(Items.TORCH, 1));
        check(helper, hearth(helper).state() == HearthBlockEntity.State.BURNING && kept.getCount() == 1, "in creative, lighting uses nothing up");
        helper.succeed();
    }

    static void doorRefusals(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        BlockPos abs = helper.absolutePos(HEARTH);
        SmeltWorker.hold(abs, true);
        lightWith(helper, hearth, player, ore("clean_hematite", 0, 1), 3, 6);
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        use(helper, player, HEARTH, tongs);
        check(helper, hearth.state() == HearthBlockEntity.State.BURNING && said(player).startsWith("Burning: 3 ore, 6 charcoal. Room for 3 more."), "tongs do not open a burning furnace: \"" + said(player) + "\"");
        await(helper, hearth::blowing, () -> {
            hearth.skip(hearth.burnLength());
            await(helper, () -> hearth.state() == HearthBlockEntity.State.BURNT_OUT, () -> {
                // The answer is held back: the furnace is settling.
                check(helper, hearth.settling(), "with no answer yet the furnace should be settling");
                check(helper, !at(helper, HEARTH).getValue(HearthBlock.LIT) && !at(helper, PIT).is(BloomeryContent.SLAG.get()), "it looks burnt out, and nothing is applied yet");
                use(helper, player, HEARTH, tongs);
                check(helper, said(player).equals("The furnace is still settling.") && hearth.state() == HearthBlockEntity.State.BURNT_OUT, "tongs on a settling furnace: \"" + said(player) + "\"");
                use(helper, player, SHAFT, new ItemStack(Items.CHARCOAL, 4));
                check(helper, said(player).equals("Burnt out. Open the door with tongs.") && player.getMainHandItem().getCount() == 4, "a burnt-out furnace takes no charge");
                SmeltWorker.hold(abs, false);
                await(helper, () -> !hearth.settling(), () -> {
                    use(helper, player, HEARTH, ItemStack.EMPTY);
                    check(helper, said(player).equals("The door is too hot. Use tongs."), "a bare hand on the hot door");
                    ItemStack loaded = new ItemStack(SmithContent.TONGS.get());
                    TongsItem.setHeld(loaded, Pieces.newBloom());
                    use(helper, player, HEARTH, loaded);
                    check(helper, hearth.state() == HearthBlockEntity.State.OPEN, "tongs open the door even when they hold a piece");
                    use(helper, player, HEARTH, loaded);
                    check(helper, said(player).equals("The tongs already hold a piece.") && hearth.blooms().size() == 2, "full tongs lift nothing: \"" + said(player) + "\"");
                    use(helper, player, HEARTH, ItemStack.EMPTY);
                    check(helper, said(player).equals("Too hot to touch. Use tongs."), "a bare hand on a hot bloom");
                    helper.succeed();
                });
            });
        });
    }

    // ---- breaking ----

    static void brokenCold(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        charge(helper, player, ore("bog_iron", 0, 3), 3);
        charge(helper, player, new ItemStack(Items.CHARCOAL, 6), 6);
        // The shaft first: it drops, and every piece comes back.
        helper.getLevel().destroyBlock(helper.absolutePos(SHAFT), true);
        check(helper, hearth.charge().isEmpty() && oreItems(helper) == 3 && itemsOf(helper, Items.CHARCOAL) == 6 && itemsOf(helper, BloomeryContent.SHAFT_ITEM.get()) == 1,
                "breaking the shaft of a cold furnace should return the charge and the shaft: " + oreItems(helper) + " ore, " + itemsOf(helper, Items.CHARCOAL) + " charcoal");
        items(helper).forEach(ItemEntity::discard);
        helper.setBlock(SHAFT, BloomeryContent.SHAFT.get());
        charge(helper, player, ore("bog_iron", 1, 2), 2);
        charge(helper, player, new ItemStack(Items.CHARCOAL, 4), 4);
        charge(helper, player, Pieces.newBloom(), 1);
        helper.getLevel().destroyBlock(helper.absolutePos(HEARTH), true);
        check(helper, oreItems(helper) == 2 && itemsOf(helper, Items.CHARCOAL) == 4 && metal(helper) == 98 && itemsOf(helper, BloomeryContent.HEARTH_ITEM.get()) == 1,
                "breaking a cold hearth should return the charge and the hearth: " + oreItems(helper) + " ore, " + metal(helper) + " metal");
        check(helper, items(helper).stream().filter(e -> OrePieces.isPiece(e.getItem())).allMatch(e -> OrePieces.roasts(e.getItem()) == 1), "the ore comes back as it went in");
        check(helper, at(helper, PIT).is(BloomeryContent.PACKING.get()) && at(helper, SHAFT).is(BloomeryContent.SHAFT.get()), "the packing and the shaft stay");
        helper.succeed();
    }

    static void brokenBurning(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        lightWith(helper, hearth, player, ore("bog_iron", 0, 1), 3, 6);
        // The shaft goes: the smelt is lost, the hearth is cold and open, and the pit holds a sinter.
        helper.getLevel().destroyBlock(helper.absolutePos(SHAFT), true);
        check(helper, hearth.state() == HearthBlockEntity.State.COLD && hearth.charge().isEmpty(), "breaking the shaft of a burning furnace should lose the smelt");
        check(helper, at(helper, PIT).is(BloomeryContent.SLAG.get()) && at(helper, PIT).getValue(SlagBlock.KIND) == SlagBlock.Kind.SINTER, "a sinter should be left in the pit");
        check(helper, oreItems(helper) == 0 && itemsOf(helper, Items.CHARCOAL) == 0 && metal(helper) == 0, "the charge is gone");
        check(helper, itemsOf(helper, BloomeryContent.SHAFT_ITEM.get()) == 1 && at(helper, HEARTH).getValue(HearthBlock.OPEN) && !at(helper, HEARTH).getValue(HearthBlock.LIT), "the shaft drops and the hearth stands cold");
        List<LogEntry> log = SmeltLog.get(helper.getLevel().getServer()).entries(player.getUUID());
        check(helper, log.size() == 1 && log.getFirst().why().equals(List.of(LogEntry.BROKEN)) && log.getFirst().kind().isEmpty(), "the lost smelt is written as broken");
        check(helper, LogText.lines(log.getFirst()).getLast().getString().equals("The furnace was broken. The smelt is lost."), "and says so alone");
        // Players within 16 blocks are told; one 20 blocks away is not.
        Player near = smith(helper), far = smith(helper);
        Vec3 by = helper.absoluteVec(new Vec3(1.5, 1.5, 1.5));
        near.setPos(by.x + 15.5, by.y, by.z);
        far.setPos(by.x + 20, by.y, by.z);
        HearthBlockEntity.tellBroken(List.of(near, far), helper.absolutePos(HEARTH));
        check(helper, Handling.lastSaid(near).equals("The furnace was broken. The smelt is lost.") && Handling.lastSaid(far).isEmpty(), "a player within 16 blocks is told the smelt is lost, and one 20 blocks away is not");
        // The hearth goes, with a stone put in the pit: no sinter then, and still nothing comes back.
        items(helper).forEach(ItemEntity::discard);
        helper.setBlock(PIT, BloomeryContent.PACKING.get());
        helper.setBlock(SHAFT, BloomeryContent.SHAFT.get());
        HearthBlockEntity again = hearth(helper);
        lightWith(helper, again, player, ore("bog_iron", 0, 1), 3, 6);
        helper.setBlock(PIT, Blocks.STONE);
        helper.getLevel().destroyBlock(helper.absolutePos(HEARTH), true);
        check(helper, at(helper, PIT).is(Blocks.STONE) && oreItems(helper) == 0 && metal(helper) == 0 && itemsOf(helper, BloomeryContent.HEARTH_ITEM.get()) == 1,
                "breaking a burning hearth drops the hearth and nothing of the charge, and leaves a blocked pit alone");
        check(helper, !at(helper, SHAFT).getValue(ShaftBlock.LIT), "the shaft left standing goes dark");
        check(helper, SmeltLog.get(helper.getLevel().getServer()).entries(player.getUUID()).size() == 2, "each lost smelt is written");
        helper.succeed();
    }

    static void brokenBurntOut(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        // Three clean hematite give two blooms.
        lightWith(helper, hearth, player, ore("clean_hematite", 0, 1), 3, 6);
        burnOut(helper, hearth, () -> {
            check(helper, hearth.blooms().size() == 2, "two blooms to start with, got " + hearth.blooms().size());
            int before = metal(helper);
            double temp = hearth.insideTemp(now(helper));
            helper.getLevel().destroyBlock(helper.absolutePos(HEARTH), true);
            check(helper, metal(helper) == before, "no metal is made or lost: " + metal(helper) + " for " + before);
            // The first goes in front of the arch, the next one step clockwise from there.
            PieceBlockEntity first = helper.getLevel().getBlockEntity(helper.absolutePos(HEARTH.north())) instanceof PieceBlockEntity p ? p : null;
            check(helper, first != null && first.hasPiece() && Pieces.view(first.piece()).g.metal() == 98, "the largest bloom should rest in front of the arch");
            PieceBlockEntity second = helper.getLevel().getBlockEntity(helper.absolutePos(HEARTH.north().east())) instanceof PieceBlockEntity p ? p : null;
            check(helper, second != null && second.hasPiece() && Pieces.view(second.piece()).g.metal() == before - 98, "the second bloom should rest one step clockwise of the first");
            check(helper, Math.abs(first.pieceTemp(now(helper)) - temp) < 1 && Math.abs(second.pieceTemp(now(helper)) - temp) < 1, "the blooms keep their heat");
            check(helper, itemsOf(helper, BloomeryContent.HEARTH_ITEM.get()) == 1 && at(helper, SHAFT).is(BloomeryContent.SHAFT.get()), "the hearth drops and the shaft stays");
            helper.succeed();
        });
    }

    static void shaftBrokenBurntOut(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        lightWith(helper, hearth, player, ore("clean_hematite", 0, 1), 3, 6);
        burnOut(helper, hearth, () -> {
            int before = metal(helper);
            helper.getLevel().destroyBlock(helper.absolutePos(SHAFT), true);
            check(helper, hearth.state() == HearthBlockEntity.State.BURNT_OUT && hearth.blooms().size() == 2 && metal(helper) == before, "breaking the shaft of a burnt-out furnace changes nothing else");
            use(helper, player, HEARTH, new ItemStack(SmithContent.TONGS.get()));
            check(helper, hearth.state() == HearthBlockEntity.State.OPEN, "the door still opens");
            helper.getLevel().destroyBlock(helper.absolutePos(SHAFT), true);
            // An open hearth with no free top near it: the blooms drop as items at their heat.
            List<BlockPos> spots = HearthBlockEntity.restSpots(helper.absolutePos(HEARTH), Direction.NORTH);
            ServerLevel level = helper.getLevel();
            List<BlockPos> filled = new ArrayList<>();
            for (BlockPos spot : spots) if (level.getBlockState(spot).isAir()) {
                level.setBlock(spot, Blocks.GLASS.defaultBlockState(), 3);
                filled.add(spot);
            }
            level.destroyBlock(helper.absolutePos(HEARTH), true);
            for (BlockPos spot : filled) level.setBlock(spot, Blocks.AIR.defaultBlockState(), 3);
            long lying = items(helper).stream().filter(e -> Pieces.isWorkpiece(e.getItem())).count();
            check(helper, metal(helper) == before, "no metal is made or lost when the blooms drop: " + metal(helper) + " for " + before);
            check(helper, lying == 2, "with no free top near it both blooms drop as items, dropped " + lying);
            check(helper, items(helper).stream().filter(e -> Pieces.isWorkpiece(e.getItem())).allMatch(e -> Pieces.temp(e.getItem(), now(helper)) > 1000), "a dropped bloom keeps its heat");
            helper.succeed();
        });
    }

    static void explode(GameTestHelper helper) {
        // Centred where hearth and shaft meet, so one blast reaches into both.
        Vec3 centre = helper.absoluteVec(new Vec3(1.5, 2.0, 1.5));
        helper.getLevel().explode(null, centre.x, centre.y, centre.z, 3.0f, Level.ExplosionInteraction.TNT);
    }

    static void explodedCold(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        charge(helper, player, ore("bog_iron", 0, 3), 3);
        charge(helper, player, new ItemStack(Items.CHARCOAL, 6), 6);
        charge(helper, player, Pieces.newBloom(), 1);
        explode(helper);
        helper.runAfterDelay(5, () -> {
            check(helper, at(helper, HEARTH).isAir() && at(helper, SHAFT).isAir(), "the explosion should take the furnace");
            check(helper, oreItems(helper) == 3 && itemsOf(helper, Items.CHARCOAL) == 6 && metal(helper) == 98,
                    "every charged piece comes back once: " + oreItems(helper) + " ore, " + itemsOf(helper, Items.CHARCOAL) + " charcoal, " + metal(helper) + " metal");
            check(helper, itemsOf(helper, BloomeryContent.HEARTH_ITEM.get()) == 1 && itemsOf(helper, BloomeryContent.SHAFT_ITEM.get()) == 1, "the hearth and the shaft drop");
            helper.succeed();
        });
    }

    static void explodedBurning(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        lightWith(helper, hearth, player, ore("bog_iron", 0, 1), 3, 6);
        explode(helper);
        helper.runAfterDelay(5, () -> {
            check(helper, at(helper, HEARTH).isAir(), "the explosion should take the hearth");
            check(helper, oreItems(helper) == 0 && itemsOf(helper, Items.CHARCOAL) == 0 && metal(helper) == 0, "the charge of a burning furnace is gone: " + oreItems(helper) + " ore");
            List<LogEntry> log = SmeltLog.get(helper.getLevel().getServer()).entries(player.getUUID());
            check(helper, log.size() == 1 && log.getFirst().why().equals(List.of(LogEntry.BROKEN)), "the lost smelt is written once, as broken");
            helper.succeed();
        });
    }

    static void explodedBurntOut(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        lightWith(helper, hearth, player, ore("clean_hematite", 0, 1), 3, 6);
        burnOut(helper, hearth, () -> {
            int before = metal(helper);
            check(helper, before > 98, "two blooms to start with");
            explode(helper);
            helper.runAfterDelay(5, () -> {
                check(helper, at(helper, HEARTH).isAir(), "the explosion should take the hearth");
                check(helper, metal(helper) == before, "every bloom survives once, as a resting piece or an item: " + metal(helper) + " for " + before);
                helper.succeed();
            });
        });
    }

    // ---- the burn ----

    /**
     * A rich charge melts its iron: the drips fall once the furnace is at heat, and follow the charge two seconds after
     * each top-up. The shaft holds twelve, so the eleven charcoal of the rich charge go in as nine and then two more
     * once the stack has sunk.
     */
    static void toppingUp(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        Numbers k = OrePieces.numbers();
        int measure = k.measureSeconds * 20;
        lightWith(helper, hearth, player, ore("clean_hematite", 0, 1), 3, 9);
        UUID smelt = hearth.smelt();
        await(helper, () -> hearth.blowing() && SmeltWorker.waiting(helper.absolutePos(HEARTH)) == 0, () -> helper.runAfterDelay(3, () -> {
            check(helper, !hearth.drips(), "no drips before the furnace has come to heat");
            // Past the 60-second mark and two steps down: room for two more charcoal.
            hearth.skip(k.heatSeconds * 20 + 2 * measure + 5);
            check(helper, hearth.room(hearth.clock(now(helper))) == 2, "two steps down there is room for two, there is room for " + hearth.room(hearth.clock(now(helper))));
            charge(helper, player, new ItemStack(Items.CHARCOAL, 2), 2);
            check(helper, hearth.flame() == Outcome.Flame.RICH, "eleven charcoal to three ore is a rich fire");
            check(helper, Outcome.drips(SmeltWorker.solveNow(hearth.snapshot(), k), k), "this charge should melt 5% or more of its iron");
            long richAt = now(helper);
            await(helper, hearth::drips, () -> {
                check(helper, now(helper) - richAt >= k.settleSeconds * 20L, "the charge is worked out two seconds after the last top-up, not before: " + (now(helper) - richAt) + " ticks");
                int length = hearth.burnLength();
                // Three more steps down, then three more ore: two charcoal per ore now. The flame changes at once, the drips two seconds later.
                hearth.skip(3 * measure);
                charge(helper, player, ore("clean_hematite", 0, 3), 3);
                check(helper, said(player).equals("Burning: 6 ore, 11 charcoal. Room for " + hearth.room(hearth.clock(now(helper))) + " more."), "the line counts what went in: \"" + said(player) + "\"");
                check(helper, hearth.flame() == Outcome.Flame.REDUCING && hearth.revision() == 5 && hearth.smelt().equals(smelt), "the flame follows the charge at once, in the same smelt");
                check(helper, hearth.burnLength() == length + 3 * measure, "each added measure adds its ten seconds");
                check(helper, hearth.drips(), "the drips stand until the new charge is worked out");
                check(helper, !Outcome.drips(SmeltWorker.solveNow(hearth.snapshot(), k), k), "six ore to eleven charcoal should not melt");
                long toppedUp = now(helper);
                await(helper, () -> !hearth.drips(), () -> {
                    check(helper, now(helper) - toppedUp >= k.settleSeconds * 20L, "the drips stop two seconds after the last top-up, not before: " + (now(helper) - toppedUp) + " ticks");
                    // One more step down and one more charcoal: the drips follow the model for the charge as it stands.
                    hearth.skip(measure);
                    charge(helper, player, new ItemStack(Items.CHARCOAL, 1), 1);
                    helper.runAfterDelay(k.settleSeconds * 20 + 2, () -> await(helper, () -> SmeltWorker.waiting(helper.absolutePos(HEARTH)) == 0, () -> helper.runAfterDelay(2, () -> {
                        boolean want = Outcome.drips(SmeltWorker.solveNow(hearth.snapshot(), k), k);
                        check(helper, hearth.drips() == want, "the drips follow the model for the charge as it stands");
                        burnOut(helper, hearth, () -> {
                            check(helper, !hearth.drips() && hearth.lastEntry != null && hearth.lastEntry.charcoal() == 12 && hearth.lastEntry.ores().getFirst().count() == 6,
                                    "the result is worked out from everything that went in");
                            helper.succeed();
                        });
                    })));
                });
            });
        }));
    }

    static void bellowsPause(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        lightWith(helper, hearth, player, ore("clean_hematite", 0, 1), 3, 6);
        await(helper, hearth::blowing, () -> helper.runAfterDelay(10, () -> {
            int running = hearth.clock(now(helper));
            check(helper, running >= 9, "the clock should run with the bellows on, at " + running);
            blow(helper, false);
            await(helper, () -> !hearth.blowing(), () -> {
                int stopped = hearth.clock(now(helper));
                helper.runAfterDelay(20, () -> {
                    check(helper, hearth.clock(now(helper)) == stopped && hearth.state() == HearthBlockEntity.State.BURNING, "with the bellows off the clock stops and nothing is lost");
                    use(helper, player, HEARTH, ItemStack.EMPTY);
                    check(helper, said(player).equals("The fire is sinking. Flip the lever on the bellows."), "the furnace should say the fire is sinking");
                    blow(helper, true);
                    await(helper, hearth::blowing, () -> helper.runAfterDelay(5, () -> {
                        check(helper, hearth.clock(now(helper)) > stopped, "the clock runs on when the bellows start again");
                        // A bellows taken away stops it as well.
                        helper.getLevel().destroyBlock(helper.absolutePos(BELLOWS), false);
                        helper.runAfterDelay(2, () -> {
                            check(helper, !hearth.blowing(), "a furnace whose bellows is gone is not blown");
                            helper.succeed();
                        });
                    }));
                });
            });
        }));
    }

    static void unloadedMidBurn(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        lightWith(helper, hearth, player, ore("clean_hematite", 0, 1), 3, 6);
        await(helper, hearth::blowing, () -> {
            hearth.skip(900);
            int clock = hearth.clock(now(helper));
            UUID smelt = hearth.smelt();
            HearthBlockEntity loaded = reload(helper, hearth);
            check(helper, loaded.state() == HearthBlockEntity.State.BURNING && loaded.charge().size() == 9 && smelt.equals(loaded.smelt()) && loaded.blowing(),
                    "a reloaded furnace burns on with its charge and its smelt");
            check(helper, Math.abs(loaded.clock(now(helper)) - clock) <= 1, "the clock carries on where it stopped: " + loaded.clock(now(helper)) + " for " + clock);
            burnOut(helper, loaded, () -> {
                check(helper, loaded.blooms().size() == 2 && SmeltLog.get(helper.getLevel().getServer()).entries(player.getUUID()).size() == 1, "it finishes with its blooms and one log entry");
                // Burnt out, the blooms and their heat survive a reload too.
                double temp = loaded.insideTemp(now(helper));
                HearthBlockEntity later = reload(helper, loaded);
                check(helper, later.state() == HearthBlockEntity.State.BURNT_OUT && !later.settling() && later.blooms().size() == 2 && Math.abs(later.insideTemp(now(helper)) - temp) < 0.5,
                        "a burnt-out furnace reloads with its blooms at their heat");
                helper.succeed();
            });
        });
    }

    static void unloadedSettling(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        BlockPos abs = helper.absolutePos(HEARTH);
        SmeltWorker.hold(abs, true);
        lightWith(helper, hearth, player, ore("clean_hematite", 0, 1), 3, 6);
        await(helper, hearth::blowing, () -> {
            hearth.skip(hearth.burnLength());
            await(helper, () -> hearth.state() == HearthBlockEntity.State.BURNT_OUT && SmeltWorker.waiting(abs) > 0, () -> {
                check(helper, hearth.settling(), "the furnace should be settling");
                HearthBlockEntity loaded = reload(helper, hearth);
                check(helper, loaded.settling() && loaded.charge().size() == 9, "a furnace reloaded while settling is still settling, with its charge");
                // The reloaded furnace asks again; the first answer and the second both come through.
                helper.runAfterDelay(3, () -> {
                    SmeltWorker.hold(abs, false);
                    await(helper, () -> !loaded.settling(), () -> helper.runAfterDelay(3, () -> {
                        check(helper, loaded.blooms().size() == 2 && loaded.charge().isEmpty(), "the result is applied");
                        check(helper, SmeltLog.get(helper.getLevel().getServer()).entries(player.getUUID()).size() == 1, "and written once");
                        check(helper, at(helper, PIT).is(BloomeryContent.SLAG.get()), "with its slag");
                        helper.succeed();
                    }));
                });
            });
        });
    }

    static void stoppedBeforeResult(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        BlockPos abs = helper.absolutePos(HEARTH);
        SmeltWorker.hold(abs, true);
        lightWith(helper, hearth, player, ore("clean_hematite", 0, 1), 3, 6);
        await(helper, hearth::blowing, () -> {
            hearth.skip(hearth.burnLength());
            await(helper, () -> hearth.state() == HearthBlockEntity.State.BURNT_OUT && SmeltWorker.waiting(abs) > 0, () -> {
                // The server stops: the queue is thrown away, and the furnace is saved as it stands.
                SmeltWorker.discard(abs);
                SmeltWorker.hold(abs, false);
                HearthBlockEntity loaded = reload(helper, hearth);
                check(helper, loaded.settling(), "it comes back settling, with no answer");
                await(helper, () -> !loaded.settling(), () -> {
                    check(helper, loaded.blooms().size() == 2, "it asks again and nothing is lost");
                    List<LogEntry> log = SmeltLog.get(helper.getLevel().getServer()).entries(player.getUUID());
                    check(helper, log.size() == 1 && log.getFirst().number() == 1 && Pieces.metal(loaded.blooms().getFirst()).smelt() == 1, "the smelt is written once, and the blooms carry its number");
                    helper.succeed();
                });
            });
        });
    }

    /** An answer that never arrives (it came while the hearth's chunk was unloaded) is asked for again after 100 ticks. */
    static void droppedAnswer(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        BlockPos abs = helper.absolutePos(HEARTH);
        SmeltWorker.hold(abs, true);
        lightWith(helper, hearth, player, ore("clean_hematite", 0, 1), 3, 6);
        long lit = now(helper);
        await(helper, () -> hearth.blowing() && SmeltWorker.waiting(abs) > 0, () -> {
            SmeltWorker.discard(abs);
            SmeltWorker.hold(abs, false);
            hearth.skip(hearth.burnLength());
            await(helper, () -> hearth.state() == HearthBlockEntity.State.BURNT_OUT, () -> {
                check(helper, hearth.settling() && SmeltWorker.waiting(abs) == 0, "with its answer lost the furnace is left settling");
                await(helper, () -> !hearth.settling(), () -> {
                    long took = now(helper) - lit;
                    check(helper, took >= HearthBlockEntity.ASK_AGAIN_TICKS && took <= HearthBlockEntity.ASK_AGAIN_TICKS + 40, "the furnace asks again 100 ticks after its first ask, took " + took);
                    check(helper, !hearth.blooms().isEmpty() && hearth.lastEntry != null, "and gets its result");
                    helper.succeed();
                });
            });
        });
    }

    /** A shaft taken away without a block update (a /fill) is found missing at burn-out, and the smelt is lost as if it had been broken. */
    static void shaftGoneUnheard(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        lightWith(helper, hearth, player, ore("clean_hematite", 0, 1), 3, 6);
        await(helper, hearth::blowing, () -> {
            helper.getLevel().setBlock(helper.absolutePos(SHAFT), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            check(helper, hearth.state() == HearthBlockEntity.State.BURNING, "the hearth has not heard of it");
            hearth.skip(hearth.burnLength());
            await(helper, () -> hearth.state() != HearthBlockEntity.State.BURNING, () -> {
                List<LogEntry> log = SmeltLog.get(helper.getLevel().getServer()).entries(player.getUUID());
                check(helper, hearth.state() == HearthBlockEntity.State.COLD && hearth.blooms().isEmpty() && hearth.charge().isEmpty(), "with no shaft at burn-out the smelt is lost");
                check(helper, log.size() == 1 && log.getFirst().why().equals(List.of(LogEntry.BROKEN)), "and written as broken");
                check(helper, at(helper, PIT).is(BloomeryContent.SLAG.get()) && at(helper, PIT).getValue(SlagBlock.KIND) == SlagBlock.Kind.SINTER, "a sinter is left in the pit");
                helper.succeed();
            });
        });
    }

    static void replacedHearth(GameTestHelper helper) {
        HearthBlockEntity first = furnace(helper);
        Player player = smith(helper);
        BlockPos abs = helper.absolutePos(HEARTH);
        SmeltWorker.hold(abs, true);
        lightWith(helper, first, player, ore("clean_hematite", 0, 1), 3, 6);
        UUID lost = first.smelt();
        await(helper, () -> SmeltWorker.waiting(abs) > 0, () -> {
            // Broken while it burned, and a new hearth set in its place with another charge.
            helper.getLevel().destroyBlock(abs, false);
            helper.setBlock(PIT, BloomeryContent.PACKING.get());
            helper.setBlock(HEARTH, BloomeryContent.HEARTH.get().defaultBlockState().setValue(HearthBlock.FACING, Direction.NORTH).setValue(HearthBlock.PACKED, true));
            HearthBlockEntity second = hearth(helper);
            charge(helper, player, ore("pyrite_iron", 0, 2), 2);
            charge(helper, player, new ItemStack(Items.CHARCOAL, 4), 4);
            use(helper, player, HEARTH, new ItemStack(Items.TORCH));
            check(helper, second.state() == HearthBlockEntity.State.BURNING && !second.smelt().equals(lost), "the new hearth burns a new smelt");
            await(helper, () -> second.blowing() && SmeltWorker.waiting(abs) >= 2, () -> {
                second.skip(second.burnLength());
                await(helper, () -> second.state() == HearthBlockEntity.State.BURNT_OUT, () -> {
                    SmeltWorker.hold(abs, false);
                    await(helper, () -> !second.settling(), () -> {
                        // The old answer, for three hematite, would have given blooms. The pyrite gives none.
                        check(helper, second.blooms().isEmpty() && second.lastEntry.id().equals(second.smelt().toString()), "the answer for the broken hearth is dropped");
                        check(helper, second.lastEntry.slag().equals("sulfide"), "the new hearth gets its own result, got " + second.lastEntry.slag());
                        helper.succeed();
                    });
                });
            });
        });
    }

    static void blockedPit(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        lightWith(helper, hearth, player, ore("clean_hematite", 0, 1), 3, 6);
        Outcome free = expected(hearth, false), blocked = expected(hearth, true);
        // The packing may be taken out while it burns; the player puts a stone in its place.
        helper.getLevel().destroyBlock(helper.absolutePos(PIT), true);
        check(helper, hearth.state() == HearthBlockEntity.State.BURNING && !hearth.packed(), "removing the packing while burning is allowed");
        helper.setBlock(PIT, Blocks.STONE);
        burnOut(helper, hearth, () -> {
            check(helper, at(helper, PIT).is(Blocks.STONE), "no slag block is made in a blocked pit");
            check(helper, hearth.blooms().size() == free.blooms().size(), "the blooms are the same in number");
            for (int i = 0; i < hearth.blooms().size(); i++) {
                Piece p = Pieces.view(hearth.blooms().get(i));
                int cells = Outcome.bloomCells(p.g.metal(), OrePieces.numbers());
                check(helper, p.g.slagTotal() == blocked.blooms().get(i).slag() && p.g.slagTotal() == 3 * cells && p.g.slagTotal() > free.blooms().get(i).slag(),
                        "bloom " + i + " should hold the most slag a bloom can, " + 3 * cells + ", holds " + p.g.slagTotal());
            }
            check(helper, hearth.lastEntry.why().getFirst().equals("no_pit"), "the log says the pit was blocked: " + hearth.lastEntry.why());
            helper.succeed();
        });
    }

    static void floodedPit(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        lightWith(helper, hearth, player, ore("clean_hematite", 0, 1), 3, 6);
        Outcome want = expected(hearth, false);
        // Water in the pit, held in by stone round it.
        helper.setBlock(PIT, Blocks.WATER);
        burnOut(helper, hearth, () -> {
            check(helper, at(helper, PIT).is(BloomeryContent.SLAG.get()), "the slag runs into a flooded pit, found " + at(helper, PIT));
            check(helper, Pieces.view(hearth.blooms().getFirst()).g.slagTotal() == want.blooms().getFirst().slag() && !hearth.lastEntry.why().contains("no_pit"), "and the bloom is as clean as in a packed one");
            helper.succeed();
        });
    }

    // ---- opening ----

    static void twoBlooms(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        // Two bog iron and a bloom of scrap: a full bloom of 98 with 45 slag, and a smaller one.
        charge(helper, player, Pieces.newBloom(), 1);
        lightWith(helper, hearth, player, ore("bog_iron", 0, 1), 2, 4);
        Outcome want = expected(hearth, false);
        burnOut(helper, hearth, () -> {
            check(helper, want.blooms().size() == 2 && hearth.blooms().size() == 2, "two blooms, got " + hearth.blooms().size());
            // Behind the shut door the blooms are the server's: clients are sent them only once it is open.
            var registries = helper.getLevel().registryAccess();
            CompoundTag shut = hearth.getUpdateTag(registries);
            check(helper, hearth.saveCustomOnly(registries).contains("blooms") && !shut.contains("blooms") && !shut.contains("applied") && !shut.contains("lighter"),
                    "a shut furnace sends clients no blooms, nor who lit it: " + shut.keySet());
            ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
            use(helper, player, HEARTH, tongs);
            CompoundTag open = hearth.getUpdateTag(registries);
            check(helper, open.contains("blooms") && !open.contains("applied") && !open.contains("lighter"), "an open furnace sends its blooms: " + open.keySet());
            use(helper, player, HEARTH, ItemStack.EMPTY);
            use(helper, player, SHAFT, ItemStack.EMPTY);
            check(helper, said(player).equals("2 blooms in the hearth. Lift them with tongs."), "the open furnace counts two blooms: \"" + said(player) + "\"");
            check(helper, at(helper, HEARTH).getValue(HearthBlock.GLOW) > 0, "the open hearth shows its bloom's glow");
            use(helper, player, HEARTH, tongs);
            ItemStack first = TongsItem.held(tongs);
            check(helper, Pieces.view(first).g.metal() == 98 && hearth.blooms().size() == 1 && hearth.state() == HearthBlockEntity.State.OPEN, "the largest comes first, and the next one shows");
            // A full bloom under a stony slag is the smithy's own bloom, cell for cell.
            if (want.blooms().getFirst().slag() == 45) check(helper, Pieces.read(first).g.equals(Piece.bloom().g), "98 metal and 45 slag should be the feel-check bloom exactly");
            use(helper, player, SHAFT, ItemStack.EMPTY);
            check(helper, said(player).equals("1 bloom in the hearth. Lift it with tongs."), "then one");
            ItemStack more = new ItemStack(SmithContent.TONGS.get());
            use(helper, player, HEARTH, more);
            ItemStack second = TongsItem.held(more);
            check(helper, Pieces.view(second).g.metal() == want.blooms().get(1).metal() && Pieces.view(second).g.metal() < 98, "the smaller bloom comes second");
            check(helper, hearth.state() == HearthBlockEntity.State.COLD && at(helper, HEARTH).getValue(HearthBlock.GLOW) == 0, "with the last bloom out the furnace is cold and dark");
            check(helper, Pieces.metal(first).smelt() == 1 && Pieces.metal(second).smelt() == 1 && Pieces.metal(first).equals(Pieces.metal(second)), "both blooms carry the same metal record and smelt number");
            check(helper, Pieces.metal(first).source().equals("wrought:bog_iron"), "one ore type and scrap: the source is the ore, got " + Pieces.metal(first).source());
            use(helper, player, SHAFT, ItemStack.EMPTY);
            check(helper, said(player).equals("Empty. Pack the pit, then charge the shaft."), "an emptied furnace says so: \"" + said(player) + "\"");
            helper.succeed();
        });
    }

    static void doorHeat(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        Numbers k = OrePieces.numbers();
        lightWith(helper, hearth, player, ore("clean_hematite", 0, 1), 3, 6);
        burnOut(helper, hearth, () -> {
            long t0 = now(helper);
            check(helper, Math.abs(hearth.insideTemp(t0) - k.bloomC) < 5, "the blooms are set at 1,250 °C, counted from burn-out: " + hearth.insideTemp(t0));
            check(helper, at(helper, HEARTH).getValue(HearthBlock.GLOW) > 0 && HearthBlock.light(at(helper, HEARTH)) == 7, "a burnt-out hearth with a hot bloom glows at light level 7");
            // Behind the closed door the time constant is 600 seconds.
            hearth.age(600 * 20);
            double want = Heat.AIR_C + (k.bloomC - Heat.AIR_C) * Math.exp(-1);
            check(helper, Math.abs(hearth.insideTemp(now(helper)) - want) < 2, "after 600 s behind the door: " + hearth.insideTemp(now(helper)) + " for " + want);
            check(helper, HeatState.of(hearth.insideTemp(now(helper))) == HeatState.DARK && HearthBlock.light(at(helper, HEARTH)) == 0, "below orange the closed hearth gives no light");
            use(helper, player, HEARTH, ItemStack.EMPTY);
            check(helper, said(player).equals("The door is too hot. Use tongs."), "still too hot for a bare hand");
            // An hour on, everything is cold: a bare hand opens the door and takes the bloom.
            hearth.age(3600 * 20);
            use(helper, player, HEARTH, ItemStack.EMPTY);
            check(helper, hearth.state() == HearthBlockEntity.State.OPEN, "a bare hand opens a cold furnace, said \"" + said(player) + "\"");
            ItemStack bloom = use(helper, player, HEARTH, ItemStack.EMPTY);
            check(helper, Pieces.isWorkpiece(bloom) && Pieces.temp(bloom, now(helper)) < Heat.TOO_HOT_C, "and takes a cold bloom by hand, got " + bloom);
            helper.succeed();
        });
    }

    // ---- the log ----

    static void log(GameTestHelper helper) {
        SmeltLog log = SmeltLog.get(helper.getLevel().getServer());
        Numbers k = OrePieces.numbers();
        // A player who is nowhere: entries are kept by id, so a smelt can be written for anyone.
        UUID away = UUID.randomUUID();
        List<OrePiece> pieces = List.of(OrePieces.of("wrought:bog_iron", 0));
        for (int i = 1; i <= k.logKept + 5; i++) {
            String id = UUID.randomUUID().toString();
            check(helper, log.numberFor(away, id) == i, "the next smelt's number should be " + i);
            int n = log.write(away, LogEntry.lost(id, pieces, 0, 0, 2, 2.0, false, "reducing", LogEntry.BROKEN));
            check(helper, n == i && log.write(away, LogEntry.lost(id, pieces, 0, 0, 2, 2.0, false, "reducing", LogEntry.BROKEN)) == i && log.numberFor(away, id) == i, "a smelt written twice is written once, as number " + i);
        }
        List<LogEntry> entries = log.entries(away);
        check(helper, k.logKept == 50 && entries.size() == 50, "the last 50 smelts are kept, got " + entries.size());
        check(helper, entries.getFirst().number() == 55 && entries.getLast().number() == 6, "newest first, and the numbers only count up: " + entries.getFirst().number() + " to " + entries.getLast().number());
        LogEntry round = LogEntry.fromJson(entries.getFirst().toJson());
        check(helper, round.equals(entries.getFirst()), "an entry survives being written and read");
        // An entry that cannot be read is skipped, and the rest of the book is kept.
        com.google.gson.JsonArray saved = new com.google.gson.JsonArray();
        saved.add("not an entry");
        saved.add(entries.getFirst().toJson());
        saved.add("{}");
        List<LogEntry> read = LogEntry.LIST_CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, saved).result().orElse(List.of());
        check(helper, LogEntry.read("not an entry").isError() && read.equals(List.of(entries.getFirst())), "a bad entry is skipped: " + read.size() + " read");
        // The book opens at the newest smelt once for each smelt written since it was last opened.
        UUID reader = UUID.randomUUID();
        check(helper, !log.takeUnread(reader), "an empty book has nothing new");
        log.write(reader, LogEntry.lost(UUID.randomUUID().toString(), pieces, 0, 0, 2, 2.0, false, "reducing", LogEntry.BROKEN));
        check(helper, log.takeUnread(reader) && !log.takeUnread(reader), "a new smelt is new once");
        log.write(reader, LogEntry.lost(UUID.randomUUID().toString(), pieces, 0, 0, 2, 2.0, false, "reducing", LogEntry.BROKEN));
        check(helper, log.takeUnread(reader), "and the next one is new again");

        // A furnace lit by a player who then leaves still writes their entry; one lit by no one writes none.
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        lightWith(helper, hearth, player, ore("bog_iron", 0, 1), 3, 6);
        Outcome want = expected(hearth, false);
        player.discard();
        burnOut(helper, hearth, () -> {
            List<LogEntry> mine = log.entries(player.getUUID());
            check(helper, mine.size() == 1 && mine.getFirst().number() == 1, "the lighter's entry is written while they are away");
            LogEntry e = mine.getFirst();
            List<String> lines = LogText.lines(e).stream().map(Component::getString).toList();
            check(helper, lines.get(1).equals("3 bog iron, 6 charcoal"), "the charge line: " + lines.get(1));
            check(helper, e.ironIn() == want.ironIn() && e.ironOut() + e.ironRan() + e.ironSlag() == e.ironIn(), "the iron adds up: " + lines.get(3));
            check(helper, lines.get(4).equals("Metal: " + wrought.smith.MetalText.kindAndTraits(e.kind(), e.traits()).getString() + ". " + wrought.smith.MetalText.makeup(e.metal()).getString() + ".")
                    && lines.get(4).contains("Carbon 0.") && lines.get(4).contains("phosphorus"), "the metal line: " + lines.get(4));
            check(helper, e.why().size() >= 1 && e.why().size() <= 2 && lines.size() == 6 + e.why().size(), "one or two why lines: " + e.why());
            check(helper, e.why().equals(want.why().stream().map(Outcome.Why::key).toList()), "and they are the smelt's");
            // No lighter, no entry.
            use(helper, smith(helper), HEARTH, new ItemStack(SmithContent.TONGS.get()));
            HearthBlockEntity again = hearth(helper);
            ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
            Player other = smith(helper);
            while (!again.blooms().isEmpty()) {
                use(helper, other, HEARTH, tongs);
                TongsItem.setHeld(tongs, ItemStack.EMPTY);
            }
            helper.setBlock(PIT, BloomeryContent.PACKING.get());
            charge(helper, other, ore("bog_iron", 0, 1), 1);
            charge(helper, other, new ItemStack(Items.CHARCOAL, 2), 2);
            check(helper, again.light(null) == null, "the furnace should light for no one");
            burnOut(helper, again, () -> {
                check(helper, log.entries(other.getUUID()).isEmpty() && log.entries(player.getUUID()).size() == 1, "a hearth with no lighter writes no entry");
                check(helper, again.blooms().isEmpty() || Pieces.metal(again.blooms().getFirst()).smelt() == 0, "and its blooms carry no smelt number");
                helper.succeed();
            });
        });
    }

    // ---- scrap, sulfur, slag ----

    static void scrap(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        // A hot piece cannot be in the hand, so what is charged is cold. A finished pick is a tool, not scrap.
        ItemStack pick = use(helper, player, SHAFT, new ItemStack(SmithContent.WROUGHT_IRON_PICK.get()));
        check(helper, !pick.isEmpty() && hearth.charge().isEmpty(), "a finished pick is not a charge");
        charge(helper, player, Pieces.newBloom(), 1);
        check(helper, hearth.count(HearthBlockEntity.Measure.SCRAP) == 1, "a cold bloom counts as scrap");
        use(helper, player, HEARTH, new ItemStack(Items.TORCH));
        check(helper, said(player).equals("It needs a bellows at its side, nozzle to the hearth.") || said(player).equals("Nothing to smelt: it needs charcoal and ore.") || said(player).startsWith("Scrap alone"), "scrap alone does not light");
        charge(helper, player, new ItemStack(Items.CHARCOAL, 4), 4);
        use(helper, player, HEARTH, new ItemStack(Items.TORCH));
        check(helper, said(player).equals("Scrap alone will not smelt. It needs ore beside it.") && hearth.state() == HearthBlockEntity.State.COLD, "scrap and charcoal alone are refused: \"" + said(player) + "\"");
        charge(helper, player, ore("bog_iron", 0, 2), 2);
        check(helper, said(player).equals("Charge: 2 ore, 1 scrap, 4 charcoal."), "the line counts the scrap: \"" + said(player) + "\"");
        Smelt.Charge snapshot = hearth.snapshot();
        // The scrap counts in the ratio by its weight: a 98-unit bloom is all but one piece of 60 g.
        double ratio = 4 / (2 + OrePiece.grams(snapshot.scrap()) / OrePieces.numbers().scrapPieceG);
        check(helper, Math.abs(hearth.charcoalPerOre() - ratio) < 1e-9 && ratio > 1.3 && ratio < 1.4 && snapshot.charcoalPerOre(OrePieces.numbers()) == hearth.charcoalPerOre(),
                "scrap is counted in charcoal per ore: " + hearth.charcoalPerOre());
        check(helper, Math.abs(snapshot.scrap().getOrDefault("FE", 0.0) - 98 * OrePieces.numbers().unitG * 0.9983 / 55.845) < 0.02, "the bloom's metal goes back in, without its slag: " + snapshot.scrap());
        Outcome want = expected(hearth, false);
        int ore = 2 * OrePieces.of("wrought:bog_iron", 0).ironUnits();
        use(helper, player, HEARTH, new ItemStack(Items.TORCH));
        blow(helper, true);
        burnOut(helper, hearth, () -> {
            LogEntry e = hearth.lastEntry;
            check(helper, e.scrap() == 1 && Math.abs(e.ironIn() - (ore + 98)) <= 2, "the scrap's iron is counted in: " + e.ironIn() + " for " + (ore + 98));
            check(helper, LogText.lines(e).get(1).getString().equals("2 bog iron, 1 scrap, 4 charcoal"), "the charge line names the scrap");
            check(helper, LogText.lines(e).get(2).getString().startsWith("Fire: 1.3 charcoal per ore and scrap, "), "the fire line says the ratio is over ore and scrap: " + LogText.lines(e).get(2).getString());
            int out = hearth.blooms().stream().mapToInt(BloomeryGameTests::metalIn).sum();
            check(helper, out == want.ironOut() && out > 98, "the smelt gives more than the scrap alone: " + out);
            helper.succeed();
        });
    }

    static void sulfide(GameTestHelper helper) {
        HearthBlockEntity hearth = furnace(helper);
        Player player = smith(helper);
        lightWith(helper, hearth, player, ore("pyrite_iron", 0, 1), 2, 4);
        check(helper, hearth.fume(), "raw pyrite in the charge fumes for the whole burn");
        burnOut(helper, hearth, () -> {
            check(helper, hearth.blooms().isEmpty(), "raw pyrite gives no bloom");
            BlockState slag = at(helper, PIT);
            check(helper, slag.is(BloomeryContent.SLAG.get()) && slag.getValue(SlagBlock.KIND) == SlagBlock.Kind.SULFIDE, "and a sulfide slag, found " + slag);
            check(helper, hearth.lastEntry.why().getFirst().equals("sulfur") && hearth.lastEntry.fume(), "the log says sulfur held the iron");
            check(helper, LogText.lines(hearth.lastEntry).get(2).getString().endsWith(", white fume") && LogText.lines(hearth.lastEntry).get(4).getString().equals("No bloom."), "with the fume and no bloom");
            // Opening on no bloom: the furnace is cold at once and says so for five seconds.
            use(helper, player, HEARTH, new ItemStack(SmithContent.TONGS.get()));
            check(helper, hearth.state() == HearthBlockEntity.State.COLD && at(helper, HEARTH).getValue(HearthBlock.OPEN), "opening on no bloom leaves the furnace cold");
            use(helper, player, SHAFT, ItemStack.EMPTY);
            check(helper, said(player).equals("Nothing but slag."), "and it says so: \"" + said(player) + "\"");
            helper.runAfterDelay(HearthBlockEntity.EMPTY_LINE_TICKS + 1, () -> {
                use(helper, player, SHAFT, ItemStack.EMPTY);
                check(helper, said(player).equals("Empty. Pack the pit, then charge the shaft."), "five seconds on it is an empty furnace: \"" + said(player) + "\"");
                helper.succeed();
            });
        });
    }

    static void slagBlock(GameTestHelper helper) {
        floor(helper);
        ServerLevel level = helper.getLevel();
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, SlagBlock.state(Outcome.SlagKind.BLACK, true, false, true));
        check(helper, SlagBlock.light(at(helper, pos)) == 7, "glowing slag gives light level 7");
        check(helper, at(helper, pos).getPistonPushReaction() == net.minecraft.world.level.material.PushReaction.IMMOVEABLE, "a piston cannot move glowing slag");
        check(helper, level.getBlockTicks().hasScheduledTick(helper.absolutePos(pos), BloomeryContent.SLAG.get()), "its glow ends on a scheduled tick");
        // The glow runs out.
        at(helper, pos).tick(level, helper.absolutePos(pos), level.getRandom());
        BlockState dark = at(helper, pos);
        check(helper, !dark.getValue(SlagBlock.GLOW) && dark.getValue(SlagBlock.KIND) == SlagBlock.Kind.BLACK && dark.getValue(SlagBlock.BEADS), "it goes dark and keeps its kind and marks");
        check(helper, dark.getPistonPushReaction() != net.minecraft.world.level.material.PushReaction.IMMOVEABLE, "dark slag moves like any block");
        // Mined with a pickaxe it drops itself with its kind and marks; by hand it drops nothing.
        ItemStack woodPick = new ItemStack(Items.WOODEN_PICKAXE);
        check(helper, woodPick.isCorrectToolForDrops(dark) && !ItemStack.EMPTY.isCorrectToolForDrops(dark), "any pickaxe mines it, a bare hand does not");
        List<ItemStack> drops = net.minecraft.world.level.block.Block.getDrops(dark, level, helper.absolutePos(pos), null, null, woodPick);
        check(helper, drops.size() == 1 && drops.getFirst().is(BloomeryContent.SLAG_ITEM.get()), "it drops itself, got " + drops);
        var props = drops.getFirst().get(net.minecraft.core.component.DataComponents.BLOCK_STATE);
        check(helper, props != null && "black".equals(props.properties().get("kind")) && "true".equals(props.properties().get("beads")) && !props.properties().containsKey("glow"),
                "the item carries kind and marks, and no glow: " + props);
        BlockState placed = props.apply(BloomeryContent.SLAG.get().defaultBlockState());
        check(helper, placed.getValue(SlagBlock.KIND) == SlagBlock.Kind.BLACK && placed.getValue(SlagBlock.BEADS) && !placed.getValue(SlagBlock.GLOW), "placed again it is the same slag, dark");
        // The hearth, the shaft and the packing never move.
        for (var block : List.of(BloomeryContent.HEARTH.get(), BloomeryContent.SHAFT.get(), BloomeryContent.PACKING.get()))
            check(helper, block.defaultBlockState().getPistonPushReaction() == net.minecraft.world.level.material.PushReaction.IMMOVEABLE, "a piston cannot move " + block);
        helper.succeed();
    }

    static void restOrder(GameTestHelper helper) {
        BlockPos h = new BlockPos(0, 0, 0);
        List<BlockPos> spots = HearthBlockEntity.restSpots(h, Direction.NORTH);
        List<BlockPos> ring = new ArrayList<>(spots.subList(0, 8));
        check(helper, spots.size() == 2 * (8 + 16) && new java.util.HashSet<>(spots).size() == spots.size(), "every spot within two blocks, on two levels, once: " + spots.size());
        check(helper, ring.get(0).equals(h.north()) && ring.get(1).equals(h.north().east()) && ring.get(2).equals(h.east()) && ring.get(4).equals(h.south()) && ring.get(6).equals(h.west()),
                "the first ring starts in front of the arch and runs clockwise: " + ring);
        check(helper, spots.get(8).equals(h.north(2)) && spots.subList(0, 24).stream().allMatch(p -> p.getY() == 0) && spots.subList(24, 48).stream().allMatch(p -> p.getY() == -1),
                "then the second ring, then the same one level down");
        check(helper, spots.get(24).equals(h.north().below()), "the lower level starts in front of the arch too");
        helper.succeed();
    }
}
