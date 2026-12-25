package wrought.smith;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import wrought.smith.rule.AnvilRule;
import wrought.smith.rule.Blooms;
import wrought.smith.rule.BlowEvent;
import wrought.smith.rule.ForgeBot;
import wrought.smith.rule.ForgeRule;
import wrought.smith.rule.HeatState;
import wrought.smith.rule.Makeup;
import wrought.smith.rule.Pattern;
import wrought.smith.rule.Piece;
import wrought.smith.rule.Reference;
import wrought.smith.rule.WorkingTable;
import wrought.smith.rule.WorthRule;

/**
 * The Milestone 1 anvil rule and the worth rule against the reference (First iron whole, spec section 11, stage A):
 * every value of {@code anvil_m1_fixtures.json} (version 3), and the forging bot's printed output.
 */
public class AnvilRuleTest {
    static JsonObject fx;

    @BeforeAll
    static void load() throws IOException {
        try (Reader r = Files.newBufferedReader(Path.of("src/test/resources/anvil_m1_fixtures.json"))) {
            fx = JsonParser.parseReader(r).getAsJsonObject();
        }
        assertEquals(3, fx.get("version").getAsInt(), "the fixtures' version");
    }

    static Makeup makeup(JsonObject m) {
        return new Makeup(m.get("C").getAsInt(), m.get("P").getAsInt(), m.get("S").getAsInt(), m.get("MN").getAsInt(), m.get("SI").getAsInt());
    }

    static JsonObject json(Makeup m) {
        JsonObject o = new JsonObject();
        o.addProperty("C", m.c());
        o.addProperty("P", m.p());
        o.addProperty("S", m.s());
        o.addProperty("MN", m.mn());
        o.addProperty("SI", m.si());
        return o;
    }

    static JsonArray states(List<HeatState> states) {
        JsonArray a = new JsonArray();
        for (HeatState s : states) a.add(s.id());
        return a;
    }

    static JsonArray rows(String[] rows) {
        JsonArray a = new JsonArray();
        for (String r : rows) a.add(r);
        return a;
    }

    static JsonElement uses(int n) {
        return n < 0 ? com.google.gson.JsonNull.INSTANCE : new com.google.gson.JsonPrimitive(n);
    }

    /** The 15 metals: every value worked out from the makeup. */
    @Test
    void everyMetalsWorthAndHeats() {
        JsonArray metals = fx.getAsJsonArray("metals");
        assertEquals(15, metals.size());
        for (JsonElement e : metals) {
            JsonObject o = e.getAsJsonObject();
            Makeup m = makeup(o.getAsJsonObject("makeup"));
            String at = "metal " + o.get("makeup") + ": ";
            assertEquals(o.get("label").getAsString(), WorthRule.label(m), at + "label");
            assertEquals(o.get("hardness").getAsDouble(), WorthRule.hardness(m), 0.00051, at + "hardness");
            assertEquals(o.get("level").getAsString(), WorthRule.level(m).key(), at + "level");
            assertEquals(o.get("uses_fine").getAsInt(), WorthRule.uses(m), at + "uses");
            assertEquals(o.get("speed").getAsDouble(), WorthRule.speed(m), 0.000051, at + "speed");
            assertEquals(o.get("attack_bonus").getAsDouble(), WorthRule.attackBonus(m), 0.000051, at + "attack bonus");
            int[] b = WorthRule.budget(m);
            JsonObject want = o.getAsJsonObject("budget");
            for (HeatState s : HeatState.values()) assertEquals(want.get(s.id()).getAsInt(), b[s.ordinal()], at + "budget at " + s.id());
            assertEquals(o.get("stiff_states"), states(WorthRule.stiffStates(m)), at + "stiff states");
            assertEquals(o.get("crumble_states"), states(WorthRule.crumbleStates(m)), at + "crumble states");
            assertEquals(o.get("weld_c").getAsInt(), WorthRule.weldC(m), at + "weld heat");
            assertEquals(o.get("sparks_c").getAsInt(), WorthRule.sparksC(m), at + "sparks heat");
            assertEquals(o.get("burn_c").getAsInt(), WorthRule.burnC(m), at + "burn heat");
            WorkingTable t = WorkingTable.of(m);
            for (HeatState s : HeatState.values()) {
                assertEquals(s == HeatState.DARK, t.cold(s), at + "only dark is cold");
                assertEquals(WorthRule.crumbleStates(m).contains(s), t.hotShortAt(s), at + "the table's crumble states");
            }
        }
    }

    /** With carbon alone the worth is the burn build's, whatever the carbon. */
    @Test
    void carbonAloneIsTheBurnBuildsWorth() {
        wrought.bloomery.rule.BurnNumbers k = wrought.bloomery.rule.BurnNumbers.SHIPPED;
        for (int c = 0; c <= 2000; c += 10) {
            Makeup m = Makeup.carbon(c);
            double pct = c / 1000.0;
            assertEquals(wrought.smith.rule.MetalWorth.usesFine(pct, k), WorthRule.uses(m), "uses at " + c);
            assertEquals(wrought.smith.rule.MetalWorth.miningLevel(pct, k), WorthRule.level(m), "level at " + c);
            assertEquals(wrought.smith.rule.MetalWorth.miningSpeedTenths(pct, k), WorthRule.speedTenths(m), "speed at " + c);
            assertEquals(wrought.smith.rule.MetalWorth.label(pct, k), WorthRule.carbonLabel(m), "label at " + c);
            assertEquals(wrought.smith.rule.MetalWorth.burnC(pct, k), WorthRule.burnC(m), "burn heat at " + c);
            assertEquals(wrought.smith.rule.MetalWorth.sparksC(pct, k), WorthRule.sparksC(m), "sparks heat at " + c);
        }
    }

    @Test
    void theConstantsAreTheReferences() {
        JsonObject k = fx.getAsJsonObject("constants");
        assertEquals(k.get("SLAG_CAP").getAsInt(), AnvilRule.SLAG_CAP);
        assertEquals(k.getAsJsonObject("SLAG_PER_CELL").get("yellow").getAsInt(), AnvilRule.slagPerCell(HeatState.YELLOW));
        assertEquals(k.getAsJsonObject("SLAG_PER_CELL").get("white").getAsInt(), AnvilRule.slagPerCell(HeatState.WHITE));
        assertEquals(k.get("BAR_UNITS").getAsInt(), AnvilRule.BAR_UNITS);
        JsonArray sq = k.getAsJsonArray("BAR_SQUARES");
        assertEquals(sq.size(), AnvilRule.BAR_SQUARES.length);
        for (int i = 0; i < sq.size(); i++)
            for (int j = 0; j < 2; j++) assertEquals(sq.get(i).getAsJsonArray().get(j).getAsInt(), AnvilRule.BAR_SQUARES[i][j]);
        assertEquals(k.get("PILE_MAX").getAsInt(), AnvilRule.PILE_MAX);
        assertEquals(k.get("PILE_PIECES_MAX").getAsInt(), AnvilRule.PILE_PIECES_MAX);
        assertEquals(k.get("PULL_MARGIN").getAsInt(), AnvilRule.PULL_MARGIN);
        assertEquals(k.get("PULL_SHOWS_FROM").getAsInt(), AnvilRule.PULL_SHOWS_FROM);
        assertEquals(k.get("WELD_HARD_C").getAsInt(), AnvilRule.WELD_HARD_C);
        assertEquals(k.get("WELD_BURNS_C").getAsInt(), AnvilRule.WELD_BURNS_C);
        assertEquals("[56,48,8]", k.get("SKIN_SLOPE").toString());
        assertEquals(k.get("STACK_MAX").getAsInt(), AnvilRule.STACK_MAX);
        assertEquals("[[4,2],[8,2]]", k.get("STACKS").toString());
        assertEquals(k.getAsJsonObject("CRUMBLE_UNITS").get("red").getAsInt(), AnvilRule.crumbleUnits(HeatState.RED));
        assertEquals(k.getAsJsonObject("CRUMBLE_UNITS").get("orange").getAsInt(), AnvilRule.crumbleUnits(HeatState.ORANGE));
        assertEquals(k.getAsJsonObject("CRUMBLE_UNITS").get("yellow").getAsInt(), AnvilRule.crumbleUnits(HeatState.YELLOW));
        assertEquals(k.get("BLOOM_CELLS_MAX").getAsInt(), AnvilRule.BLOOM_CELLS_MAX);
        assertEquals(k.get("RIM_H").getAsInt(), AnvilRule.RIM_H);
        assertEquals(k.get("RIM_SLAG").getAsInt(), AnvilRule.RIM_SLAG);
        for (var e : k.getAsJsonObject("bars_promised").entrySet())
            assertEquals(e.getValue().getAsInt(), AnvilRule.barsPromised(Integer.parseInt(e.getKey())), "bars promised at " + e.getKey());
        for (Pattern pat : new Pattern[] {Pattern.AXE_HEAD, Pattern.BLADE}) {
            JsonObject want = k.getAsJsonObject("patterns").getAsJsonObject(pat.name());
            assertEquals(want.get("rows"), rows(pat.rows()), pat.name() + " rows");
            JsonArray grades = want.getAsJsonArray("grades");
            for (int i = 0; i < 3; i++) assertEquals(grades.get(i).getAsJsonArray().get(1).getAsInt(), pat.need()[i], pat.name() + " grade " + i);
            assertEquals(want.get("bright_heats").getAsInt(), pat.brightHeats());
            assertEquals(want.get("scaled_heats").getAsInt(), pat.scaledHeats());
        }
    }

    /** Replays one case; returns the first difference from the reference, or null. */
    static String replay(JsonObject c, Set<String> kinds) {
        String name = c.get("name").getAsString();
        Makeup m = makeup(c.getAsJsonObject("makeup"));
        WorkingTable table = WorkingTable.of(m);
        Piece p = Reference.piece(c.getAsJsonObject("initial"));
        String d = Reference.mismatch(p, c.getAsJsonObject("initial"));
        if (d != null) return name + " initial: " + d;
        JsonArray steps = c.getAsJsonArray("steps");
        for (int i = 0; i < steps.size(); i++) {
            JsonObject s = steps.get(i).getAsJsonObject();
            String op = s.get("op").getAsString(), at = name + " step " + i + " (" + op + "): ";
            switch (op) {
                case "leave_fire" -> ForgeRule.leaveFire(p, HeatState.byId(s.get("state").getAsString()));
                case "quench" -> AnvilRule.quench(p);
                case "set_pattern" -> ForgeRule.setPattern(p, s.get("pattern").isJsonNull() ? null : Pattern.byName(s.get("pattern").getAsString()));
                case "blow" -> {
                    ForgeRule.Kind kind = s.get("kind").getAsString().equals("peen") ? ForgeRule.Kind.PEEN : ForgeRule.Kind.FACE;
                    JsonArray f = s.getAsJsonArray("fwd");
                    ForgeRule.Dir fwd = new ForgeRule.Dir(f.get(0).getAsInt(), f.get(1).getAsInt());
                    HeatState state = HeatState.byId(s.get("state").getAsString());
                    int cx = s.get("cx").getAsInt(), cy = s.get("cy").getAsInt();
                    boolean punch = s.get("punch_held").getAsBoolean(), free = s.get("free").getAsBoolean();
                    List<ForgeRule.Move> want = new ArrayList<>();
                    for (JsonElement mv : s.getAsJsonArray("moves")) {
                        JsonArray a = mv.getAsJsonArray();
                        want.add(new ForgeRule.Move(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt(), a.get(3).getAsInt()));
                    }
                    Piece was = p.copy();
                    ForgeRule.Preview pre = AnvilRule.preview(p, kind, cx, cy, fwd, state, punch, free, table);
                    if (!p.equals(was)) return at + "the preview changed the piece";
                    if (!Reference.json(pre.events()).equals(s.get("events"))) return at + "preview events " + Reference.json(pre.events()) + " want " + s.get("events");
                    if (!pre.moves().equals(want)) return at + "preview moves " + pre.moves() + " want " + want;
                    List<ForgeRule.Move> moves = new ArrayList<>();
                    List<BlowEvent> ev = AnvilRule.blow(p, kind, cx, cy, fwd, state, punch, free, m, moves);
                    for (BlowEvent e : ev) kinds.add(e.kind().id());
                    if (!Reference.json(ev).equals(s.get("events"))) return at + "events " + Reference.json(ev) + " want " + s.get("events");
                    if (!moves.equals(want)) return at + "moves " + moves + " want " + want;
                    if (AnvilRule.barsFull(p.g) != s.get("bars_full").getAsInt()) return at + "bars full " + AnvilRule.barsFull(p.g);
                    if (AnvilRule.ironOver(p.g) != s.get("iron_over").getAsInt()) return at + "iron over " + AnvilRule.ironOver(p.g);
                    int[] line = AnvilRule.barLine(p.g);
                    if (!s.get("bar_line").toString().equals("[" + line[0] + "," + line[1] + "," + line[2] + "]")) return at + "bar line " + java.util.Arrays.toString(line) + " want " + s.get("bar_line");
                    if (!uses(AnvilRule.headUsesStep(p, m)).equals(s.get("head_uses"))) return at + "head uses " + AnvilRule.headUsesStep(p, m) + " want " + s.get("head_uses");
                    if (!uses(AnvilRule.headUsesSlope(p, m)).equals(s.get("head_uses_slope"))) return at + "head uses by the slope " + AnvilRule.headUsesSlope(p, m) + " want " + s.get("head_uses_slope");
                }
                default -> {
                    return at + "unknown op";
                }
            }
            d = Reference.mismatch(p, s.getAsJsonObject("after"));
            if (d != null) return at + d;
            // The fixture maker takes this one case out of the fire between its first two steps without writing the step
            // down (anvil_m1_fixtures.py, scripted_cases: a bare leave_fire after the weld). Told to Design.
            if (i == 0 && name.equals("weld_four_then_two_bars")) ForgeRule.leaveFire(p, HeatState.WHITE);
        }
        return null;
    }

    /** The 17 scripted cases and the 48 random ones: events, squirts, moves, the bar line, the head's uses both ways, and the piece after every step. */
    @Test
    void reproducesEveryBlowOfTheFixtures() {
        Set<String> kinds = new HashSet<>();
        JsonArray scripted = fx.getAsJsonArray("scripted"), random = fx.getAsJsonArray("blows");
        assertEquals(17, scripted.size(), "scripted cases");
        assertEquals(48, random.size(), "random cases");
        int steps = 0;
        for (JsonArray cases : List.of(scripted, random))
            for (JsonElement c : cases) {
                assertNull(replay(c.getAsJsonObject(), kinds));
                steps += c.getAsJsonObject().getAsJsonArray("steps").size();
            }
        assertTrue(steps > 1000, "steps replayed: " + steps);
        for (String k : List.of("break", "squirt", "slag", "crumble", "lost", "cold", "crack", "scale", "punch", "face", "peen", "upset", "billet", "grade", "heal"))
            assertTrue(kinds.contains(k), "no fixture reaches " + k);
    }

    @Test
    void bloomsOfEverySize() {
        JsonArray blooms = fx.getAsJsonArray("blooms");
        assertEquals(11, blooms.size());
        for (JsonElement e : blooms) {
            JsonObject o = e.getAsJsonObject();
            int metal = o.get("metal").getAsInt(), slag = o.get("slag").getAsInt();
            Piece p = Blooms.of(metal, slag);
            String at = "bloom " + metal + "/" + slag + ": ";
            assertEquals(o.get("cells").getAsInt(), Blooms.cells(metal), at + "cells");
            assertEquals(o.get("h"), rows(p.g.rows()), at + "heights");
            assertEquals(o.get("slag_rows"), rows(p.g.slagRows()), at + "slag");
            assertEquals(p.g.slagTotal(), p.slag0, at + "slag0");
        }
        assertEquals(51, Blooms.of(192, 44).g.footprint(), "a 192-unit bloom covers 51 cells");
        assertEquals(192, Blooms.of(192, 44).g.metal());
    }

    /** Every size the furnace can make: the metal and the slag asked for, no cell too tall, and a bloom. */
    @Test
    void aBloomOfAnySizeHoldsWhatItWasGiven() {
        assertEquals(Piece.bloom(), Blooms.of(98, 45), "98 and 45 give the feel-check bloom, cell for cell");
        for (int metal = 8; metal <= 192; metal++) {
            for (double share : new double[] {0.30, 0.46, 0.62, 0.78}) {
                int slag = Math.min(3 * Blooms.cells(metal), (int) Math.rint(metal * share));
                Piece p = Blooms.of(metal, slag);
                assertEquals(metal, p.g.metal(), "metal of " + metal + "/" + slag);
                assertEquals(slag, p.g.slagTotal(), "slag of " + metal + "/" + slag);
                assertTrue(p.g.tallest() <= wrought.smith.rule.Grid.HMAX);
                assertTrue(p.isBloom(), "a bloom of " + metal + "/" + slag + " is a bloom");
            }
        }
    }

    /** Slag is pushed and never made: over random blows on blooms, what the events say left is what the grid lost. */
    @Test
    void slagIsConserved() {
        java.util.Random rnd = new java.util.Random(11);
        for (int n = 0; n < 200; n++) {
            Piece p = Blooms.of(40 + rnd.nextInt(153), 10 + rnd.nextInt(80));
            Makeup m = Makeup.carbon(50 + rnd.nextInt(700));
            for (int b = 0; b < 40; b++) {
                int before = p.g.slagTotal();
                HeatState state = rnd.nextBoolean() ? HeatState.WHITE : HeatState.YELLOW;
                List<BlowEvent> ev = AnvilRule.blow(p, rnd.nextInt(3) == 0 ? ForgeRule.Kind.PEEN : ForgeRule.Kind.FACE, rnd.nextInt(12), rnd.nextInt(8),
                        ForgeRule.Dir.byIndex(rnd.nextInt(4)), state, false, false, m, null);
                int out = 0, squirted = 0;
                for (BlowEvent e : ev) {
                    if (e.kind() == BlowEvent.Kind.SLAG) out += e.amount();
                    if (e.kind() == BlowEvent.Kind.SQUIRT) for (int[] q : e.squirts()) squirted += q[4];
                }
                assertEquals(before - out, p.g.slagTotal(), "slag left after blow " + b + " of bloom " + n);
                assertEquals(out, squirted, "the squirts carry all the slag that left");
            }
        }
    }

    static List<AnvilRule.Stock> pile(JsonArray pieces) {
        List<AnvilRule.Stock> out = new ArrayList<>();
        for (JsonElement e : pieces) out.add(new AnvilRule.Stock(e.getAsJsonObject().get("units").getAsInt(), makeup(e.getAsJsonObject().getAsJsonObject("makeup"))));
        return out;
    }

    static final java.util.Map<AnvilRule.WeldLine, String> WELD_LINES = java.util.Map.of(AnvilRule.WeldLine.CAN, "Can be welded.",
            AnvilRule.WeldLine.HARD, "Hard to weld: a narrow heat.", AnvilRule.WeldLine.BURNS, "Will not weld without burning a piece.");

    /** The 14 piles: their grid, their makeup in both orders, their line, each piece's surface, a second of burning, the weld tries and one piece laid alone. */
    @Test
    void pilesAndWelds() {
        JsonArray piles = fx.getAsJsonArray("piles");
        assertEquals(14, piles.size());
        int welded = 0, tooCold = 0;
        for (int n = 0; n < piles.size(); n++) {
            JsonObject o = piles.get(n).getAsJsonObject();
            List<AnvilRule.Stock> pile = pile(o.getAsJsonArray("pieces"));
            String at = "pile " + n + ": ";
            assertEquals(o.get("units").getAsInt(), AnvilRule.pileUnits(pile), at + "units");
            assertEquals(o.get("grid"), rows(AnvilRule.pileGrid(AnvilRule.pileUnits(pile)).rows()), at + "grid");
            Makeup m = AnvilRule.pileMakeup(pile);
            assertEquals(o.get("makeup"), json(m), at + "makeup");
            List<AnvilRule.Stock> back = new ArrayList<>(pile);
            java.util.Collections.reverse(back);
            assertEquals(o.get("makeup_reversed"), json(AnvilRule.pileMakeup(back)), at + "makeup, reversed");
            JsonObject line = o.getAsJsonObject("line");
            assertEquals(line.get("label").getAsString(), WorthRule.label(m), at + "label");
            assertEquals(line.get("level").getAsString(), WorthRule.level(m).key(), at + "level");
            assertEquals(line.get("uses_fine").getAsInt(), WorthRule.uses(m), at + "uses");
            assertEquals(line.get("stiff_states"), states(WorthRule.stiffStates(m)), at + "stiff states");
            assertEquals(line.get("crumble_states"), states(WorthRule.crumbleStates(m)), at + "crumble states");
            if (pile.size() == 1) {
                assertTrue(!line.has("weld"), at + "one piece has no weld line");
                JsonObject laid = o.getAsJsonObject("laid");
                assertNull(Reference.mismatch(AnvilRule.lay(pile.get(0)), laid.getAsJsonObject("piece")), at + "laid");
                assertEquals(laid.get("makeup"), json(pile.get(0).makeup()), at + "laid makeup");
                assertTrue(!AnvilRule.welds(pile, 2000), at + "one piece does not weld");
                continue;
            }
            int[] w = AnvilRule.weldWindow(pile);
            assertEquals(line.get("window_c").toString(), "[" + w[0] + "," + w[1] + "]", at + "window");
            assertEquals(line.get("weld").getAsString(), WELD_LINES.get(AnvilRule.weldLine(pile)), at + "weld line");
            for (JsonElement te : o.getAsJsonArray("tries")) {
                JsonObject t = te.getAsJsonObject();
                int temp = t.get("temp_c").getAsInt();
                String att = at + "at " + temp + ": ";
                JsonArray surface = new JsonArray();
                for (AnvilRule.Stock q : pile) surface.add(AnvilRule.surface(q.makeup(), temp).id());
                assertEquals(t.get("surface"), surface, att + "surfaces");
                boolean welds = AnvilRule.welds(pile, temp);
                assertEquals(t.get("result").getAsString(), welds ? "welded" : "too_cold", att + "result");
                if (welds) {
                    welded++;
                    assertEquals(t.get("makeup"), json(AnvilRule.pileMakeup(pile)), att + "makeup");
                    assertNull(Reference.mismatch(AnvilRule.welded(pile), t.getAsJsonObject("piece")), att + "the welded piece");
                } else tooCold++;
                List<AnvilRule.Stock> burnt = new ArrayList<>(pile);
                JsonObject sec = t.getAsJsonObject("one_second_in_the_fire");
                assertEquals(sec.get("units_lost").getAsInt(), AnvilRule.burnSecond(burnt, temp), att + "units burnt in a second");
                JsonArray left = new JsonArray();
                for (AnvilRule.Stock q : burnt) left.add(q.units());
                assertEquals(sec.get("units_left"), left, att + "units left");
            }
        }
        assertTrue(welded > 20 && tooCold > 10, "weld tries: " + welded + " welded, " + tooCold + " too cold");
    }

    /** The forging bot, repeated: every line the reference's main prints. The same bot forges through real blocks in the game tests. */
    @Test
    void theForgingBotPrintsTheReferencesOutput() throws IOException {
        List<String> want = Files.readAllLines(Path.of("src/main/resources/wrought/forge_bot_out.txt"));
        List<String> got = ForgeBot.report();
        for (int i = 0; i < Math.min(want.size(), got.size()); i++) assertEquals(want.get(i), got.get(i), "line " + (i + 1));
        assertEquals(want.size(), got.size(), "lines");
    }
}
