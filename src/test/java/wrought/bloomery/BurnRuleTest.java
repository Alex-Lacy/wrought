package wrought.bloomery;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import wrought.bloomery.rule.Burn;
import wrought.bloomery.rule.BurnNumbers;
import wrought.bloomery.rule.Numbers;
import wrought.bloomery.rule.OreTable;
import wrought.smith.rule.HeatState;
import wrought.smith.rule.MetalWorth;

/**
 * The live burn against its reference, {@code tools/burn-feel-check/burn_rule.py}: 40 burns in
 * {@code burn_rule_fixtures.json}, compared sample by sample, and the 28 rows of what a metal is worth. The stepper is
 * fed the reference's own ore table, so every decimal must be within 0.006 of the printed value and every whole number
 * and flag exact. The table the Java smelting rule makes for clean hematite may differ from the reference's by 2%.
 */
public class BurnRuleTest {
    static final BurnNumbers K = BurnNumbers.SHIPPED;

    static JsonObject fixtures() throws IOException {
        return JsonParser.parseString(Files.readString(Path.of("src/test/resources/burn_rule_fixtures.json"))).getAsJsonObject();
    }

    static OreTable table(JsonObject root) {
        List<OreTable.Row> rows = new ArrayList<>();
        for (JsonElement e : root.getAsJsonArray("table")) {
            JsonObject r = e.getAsJsonObject();
            rows.add(new OreTable.Row(r.get("c").getAsDouble(), r.get("bloom_g").getAsDouble(), r.get("cast_g").getAsDouble(), r.get("carbon_in").getAsDouble(),
                    r.get("slag_g").getAsDouble()));
        }
        return new OreTable(rows);
    }

    @Test
    void theNumbersAreTheOnesTheFixturesWereMadeWith() throws IOException {
        JsonObject root = fixtures();
        JsonObject want = root.getAsJsonObject("numbers");
        JsonObject mine = JsonParser.parseString(K.json).getAsJsonObject().getAsJsonObject("numbers");
        int checked = 0;
        for (var e : want.entrySet()) {
            String key = e.getKey().toLowerCase(Locale.ROOT);
            double v = e.getValue().getAsDouble();
            switch (e.getKey()) {
                case "DT" -> assertEquals(v, K.dt, 0, "DT");
                case "C_MIN" -> assertEquals(v, K.cMin, 0, "C_MIN");
                case "C_MAX" -> assertEquals(v, K.cMax, 0, "C_MAX");
                default -> {
                    assertTrue(mine.has(key), "burn.json has no " + key);
                    assertEquals(v, mine.get(key).getAsDouble(), 0, key);
                }
            }
            checked++;
        }
        assertEquals(want.size(), checked);
        // Two numbers are the game's alone: how many ticks a step takes, and from how many melted units the pull says so.
        assertEquals(5, K.ranToldUnits, "ran_told_units");
        assertEquals(want.size() - 3 + 2, mine.size(), "burn.json holds the reference's numbers, step_ticks and ran_told_units, and no others");
        JsonArray knots = root.getAsJsonArray("bed_knots");
        assertEquals(knots.size(), K.bedKnots.length);
        for (int n = 0; n < knots.size(); n++) {
            assertEquals(knots.get(n).getAsJsonArray().get(0).getAsDouble(), K.bedKnots[n][0], 0);
            assertEquals(knots.get(n).getAsJsonArray().get(1).getAsDouble(), K.bedKnots[n][1], 0);
        }
    }

    /** Applies one event of a case to the burn. Every event in the fixtures is one the furnace took. */
    static void apply(Burn b, JsonElement action, String where) {
        boolean ok;
        if (action.isJsonArray()) {
            JsonArray a = action.getAsJsonArray();
            ok = switch (a.get(0).getAsString()) {
                case "C" -> b.feedCharcoal(a.get(1).getAsDouble());
                case "S" -> b.feedScrap(a.get(1).getAsInt(), a.get(2).getAsDouble(), a.get(3).getAsInt());
                default -> throw new IllegalArgumentException(where + ": " + a);
            };
        } else {
            ok = switch (action.getAsString()) {
                case "O" -> b.feedOre();
                case "light" -> b.light();
                case "tap" -> b.tap();
                case "pull" -> b.pull();
                default -> throw new IllegalArgumentException(where + ": " + action);
            };
        }
        assertTrue(ok, where + ": the furnace should take " + action);
    }

    static void near(double want, double got, String what) {
        assertEquals(want, got, 0.006, what);
    }

    @Test
    void reproducesEverySampleOfEveryCase() throws IOException {
        JsonObject root = fixtures();
        OreTable table = table(root);
        int cases = 0, samples = 0, stalls = 0;
        for (JsonElement ce : root.getAsJsonArray("cases")) {
            JsonObject c = ce.getAsJsonObject();
            String name = c.get("name").getAsString();
            JsonArray events = c.getAsJsonArray("events"), want = c.getAsJsonArray("samples");
            Burn b = new Burn(K, table);
            int next = 0, sample = 0;
            boolean stalled = false, shimmerAfterStall = false;
            // Before step k + 1, every event whose step is k, in order; then the step. Until the burn is dead.
            while (!b.dead) {
                while (next < events.size() && events.get(next).getAsJsonArray().get(0).getAsInt() == b.n) {
                    apply(b, events.get(next).getAsJsonArray().get(1), name + " event " + next);
                    next++;
                }
                if (b.dead && b.n % 4 != 0) break;
                b.step();
                if (b.n % 4 == 0) {
                    assertTrue(sample < want.size(), name + ": more samples than the reference has, at step " + b.n);
                    JsonObject w = want.get(sample++).getAsJsonObject();
                    Burn.Read r = b.read();
                    String at = name + " step " + b.n + " ";
                    assertEquals(w.get("n").getAsInt(), r.n(), at + "n");
                    near(w.get("c").getAsDouble(), r.c(), at + "c");
                    near(w.get("bed").getAsDouble(), r.bed(), at + "bed");
                    near(w.get("carbon").getAsDouble(), r.carbon(), at + "carbon");
                    near(w.get("pool").getAsDouble(), r.pool(), at + "pool");
                    assertEquals(w.get("flame").getAsString(), r.flame().id, at + "flame");
                    assertEquals(w.get("units").getAsInt(), r.units(), at + "units");
                    assertEquals(w.get("sparks").getAsInt(), r.sparks(), at + "sparks");
                    assertEquals(w.get("drips").getAsBoolean(), r.drips(), at + "drips");
                    assertEquals(w.get("ran_units").getAsInt(), r.ranUnits(), at + "ran_units");
                    assertEquals(w.get("pool_look").getAsInt(), r.poolLook(), at + "pool_look");
                    assertEquals(w.get("choked").getAsBoolean(), r.choked(), at + "choked");
                    assertEquals(w.get("guttering").getAsBoolean(), r.guttering(), at + "guttering");
                    assertEquals(w.get("dying").getAsBoolean(), r.dying(), at + "dying");
                    assertEquals(w.get("rising").getAsBoolean(), r.rising(), at + "rising");
                    assertEquals(w.get("stalled").getAsBoolean(), r.stalled(), at + "stalled");
                    assertEquals(w.get("room").getAsInt(), r.room(), at + "room");
                    if (r.stalled()) stalled = true;
                    else if (stalled && r.rising()) shimmerAfterStall = true;
                }
            }
            assertEquals(events.size(), next, name + ": every event was taken");
            assertEquals(want.size(), sample, name + ": every sample was compared");
            JsonObject w = c.getAsJsonObject("result");
            Burn.Result r = b.result();
            double carbon = r.carbonHundredths() / 100.0;
            assertEquals(w.get("units").getAsInt(), r.units(), name + " units");
            assertEquals(w.get("carbon_hundredths").getAsInt(), r.carbonHundredths(), name + " carbon");
            assertEquals(w.get("label").getAsString(), MetalWorth.label(carbon, K).key().replace('_', ' '), name + " label");
            assertEquals(w.get("hardness").getAsInt(), BurnNumbers.halfUp(MetalWorth.hardness(carbon, K)), name + " hardness");
            assertEquals(w.get("mining_level").getAsString(), MetalWorth.miningLevel(carbon, K).key(), name + " mining level");
            assertEquals(w.get("uses_fine").getAsInt(), MetalWorth.usesFine(carbon, K), name + " uses");
            assertEquals(w.get("mining_speed").getAsInt(), MetalWorth.miningSpeedTenths(carbon, K), name + " speed");
            assertEquals(w.get("size").getAsString(), r.units() >= K.pickMark ? "enough" : r.units() >= K.pickLeast ? "barely" : "too_little", name + " size");
            assertEquals(w.get("ran_units").getAsInt(), r.ranUnits(), name + " ran");
            assertEquals(w.get("nuggets").getAsInt(), r.nuggets(), name + " nuggets");
            assertEquals(w.get("over_units").getAsInt(), r.overUnits(), name + " over");
            assertEquals(w.get("lean_units").getAsInt(), r.leanUnits(), name + " lean units");
            assertEquals(w.get("lean").getAsBoolean(), r.lean(), name + " lean");
            assertEquals(w.get("slag_units").getAsInt(), r.slagUnits(), name + " slag units");
            assertEquals(w.get("slaggy").getAsBoolean(), r.slaggy(), name + " slaggy");
            assertEquals(w.get("ended").getAsString(), r.ended().id, name + " ended");
            cases++;
            samples += sample;
            if (stalled) stalls++;
            if (name.equals("held_flame_stalls") || name.equals("stall_then_fed_harder"))
                assertTrue(stalled && shimmerAfterStall, name + ": the bloom stalls, and shimmers again after it");
        }
        assertEquals(40, cases);
        assertEquals(2910, samples);
        assertEquals(2, stalls, "two cases run a bloom into a stall and out of it");
    }

    @Test
    void whatAMetalIsWorthAtEveryRow() throws IOException {
        JsonArray rows = fixtures().getAsJsonArray("worth");
        assertEquals(28, rows.size());
        String[] states = {"dark", "red", "orange", "yellow", "white"};
        for (JsonElement e : rows) {
            JsonObject w = e.getAsJsonObject();
            double carbon = w.get("carbon").getAsDouble();
            String at = "carbon " + carbon + " ";
            assertEquals(w.get("label").getAsString(), MetalWorth.label(carbon, K).key().replace('_', ' '), at + "label");
            assertEquals(w.get("spark_level").getAsInt(), K.sparkLevel(carbon), at + "sparks");
            assertEquals(w.get("hardness").getAsInt(), BurnNumbers.halfUp(MetalWorth.hardness(carbon, K)), at + "hardness");
            assertEquals(w.get("mining_level").getAsString(), MetalWorth.miningLevel(carbon, K).key(), at + "mining level");
            assertEquals(w.get("uses_fine").getAsInt(), MetalWorth.usesFine(carbon, K), at + "uses");
            assertEquals(w.get("mining_speed").getAsInt(), MetalWorth.miningSpeedTenths(carbon, K), at + "speed");
            JsonObject t = w.getAsJsonObject("working_table");
            int[] budget = MetalWorth.budget(carbon, K);
            assertEquals(HeatState.values().length, budget.length);
            List<String> cold = new ArrayList<>();
            for (int s = 0; s < states.length; s++) {
                assertEquals(t.getAsJsonObject("budget").get(states[s]).getAsInt(), budget[s], at + states[s]);
                if (s == 0 || (s == 1 && budget[s] == 0)) cold.add(states[s]);
            }
            List<String> wantCold = new ArrayList<>();
            t.getAsJsonArray("cold_states").forEach(x -> wantCold.add(x.getAsString()));
            assertEquals(wantCold, cold, at + "cold states");
            assertEquals(t.get("burn_c").getAsInt(), MetalWorth.burnC(carbon, K), at + "burn");
            assertEquals(t.get("sparks_c").getAsInt(), MetalWorth.sparksC(carbon, K), at + "sparks heat");
        }
    }

    /**
     * A bloom that has stopped growing short of the notch takes another ore at once, whatever the fire: orange, blue
     * or white-tipped. At the notch it takes none. The hint "short of the notch" can therefore always be obeyed.
     */
    @Test
    void aBloomShortOfTheNotchAlwaysTakesAnotherOre() throws IOException {
        OreTable table = table(fixtures());
        for (double bed : new double[] {1.0, 2.5, 4.5}) {
            for (int units = K.sparkMinUnits; units <= K.pickMark + 2; units++) {
                Burn b = new Burn(K, table);
                assertTrue(b.feedCharcoal(1.0) && b.feedCharcoal(1.0) && b.light());
                b.coming.clear();
                b.bed = bed;
                b.c = K.bedRichness(bed);
                b.metalG = units * K.unitG;
                b.room = 1;
                String at = units + " units at a bed of " + bed + ": ";
                assertTrue(b.smelting.isEmpty() && b.units() == units, at + "a bloom that has stopped growing");
                assertEquals(units < K.pickMark, b.takesOre(), at + "ore is taken exactly while it is short of the notch");
                assertEquals(units < K.pickMark, b.feedOre(), at + "and the feed agrees");
            }
        }
        // The flames the three beds stand for.
        assertTrue(K.bedRichness(1.0) < K.flameStarved && K.bedRichness(2.5) < K.flameSteel && K.bedRichness(4.5) >= K.flameSteel && K.bedRichness(4.5) < K.flameRich);
    }

    /** Two charcoal, a light and a third; the scrap at 4 s; charcoal at 8, 12, 16 and 20 s; a tap at 22 s and the pull at 24 s. */
    @Test
    void aScrapBloomAloneComesBackItsOwnSize() throws IOException {
        OreTable table = table(fixtures());
        for (int units = 1; units <= K.bloomCap; units++) {
            Burn b = new Burn(K, table);
            assertTrue(b.feedCharcoal(1.0) && b.feedCharcoal(1.0) && b.light() && b.feedCharcoal(1.0));
            boolean scrapIn = false, tapped = false;
            int charcoal = 0;
            while (!b.dead) {
                double t = b.n * K.dt;
                if (!scrapIn && t >= 4.0) scrapIn = b.feedScrap(units, 0.05, 20);
                if (charcoal < 4 && t >= 8.0 + 4.0 * charcoal && b.feedCharcoal(1.0)) charcoal++;
                if (!tapped && t >= 22.0) {
                    b.tap();
                    tapped = true;
                }
                if (t >= 24.0) b.pull();
                if (!b.dead) b.step();
            }
            assertTrue(scrapIn, "scrap of " + units + " units went in");
            assertEquals(units, b.result().units(), "a scrap bloom of " + units + " units comes back its own size");
            assertEquals(Burn.Ended.PULLED, b.result().ended());
        }
    }

    @Test
    void theJavaTableForCleanHematiteIsTheReferences() throws IOException {
        OreTable want = table(fixtures());
        OreTable got = OreTable.of(BloomeryRuleTest.pieces("clean_hematite").get(0), Numbers.SHIPPED);
        assertEquals(want.rows().size(), got.rows().size());
        for (int n = 0; n < want.rows().size(); n++) {
            OreTable.Row w = want.rows().get(n), g = got.rows().get(n);
            String at = "c " + w.c() + " ";
            assertEquals(w.c(), g.c(), 1e-12, at + "c");
            // Iron won is solid and liquid together: the split between them moves where the bloom starts to melt.
            within2(w.bloomG() + w.castG(), g.bloomG() + g.castG(), 0.05, at + "iron won");
            within2(w.carbonIn(), g.carbonIn(), 0.0005, at + "carbon");
            within2(w.slagG(), g.slagG(), 0.05, at + "slag");
        }
    }

    static void within2(double want, double got, double floor, String what) {
        assertTrue(Math.abs(want - got) <= Math.max(floor, 0.02 * Math.abs(want)), what + ": " + want + " in the reference, " + got + " here");
    }
}
