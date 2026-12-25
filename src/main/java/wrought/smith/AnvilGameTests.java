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
        check(helper, refused.getCount() == 1 && Handling.lastSaid(player).equals("The anvil already holds a piece."), "a billet takes no piece on top");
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
        check(helper, Handling.lastSaid(player).contains("Bars: 0 full."), "a bloom under the bar pattern reads the bar line too");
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
        check(helper, told.equals("Soft iron. A fine pick from this: about " + WorthRule.uses(SOFT) + " uses. Mines like stone."), "one piece says its worth and no weld line, said \"" + told + "\"");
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
        check(helper, hot.getCount() == 1 && Handling.lastSaid(player).equals("Too hot to pile. Only cold pieces go on a cold pile."), "a hot pile takes no piece");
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
        script.when(() -> {
            List<Stock> left = Stocks.pile(forge.piece());
            return left != null && left.size() == 2 && left.get(1).units() <= 29;
        }, () -> {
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
        check(helper, SmithHint.SLAG.line().getString().equals("Work from the middle outward. The slag runs out at the edge.")
                && SmithHint.BARS.line().getString().equals("Fill a square or two. Quench it: one blow breaks off the bars. Work the rest.")
                && SmithHint.PILE.line().getString().equals("Heat the pile until every piece glistens. Strike while it still glistens.")
                && SmithHint.BRITTLE.line().getString().equals("Too brittle alone. Smelt it again with clean ore, or pile it with clean bars."), "the hints read as the spec writes them");
        for (SmithHint hint : SmithHint.values()) check(helper, hint.line().getString().length() <= 80, "a hint is 80 characters at most: " + hint);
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
        SmithHint.held(player);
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
        check(helper, SmithHint.BRITTLE.seenBy(player), "a bog-iron bar in the hand brings the hint");
        check(helper, SmithHint.brittle(Stocks.bar(bog, 1)) && !SmithHint.brittle(Stocks.bar(SOFT, 1)) && !SmithHint.brittle(SmithyCommand.anvilBloom())
                && SmithHint.brittle(Pieces.bloom(98, 22, MetalRecord.of(bog, MetalRecord.MIXED))), "a bloom or bar worth under 100 uses is too brittle alone");
        helper.succeed();
    }

    /** The anvil kit: the smithy's kit, and with it the bar pattern, the feel-check bloom, a bog-iron bar and a hard-steel bar. */
    static void kit(GameTestHelper helper) {
        List<ItemStack> kit = SmithyCommand.anvilKit();
        check(helper, kit.size() == SmithyCommand.kit().size() + 4 && kit.size() <= 27, "the anvil kit is the smithy's kit and four things more, and fits a chest: " + kit.size());
        check(helper, kit.stream().filter(s -> s.is(SmithContent.BAR_PATTERN.get())).count() == 1 && kit.stream().filter(s -> s.is(SmithContent.PICK_HEAD_PATTERN.get())).count() == 1, "one bar pattern and one pick pattern");
        List<ItemStack> blooms = kit.stream().filter(Pieces::isWorkpiece).toList();
        check(helper, blooms.size() == 1, "one bloom");
        Piece bloom = Pieces.read(blooms.get(0));
        check(helper, bloom.isBloom() && bloom.g.metal() == 150 && bloom.g.slagTotal() == 34 && Pieces.metal(blooms.get(0)).makeup().equals(SOFT), "150 units of soft iron with 34 of slag, got " + bloom.g.metal() + " and " + bloom.g.slagTotal());
        check(helper, AnvilRule.barsPromised(bloom.g.metal()) == 4, "the bloom is enough for 4 bars");
        List<ItemStack> bars = kit.stream().filter(Stocks::isBar).toList();
        check(helper, bars.size() == 2 && bars.stream().allMatch(s -> s.getCount() == 1), "two single bars");
        check(helper, bars.get(0).getHoverName().getString().equals("Bar of phosphoric iron") && bars.get(1).getHoverName().getString().equals("Bar of hard steel"),
                "a bog-iron bar and a hard-steel bar, got " + bars.get(0).getHoverName().getString() + " and " + bars.get(1).getHoverName().getString());
        check(helper, Stocks.makeup(bars.get(0)).p() == 1210 && Stocks.makeup(bars.get(1)).c() == 770, "bog iron holds 1.21% phosphorus and hard steel 0.77% carbon");
        // Bars of one makeup stack; bars of different makeup do not.
        check(helper, ItemStack.isSameItemSameComponents(Stocks.bar(SOFT, 1), Stocks.bar(SOFT, 1)) && !ItemStack.isSameItemSameComponents(bars.get(0), bars.get(1)) && Stocks.bar(SOFT, 1).getMaxStackSize() == 16,
                "bars of the same makeup stack to 16, others do not");
        check(helper, Stocks.offcut(58, SOFT).getMaxStackSize() == 1 && Stocks.isBar(Stocks.item(new Stock(32, SOFT))) && Stocks.isOffcut(Stocks.item(new Stock(33, SOFT))), "an offcut does not stack");
        helper.succeed();
    }
}
