package wrought.smith;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import wrought.bloomery.rule.BurnNumbers;
import wrought.bloomery.rule.Numbers;
import wrought.smith.rule.Blooms;
import wrought.smith.rule.BlowEvent;
import wrought.smith.rule.Finish;
import wrought.smith.rule.ForgeRule;
import wrought.smith.rule.Grade;
import wrought.smith.rule.Grid;
import wrought.smith.rule.HeadLines;
import wrought.smith.rule.HeatState;
import wrought.smith.rule.MetalTrait;
import wrought.smith.rule.Pattern;
import wrought.smith.rule.Piece;
import wrought.smith.rule.Reference;
import wrought.smith.rule.WorkingTable;
import wrought.smith.rule.Worth;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** The blow rule against the reference (spec section 13, tests 1, 2, 7 and 8). */
public class ForgeRuleTest {
    static final WorkingTable IRON = WorkingTable.SOFT_IRON;
    static final ForgeRule.Dir N = new ForgeRule.Dir(0, -1);

    static List<Reference.Case> fixtures() throws IOException {
        try (Reader r = Files.newBufferedReader(Path.of("src/test/resources/forge_rule_fixtures.json"))) {
            return Reference.cases(r);
        }
    }

    /**
     * Tests 1 and 2: every step of the 42 fixture cases: grid, slag, record fields, events and moves, and for every blow
     * step the preview from the piece before it, which must give the same events and moves and leave the piece alone.
     */
    @Test
    void reproducesEveryFixtureStep() throws IOException {
        List<Reference.Case> cases = fixtures();
        assertEquals(42, cases.size(), "fixture cases");
        int steps = 0;
        Set<String> kinds = new HashSet<>();
        for (Reference.Case c : cases) {
            assertNull(Reference.replay(c, IRON));
            steps += c.steps().size();
            for (Reference.Step s : c.steps())
                s.events().forEach(e -> kinds.add(e.isJsonArray() ? e.getAsJsonArray().get(0).getAsString() : e.getAsString()));
        }
        assertEquals(638, steps, "fixture steps");
        // The hot-short blow belongs to sulfurous metal: the metal kinds' fixtures reach it.
        for (BlowEvent.Kind k : BlowEvent.Kind.values()) if (k != BlowEvent.Kind.HOT_SHORT) assertTrue(kinds.contains(k.id()), "no fixture reaches " + k.id());
    }

    /** Test 1: the whole walkthrough, 25 blows over 2 heats to a Fine head with 92 units left and a bright finish. */
    @Test
    void reproducesTheWalkthrough() {
        Reference.Case w = Reference.walkthrough();
        assertNull(Reference.replay(w, IRON));
        Piece p = Reference.piece(w.steps().getLast().after());
        assertEquals(Grade.FINE, p.grade);
        assertEquals(25, p.blows);
        assertEquals(2, p.heats);
        assertEquals(92, p.g.metal());
        assertEquals(Finish.BRIGHT, Finish.of(p));
        assertEquals(288, Worth.durability(p, IRON));
    }

    @Test
    void theBloomIsTheFeelCheckBloom() {
        Piece b = Piece.bloom();
        assertEquals(98, b.g.metal());
        assertEquals(45, b.g.slagTotal());
        assertEquals(26, b.g.footprint());
        assertTrue(b.isBloom());
        assertEquals(32, Pattern.PICK_HEAD.cells());
        assertEquals(56, Pattern.PICK_HEAD.minMetal());
    }

    @Test
    void theGridPacksInto72Bytes() {
        Random rnd = new Random(7);
        for (int n = 0; n < 200; n++) {
            Grid g = new Grid();
            for (int y = 0; y < Grid.H; y++)
                for (int x = 0; x < Grid.W; x++) {
                    boolean eye = rnd.nextInt(20) == 0;
                    int h = eye ? 0 : rnd.nextInt(Grid.HMAX + 1);
                    g.set(x, y, h, h == 0 ? 0 : rnd.nextInt(4), eye);
                }
            byte[] packed = g.pack();
            assertEquals(72, packed.length);
            assertEquals(g, Grid.unpack(packed));
        }
    }

    static Piece randomPiece(Random rnd) {
        int mode = rnd.nextInt(5);
        // the biggest blooms the furnace makes: up to 126 units, more than the feel-check bloom's 98
        Piece p = mode == 4 ? Blooms.of(99 + rnd.nextInt(28), rnd.nextInt(79)) : Piece.bloom();
        if (mode != 0 && mode != 4) {
            // a billet: no slag, sometimes thinned and spread, sometimes with a ragged random shape
            for (int y = 0; y < Grid.H; y++)
                for (int x = 0; x < Grid.W; x++) {
                    int h = p.g.h(x, y);
                    if (mode == 2) h = h > 0 ? Math.min(h, 2) : (x >= 2 && x <= 9 && y >= 1 && y <= 6 ? 1 : 0);
                    if (mode == 3) h = rnd.nextInt(3) == 0 ? 0 : rnd.nextInt(Grid.HMAX + 1);
                    p.g.set(x, y, h, mode == 3 && h > 0 && rnd.nextInt(4) == 0 ? rnd.nextInt(4) : 0, false);
                }
            if (mode == 3) p.slag0 = Math.max(p.g.slagTotal(), rnd.nextInt(60));
        }
        if (rnd.nextBoolean()) ForgeRule.setPattern(p, Pattern.PICK_HEAD);
        return p;
    }

    /**
     * Test 3: over 10,000 random blows on random pieces, metal changes only by the losses the events report, heights
     * stay 0 to 7, no hole holds metal, the stored grade always equals a fresh count, and the preview equals the blow:
     * the same events and moves, every move within reach, and the piece untouched by the preview.
     */
    @Test
    void randomBlowsKeepTheBooks() {
        Random rnd = new Random(20261216);
        ForgeRule.Dir[] dirs = {ForgeRule.Dir.PX, ForgeRule.Dir.NX, ForgeRule.Dir.PY, ForgeRule.Dir.NY};
        HeatState[] states = HeatState.values();
        int blows = 0;
        while (blows < 12_000) {
            Piece p = randomPiece(rnd);
            for (int i = 0; i < 40; i++, blows++) {
                if (rnd.nextInt(8) == 0) ForgeRule.leaveFire(p, states[rnd.nextInt(states.length)]);
                if (p.pattern == null && rnd.nextInt(15) == 0) ForgeRule.setPattern(p, Pattern.PICK_HEAD);
                int before = p.g.metal(), slagBefore = p.g.slagTotal(), blowsBefore = p.blows;
                Piece was = p.copy();
                List<BlowEvent> ev;
                if (rnd.nextInt(25) == 0) {
                    ev = ForgeRule.burn(p);
                } else {
                    int cx = rnd.nextInt(Grid.W + 2) - 1, cy = rnd.nextInt(Grid.H + 2) - 1;
                    ForgeRule.Kind kind = rnd.nextInt(3) == 0 ? ForgeRule.Kind.PEEN : ForgeRule.Kind.FACE;
                    ForgeRule.Dir fwd = dirs[rnd.nextInt(4)];
                    HeatState state = states[rnd.nextInt(states.length)];
                    boolean punch = rnd.nextInt(3) == 0, free = rnd.nextInt(4) == 0;
                    ForgeRule.Preview pre = ForgeRule.preview(p, kind, cx, cy, fwd, state, punch, free, IRON);
                    assertEquals(was, p, "the preview must not change the piece");
                    List<ForgeRule.Move> moves = new ArrayList<>();
                    ev = ForgeRule.blow(p, kind, cx, cy, fwd, state, punch, free, IRON, moves);
                    assertEquals(ev, pre.events(), "the preview's events must be the blow's");
                    assertEquals(moves, pre.moves(), "the preview's moves must be the blow's");
                    boolean draw = has(ev, BlowEvent.Kind.PEEN);
                    for (ForgeRule.Move m : moves) {
                        int far = Math.abs(m.sx() - m.dx()) + Math.abs(m.sy() - m.dy());
                        assertTrue(far >= 1 && far <= (draw ? ForgeRule.REACH : 1), "a move out of reach: " + m + " in " + ev);
                        if (draw) assertTrue(m.dx() - m.sx() == far * fwd.x() && m.dy() - m.sy() == far * fwd.y(), "a draw must go straight ahead: " + m);
                    }
                    if (!punch) assertFalse(has(ev, BlowEvent.Kind.PUNCH) || has(ev, BlowEvent.Kind.RAW), "no punch without the punch held");
                    if (ForgeRule.uncounted(ev)) assertEquals(was, p, "a miss or a gap must change nothing");
                    else assertEquals(blowsBefore + 1, p.blows, "a counted blow");
                }
                int lost = 0, slagOut = 0;
                for (BlowEvent e : ev) {
                    if (e.isLoss()) lost += e.amount();
                    if (e.kind() == BlowEvent.Kind.SLAG) slagOut += e.amount();
                }
                assertEquals(before - lost, p.g.metal(), "metal must change only by the reported losses: " + ev);
                assertTrue(p.g.slagTotal() <= slagBefore - slagOut, "slag never grows: " + ev);
                for (int y = 0; y < Grid.H; y++)
                    for (int x = 0; x < Grid.W; x++) {
                        int h = p.g.h(x, y);
                        assertTrue(h >= 0 && h <= Grid.HMAX, "height out of range: " + h);
                        assertFalse(p.g.eye(x, y) && h != 0, "an eye holds metal");
                        assertTrue(p.g.slag(x, y) >= 0 && p.g.slag(x, y) <= 3, "slag out of range");
                        assertFalse(h == 0 && p.g.slag(x, y) != 0, "slag in an empty cell");
                    }
                assertEquals(p.gradeNow(), p.grade, "the stored grade must equal a fresh count");
                assertTrue(p.cold >= 0 && p.cold <= 2, "cold blows 0 to 2");
            }
        }
    }

    static Piece billet() {
        Piece p = Piece.bloom();
        for (int y = 0; y < Grid.H; y++)
            for (int x = 0; x < Grid.W; x++) p.g.set(x, y, p.g.h(x, y), 0, false);
        return p;
    }

    static boolean has(List<BlowEvent> ev, BlowEvent.Kind kind) {
        return ev.stream().anyMatch(e -> e.kind() == kind);
    }

    /** Test 7: a bloom struck at Orange loses metal and no slag. */
    @Test
    void aBloomStruckAtOrangeCrumbles() {
        Piece p = Piece.bloom();
        List<BlowEvent> ev = ForgeRule.blow(p, ForgeRule.Kind.FACE, 5, 4, N, HeatState.ORANGE, false, false, IRON);
        assertTrue(has(ev, BlowEvent.Kind.CRUMBLE));
        assertEquals(97, p.g.metal(), "1 unit lost at Orange");
        assertEquals(45, p.g.slagTotal(), "no slag leaves below Yellow");
        ForgeRule.blow(p, ForgeRule.Kind.PEEN, 5, 4, N, HeatState.RED, false, false, IRON);
        assertEquals(95, p.g.metal(), "2 units lost at Red");
        assertEquals(45, p.g.slagTotal());
    }

    /** Test 8: two dark blows crack a billet, a red blow between them resets the count, and a white blow mends the crack. */
    @Test
    void coldBlowsCrackAndWhiteHeatMends() {
        Piece p = billet();
        assertFalse(has(ForgeRule.blow(p, ForgeRule.Kind.FACE, 5, 4, N, HeatState.DARK, false, false, IRON), BlowEvent.Kind.CRACK));
        assertEquals(1, p.cold);
        ForgeRule.blow(p, ForgeRule.Kind.FACE, 5, 4, N, HeatState.RED, false, false, IRON);
        assertEquals(0, p.cold, "a red blow resets the count");
        assertFalse(has(ForgeRule.blow(p, ForgeRule.Kind.FACE, 5, 4, N, HeatState.DARK, false, false, IRON), BlowEvent.Kind.CRACK));
        assertFalse(p.crack);
        assertTrue(has(ForgeRule.blow(p, ForgeRule.Kind.FACE, 5, 4, N, HeatState.DARK, false, false, IRON), BlowEvent.Kind.CRACK));
        assertTrue(p.crack);
        ForgeRule.blow(p, ForgeRule.Kind.FACE, 5, 4, N, HeatState.YELLOW, false, false, IRON);
        assertTrue(p.crack, "yellow does not mend");
        assertTrue(has(ForgeRule.blow(p, ForgeRule.Kind.FACE, 5, 4, N, HeatState.WHITE, false, false, IRON), BlowEvent.Kind.HEAL));
        assertFalse(p.crack);
    }

    static Piece met() {
        Piece p = Reference.piece(Reference.walkthrough().steps().getLast().after());
        assertEquals(Grade.FINE, p.gradeNow());
        return p;
    }

    /** Test 13: a free punch needs the punch and sneaking, is refused on a bloom, and a hole in a square of the outline lowers the grade for good. */
    @Test
    void aFreePunchNeedsThePunchAndSneaking() {
        Piece p = met();
        int x = 2, y = 3;
        assertEquals('X', Pattern.PICK_HEAD.mark(x, y));
        assertFalse(has(ForgeRule.blow(p.copy(), ForgeRule.Kind.FACE, x, y, N, HeatState.YELLOW, true, false, IRON), BlowEvent.Kind.PUNCH), "not sneaking");
        assertFalse(has(ForgeRule.blow(p.copy(), ForgeRule.Kind.FACE, x, y, N, HeatState.YELLOW, false, true, IRON), BlowEvent.Kind.PUNCH), "no punch held");
        List<BlowEvent> ev = ForgeRule.blow(p, ForgeRule.Kind.FACE, x, y, N, HeatState.YELLOW, true, true, IRON);
        assertTrue(has(ev, BlowEvent.Kind.PUNCH));
        assertTrue(p.g.eye(x, y) && p.g.h(x, y) == 0);
        assertEquals(Grade.SOUND, p.grade, "one square of the outline is now a hole");
        // The hole can never be filled again: gathers and draws round it leave it a hole.
        for (int i = 0; i < 40; i++) {
            ForgeRule.blow(p, i % 2 == 0 ? ForgeRule.Kind.PEEN : ForgeRule.Kind.FACE, x - 1 + i % 3, y - 1 + i % 2, ForgeRule.Dir.byIndex(i), HeatState.WHITE, false, false, IRON);
            assertTrue(p.g.eye(x, y) && p.g.h(x, y) == 0, "metal entered a hole");
            assertTrue(p.gradeNow() != Grade.FINE, "a hole in the outline can never be Fine again");
        }
        Piece bloom = Piece.bloom();
        Piece was = bloom.copy();
        ev = ForgeRule.blow(bloom, ForgeRule.Kind.FACE, 5, 4, N, HeatState.WHITE, true, true, IRON);
        assertTrue(ev.size() == 1 && ev.get(0).kind() == BlowEvent.Kind.RAW, "a bloom cannot be punched");
        assertEquals(was, bloom);
    }

    /**
     * Test 14: durability follows the metal, the grade and the finish, rounded down at each step. Soft iron of 0.05%
     * carbon lasts 256 uses as a Fine pick: a head forged in 3 heats gives 288, and in 4 heats 256.
     */
    @Test
    void durabilityFollowsTheGradeAndTheFinish() {
        Piece p = met();
        assertEquals(256, IRON.fine().get(Pattern.PICK_HEAD.name()));
        p.heats = 3;
        assertEquals(288, Worth.durability(p, IRON));
        p.heats = 4;
        assertEquals(Finish.PLAIN, Finish.of(p));
        assertEquals(256, Worth.durability(p, IRON));
        p.heats = 9;
        assertEquals(Finish.SCALED, Finish.of(p));
        assertEquals(256, Worth.durability(p, IRON), "fire scale is a look only");
        p.grade = Grade.SOUND;
        assertEquals(208, Worth.durability(p, IRON));
        p.heats = 2;
        assertEquals(234, Worth.durability(p, IRON));
        p.grade = Grade.ROUGH;
        assertEquals(180, Worth.durability(p, IRON));
        p.heats = 5;
        assertEquals(160, Worth.durability(p, IRON));
        p.crack = true;
        assertEquals(120, Worth.durability(p, IRON), "a cracked head is Rough times 3/4");
        p.heats = 2;
        assertEquals(120, Worth.durability(p, IRON), "and a bright finish adds nothing to it");
        assertEquals(3, Grade.values().length, "three grades");
        // The heat limits are the pattern's own, and a pair of tool and metal with no line in the table is worth nothing here.
        Pattern slow = new Pattern("slow", Pattern.PICK_HEAD.rows(), Pattern.PICK_HEAD.need(), 6, 12);
        assertEquals(Finish.BRIGHT, Finish.of(6, slow));
        assertEquals(Finish.PLAIN, Finish.of(6, Pattern.PICK_HEAD));
        assertEquals(Finish.SCALED, Finish.of(12, slow));
        p.pattern = slow;
        assertEquals(0, Worth.durability(p, IRON));
    }

    /** The low-iron warning: within 6 units of what a Fine head needs, which for the pick is 72 before its eyes are punched and 70 after. */
    @Test
    void lowIronIsCountedFromThePattern() {
        Piece p = Piece.bloom();
        assertFalse(Worth.lowIron(p), "no pattern, no warning");
        ForgeRule.setPattern(p, Pattern.PICK_HEAD);
        assertEquals(66, Pattern.PICK_HEAD.fineMetal(p.g));
        assertFalse(Worth.lowIron(p));
        Piece q = met();
        assertEquals(64, Pattern.PICK_HEAD.fineMetal(q.g));
        assertFalse(Worth.lowIron(q), "the walkthrough ends with 92 units: plenty");
        for (int y = 0; y < Grid.H; y++)
            for (int x = 0; x < Grid.W; x++) {
                char mark = Pattern.PICK_HEAD.mark(x, y);
                if (mark == 'X') q.g.set(x, y, Pattern.FULL, 0, false);
                else if (mark == '.') q.g.set(x, y, 0, 0, false);
            }
        assertEquals(64, q.g.metal());
        assertTrue(Worth.lowIron(q), "a head with exactly enough has none to spare");
    }

    /**
     * The action bar's lines about the head are picked by grade and by how many squares are empty. For the pattern
     * there is, every line the rule can reach is written, and no line is written that it cannot reach.
     */
    @Test
    void everyHeadLineCanBeReachedAndEveryReachableLineIsWritten() throws Exception {
        Set<String> written = new TreeSet<>();
        try (var in = ForgeRuleTest.class.getResourceAsStream("/assets/wrought/lang/en_us.json")) {
            assertNotNull(in, "the language file should be on the test classpath");
            var json = JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            for (String key : json.keySet()) {
                if (!key.startsWith("smith.wrought.")) continue;
                String k = key.substring("smith.wrought.".length());
                if ((k.startsWith("blow.head.") && !k.equals("blow.head.cracked")) || k.startsWith("blow.head_fell.") || k.startsWith("blow.head_gone.")
                        || (k.startsWith("standing.") && !k.equals("standing.cracked"))) written.add(k);
            }
        }
        Pattern pattern = Pattern.PICK_HEAD;
        int cells = pattern.cells();
        Set<String> reachable = new TreeSet<>();
        for (int filled = 0; filled <= cells; filled++) {
            Grade grade = null;
            for (Grade g : Grade.values()) if (filled >= pattern.need()[g.ordinal()]) grade = g;
            int empty = cells - filled;
            if (grade == null) {
                // Below the pattern: reached by losing a square from a head, so never with every square filled.
                if (filled + 1 >= pattern.need()[0]) reachable.add(HeadLines.gone(empty));
                continue;
            }
            reachable.add(HeadLines.rise(grade, empty));
            reachable.add(HeadLines.standing(empty));
            // A fall ends at this grade only if a square more would have been a higher one.
            if (grade != Grade.FINE && filled + 1 >= pattern.need()[grade.ordinal() + 1]) reachable.add(HeadLines.fall(empty));
        }
        assertEquals(reachable, written);
    }

    /** The item's picture: four looks by height, and a key that tells two shapes or two finishes apart and nothing else. */
    @Test
    void aForgedShapeIsFourLooksAndTheFinish() {
        int[] looks = {ForgedShape.NOTCH, ForgedShape.THIN, ForgedShape.FULL, ForgedShape.FULL, ForgedShape.HEAVY, ForgedShape.HEAVY};
        for (int h = 0; h < looks.length; h++) assertEquals(looks[h], ForgedShape.look(h), "height " + h);
        Piece p = met();
        ForgedShape shape = ForgedShape.of(p);
        for (int y = 0; y < Grid.H; y++)
            for (int x = 0; x < Grid.W; x++) assertEquals(ForgedShape.look(p.g.h(x, y)), shape.look(x, y), "cell " + x + "," + y);
        assertEquals(Finish.BRIGHT, shape.finish());
        assertEquals(shape, ForgedShape.of(p.copy()), "the same grid and finish are one shape");
        // 2 and 3 units look the same, so they are one picture; a lump is another, and so is another finish.
        Piece same = p.copy(), lump = p.copy(), scaled = p.copy();
        same.g.set(3, 3, p.g.h(3, 3) == 2 ? 3 : 2, 0, false);
        assertEquals(ForgedShape.FULL, shape.look(3, 3));
        assertEquals(shape, ForgedShape.of(same));
        lump.g.set(11, 7, 4, 0, false);
        assertNotEquals(shape, ForgedShape.of(lump));
        scaled.heats = Pattern.PICK_HEAD.scaledHeats();
        assertNotEquals(shape, ForgedShape.of(scaled));
    }

    /** Spec test 15: grinding removes thin metal outside the outline and keeps the rest of the grid. */
    @Test
    void grindingRemovesThinMetalOutsideTheOutlineAndKeepsTheRest() {
        Piece p = met();
        // Outside the outline: a thin square, a full one and a heavy one. Inside it: a thin square.
        p.g.set(0, 0, 1, 0, false);
        p.g.set(1, 0, 2, 0, false);
        p.g.set(2, 0, 4, 0, false);
        p.g.set(4, 2, 1, 0, false);
        Grid before = p.g.copy();
        Pattern.PICK_HEAD.trim(p.g);
        for (int y = 0; y < Grid.H; y++)
            for (int x = 0; x < Grid.W; x++) {
                boolean flash = Pattern.PICK_HEAD.mark(x, y) == '.' && before.h(x, y) == 1;
                assertEquals(flash ? 0 : before.h(x, y), p.g.h(x, y), "cell " + x + "," + y);
                assertEquals(before.eye(x, y), p.g.eye(x, y), "eye " + x + "," + y);
            }
        assertEquals(0, p.g.h(0, 0), "thin flash outside the outline is ground off");
        assertEquals(2, p.g.h(1, 0), "full metal outside the outline stays");
        assertEquals(4, p.g.h(2, 0), "a lump outside the outline stays");
        assertEquals(1, p.g.h(4, 2), "a thin square inside the outline stays");
    }

    // ---- metals of different carbon and traits (the reference is tools/first-iron/forge_metals.py) -----------------

    static JsonObject metals() throws IOException {
        return JsonParser.parseString(Files.readString(Path.of("src/test/resources/forge_metals_fixtures.json"))).getAsJsonObject();
    }

    /** The working table of a metal with this much carbon (%) and these traits. */
    static WorkingTable table(double carbon, String... traits) {
        List<MetalTrait> ts = new ArrayList<>();
        for (String t : traits) ts.add(MetalTrait.byKey(t));
        return WorkingTable.of(carbon, ts, Numbers.SHIPPED, BurnNumbers.SHIPPED);
    }

    @Test
    void reproducesEveryMetalFixtureStep() throws IOException {
        JsonObject root = metals();
        int cases = 0, steps = 0;
        Set<String> kinds = new HashSet<>();
        for (JsonElement e : root.getAsJsonArray("cases")) {
            JsonObject c = e.getAsJsonObject();
            List<String> traits = new ArrayList<>();
            c.getAsJsonArray("traits").forEach(t -> traits.add(t.getAsString()));
            WorkingTable metal = table(c.get("carbon").getAsDouble(), traits.toArray(String[]::new));
            Reference.Case rc = Reference.parseCase(c);
            assertNull(Reference.replay(rc, metal));
            Piece p = Reference.piece(rc.steps().getLast().after());
            int want = c.get("durability").isJsonNull() ? 0 : c.get("durability").getAsInt();
            assertEquals(want, Worth.durability(p, metal), c.get("name").getAsString() + " durability");
            if (!c.get("billet").getAsBoolean()) {
                var size = c.getAsJsonArray("bloom_of");
                assertNull(Reference.mismatch(Blooms.of(size.get(0).getAsInt(), size.get(1).getAsInt()), c.getAsJsonObject("initial")));
            }
            cases++;
            steps += rc.steps().size();
            for (Reference.Step st : rc.steps())
                st.events().forEach(ev -> kinds.add(ev.isJsonArray() ? ev.getAsJsonArray().get(0).getAsString() : ev.getAsString()));
        }
        assertTrue(kinds.contains("hot_short") && kinds.contains("crack") && kinds.contains("cold"), "the metal fixtures reach the hot-short blow, a cold blow and a crack");
        assertEquals(24, cases);
        assertEquals(496, steps);
    }

    @Test
    void aBloomOfAnySizeIsLaidOutOnTheFeelCheckBlooms() throws IOException {
        Piece full = Blooms.of(98, 45);
        assertEquals(Piece.bloom(), full, "98 and 45 give the feel-check bloom, cell for cell");
        for (var e : metals().getAsJsonObject("bloom_sizes").entrySet()) {
            String[] size = e.getKey().split("_");
            assertNull(Reference.mismatch(Blooms.of(Integer.parseInt(size[0]), Integer.parseInt(size[1])), e.getValue().getAsJsonObject()), e.getKey());
        }
        for (int metal = 8; metal <= 126; metal++) {
            for (double share : new double[] {0.30, 0.46, 0.62, 0.78}) {
                int slag = Math.min(3 * Blooms.cells(metal), (int) Math.rint(metal * share));
                Piece p = Blooms.of(metal, slag);
                assertEquals(metal, p.g.metal(), "metal of " + metal + "/" + slag);
                assertEquals(slag, p.g.slagTotal(), "slag of " + metal + "/" + slag);
                assertTrue(p.g.tallest() <= Grid.HMAX);
                assertTrue(p.isBloom(), "a bloom of " + metal + "/" + slag + " is a bloom");
            }
        }
    }

    @Test
    void aFineBrightPickLastsByItsMetalAndItsTraits() throws IOException {
        Piece p = Reference.piece(Reference.walkthrough().steps().getLast().after());
        p.grade = Grade.FINE;
        p.crack = false;
        p.heats = 2;
        // The reference's own figures: the metal's Fine uses times 9/8, then each trait's eighths.
        JsonObject want = metals().getAsJsonObject("fine_bright");
        assertEquals(8, want.size());
        for (var e : want.entrySet()) {
            String[] key = e.getKey().split("/");
            WorkingTable metal = key.length == 1 ? table(Double.parseDouble(key[0])) : table(Double.parseDouble(key[0]), key[1]);
            assertEquals(e.getValue().getAsInt(), Worth.durability(p, metal), e.getKey());
        }
        // More carbon is worth more up to the best steel, and a soft iron pick is no vanilla iron pick's better by name alone.
        assertEquals(288, Worth.durability(p, table(0.05)));
        assertTrue(Worth.durability(p, table(0.19)) > Worth.durability(p, table(0.05)), "0.19% carbon outlasts 0.05%");
        assertTrue(Worth.durability(p, table(0.77)) > Worth.durability(p, table(0.50)) && Worth.durability(p, table(0.77)) > Worth.durability(p, table(1.20)));
    }

    @Test
    void theStiffestSteelIsStruckAsDarkAtRedAndSulfurousMetalCrumblesBelowYellow() {
        Piece p = Blooms.of(98, 0);
        assertFalse(p.isBloom());
        int metal = p.g.metal();
        List<BlowEvent> ev = ForgeRule.blow(p.copy(), ForgeRule.Kind.FACE, 5, 4, ForgeRule.Dir.PX, HeatState.RED, false, false, table(1.20));
        assertEquals(BlowEvent.Kind.COLD, ev.get(0).kind(), "red counts as dark for steel of 1.2% carbon");
        ev = ForgeRule.blow(p.copy(), ForgeRule.Kind.FACE, 5, 4, ForgeRule.Dir.PX, HeatState.RED, false, false, table(0.05, "phosphoric"));
        assertEquals(BlowEvent.Kind.FACE, ev.getLast().kind(), "phosphoric iron moves at red");
        Piece cold = p.copy();
        ev = ForgeRule.blow(cold, ForgeRule.Kind.FACE, 5, 4, ForgeRule.Dir.PX, HeatState.DARK, false, false, table(0.05, "phosphoric"));
        assertTrue(cold.crack, "and its first cold blow cracks it");
        Piece hot = p.copy();
        ev = ForgeRule.blow(hot, ForgeRule.Kind.FACE, 5, 4, ForgeRule.Dir.PX, HeatState.ORANGE, false, false, table(0.05, "sulfurous"));
        assertEquals(BlowEvent.Kind.HOT_SHORT, ev.get(0).kind());
        assertEquals(metal - 1, hot.g.metal(), "a hot-short blow loses one unit and moves nothing");
        assertEquals(1, hot.blows);
        ev = ForgeRule.blow(hot, ForgeRule.Kind.FACE, 5, 4, ForgeRule.Dir.PX, HeatState.YELLOW, false, false, table(0.05, "sulfurous"));
        assertEquals(BlowEvent.Kind.FACE, ev.getLast().kind(), "at yellow it moves as iron does");
        assertEquals(BlowEvent.Kind.MISS, ForgeRule.blow(hot, ForgeRule.Kind.FACE, 0, 0, ForgeRule.Dir.PX, HeatState.RED, false, false, table(0.05, "sulfurous")).get(0).kind());
    }
}
