package wrought.smith;

import static wrought.smith.SmithGameTests.anvil;
import static wrought.smith.SmithGameTests.check;
import static wrought.smith.SmithGameTests.floor;
import static wrought.smith.SmithGameTests.forge;
import static wrought.smith.SmithGameTests.has;
import static wrought.smith.SmithGameTests.items;
import static wrought.smith.SmithGameTests.itemsOf;
import static wrought.smith.SmithGameTests.now;
import static wrought.smith.SmithGameTests.setTemp;
import static wrought.smith.SmithGameTests.smith;
import static wrought.smith.SmithGameTests.strike;
import static wrought.smith.SmithGameTests.use;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FaceAttachedHorizontalDirectionalBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import wrought.ore.OreGameTests;
import wrought.smith.rule.AnvilRule;
import wrought.smith.rule.AnvilRule.Stock;
import wrought.smith.rule.Blooms;
import wrought.smith.rule.BlowEvent;
import wrought.smith.rule.ForgeBot;
import wrought.smith.rule.ForgeRule;
import wrought.smith.rule.Heat;
import wrought.smith.rule.HeatState;
import wrought.smith.rule.Makeup;
import wrought.smith.rule.Pattern;
import wrought.smith.rule.Piece;
import wrought.smith.rule.Reference;
import wrought.smith.rule.WorthRule;

/**
 * In-game checks for the new anvil loop (First iron, stage A): the forging bot repeated through real blocks, the bar
 * pattern and the break, bars and offcuts, the pile and the weld, burning in the fire, and the four hints.
 */
public final class AnvilGameTests {
    private AnvilGameTests() {}

    public static void register(RegisterGameTestsEvent event, Holder<TestEnvironmentDefinition<?>> env) {
        OreGameTests.add(event, env, "anvil_forge_bot_through_the_real_blocks", 200, AnvilGameTests::forgeBot);
        OreGameTests.add(event, env, "anvil_bars_break_only_when_quenched", AnvilGameTests::theBreak);
        OreGameTests.add(event, env, "anvil_pile_rules", AnvilGameTests::pileRules);
        OreGameTests.add(event, env, "anvil_pile_heats_glistens_and_welds", 3000, AnvilGameTests::heatAndWeld);
        OreGameTests.add(event, env, "anvil_each_piece_of_a_pile_burns_by_its_own_metal", 400, AnvilGameTests::pileBurns);
        OreGameTests.add(event, env, "anvil_hints_show_once", AnvilGameTests::hints);
        OreGameTests.add(event, env, "anvil_kit", AnvilGameTests::kit);
        OreGameTests.add(event, env, "anvil_signs_count_lines_and_what_bars_are_for", AnvilGameTests::countLines);
        OreGameTests.add(event, env, "anvil_signs_the_forge_answers", AnvilGameTests::forgeAnswers);
        OreGameTests.add(event, env, "anvil_signs_the_way_out_of_the_anvil", AnvilGameTests::wayOut);
        OreGameTests.add(event, env, "anvil_signs_every_blow_says_what_it_did", AnvilGameTests::everyBlow);
    }

    static final BlockPos ANVIL = new BlockPos(1, 1, 1), FORGE = new BlockPos(0, 1, 1), CAULDRON = new BlockPos(2, 1, 1);
    static final Makeup SOFT = Makeup.SOFT_IRON, STEEL = Makeup.carbon(410);

    static ForgeBlockEntity litForge(GameTestHelper helper, Player player) {
        ForgeBlockEntity forge = forge(helper, FORGE);
        for (int i = 0; i < ForgeBlockEntity.MAX_CHARCOAL; i++) use(helper, player, FORGE, new ItemStack(Items.CHARCOAL));
        use(helper, player, FORGE, new ItemStack(Items.FLINT_AND_STEEL));
        check(helper, forge.lit(), "flint and steel should light the forge");
        return forge;
    }

    static void fillCauldron(GameTestHelper helper) {
        helper.setBlock(CAULDRON, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));
    }

    /** A blow at once, whatever the hammer's cooldown: the bot's blows are counted, not timed. */
    static Striking.Outcome blowNow(GameTestHelper helper, Player player, ForgeRule.Kind kind, int cx, int cy, ForgeRule.Dir fwd, boolean punch) {
        player.getPersistentData().remove(Striking.LAST_STRIKE);
        return strike(helper, player, ANVIL, cx, cy, kind == ForgeRule.Kind.PEEN, fwd, punch);
    }

    static void clearItems(GameTestHelper helper) {
        for (ItemEntity e : items(helper)) e.discard();
    }

    /**
     * The bot's bench made of real blocks: the piece lies on the anvil, the bot's hands are a scripted player's. A
     * pattern is laid with the pattern item, a heat is the tongs carrying the piece through a lit forge, a blow is the
     * strike handler, a quench is the tongs at the cauldron, and the break leaves real bars and a real offcut. Only
     * the waiting is left out: the piece is brought to each heat by hand, so the whole of it runs in one tick.
     */
    static final class BlockBench implements ForgeBot.Bench {
        final GameTestHelper helper;
        final Player player;
        final PieceBlockEntity anvil;
        final ForgeBlockEntity forge;
        final Makeup makeup;
        final ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        int barsBroken;

        BlockBench(GameTestHelper helper, Player player, PieceBlockEntity anvil, ForgeBlockEntity forge, Makeup makeup) {
            this.helper = helper;
            this.player = player;
            this.anvil = anvil;
            this.forge = forge;
            this.makeup = makeup;
        }

        @Override
        public Piece piece() {
            return Pieces.read(Stocks.billet(anvil.piece()));
        }

        @Override
        public Makeup makeup() {
            return makeup;
        }

        @Override
        public void pattern(Pattern pattern) {
            if (piece().pattern == pattern) return;
            if (pattern == Pattern.PICK_HEAD) use(helper, player, ANVIL, new ItemStack(SmithContent.PICK_HEAD_PATTERN.get()));
            else if (pattern == Pattern.BARS) use(helper, player, ANVIL, new ItemStack(SmithContent.BAR_PATTERN.get()));
            // The axe and the blade have no pattern item until stage B: the handler is called as the item would call it.
            else Striking.layPattern(helper.getLevel(), helper.absolutePos(ANVIL), anvil, player, pattern);
            check(helper, piece().pattern == pattern, "the " + pattern.name() + " pattern should be on the piece");
        }

        @Override
        public void heat() {
            use(helper, player, ANVIL, tongs);
            ItemStack held = TongsItem.held(tongs);
            check(helper, !anvil.hasPiece() && Pieces.isWorkpiece(held), "the tongs should lift the piece off the anvil");
            Pieces.setTemp(held, HeatState.WHITE.fromC + 20, now(helper));
            TongsItem.setHeld(tongs, held);
            use(helper, player, FORGE, tongs);
            check(helper, forge.hasPiece() && TongsItem.held(tongs).isEmpty(), "the tongs should put the piece in the fire");
            use(helper, player, FORGE, tongs);
            use(helper, player, ANVIL, tongs);
            check(helper, anvil.hasPiece() && !forge.hasPiece() && TongsItem.held(tongs).isEmpty(), "the tongs should bring the piece back to the anvil");
        }

        @Override
        public List<BlowEvent> blow(ForgeRule.Kind kind, int cx, int cy, ForgeRule.Dir fwd, HeatState state, boolean punchHeld) {
            setTemp(helper, anvil, state == HeatState.DARK ? Handling.QUENCHED_C : state.fromC + 20);
            Striking.Outcome out = blowNow(helper, player, kind, cx, cy, fwd, punchHeld);
            check(helper, out.result() == Striking.Result.STRUCK, "the bot's blow should land, got " + out.result());
            for (BlowEvent e : out.events()) if (e.kind() == BlowEvent.Kind.BREAK) barsBroken += e.amount();
            return out.events();
        }

        @Override
        public void quench() {
            fillCauldron(helper);
            use(helper, player, ANVIL, tongs);
            use(helper, player, CAULDRON, tongs);
            check(helper, Pieces.view(TongsItem.held(tongs)).quenched, "the cauldron should quench the bar stock");
            use(helper, player, ANVIL, tongs);
            check(helper, anvil.hasPiece() && TongsItem.held(tongs).isEmpty(), "the tongs should lay the quenched piece back");
        }

        @Override
        public void lay(int units) {
            // The break already left the offcut lying alone on the anvil.
            List<Stock> laid = Stocks.pile(anvil.piece());
            check(helper, laid != null && laid.size() == 1 && laid.get(0).units() == units && laid.get(0).makeup().equals(makeup),
                    "after the break an offcut of " + units + " should lie on the anvil, found " + laid);
            check(helper, piece().equals(AnvilRule.lay(new Stock(units, makeup))), "the laid offcut should be the reference's billet");
        }
    }

    /**
     * Code's own bot, repeating reference/forge_bot.py through the real blocks: every line of forge_bot_out.txt. It
     * hammers the slag out of seven blooms, forges each head from a bloom-shaped billet and from a welded pile of
     * three steel bars, cuts bars all at once and two at a time. The bars it breaks off are counted as items.
     */
    static void forgeBot(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 1.5, 2, 1.5);
        PieceBlockEntity anvil = anvil(helper, ANVIL);
        ForgeBlockEntity forge = litForge(helper, player);
        fillCauldron(helper);
        int[] brokenOff = {0};
        List<BlockBench> benches = new ArrayList<>();
        ForgeBot.Benches blocks = new ForgeBot.Benches() {
            private BlockBench fresh(Makeup m) {
                if (anvil.hasPiece()) anvil.take(now(helper));
                BlockBench bench = new BlockBench(helper, player, anvil, forge, m);
                benches.add(bench);
                return bench;
            }

            @Override
            public ForgeBot.Bench bloom(int units, int slag, Makeup m) {
                BlockBench bench = fresh(m);
                anvil.put(Pieces.bloom(units, slag, MetalRecord.of(m, MetalRecord.MIXED)), now(helper));
                check(helper, bench.piece().equals(Blooms.of(units, slag)), "a bloom of " + units + " and " + slag + " should be the reference's");
                return bench;
            }

            @Override
            public ForgeBot.Bench welded(List<Stock> pile) {
                BlockBench bench = fresh(AnvilRule.pileMakeup(pile));
                for (Stock q : pile) use(helper, player, ANVIL, Stocks.item(q));
                check(helper, Stocks.isLoose(anvil.piece()) && Stocks.pile(anvil.piece()).equals(pile), "the bars should lie on the anvil as a loose pile");
                setTemp(helper, anvil, AnvilRule.weldWindow(pile)[0] + 10);
                blowNow(helper, player, ForgeRule.Kind.FACE, 5, 3, ForgeRule.Dir.PY, false);
                check(helper, !Stocks.isLoose(anvil.piece()) && bench.piece().equals(AnvilRule.welded(pile)), "one blow at a glistening heat should weld the pile into the reference's billet");
                check(helper, Pieces.metal(anvil.piece()).makeup().equals(AnvilRule.pileMakeup(pile)), "the welded billet should have the pile's makeup");
                return bench;
            }
        };
        List<String> got = ForgeBot.report(blocks), want = lines("/wrought/forge_bot_out.txt");
        for (int i = 0; i < Math.min(want.size(), got.size()); i++)
            check(helper, want.get(i).equals(got.get(i)), "forge_bot_out.txt line " + (i + 1) + ": got \"" + got.get(i) + "\" want \"" + want.get(i) + "\"");
        check(helper, want.size() == got.size(), "forge_bot_out.txt has " + want.size() + " lines, the bot printed " + got.size());
        for (BlockBench bench : benches) brokenOff[0] += bench.barsBroken;
        int bars = itemsOf(helper, SmithContent.BAR.get());
        check(helper, brokenOff[0] > 0 && bars == brokenOff[0], "every bar the bot broke off should lie there as an item: " + bars + " for " + brokenOff[0]);
        clearItems(helper);
        wrought.Wrought.LOGGER.info("[wrought] the forging bot repeated forge_bot_out.txt through the real blocks: {} lines, {} benches, {} bars broken off",
                got.size(), benches.size(), bars);
        helper.succeed();
    }

    static List<String> lines(String resource) {
        try (InputStream in = AnvilGameTests.class.getResourceAsStream(resource)) {
            if (in == null) throw new IllegalStateException(resource + " is missing");
            List<String> out = new ArrayList<>();
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line = reader.readLine(); line != null; line = reader.readLine()) out.add(line);
            return out;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Bar stock of soft iron on the anvil: a billet under the bar pattern with this many squares full and 10 units beside them. */
    static ItemStack barStock(GameTestHelper helper, int full, double tempC) {
        Piece p = new Piece(new wrought.smith.rule.Grid(), 0);
        for (int i = 0; i < full; i++) {
            int[] sq = AnvilRule.BAR_SQUARES[i];
            for (int y = sq[1]; y < sq[1] + AnvilRule.BAR_SIDE; y++)
                for (int x = sq[0]; x < sq[0] + AnvilRule.BAR_SIDE; x++) p.g.set(x, y, 2, 0, false);
        }
        for (int x = 0; x < 4; x++) p.g.set(x, 4, x < 2 ? 3 : 2, 0, false);
        ForgeRule.setPattern(p, Pattern.BARS);
        ItemStack stack = Pieces.bloom(1, 0, MetalRecord.of(SOFT, MetalRecord.MIXED));
        Pieces.write(stack, p);
        Pieces.setTemp(stack, tempC, now(helper));
        return stack;
    }

    /**
     * The quench is what arms the break. Bar stock that has only gone dark on the anvil takes an ordinary cold blow, and
     * so does quenched stock with no full square. Quenched stock with full squares breaks at the first blow on its
     * metal: a bar for each full square and one offcut with all the rest, nothing lost, no crack carried over. The fire
     * takes the quench off again.
     */
    static void theBreak(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 1.5, 2, 1.5);
        PieceBlockEntity anvil = anvil(helper, ANVIL);
        ForgeBlockEntity forge = litForge(helper, player);
        fillCauldron(helper);
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());

        // Gone dark on the anvil: a cold blow, and no break.
        anvil.put(barStock(helper, 2, 200), now(helper));
        int metal = Pieces.read(anvil.piece()).g.metal();
        check(helper, metal == 2 * AnvilRule.BAR_UNITS + 10, "the test's bar stock holds two bars and 10 over, got " + metal);
        List<BlowEvent> ev = blowNow(helper, player, ForgeRule.Kind.FACE, 1, 1, ForgeRule.Dir.PY, false).events();
        check(helper, has(ev, BlowEvent.Kind.COLD) && !has(ev, BlowEvent.Kind.BREAK) && Pieces.view(anvil.piece()).cold == 1, "dark and not quenched, it takes a cold blow, events " + Reference.json(ev));
        String said = Handling.lastSaid(player);
        check(helper, said.equals("Too cold. Strike it again and it will crack."), "a warning stands alone: with the bar line behind it, it runs off the screen; said \"" + said + "\"");

        // Quenched with no full square: still only a cold blow.
        anvil.take(now(helper));
        anvil.put(barStock(helper, 0, 900), now(helper));
        use(helper, player, ANVIL, tongs);
        use(helper, player, CAULDRON, tongs);
        use(helper, player, ANVIL, tongs);
        check(helper, Pieces.view(anvil.piece()).quenched, "the quench should mark the bar stock");
        ev = blowNow(helper, player, ForgeRule.Kind.FACE, 1, 4, ForgeRule.Dir.PY, false).events();
        check(helper, has(ev, BlowEvent.Kind.COLD) && !has(ev, BlowEvent.Kind.BREAK), "quenched with no full square, it takes a cold blow, events " + Reference.json(ev));

        // Quenched with two full squares, then back through the fire: the quench is off, and it does not break.
        anvil.take(now(helper));
        fillCauldron(helper);
        anvil.put(barStock(helper, 2, 900), now(helper));
        use(helper, player, ANVIL, tongs);
        use(helper, player, CAULDRON, tongs);
        check(helper, Pieces.view(TongsItem.held(tongs)).quenched && Pieces.isWorkpiece(TongsItem.held(tongs)), "quenched bar stock stays a workpiece, marked");
        use(helper, player, FORGE, tongs);
        use(helper, player, FORGE, tongs);
        check(helper, !Pieces.view(TongsItem.held(tongs)).quenched, "the fire takes the quench off");
        // Quenched again, a crack on it, and struck: it breaks.
        ItemStack held = TongsItem.held(tongs);
        Piece cracked = Pieces.read(held);
        cracked.crack = true;
        Pieces.write(held, cracked);
        Pieces.setTemp(held, 900, now(helper));
        TongsItem.setHeld(tongs, held);
        fillCauldron(helper);
        use(helper, player, CAULDRON, tongs);
        use(helper, player, ANVIL, tongs);
        check(helper, anvil.hasPiece() && AnvilRule.breaks(Pieces.read(anvil.piece())), "quenched with two full squares, the next blow should break it");
        // A blow off the metal breaks nothing.
        ev = blowNow(helper, player, ForgeRule.Kind.FACE, 11, 7, ForgeRule.Dir.PY, false).events();
        check(helper, !has(ev, BlowEvent.Kind.BREAK) && Pieces.isWorkpiece(anvil.piece()) && !Stocks.isLaid(anvil.piece()), "a blow that misses the metal breaks nothing, events " + Reference.json(ev));
        Handling.lastSaid(player);
        ev = blowNow(helper, player, ForgeRule.Kind.FACE, 1, 1, ForgeRule.Dir.PY, false).events();
        check(helper, ev.size() == 1 && ev.get(0).kind() == BlowEvent.Kind.BREAK && ev.get(0).amount() == 2 && ev.get(0).offcut() == 10, "it should break into 2 bars and an offcut of 10, events " + Reference.json(ev));
        String told = Handling.lastSaid(player);
        check(helper, told.equals("It breaks along the grooves: 2 bars, and an offcut of 10."), "the break says what it gave, said \"" + told + "\"");
        check(helper, itemsOf(helper, SmithContent.BAR.get()) == 2, "two bars should lie on the anvil, found " + itemsOf(helper, SmithContent.BAR.get()));
        ItemStack bar = items(helper).stream().map(ItemEntity::getItem).filter(Stocks::isBar).findFirst().orElseThrow();
        check(helper, Stocks.makeup(bar).equals(SOFT) && Stocks.read(bar).units() == AnvilRule.BAR_UNITS && bar.getHoverName().getString().equals("Bar of soft iron"),
                "a bar is 32 units of the stock's metal and named for it, got " + bar.getHoverName().getString());
        // The offcut lies alone: a billet to the hammer, an offcut to the hand, with no crack and no quench.
        check(helper, Stocks.isLaid(anvil.piece()), "the offcut should lie on the anvil as one piece laid alone");
        Piece offcut = Pieces.read(Stocks.billet(anvil.piece()));
        check(helper, offcut.equals(AnvilRule.lay(new Stock(10, SOFT))) && !offcut.crack && !offcut.quenched, "the offcut is a fresh billet: no crack and no quench carried over");
        ItemStack taken = use(helper, player, ANVIL, ItemStack.EMPTY);
        check(helper, Stocks.isOffcut(taken) && Stocks.read(taken).units() == 10 && !anvil.hasPiece(), "an empty hand takes the offcut as an offcut of 10, got " + taken);
        // A bar laid alone stays a bar until its first heat or blow: under a pattern, in the tongs, through a fire below
        // red and after a blow that misses, a hand still takes it back as a bar and it still goes on a pile.
        clearItems(helper);
        use(helper, player, ANVIL, Stocks.bar(SOFT, 1));
        check(helper, Stocks.isLaid(anvil.piece()), "a bar laid alone lies on the anvil");
        use(helper, player, ANVIL, new ItemStack(SmithContent.BAR_PATTERN.get()));
        check(helper, Pieces.view(anvil.piece()).pattern == Pattern.BARS && Stocks.isLaid(anvil.piece()), "a pattern laid on it leaves it the bar it was");
        use(helper, player, ANVIL, tongs);
        check(helper, Stocks.isLaid(TongsItem.held(tongs)), "the tongs carry it as it lies");
        use(helper, player, ANVIL, tongs);
        blowNow(helper, player, ForgeRule.Kind.FACE, 11, 7, ForgeRule.Dir.PY, false);
        check(helper, Stocks.isLaid(anvil.piece()), "a blow that misses it changes nothing");
        ItemStack back = use(helper, player, ANVIL, ItemStack.EMPTY);
        check(helper, Stocks.isBar(back) && Stocks.makeup(back).equals(SOFT) && !anvil.hasPiece(), "a hand takes it back as a bar, got " + back);
        use(helper, player, ANVIL, back);
        use(helper, player, ANVIL, new ItemStack(SmithContent.PICK_HEAD_PATTERN.get()));
        check(helper, Stocks.isLaid(anvil.piece()) && Pieces.view(anvil.piece()).pattern == Pattern.PICK_HEAD, "the pick pattern too leaves it the bar it was");
        use(helper, player, ANVIL, Stocks.bar(SOFT, 1));
        check(helper, Stocks.isLoose(anvil.piece()) && Pieces.view(anvil.piece()).pattern == null, "it still goes under a second piece as a pile, and the pile has no pattern");
        use(helper, player, ANVIL, ItemStack.EMPTY);
        // Its first heat makes it a billet for good.
        use(helper, player, ANVIL, tongs);
        ItemStack lifted = TongsItem.held(tongs);
        Pieces.setTemp(lifted, 900, now(helper));
        TongsItem.setHeld(tongs, lifted);
        use(helper, player, FORGE, tongs);
        use(helper, player, FORGE, tongs);
        check(helper, !Stocks.isLaid(TongsItem.held(tongs)) && Stocks.pile(TongsItem.held(tongs)) == null && Pieces.view(TongsItem.held(tongs)).heats == 1, "leaving the fire at red makes it a billet, with its first heat");
        TongsItem.setHeld(tongs, ItemStack.EMPTY);
        // And so does its first blow, a cold one included.
        use(helper, player, ANVIL, Stocks.bar(SOFT, 1));
        ev = blowNow(helper, player, ForgeRule.Kind.FACE, 5, 3, ForgeRule.Dir.PY, false).events();
        check(helper, has(ev, BlowEvent.Kind.COLD) && !Stocks.isLaid(anvil.piece()), "a cold blow makes it a billet too, events " + Reference.json(ev));
        Handling.lastSaid(player);
        ItemStack refused = use(helper, player, ANVIL, Stocks.bar(SOFT, 1));
        check(helper, refused.getCount() == 1 && Handling.lastSaid(player).equals("Only cold bars and offcuts pile. This piece has been worked."), "a billet takes no piece on top, and says why");
        anvil.take(now(helper));
        use(helper, player, ANVIL, Stocks.bar(SOFT, 1));
        setTemp(helper, anvil, 1100);
        ev = blowNow(helper, player, ForgeRule.Kind.FACE, 5, 3, ForgeRule.Dir.PY, false).events();
        check(helper, has(ev, BlowEvent.Kind.FACE) && !Stocks.isLaid(anvil.piece()) && Pieces.read(anvil.piece()).g.metal() == AnvilRule.BAR_UNITS,
                "one piece alone needs no weld: the first blow works it as a billet, events " + Reference.json(ev));
        // A bloom under the bar pattern does not break, quenched or not.
        anvil.take(now(helper));
        ItemStack bloom = Pieces.bloom(98, 22, MetalRecord.of(SOFT, MetalRecord.MIXED));
        Piece b = Pieces.read(bloom);
        ForgeRule.setPattern(b, Pattern.BARS);
        AnvilRule.quench(b);
        Pieces.write(bloom, b);
        Pieces.setTemp(bloom, 1350, now(helper));
        anvil.put(bloom, now(helper));
        Handling.lastSaid(player);
        ev = blowNow(helper, player, ForgeRule.Kind.FACE, 5, 3, ForgeRule.Dir.PY, false).events();
        check(helper, !has(ev, BlowEvent.Kind.BREAK), "a bloom does not break, events " + Reference.json(ev));
        check(helper, Handling.lastSaid(player).startsWith("Slag: "), "a bloom's first blow says where its slag must get to");
        blowNow(helper, player, ForgeRule.Kind.FACE, 5, 3, ForgeRule.Dir.PY, false);
        String barsToo = Handling.lastSaid(player);
        check(helper, barsToo.startsWith("Slag ") && barsToo.contains("Bars: 0 full") && barsToo.length() <= 50, "a bloom under the bar pattern reads the bar line too, said \"" + barsToo + "\"");
        helper.succeed();
    }

    /**
     * Only bars and offcuts go on a pile, only onto an empty anvil or a cold pile, up to 192 units and 12 pieces. An
     * empty hand takes the top piece back. One piece is not a pile; the second makes it one. The pile says what it
     * would be when welded. A loose pile takes no pattern and no blow but the weld, the tongs carry it whole, and a
     * broken anvil drops its pieces one by one.
     */
    static void pileRules(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 1.5, 2, 1.5);
        PieceBlockEntity anvil = anvil(helper, ANVIL);
        Makeup hard = SmithyCommand.HARD_STEEL, bog = SmithyCommand.BOG_IRON;
        // The first piece says what it is; the second brings the hint once; the third the pile's line with its weld line.
        Handling.lastSaid(player);
        ItemStack left = use(helper, player, ANVIL, Stocks.bar(SOFT, 2));
        check(helper, left.getCount() == 1 && Stocks.isLaid(anvil.piece()) && !Stocks.isLoose(anvil.piece()), "one bar leaves the hand and lies alone: not a pile");
        String told = Handling.lastSaid(player);
        check(helper, told.equals("Soft iron, about " + WorthRule.uses(SOFT) + " uses."), "one piece says its worth and no weld line, said \"" + told + "\"");
        use(helper, player, ANVIL, left);
        check(helper, Stocks.isLoose(anvil.piece()) && SmithHint.PILE.seenBy(player), "the second piece makes it a pile and brings the hint");
        told = Handling.lastSaid(player);
        check(helper, told.equals(MetalText.pileLine(Stocks.pile(anvil.piece())).getString()) && told.endsWith(" Can be welded."), "the second piece brings the pile's line too, said \"" + told + "\"");
        check(helper, anvil.piece().getHoverName().getString().equals("Pile of 2 pieces"), "a pile is named for its pieces, got " + anvil.piece().getHoverName().getString());
        Handling.lastSaid(player);
        use(helper, player, ANVIL, Stocks.bar(hard, 1));
        List<Stock> pile = Stocks.pile(anvil.piece());
        check(helper, pile.equals(List.of(new Stock(32, SOFT), new Stock(32, SOFT), new Stock(32, hard))), "the pile keeps its pieces in order, got " + pile);
        told = Handling.lastSaid(player);
        check(helper, told.equals(MetalText.pileLine(pile).getString()) && told.endsWith(" Can be welded.") || told.endsWith(" Hard to weld: a narrow heat.") || told.endsWith(" Will not weld without burning a piece."),
                "each piece put on brings the pile's line with its weld line, said \"" + told + "\"");
        Piece grid = Pieces.read(anvil.piece());
        check(helper, grid.g.equals(AnvilRule.pileGrid(96)) && Pieces.metal(anvil.piece()).makeup().equals(AnvilRule.pileMakeup(pile)), "the pile is drawn as the reference's stacks and reads as the makeup a weld would give");
        // No pattern, no blow but the weld, and a cold blow on it harms nothing.
        use(helper, player, ANVIL, new ItemStack(SmithContent.PICK_HEAD_PATTERN.get()));
        check(helper, Pieces.view(anvil.piece()).pattern == null && Handling.lastSaid(player).equals("Weld the pile first: it takes no pattern loose."), "a loose pile takes no pattern");
        blowNow(helper, player, ForgeRule.Kind.FACE, 5, 3, ForgeRule.Dir.PY, false);
        told = Handling.lastSaid(player);
        Piece after = Pieces.read(anvil.piece());
        check(helper, told.equals("Not welded: the glisten had gone. Heat it a breath longer.") && Stocks.isLoose(anvil.piece()) && after.equals(grid),
                "a blow on a cold pile only says so: nothing lost, no cold blow, still loose; said \"" + told + "\"");
        // Things that are not bars or offcuts do not go on, and a billet is refused by a pile.
        ItemStack ingot = use(helper, player, ANVIL, new ItemStack(Items.IRON_INGOT));
        check(helper, ingot.getCount() == 1 && Stocks.pile(anvil.piece()).size() == 3, "an iron ingot does not go on a pile");
        // An empty hand takes the top piece back.
        ItemStack top = use(helper, player, ANVIL, ItemStack.EMPTY);
        check(helper, Stocks.isBar(top) && Stocks.makeup(top).equals(hard) && Stocks.pile(anvil.piece()).size() == 2, "an empty hand takes the top piece, got " + top);
        // Offcuts pile too. Full is 192 units or 12 pieces.
        use(helper, player, ANVIL, Stocks.offcut(100, bog));
        check(helper, AnvilRule.pileUnits(Stocks.pile(anvil.piece())) == 164, "an offcut goes on the pile");
        Handling.lastSaid(player);
        ItemStack over = use(helper, player, ANVIL, Stocks.bar(SOFT, 1));
        check(helper, over.getCount() == 1 && Handling.lastSaid(player).equals("The pile is full.") && AnvilRule.pileUnits(Stocks.pile(anvil.piece())) == 164, "a piece that takes the pile past 192 units is refused");
        // A hot pile takes no more pieces and gives none back.
        use(helper, player, ANVIL, ItemStack.EMPTY);
        setTemp(helper, anvil, 700);
        Handling.lastSaid(player);
        ItemStack hot = use(helper, player, ANVIL, Stocks.bar(SOFT, 1));
        check(helper, hot.getCount() == 1 && Handling.lastSaid(player).equals("Too hot to pile."), "a hot pile takes no piece");
        // The tongs carry the pile whole, in order.
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        use(helper, player, ANVIL, tongs);
        ItemStack carried = TongsItem.held(tongs);
        check(helper, !anvil.hasPiece() && Stocks.isLoose(carried) && Stocks.pile(carried).equals(List.of(new Stock(32, SOFT), new Stock(32, SOFT))), "the tongs carry a loose pile as one item with its pieces in order");
        use(helper, player, ANVIL, tongs);
        // A broken anvil drops the pieces one by one.
        setTemp(helper, anvil, 20);
        use(helper, player, ANVIL, Stocks.offcut(7, bog));
        helper.getLevel().destroyBlock(helper.absolutePos(ANVIL), true);
        int bars = itemsOf(helper, SmithContent.BAR.get()), offcuts = itemsOf(helper, SmithContent.OFFCUT.get());
        check(helper, bars == 2 && offcuts == 1 && itemsOf(helper, SmithContent.WORKPIECE_ITEM.get()) == 0, "a broken anvil drops the pile as its pieces: " + bars + " bars, " + offcuts + " offcuts");
        clearItems(helper);
        helper.succeed();
    }

    /**
     * The whole weld, in real time: three bars piled by hand, carried to a blown fire, heated until every piece
     * glistens, carried back and welded with one blow. Lifted before the glisten it does not weld, and nothing is lost.
     * The loose pile takes no scale and counts no heats; welded, its heats start at 1.
     */
    static void heatAndWeld(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 1.5, 2, 1.5);
        PieceBlockEntity anvil = anvil(helper, ANVIL);
        ForgeBlockEntity forge = litForge(helper, player);
        BlockPos bellows = new BlockPos(0, 1, 0);
        helper.setBlock(bellows, SmithContent.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, Direction.SOUTH));
        helper.setBlock(bellows.above(), Blocks.LEVER.defaultBlockState().setValue(FaceAttachedHorizontalDirectionalBlock.FACE, AttachFace.FLOOR));
        helper.pullLever(bellows.above());
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        List<Stock> pile = List.of(new Stock(32, SOFT), new Stock(32, SOFT), new Stock(32, SmithyCommand.HARD_STEEL));
        int[] window = AnvilRule.weldWindow(pile);
        // Soft iron welds hottest and hard steel burns first: under 60 °C lies between, so this pile reads "Hard to weld".
        check(helper, AnvilRule.weldLine(pile) == AnvilRule.WeldLine.HARD && MetalText.pileLine(pile).getString().endsWith("Hard to weld: a narrow heat."),
                "two soft bars and a hard steel bar are hard to weld, window " + window[0] + " to " + window[1]);
        SmithGameTests.Script script = new SmithGameTests.Script(helper);
        script.then(() -> {
            for (Stock q : pile) use(helper, player, ANVIL, Stocks.item(q));
            check(helper, Stocks.isLoose(anvil.piece()), "three bars make a pile");
            use(helper, player, ANVIL, tongs);
            use(helper, player, FORGE, tongs);
            check(helper, forge.hasPiece() && Stocks.isLoose(forge.piece()), "the tongs put the loose pile in the fire");
        });
        // Too soon: only some of the pieces glisten. The blow says so and the pile stays loose.
        double soft = WorthRule.weldC(SOFT), hard = WorthRule.weldC(SmithyCommand.HARD_STEEL);
        double first = Math.min(soft, hard), last = Math.max(soft, hard);
        check(helper, last == window[0] && last - first > 40, "the two metals glisten at different heats: " + soft + " and " + hard);
        script.when(() -> forge.pieceTemp(now(helper)) >= first + 15, () -> {
            double temp = forge.pieceTemp(now(helper));
            check(helper, temp < last, "the fire should not have run past the hotter weld heat yet: " + temp);
            int glisten = ForgeBlockEntity.glistening(forge.piece(), temp);
            check(helper, glisten > 0 && glisten < 3, "at " + temp + " some pieces glisten and some are dry, got " + glisten);
            String line = Piling.surfaceLine(pile, temp).getString();
            check(helper, line.equals(glisten + " of 3 pieces glisten"), "the readout counts the glistening pieces, read \"" + line + "\"");
            use(helper, player, FORGE, tongs);
            Piece carried = Pieces.view(TongsItem.held(tongs));
            check(helper, carried.heats == 0 && !carried.scaleDue, "a loose pile counts no heat and takes no scale");
            use(helper, player, ANVIL, tongs);
            Handling.lastSaid(player);
            blowNow(helper, player, ForgeRule.Kind.FACE, 5, 3, ForgeRule.Dir.PY, false);
            String told = Handling.lastSaid(player);
            check(helper, told.equals("Not welded: the glisten had gone. Heat it a breath longer.") && Stocks.isLoose(anvil.piece()) && Stocks.pile(anvil.piece()).equals(pile),
                    "struck too cold, the pile stays loose and whole; said \"" + told + "\"");
            use(helper, player, ANVIL, tongs);
            use(helper, player, FORGE, tongs);
        });
        // Every piece glistens: a little past the hotter weld heat, so the walk to the anvil does not lose it.
        script.when(() -> forge.pieceTemp(now(helper)) >= window[0] + 25, () -> {
            double temp = forge.pieceTemp(now(helper));
            check(helper, temp < window[1], "the pile should not be burning yet: " + temp + " against " + window[1]);
            check(helper, Piling.surfaceLine(pile, temp).getString().startsWith("Every piece glistens"), "every piece glistens, read \"" + Piling.surfaceLine(pile, temp).getString() + "\"");
            use(helper, player, FORGE, tongs);
            use(helper, player, ANVIL, tongs);
        });
        // One second of walking later it still glistens, and one blow welds it.
        script.after(20, () -> {
            double temp = anvil.pieceTemp(now(helper));
            check(helper, temp >= window[0], "a second after the fire the pile should still glisten: " + temp + " against " + window[0]);
            Handling.lastSaid(player);
            blowNow(helper, player, ForgeRule.Kind.FACE, 5, 3, ForgeRule.Dir.PY, false);
            String told = Handling.lastSaid(player);
            Piece welded = Pieces.read(anvil.piece());
            check(helper, told.equals("Welded.") && !Stocks.isLoose(anvil.piece()) && Stocks.pile(anvil.piece()) == null, "one blow welds it; said \"" + told + "\"");
            check(helper, welded.equals(AnvilRule.welded(pile)) && welded.heats == 1 && welded.g.metal() == 96, "the weld is the reference's billet: 96 units, heats at 1");
            Makeup made = Pieces.metal(anvil.piece()).makeup();
            check(helper, made.equals(AnvilRule.pileMakeup(pile)) && made.c() == (50 + 50 + 770) / 3, "its makeup is the pile's by weight: carbon " + made.c());
            check(helper, anvil.piece().getHoverName().getString().startsWith("Billet of "), "it is a billet now, named " + anvil.piece().getHoverName().getString());
            // And it forges: the next blow moves metal.
            List<BlowEvent> ev = blowNow(helper, player, ForgeRule.Kind.FACE, 5, 3, ForgeRule.Dir.PY, false).events();
            check(helper, has(ev, BlowEvent.Kind.FACE), "the welded billet forges like any billet, events " + Reference.json(ev));
        });
        script.start();
    }

    /**
     * In the fire each piece of a pile burns by its own metal: a unit a second from every piece at or above its own
     * burn heat, and nothing from a piece below it.
     */
    static void pileBurns(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 1.5, 2, 1.5);
        ForgeBlockEntity forge = litForge(helper, player);
        BlockPos bellows = new BlockPos(0, 1, 0);
        helper.setBlock(bellows, SmithContent.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, Direction.SOUTH));
        helper.setBlock(bellows.above(), Blocks.LEVER.defaultBlockState().setValue(FaceAttachedHorizontalDirectionalBlock.FACE, AttachFace.FLOOR));
        helper.pullLever(bellows.above());
        Makeup hard = SmithyCommand.HARD_STEEL;
        List<Stock> pile = List.of(new Stock(32, SOFT), new Stock(32, hard));
        int burnHard = WorthRule.burnC(hard), burnSoft = WorthRule.burnC(SOFT);
        check(helper, burnHard + 40 < burnSoft, "hard steel burns well before soft iron: " + burnHard + " and " + burnSoft);
        SmithGameTests.Script script = new SmithGameTests.Script(helper);
        script.after(3, () -> {
            ItemStack stack = Stocks.pileStack(pile);
            Pieces.setTemp(stack, burnHard - 30, now(helper));
            forge.put(stack, now(helper));
        });
        Handling.SCRIPTED.add(player);
        script.when(() -> {
            List<Stock> left = Stocks.pile(forge.piece());
            return left != null && left.size() == 2 && left.get(1).units() <= 29;
        }, () -> {
            // Those near were told once that it burns (spec 20.5): by now it has burnt for three seconds.
            String burning = Handling.lastSaid(player);
            check(helper, burning.equals("The iron is burning in the fire: 1 lost a second."), "a pile that starts to burn says so, said \"" + burning + "\"");
            List<Stock> left = Stocks.pile(forge.piece());
            double temp = forge.pieceTemp(now(helper));
            check(helper, temp >= burnHard && temp < burnSoft, "the fire is between the two burn heats: " + temp);
            check(helper, left.get(0).equals(new Stock(32, SOFT)) && left.get(1).makeup().equals(hard), "only the hard steel bar burns, pile " + left);
            check(helper, Pieces.read(forge.piece()).g.metal() == AnvilRule.pileUnits(left), "the pile's shape follows what is left of it");
            String line = Piling.surfaceLine(left, temp).getString();
            check(helper, line.endsWith("one is burning"), "the readout says a piece is burning, read \"" + line + "\"");
        });
        script.start();
    }

    /**
     * The four anvil hints, each once for a player: the first blow on a bloom, the bar pattern first laid, a second
     * piece on a pile, and a bloom or bar worth under 100 uses first held.
     */
    static void hints(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 1.5, 2, 1.5);
        PieceBlockEntity anvil = anvil(helper, ANVIL);
        for (SmithHint hint : SmithHint.values()) check(helper, !hint.seenBy(player), "a new player has seen no hint: " + hint);
        check(helper, SmithHint.SLAG.line().getString().equals("Strike the slag at white or yellow heat. At orange a bloom crumbles.")
                && SmithHint.BARS.line().getString().equals("Fill a square until its border is green. Quench, then strike once.")
                && SmithHint.PILE.line().getString().equals("Heat the pile until every piece glistens, then strike at once.")
                && SmithHint.BRITTLE.line().getString().equals("Too brittle alone. Smelt it again with clean ore, or pile it with clean bars."), "the hints read as the spec writes them");
        // The brittle hint is 76 characters: Design has not reworded it yet (asked 25 Dec).
        for (SmithHint hint : SmithHint.values()) check(helper, hint == SmithHint.BRITTLE || hint.line().getString().length() <= Handling.LINE_MAX, "a hint is 68 characters at most: " + hint);
        // The first blow on a bloom.
        ItemStack bloom = SmithyCommand.anvilBloom();
        Pieces.setTemp(bloom, 1350, now(helper));
        anvil.put(bloom, now(helper));
        blowNow(helper, player, ForgeRule.Kind.FACE, 5, 3, ForgeRule.Dir.PY, false);
        check(helper, SmithHint.SLAG.seenBy(player) && !SmithHint.BARS.seenBy(player), "the first blow on a bloom brings the slag hint");
        // The bar pattern first laid: the hint; the second time, the bar line.
        use(helper, player, ANVIL, new ItemStack(SmithContent.BAR_PATTERN.get()));
        check(helper, SmithHint.BARS.seenBy(player) && Pieces.view(anvil.piece()).pattern == Pattern.BARS, "the bar pattern first laid brings its hint");
        anvil.take(now(helper));
        anvil.put(barStock(helper, 1, 900), now(helper));
        Piece p = Pieces.read(anvil.piece());
        p.pattern = null;
        ItemStack plain = anvil.piece().copy();
        Pieces.write(plain, p);
        anvil.update(plain);
        Handling.lastSaid(player);
        use(helper, player, ANVIL, new ItemStack(SmithContent.BAR_PATTERN.get()));
        String told = Handling.lastSaid(player);
        check(helper, told.equals("Bars: 1 full. Next: 4 of 16. Over: 10."), "laid again it reads the bar line, said \"" + told + "\"");
        // After every blow under the bar pattern, the line.
        blowNow(helper, player, ForgeRule.Kind.FACE, 1, 4, ForgeRule.Dir.PY, false);
        told = Handling.lastSaid(player);
        check(helper, told.startsWith("Bars: 1 full."), "every blow under the bar pattern ends with the bar line, said \"" + told + "\"");
        anvil.take(now(helper));
        // A second piece on a pile.
        use(helper, player, ANVIL, Stocks.bar(SOFT, 1));
        check(helper, !SmithHint.PILE.seenBy(player), "one piece is not a pile: no hint yet");
        use(helper, player, ANVIL, Stocks.bar(SOFT, 1));
        check(helper, SmithHint.PILE.seenBy(player), "the second piece brings the pile hint");
        // Too brittle alone: under 100 uses.
        Makeup bog = SmithyCommand.BOG_IRON;
        check(helper, WorthRule.uses(bog) < 100 && WorthRule.uses(SOFT) >= 100 && WorthRule.uses(SmithyCommand.HARD_STEEL) >= 100,
                "of the kit's metals only bog iron is worth under 100 uses: " + WorthRule.uses(bog) + ", " + WorthRule.uses(SOFT) + ", " + WorthRule.uses(SmithyCommand.HARD_STEEL));
        // First held, in the hand or in tongs there: clean iron brings nothing, the bog-iron bar brings the hint.
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, Stocks.bar(SOFT, 1));
        check(helper, !SmithHint.STOCK.seenBy(player), "no bar has been held yet");
        SmithHint.held(player);
        // A bar first held says what bars are for (spec 18.3), once.
        check(helper, SmithHint.STOCK.seenBy(player) && Handling.lastHint(player).equals("Three bars make a pick head. Stack them cold on the anvil and weld."),
                "a bar first held brings the hint on bars, hinted \"" + Handling.lastHint(player) + "\"");
        // One hint at a time: the brittle hint waits while this one is up. The test cannot wait, so it forgets the time.
        player.getPersistentData().remove(SmithHint.STOCK_AT);
        ItemStack carrying = new ItemStack(SmithContent.TONGS.get());
        TongsItem.setHeld(carrying, SmithyCommand.anvilBloom());
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, carrying);
        SmithHint.held(player);
        check(helper, !SmithHint.BRITTLE.seenBy(player), "clean iron in the hand or in the tongs brings no brittle hint");
        TongsItem.setHeld(carrying, Pieces.bloom(98, 22, MetalRecord.of(bog, MetalRecord.MIXED)));
        SmithHint.held(player);
        check(helper, SmithHint.BRITTLE.seenBy(player) && Handling.lastHint(player).equals(SmithHint.BRITTLE.line().getString()), "a brittle bloom in the tongs brings the hint, hinted \"" + Handling.lastHint(player) + "\"");
        SmithHint.reset(player);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, Stocks.bar(bog, 1));
        SmithHint.held(player);
        check(helper, SmithHint.STOCK.seenBy(player) && !SmithHint.BRITTLE.seenBy(player), "a bog-iron bar first held brings the hint on bars first, and the brittle hint waits");
        player.getPersistentData().remove(SmithHint.STOCK_AT);
        SmithHint.held(player);
        check(helper, SmithHint.BRITTLE.seenBy(player), "a bog-iron bar in the hand brings the brittle hint next");
        check(helper, SmithHint.brittle(Stocks.bar(bog, 1)) && !SmithHint.brittle(Stocks.bar(SOFT, 1)) && !SmithHint.brittle(SmithyCommand.anvilBloom())
                && SmithHint.brittle(Pieces.bloom(98, 22, MetalRecord.of(bog, MetalRecord.MIXED))), "a bloom or bar worth under 100 uses is too brittle alone");
        helper.succeed();
    }

    /** The anvil kit: the smithy's kit, and with it the bar pattern, the feel-check bloom, a bog-iron bar and a hard-steel bar. */
    static void kit(GameTestHelper helper) {
        List<ItemStack> kit = SmithyCommand.anvilKit();
        // What the anvil loop needs and nothing of the bloomery (spec 19.6).
        check(helper, kit.size() == 14 && kit.stream().noneMatch(s -> s.is(wrought.bloomery.BloomeryContent.HEARTH_ITEM.get()) || s.is(wrought.bloomery.BloomeryContent.SHAFT_ITEM.get())
                || s.is(Items.STONE_PICKAXE) || s.is(Items.TORCH)), "the anvil kit holds nothing of the bloomery: " + kit);
        check(helper, kit.stream().filter(s -> s.is(SmithContent.TONGS.get())).count() == 1 && kit.stream().anyMatch(s -> s.is(SmithContent.STONE_HAMMER.get())) && kit.stream().anyMatch(s -> s.is(SmithContent.PUNCH.get()))
                && kit.stream().anyMatch(s -> s.is(Items.FLINT_AND_STEEL)) && kit.stream().anyMatch(s -> s.is(Items.WATER_BUCKET)) && kit.stream().anyMatch(s -> s.is(wrought.bloomery.BloomeryContent.SMITHS_NOTES.get())),
                "the anvil kit holds the tools, the lighter, water and the notes");
        check(helper, kit.stream().filter(s -> s.is(SmithContent.BAR_PATTERN.get())).count() == 1 && kit.stream().filter(s -> s.is(SmithContent.PICK_HEAD_PATTERN.get())).count() == 1, "one bar pattern and one pick pattern");
        List<ItemStack> blooms = kit.stream().filter(Pieces::isWorkpiece).toList();
        check(helper, blooms.size() == 1, "one bloom");
        Piece bloom = Pieces.read(blooms.get(0));
        check(helper, bloom.isBloom() && bloom.g.metal() == 150 && bloom.g.slagTotal() == 34 && Pieces.metal(blooms.get(0)).makeup().equals(SOFT), "150 units of soft iron with 34 of slag, got " + bloom.g.metal() + " and " + bloom.g.slagTotal());
        check(helper, AnvilRule.barsPromised(bloom.g.metal()) == 4, "the bloom is enough for 4 bars");
        List<ItemStack> bars = kit.stream().filter(Stocks::isBar).toList();
        // Five bars in all (spec 20.3, 21.3): the bog-iron bar, the hard-steel bar, and three of soft iron, so the weld can always be reached.
        check(helper, bars.size() == 3 && bars.get(0).getCount() == 1 && bars.get(1).getCount() == 1 && bars.get(2).getCount() == 3 && Stocks.makeup(bars.get(2)).equals(SOFT), "a bog-iron bar, a hard-steel bar and three soft-iron bars");
        check(helper, kit.stream().filter(s -> s.is(Items.CHARCOAL)).mapToInt(ItemStack::getCount).sum() == 64, "64 charcoal");
        check(helper, bars.get(0).getHoverName().getString().equals("Bar of phosphoric iron") && bars.get(1).getHoverName().getString().equals("Bar of hard steel"),
                "a bog-iron bar and a hard-steel bar, got " + bars.get(0).getHoverName().getString() + " and " + bars.get(1).getHoverName().getString());
        check(helper, Stocks.makeup(bars.get(0)).p() == 1210 && Stocks.makeup(bars.get(1)).c() == 770, "bog iron holds 1.21% phosphorus and hard steel 0.77% carbon");
        // Bars of one makeup stack; bars of different makeup do not.
        check(helper, ItemStack.isSameItemSameComponents(Stocks.bar(SOFT, 1), Stocks.bar(SOFT, 1)) && !ItemStack.isSameItemSameComponents(bars.get(0), bars.get(1)) && Stocks.bar(SOFT, 1).getMaxStackSize() == 16,
                "bars of the same makeup stack to 16, others do not");
        check(helper, Stocks.offcut(58, SOFT).getMaxStackSize() == 1 && Stocks.isBar(Stocks.item(new Stock(32, SOFT))) && Stocks.isOffcut(Stocks.item(new Stock(33, SOFT))), "an offcut does not stack");
        helper.succeed();
    }

    private static String said(Player player) {
        return Handling.lastSaid(player);
    }

    /**
     * Spec 18.1 to 18.3: a tool pattern's count line after a blow that said nothing else and when it is laid, too
     * little metal told with its numbers, and no line over 68 characters.
     */
    static void countLines(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 1.5, 2, 1.5);
        PieceBlockEntity anvil = anvil(helper, ANVIL);
        ItemStack pick = new ItemStack(SmithContent.PICK_HEAD_PATTERN.get());
        // A billet with metal enough: laying the pick pattern reads the count line, and so does a blow with no words of its own.
        anvil.put(SmithGameTests.billetAt(helper, 1100), now(helper));
        said(player);
        use(helper, player, ANVIL, pick);
        Piece p = Pieces.view(anvil.piece());
        String want = "Pick head: " + p.pattern.filled(p.g) + " of 32. Rough from 28.";
        String told = said(player);
        check(helper, p.pattern.filled(p.g) < 28 && told.equals(want), "the pick pattern laid reads its count line \"" + want + "\", said \"" + told + "\"");
        List<BlowEvent> ev = blowNow(helper, player, ForgeRule.Kind.FACE, 5, 3, ForgeRule.Dir.PY, false).events();
        p = Pieces.view(anvil.piece());
        told = said(player);
        check(helper, told.equals("Pick head: " + p.pattern.filled(p.g) + " of 32. Rough from 28."), "a blow that says nothing else ends with the count line, said \"" + told + "\", events " + Reference.json(ev));
        // A blow with words of its own shows them alone.
        setTemp(helper, anvil, 20);
        blowNow(helper, player, ForgeRule.Kind.FACE, 5, 3, ForgeRule.Dir.PY, false);
        told = said(player);
        check(helper, told.equals("Too cold. Strike it again and it will crack."), "a blow's own words show alone, said \"" + told + "\"");
        anvil.take(now(helper));
        // From Rough on the line names the grade; with squares enough and an eye to punch it says so.
        Piece fine = Pieces.read(SmithGameTests.fineBilletAt(helper, 900));
        check(helper, BlowFeedback.countLine(fine).getString().equals("Pick head: 32 of 32. Fine."), "a full outline reads Fine, got " + BlowFeedback.countLine(fine).getString());
        fine.g.set(1, 3, 1, 0, false);
        fine.g.set(2, 3, 1, 0, false);
        check(helper, BlowFeedback.countLine(fine).getString().equals("Pick head: 30 of 32. Sound."), "30 of 32 reads Sound, got " + BlowFeedback.countLine(fine).getString());
        fine.g.set(5, 4, 2, 0, false);
        check(helper, BlowFeedback.countLine(fine).getString().equals("Pick head: 30 of 32. Punch the eye."), "an eye still to punch is said, got " + BlowFeedback.countLine(fine).getString());
        // Too little metal: a bar is told to pile more on, a worked billet gets the numbers alone. The need is the Fine need, 66.
        use(helper, player, ANVIL, Stocks.bar(SOFT, 1));
        said(player);
        use(helper, player, ANVIL, pick);
        told = said(player);
        check(helper, told.equals("Not enough metal: 32 of 66. Pile more bars on it and weld."), "a bar under the pick pattern says what to do, said \"" + told + "\"");
        // A second cold bar still goes onto it and makes a pile.
        use(helper, player, ANVIL, Stocks.bar(SOFT, 1));
        check(helper, Stocks.isLoose(anvil.piece()), "a second cold bar goes onto a lone cold bar, pattern or not");
        anvil.take(now(helper));
        anvil.put(Stocks.billet(Stocks.pileStack(List.of(new Stock(50, SOFT)))), now(helper));
        said(player);
        use(helper, player, ANVIL, pick);
        told = said(player);
        check(helper, told.equals("Not enough metal for this shape: 50 of 66."), "a worked billet gets the numbers alone, said \"" + told + "\"");
        // A hot worked piece refuses a bar with the reason that applies.
        setTemp(helper, anvil, 900);
        ItemStack kept = use(helper, player, ANVIL, Stocks.bar(SOFT, 1));
        told = said(player);
        check(helper, kept.getCount() == 1 && told.equals("Too hot to pile."), "a hot piece says it is too hot to pile, said \"" + told + "\"");
        // The pile's line is 68 characters at most, whatever the metals: a long label drops the uses.
        Makeup foul = new Makeup(1300, 1210, 400, 0, 0);
        for (List<Stock> pile : List.of(List.of(new Stock(32, SOFT), new Stock(32, SmithyCommand.HARD_STEEL)), List.of(new Stock(32, foul), new Stock(32, foul)),
                List.of(new Stock(32, SmithyCommand.BOG_IRON), new Stock(32, SmithyCommand.BOG_IRON)))) {
            String line = MetalText.pileLine(pile).getString();
            check(helper, line.length() <= Handling.LINE_MAX && line.contains(" pile"), "a pile's line is 68 characters at most: \"" + line + "\"");
        }
        String steel = MetalText.pileLine(List.of(new Stock(32, STEEL), new Stock(32, STEEL))).getString();
        check(helper, steel.equals("Steel pile, about " + WorthRule.uses(STEEL) + " uses. Can be welded."), "the pile's line is label, worth and weld line, got \"" + steel + "\"");
        helper.succeed();
    }

    /** Spec 18.4: the bellows answer a click and each switch, charcoal answers when it is added, and a low fire shows it and says it once. */
    static void forgeAnswers(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 1.5, 2, 1.5);
        // A scripted player is in no level's list: it is told with those near all the same.
        Handling.SCRIPTED.add(player);
        ForgeBlockEntity forge = SmithGameTests.forge(helper, FORGE);
        BlockPos bellows = new BlockPos(0, 1, 0);
        helper.setBlock(bellows, SmithContent.BELLOWS.get().defaultBlockState().setValue(BellowsBlock.FACING, Direction.SOUTH));
        said(player);
        use(helper, player, bellows, ItemStack.EMPTY);
        String told = said(player);
        check(helper, told.equals("The bellows need a lever or a redstone signal."), "a click on bellows with no lever says what they need, said \"" + told + "\"");
        helper.setBlock(bellows.above(), Blocks.LEVER.defaultBlockState().setValue(FaceAttachedHorizontalDirectionalBlock.FACE, AttachFace.FLOOR));
        use(helper, player, bellows, new ItemStack(SmithContent.TONGS.get()));
        told = said(player);
        check(helper, told.equals("The bellows work by the lever beside them."), "a click on bellows with a lever points at it, said \"" + told + "\"");
        check(helper, !helper.getBlockState(bellows).getValue(BellowsBlock.POWERED), "the click switches nothing");
        helper.pullLever(bellows.above());
        told = said(player);
        check(helper, helper.getBlockState(bellows).getValue(BellowsBlock.POWERED) && told.equals("Bellows on."), "the switch answers, said \"" + told + "\"");
        helper.pullLever(bellows.above());
        told = said(player);
        check(helper, !helper.getBlockState(bellows).getValue(BellowsBlock.POWERED) && told.equals("Bellows off."), "and answers again, said \"" + told + "\"");
        // Charcoal always answers.
        forge.setCharcoal(4);
        ItemStack left = use(helper, player, FORGE, new ItemStack(Items.CHARCOAL, 2));
        told = said(player);
        check(helper, left.getCount() == 1 && told.equals("Charcoal: 5 of 16."), "charcoal added answers with the count, said \"" + told + "\"");
        forge.setCharcoal(ForgeBlockEntity.MAX_CHARCOAL);
        left = use(helper, player, FORGE, new ItemStack(Items.CHARCOAL, 2));
        told = said(player);
        check(helper, left.getCount() == 2 && told.equals("The forge is full of charcoal."), "a full forge says so, said \"" + told + "\"");
        // A low fire: under a quarter of its charcoal the bed dims, and it is said once.
        forge.setCharcoal(4);
        use(helper, player, FORGE, new ItemStack(Items.FLINT_AND_STEEL));
        said(player);
        BlockPos abs = helper.absolutePos(FORGE);
        check(helper, forge.lit() && !helper.getBlockState(FORGE).getValue(ForgeBlock.LOW) && helper.getLevel().getBlockState(abs).getLightEmission(helper.getLevel(), abs) == 10, "a quarter of its charcoal is not yet low");
        forge.setCharcoal(3);
        told = said(player);
        check(helper, helper.getBlockState(FORGE).getValue(ForgeBlock.LOW) && forge.fire() == ForgeBlock.Fire.GENTLE && told.equals("The fire burns low. Add charcoal."),
                "under a quarter the fire is low and says so, said \"" + told + "\"");
        check(helper, helper.getLevel().getBlockState(abs).getLightEmission(helper.getLevel(), abs) == ForgeBlock.LOW_LIGHT, "a low fire is dimmer");
        forge.setCharcoal(2);
        check(helper, said(player).isEmpty(), "it is said once, not again as the fire sinks");
        use(helper, player, FORGE, new ItemStack(Items.CHARCOAL));
        use(helper, player, FORGE, new ItemStack(Items.CHARCOAL));
        check(helper, !helper.getBlockState(FORGE).getValue(ForgeBlock.LOW) && said(player).equals("Charcoal: 4 of 16."), "charcoal brings the fire back up");
        check(helper, Component.translatable("smith.wrought.forge.burnt_out").getString().equals("The fire is out."), "a fire that dies says it is out");
        helper.succeed();
    }

    /** Spec 18.5 and 18.6: the quench says what the piece now is, the grindstone answers and keeps its screen shut, and the kit command clears plants and names what is in its way. */
    static void wayOut(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 1.5, 2, 1.5);
        fillCauldron(helper);
        // The quench: an unfinished head says how far it is; bar stock says what the break will give.
        ItemStack billet = SmithGameTests.billetAt(helper, 900);
        Piece p = Pieces.read(billet);
        ForgeRule.setPattern(p, Pattern.PICK_HEAD);
        Pieces.write(billet, p);
        int filled = p.pattern.filled(p.g);
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        TongsItem.setHeld(tongs, billet);
        said(player);
        use(helper, player, CAULDRON, tongs);
        String told = said(player);
        check(helper, filled < 28 && told.equals("Not a pick head yet: " + filled + " of 32. Rough from 28. Heat it and go on."), "an unfinished head quenched says how far it is, said \"" + told + "\"");
        // A head graded Rough says the word once.
        ItemStack roughBillet = SmithGameTests.fineBilletAt(helper, 900);
        Piece rough = Pieces.read(roughBillet);
        for (int x = 1; x <= 4; x++) rough.g.set(x, 3, 1, 0, false);
        Pieces.write(roughBillet, rough);
        ItemStack roughTongs = new ItemStack(SmithContent.TONGS.get());
        TongsItem.setHeld(roughTongs, roughBillet);
        fillCauldron(helper);
        use(helper, player, CAULDRON, roughTongs);
        told = said(player);
        check(helper, told.equals("Pick head, Rough. Sneak and right-click to stow it."), "a Rough head is named once, said \"" + told + "\"");
        fillCauldron(helper);
        // The same piece at the grindstone, in the tongs and in the hand.
        RoughHeadItem.answer(player, tongs);
        told = said(player);
        check(helper, told.equals("Not a head yet: " + filled + " of 32. Forge it further."), "the grindstone says it is not a head yet, said \"" + told + "\"");
        for (int[] c : new int[][] {{2, 2}, {1, 1}, {0, 0}}) {
            fillCauldron(helper);
            TongsItem.setHeld(tongs, barStock(helper, c[0], 900));
            use(helper, player, CAULDRON, tongs);
            told = said(player);
            String want = c[0] == 0 ? "Quenched, and no square is full yet." : c[0] == 1 ? "Quenched. One blow breaks off 1 bar." : "Quenched. One blow breaks off 2 bars.";
            check(helper, told.equals(want), "bar stock quenched with " + c[0] + " full squares says \"" + want + "\", said \"" + told + "\"");
        }
        // A head: hot in the tongs it must be quenched, cold in the tongs it must be taken in the hand.
        TongsItem.setHeld(tongs, SmithGameTests.fineBilletAt(helper, 900));
        RoughHeadItem.answer(player, tongs);
        told = said(player);
        check(helper, told.equals("Quench it first."), "a hot piece that meets its pattern is told to quench, said \"" + told + "\"");
        fillCauldron(helper);
        use(helper, player, CAULDRON, tongs);
        said(player);
        RoughHeadItem.answer(player, tongs);
        told = said(player);
        check(helper, TongsItem.held(tongs).is(SmithContent.ROUGH_PICK_HEAD.get()) && told.equals("Take the cold head in your hand to grind it."), "a cold head in the tongs is told to be taken in the hand, said \"" + told + "\"");
        RoughHeadItem.answer(player, Stocks.bar(SOFT, 1));
        told = said(player);
        check(helper, told.equals("Not a head yet. Forge it further."), "a bar at the grindstone is not a head, said \"" + told + "\"");
        // The grindstone's own screen never opens for tongs or a piece; a plain item is left alone, and so is a sneaking smith.
        BlockPos stone = new BlockPos(1, 1, 0);
        helper.setBlock(stone, Blocks.GRINDSTONE);
        BlockPos abs = helper.absolutePos(stone);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false);
        for (ItemStack held : List.of(tongs, new ItemStack(SmithContent.TONGS.get()), Stocks.bar(SOFT, 1), billet)) {
            player.setItemInHand(InteractionHand.MAIN_HAND, held);
            for (InteractionHand hand : InteractionHand.values()) {
                var event = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(player, hand, abs, hit);
                RoughHeadItem.onRightClickBlock(event);
                check(helper, event.isCanceled(), "the grindstone's screen stays shut for " + held.getHoverName().getString() + " in the " + hand);
            }
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        var plain = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, abs, hit);
        RoughHeadItem.onRightClickBlock(plain);
        check(helper, !plain.isCanceled(), "a sword still opens the grindstone");
        // The kit command: grass and flowers are cleared, a block in the way is named, and so is missing ground.
        BlockPos spot = new BlockPos(1, 1, 2);
        var layout = java.util.Map.of(helper.absolutePos(spot), SmithContent.STONE_ANVIL.get().defaultBlockState());
        helper.setBlock(spot, Blocks.SHORT_GRASS);
        check(helper, SmithyCommand.obstacle(helper.getLevel(), layout) == null, "grass is not in the smithy's way");
        helper.setBlock(spot, Blocks.DANDELION);
        check(helper, SmithyCommand.obstacle(helper.getLevel(), layout) == null, "a flower is not in the smithy's way");
        helper.setBlock(spot, Blocks.COBBLESTONE);
        String why = SmithyCommand.obstacle(helper.getLevel(), layout).getString();
        check(helper, why.startsWith("No room for the smithy: Cobblestone is in the way at "), "a block in the way is named, said \"" + why + "\"");
        helper.setBlock(spot, Blocks.AIR);
        helper.setBlock(spot.below(), Blocks.AIR);
        why = SmithyCommand.obstacle(helper.getLevel(), layout).getString();
        check(helper, why.startsWith("No room for the smithy: no solid ground at "), "missing ground is named, said \"" + why + "\"");
        // The skin's slope is shown on the piece as it goes (spec 7.1).
        check(helper, MetalText.heatCost(3).getString().equals("3 heats. Each heat costs the tool about 2%.") && MetalText.heatCost(1).getString().startsWith("1 heat.")
                && MetalText.heatCost(7).getString().endsWith("about 2%.") && MetalText.heatCost(8).getString().equals("8 heats. More heats cost nothing more.") && MetalText.heatCost(9).getString().equals("9 heats. More heats cost nothing more."),
                "the heats line reads as the spec writes it, got \"" + MetalText.heatCost(3).getString() + "\"");
        // The BARS page is in the book.
        check(helper, wrought.bloomery.SmithsNotesItem.FIXED_PAGES == 13 && Component.translatable("book.wrought.smiths_notes.page13.title").getString().equals("BARS")
                && Component.translatable("book.wrought.smiths_notes.page13.text").getString().endsWith("Three bars make a pick head."), "the notes have their page on bars");
        helper.succeed();
    }

    /**
     * Spec section 19: the count carries what a blow changed, a blow that moves nothing says so every time, a bloom
     * says how much slag is left, a bloom is never punched, the too-much-iron line names the loss, tongs on bare
     * ground say so, and the anvil's sounds have their own captions.
     */
    static void everyBlow(GameTestHelper helper) {
        floor(helper);
        Player player = smith(helper, 1.5, 2, 1.5);
        PieceBlockEntity anvil = anvil(helper, ANVIL);
        ItemStack pick = new ItemStack(SmithContent.PICK_HEAD_PATTERN.get());
        // The kit's bloom under the pick pattern: 150 for a 66 head is 2 bars' worth over.
        ItemStack bloom = SmithyCommand.anvilBloom();
        Pieces.setTemp(bloom, 1350, now(helper));
        anvil.put(bloom, now(helper));
        said(player);
        use(helper, player, ANVIL, pick);
        String told = said(player);
        check(helper, told.equals("More iron than this shape needs. Cut bars, or lose 1 bar's worth."), "the too-much-iron line names what the bar road leaves over: 4 bars less the pick's 3, said \"" + told + "\"");
        // The first blow on a bloom says where the slag must get to. Every blow after it: the slag, the count, the finish line.
        int slagWas = Pieces.view(anvil.piece()).g.slagTotal();
        blowNow(helper, player, ForgeRule.Kind.FACE, 5, 3, ForgeRule.Dir.PY, false);
        Piece p = Pieces.view(anvil.piece());
        told = said(player);
        // It says what the blow did to the slag (spec 21.2): some left, some was pushed, or none lay under the hammer.
        int left = p.g.slagTotal(), out = slagWas - left;
        check(helper, p.isBloom() && (out > 0 ? told.equals("Slag: " + left + " left (\u2212" + out + "), rings true at 3.")
                        : told.equals("Slag: " + left + " left, pushed outward. Rings true at 3.") || told.equals("No slag under that blow. Strike the dark slag.")),
                "a bloom's first blow says what it did to the slag, said \"" + told + "\"");
        blowNow(helper, player, ForgeRule.Kind.FACE, 6, 4, ForgeRule.Dir.PY, false);
        p = Pieces.view(anvil.piece());
        told = said(player);
        out = left - p.g.slagTotal();
        check(helper, p.isBloom() && told.startsWith("Slag " + p.g.slagTotal() + (out > 0 ? " (\u2212" + out + ")" : "") + ". Pick head: " + p.pattern.filled(p.g) + " of 32") && told.endsWith(" Rough from 28.") && told.length() <= 54,
                "after that a bloom's line is its slag with its change, the count and the finish line, said \"" + told + "\"");
        check(helper, BlowFeedback.slagLine(p, new BlowFeedback.SlagBlow(2, true, true)).getString().equals("Slag: " + p.g.slagTotal() + " left (\u22122), rings true at 3."), "slag that left is counted");
        check(helper, BlowFeedback.slagLine(p, new BlowFeedback.SlagBlow(0, true, true)).getString().equals("Slag: " + p.g.slagTotal() + " left, pushed outward. Rings true at 3."), "slag that was pushed says so");
        check(helper, BlowFeedback.slagLine(p, new BlowFeedback.SlagBlow(0, false, true)).getString().equals("No slag under that blow. Strike the dark slag."), "a blow on no slag says so");
        check(helper, SmithHint.SLAG.line().getString().equals("Strike the slag at white or yellow heat. At orange a bloom crumbles."), "the slag hint says the heat to strike at");
        // A crumble says what it cost.
        setTemp(helper, anvil, 1000);
        int metalWas = p.g.metal();
        blowNow(helper, player, ForgeRule.Kind.FACE, 6, 4, ForgeRule.Dir.PY, false);
        told = said(player);
        int lostNow = metalWas - Pieces.view(anvil.piece()).g.metal();
        check(helper, lostNow > 0 && told.equals("Too cold: it crumbles, " + lostNow + " lost. Heat it to yellow."), "a crumble says what it cost, said \"" + told + "\"");
        p = Pieces.view(anvil.piece());
        check(helper, BlowFeedback.slagLine(p).getString().equals("Slag: " + p.g.slagTotal() + " left, rings true at 3."), "34 of slag rings true at 3");
        // A bloom is not punched at any heat, and says why: never the crumble line.
        for (int temp : new int[] {1350, 1150, 1000, 800}) {
            setTemp(helper, anvil, temp);
            List<BlowEvent> ev = blowNow(helper, player, ForgeRule.Kind.FACE, 5, 4, ForgeRule.Dir.PY, true).events();
            told = said(player);
            check(helper, has(ev, BlowEvent.Kind.RAW) && told.equals("Hammer the slag out first."), "a punch on a bloom at " + temp + " is refused with its own words, said \"" + told + "\", events " + Reference.json(ev));
        }
        anvil.take(now(helper));
        // The count carries what the blow changed, up and down, and so does the bar line.
        Piece fine = Pieces.read(SmithGameTests.fineBilletAt(helper, 900));
        check(helper, BlowFeedback.afterLine(fine, new int[] {30}).getString().equals("Pick head: 32 of 32 (+2). Fine."), "a gain is shown, got " + BlowFeedback.afterLine(fine, new int[] {30}).getString());
        fine.g.set(1, 3, 1, 0, false);
        fine.g.set(2, 3, 1, 0, false);
        fine.g.set(3, 3, 1, 0, false);
        fine.g.set(4, 3, 1, 0, false);
        fine.g.set(5, 3, 1, 0, false);
        String lost = BlowFeedback.afterLine(fine, new int[] {29}).getString();
        check(helper, lost.equals("Pick head: 27 of 32 (\u22122). Rough from 28."), "a loss is shown, got " + lost);
        check(helper, BlowFeedback.afterLine(fine, new int[] {27}).getString().equals("Pick head: 27 of 32. Rough from 28."), "no change shows no number");
        Piece stock = Pieces.read(barStock(helper, 1, 900));
        int[] line = AnvilRule.barLine(stock.g);
        String bars = BlowFeedback.afterLine(stock, new int[] {0, 0}).getString();
        check(helper, bars.startsWith("Bars: 1 full (+1)."), "a square filled is shown on the bar line, got " + bars);
        bars = BlowFeedback.afterLine(stock, new int[] {1, line[1] - 2}).getString();
        check(helper, bars.contains("Next: " + line[1] + " of 16 (+2)."), "cells lit are shown on the bar line, got " + bars);
        // A blow that moves nothing says so every time, with its cause. On a slab that is thick all over nothing has a
        // lower square to go to: the face's line and the peen's.
        Piece slab = new Piece(new wrought.smith.rule.Grid(), 0);
        for (int y = 0; y < wrought.smith.rule.Grid.H; y++)
            for (int x = 0; x < wrought.smith.rule.Grid.W; x++) slab.g.set(x, y, 3, 0, false);
        ItemStack slabStack = new ItemStack(SmithContent.WORKPIECE_ITEM.get());
        Pieces.write(slabStack, slab);
        Pieces.setTemp(slabStack, 1100, now(helper));
        anvil.put(slabStack, now(helper));
        said(player);
        check(helper, BlowFeedback.hasThick(slab.g), "the slab is thick: it carries gold dots");
        for (int i = 0; i < 2; i++) {
            blowNow(helper, player, ForgeRule.Kind.FACE, 5, 3, ForgeRule.Dir.PY, false);
            told = said(player);
            check(helper, told.equals("Nothing moved. Only gold-dot metal moves."), "a dead face blow says so, time " + (i + 1) + ", said \"" + told + "\"");
        }
        blowNow(helper, player, ForgeRule.Kind.PEEN, 5, 3, ForgeRule.Dir.PY, false);
        told = said(player);
        check(helper, told.equals("Nothing moved. Walk round: the peen pushes away."), "a dead peen blow says where to stand, said \"" + told + "\"");
        anvil.take(now(helper));
        // With no thick metal left the line is the way out: a head at finished thickness all over.
        anvil.put(SmithGameTests.fineBilletAt(helper, 1100), now(helper));
        check(helper, !BlowFeedback.hasThick(Pieces.view(anvil.piece()).g), "a piece 2 high all over has no thick metal");
        for (ForgeRule.Kind kind : ForgeRule.Kind.values()) {
            blowNow(helper, player, kind, 5, 3, ForgeRule.Dir.PY, false);
            told = said(player);
            check(helper, told.equals("No gold dots. Strike just off the edge to gather."), "with no gold dot left a dead blow says the way out, said \"" + told + "\"");
        }
        anvil.take(now(helper));
        // A bloom's line is about slag while slag is left (spec 22.1): with no pattern, a blow that moves nothing
        // and touches no slag says so, not that only gold-dot metal moves.
        ItemStack plain = SmithyCommand.anvilBloom();
        // Beaten flat, so that some blows move no metal, with its slag left at one end only.
        Piece flat = Pieces.read(plain);
        for (int y = 0; y < wrought.smith.rule.Grid.H; y++)
            for (int x = 0; x < wrought.smith.rule.Grid.W; x++) if (flat.g.h(x, y) > 0) flat.g.set(x, y, 1, x < 4 ? flat.g.slag(x, y) : 0, false);
        check(helper, flat.isBloom(), "the flattened bloom is still a bloom, slag " + flat.g.slagTotal());
        Pieces.write(plain, flat);
        Pieces.setTemp(plain, 1350, now(helper));
        int[] dead = null;
        for (int y = 0; y < wrought.smith.rule.Grid.H && dead == null; y++)
            for (int x = 0; x < wrought.smith.rule.Grid.W && dead == null; x++) {
                Piece trial = Pieces.read(plain);
                String[] slagRows = trial.g.slagRows();
                List<BlowEvent> tried = AnvilRule.blow(trial, ForgeRule.Kind.FACE, x, y, ForgeRule.Dir.PY, HeatState.WHITE, false, false, Pieces.table(plain), null);
                if (!ForgeRule.uncounted(tried) && BlowFeedback.movedNothing(tried) && java.util.Arrays.equals(slagRows, trial.g.slagRows())) dead = new int[] {x, y};
            }
        check(helper, dead != null, "the kit bloom has a square where a blow moves nothing");
        anvil.put(plain, now(helper));
        said(player);
        blowNow(helper, player, ForgeRule.Kind.FACE, dead[0], dead[1], ForgeRule.Dir.PY, false);
        told = said(player);
        check(helper, told.equals("No slag under that blow. Strike the dark slag."), "a dead blow on a bloom speaks of slag, said \"" + told + "\"");
        anvil.take(now(helper));
        // Thin metal under slag, below the heat at which slag runs (spec 21.2): the dead blow gives the reason.
        ItemStack slaggy = SmithGameTests.billetAt(helper, 1000);
        Piece thin = Pieces.read(slaggy);
        for (int y = 0; y < wrought.smith.rule.Grid.H; y++)
            for (int x = 0; x < wrought.smith.rule.Grid.W; x++) if (thin.g.h(x, y) > 0) thin.g.set(x, y, 1, x == 5 && y == 3 ? 1 : 0, false);
        thin.slag0 = 34;
        check(helper, thin.g.slag(5, 3) == 1 && !thin.isBloom(), "the test's billet holds one slag on thin metal");
        Pieces.write(slaggy, thin);
        Pieces.setTemp(slaggy, 1000, now(helper));
        anvil.put(slaggy, now(helper));
        said(player);
        blowNow(helper, player, ForgeRule.Kind.FACE, 5, 3, ForgeRule.Dir.PY, false);
        told = said(player);
        check(helper, told.equals("Nothing moved. Slag runs at yellow heat or hotter."), "a dead blow on cold slag says why, said \"" + told + "\"");
        anvil.take(now(helper));
        // The fire speaks when a piece is put into it (spec 21.3): out, not lit, or low.
        ForgeBlockEntity fire = SmithGameTests.forge(helper, FORGE);
        ItemStack carry = new ItemStack(SmithContent.TONGS.get());
        for (int step = 0; step < 3; step++) {
            fire.setCharcoal(step == 0 ? 0 : step == 1 ? ForgeBlockEntity.MAX_CHARCOAL : 2);
            if (step == 2) check(helper, fire.light(), "the test's forge lights");
            TongsItem.setHeld(carry, SmithGameTests.billetAt(helper, 20));
            said(player);
            use(helper, player, FORGE, carry);
            told = said(player);
            String want = step == 0 ? "The fire is out. Add charcoal and light it." : step == 1 ? "The fire is not lit. Light it." : "The fire burns low. Add charcoal.";
            check(helper, fire.hasPiece() && told.equals(want), "a piece put into the fire is told \"" + want + "\", said \"" + told + "\"");
            use(helper, player, FORGE, carry);
            check(helper, !fire.hasPiece(), "the tongs take it back");
        }
        TongsItem.setHeld(carry, ItemStack.EMPTY);
        helper.setBlock(FORGE, Blocks.AIR);
        // Tongs that set a hot piece on bare ground say so; a cold one is set down quietly.
        ItemStack tongs = new ItemStack(SmithContent.TONGS.get());
        TongsItem.setHeld(tongs, SmithGameTests.billetAt(helper, 900));
        said(player);
        SmithGameTests.useTop(helper, player, new BlockPos(2, 0, 2), tongs);
        told = said(player);
        check(helper, TongsItem.held(tongs).isEmpty() && told.equals("It lies on the ground and cools fast."), "a hot piece on the ground says so, said \"" + told + "\"");
        TongsItem.setHeld(tongs, SmithGameTests.billetAt(helper, 20));
        SmithGameTests.useTop(helper, player, new BlockPos(0, 0, 2), tongs);
        check(helper, TongsItem.held(tongs).isEmpty() && said(player).isEmpty(), "a cold piece is set down quietly");
        // A hint stays up: it is held on the action bar, and a line said over it lets it go.
        SmithHint.reset(player);
        check(helper, SmithHint.SLAG.show(player) && Handling.holding(player), "a hint is held on the action bar");
        Handling.say(player, "weld.done");
        Handling.tickHeld(player);
        check(helper, !Handling.holding(player), "a line said over a hint lets it go");
        // Every sound of the mod borrows a vanilla sound that exists, and has a caption in the mod's own words.
        try (InputStream in = AnvilGameTests.class.getResourceAsStream("/assets/wrought/sounds.json")) {
            com.google.gson.JsonObject sounds = com.google.gson.JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (var e : sounds.entrySet()) {
                com.google.gson.JsonObject def = e.getValue().getAsJsonObject();
                String from = def.getAsJsonArray("sounds").get(0).getAsJsonObject().get("name").getAsString();
                check(helper, net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.containsKey(net.minecraft.resources.Identifier.parse(from)), e.getKey() + " borrows a sound that does not exist: " + from);
                check(helper, net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.containsKey(wrought.Wrought.id(e.getKey())), e.getKey() + " is not a registered sound");
                String key = def.get("subtitle").getAsString();
                check(helper, !Component.translatable(key).getString().equals(key), e.getKey() + " has no caption");
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        // The anvil's sounds have their own captions.
        check(helper, Component.translatable("subtitles.wrought.smith.slag_thuds").getString().equals("Slag thuds") && Component.translatable("subtitles.wrought.smith.iron_rings").getString().equals("Iron rings")
                && Component.translatable("subtitles.wrought.smith.hammer_taps").getString().equals("Hammer strikes") && Component.translatable("subtitles.wrought.smith.hammer_thuds").getString().equals("Hammer thuds") && wrought.bloomery.BloomeryContent.SLAG_THUDS.get() != null, "the anvil's sounds are captioned in the mod's own words");
        helper.succeed();
    }
}
