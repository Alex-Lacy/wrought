package io.github.alexlacy.wrought.smith;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.alexlacy.wrought.smith.rule.BlowEvent;
import io.github.alexlacy.wrought.smith.rule.ForgeRule;
import io.github.alexlacy.wrought.smith.rule.Grade;
import io.github.alexlacy.wrought.smith.rule.Grid;
import io.github.alexlacy.wrought.smith.rule.HeatState;
import io.github.alexlacy.wrought.smith.rule.Pattern;
import io.github.alexlacy.wrought.smith.rule.Piece;
import io.github.alexlacy.wrought.smith.rule.Reference;
import io.github.alexlacy.wrought.smith.rule.WorkingTable;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The blow rule against the reference (spec section 13, tests 1, 2, 7 and 8). */
public class ForgeRuleTest {
    static final WorkingTable IRON = WorkingTable.BLOOMERY_IRON;
    static final ForgeRule.Dir N = new ForgeRule.Dir(0, -1);

    static List<Reference.Case> fixtures() throws IOException {
        try (Reader r = Files.newBufferedReader(Path.of("src/test/resources/forge_rule_fixtures.json"))) {
            return Reference.cases(r);
        }
    }

    /** Test 1: every step of the 39 fixture cases: grid, slag, record fields and events. */
    @Test
    void reproducesEveryFixtureStep() throws IOException {
        List<Reference.Case> cases = fixtures();
        assertEquals(39, cases.size(), "fixture cases");
        int steps = 0;
        Set<String> kinds = new HashSet<>();
        for (Reference.Case c : cases) {
            assertNull(Reference.replay(c, IRON));
            steps += c.steps().size();
            for (Reference.Step s : c.steps())
                s.events().forEach(e -> kinds.add(e.isJsonArray() ? e.getAsJsonArray().get(0).getAsString() : e.getAsString()));
        }
        assertEquals(621, steps, "fixture steps");
        for (BlowEvent.Kind k : BlowEvent.Kind.values()) assertTrue(kinds.contains(k.id()), "no fixture reaches " + k.id());
    }

    /** Test 1: the whole walkthrough, 44 blows over 4 heats to a Fine head with 88 units left. */
    @Test
    void reproducesTheWalkthrough() {
        Reference.Case w = Reference.walkthrough();
        assertNull(Reference.replay(w, IRON));
        Piece p = Reference.piece(w.steps().getLast().after());
        assertEquals(Grade.FINE, p.grade);
        assertEquals(44, p.blows);
        assertEquals(4, p.heats);
        assertEquals(88, p.g.metal());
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
        Piece p = Piece.bloom();
        int mode = rnd.nextInt(4);
        if (mode != 0) {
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
     * Test 2: over 10,000 random blows on random pieces, metal changes only by the losses the events report, heights
     * stay 0 to 7, no eye holds metal, and the stored grade always equals a fresh count.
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
                    ev = ForgeRule.blow(p, rnd.nextInt(3) == 0 ? ForgeRule.Kind.PEEN : ForgeRule.Kind.FACE, cx, cy, dirs[rnd.nextInt(4)],
                            states[rnd.nextInt(states.length)], rnd.nextInt(3) == 0, IRON);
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
                assertEquals(p.pattern == null ? null : p.pattern.grade(p.g), p.grade, "the stored grade must equal a fresh count");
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
        List<BlowEvent> ev = ForgeRule.blow(p, ForgeRule.Kind.FACE, 5, 4, N, HeatState.ORANGE, false, IRON);
        assertTrue(has(ev, BlowEvent.Kind.CRUMBLE));
        assertEquals(97, p.g.metal(), "1 unit lost at Orange");
        assertEquals(45, p.g.slagTotal(), "no slag leaves below Yellow");
        ForgeRule.blow(p, ForgeRule.Kind.PEEN, 5, 4, N, HeatState.RED, false, IRON);
        assertEquals(95, p.g.metal(), "2 units lost at Red");
        assertEquals(45, p.g.slagTotal());
    }

    /** Test 8: two dark blows crack a billet, a red blow between them resets the count, and a white blow mends the crack. */
    @Test
    void coldBlowsCrackAndWhiteHeatMends() {
        Piece p = billet();
        assertFalse(has(ForgeRule.blow(p, ForgeRule.Kind.FACE, 5, 4, N, HeatState.DARK, false, IRON), BlowEvent.Kind.CRACK));
        assertEquals(1, p.cold);
        ForgeRule.blow(p, ForgeRule.Kind.FACE, 5, 4, N, HeatState.RED, false, IRON);
        assertEquals(0, p.cold, "a red blow resets the count");
        assertFalse(has(ForgeRule.blow(p, ForgeRule.Kind.FACE, 5, 4, N, HeatState.DARK, false, IRON), BlowEvent.Kind.CRACK));
        assertFalse(p.crack);
        assertTrue(has(ForgeRule.blow(p, ForgeRule.Kind.FACE, 5, 4, N, HeatState.DARK, false, IRON), BlowEvent.Kind.CRACK));
        assertTrue(p.crack);
        ForgeRule.blow(p, ForgeRule.Kind.FACE, 5, 4, N, HeatState.YELLOW, false, IRON);
        assertTrue(p.crack, "yellow does not mend");
        assertTrue(has(ForgeRule.blow(p, ForgeRule.Kind.FACE, 5, 4, N, HeatState.WHITE, false, IRON), BlowEvent.Kind.HEAL));
        assertFalse(p.crack);
    }
}
