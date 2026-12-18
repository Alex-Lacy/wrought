package wrought.bloomery;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import wrought.bloomery.rule.Numbers;
import wrought.bloomery.rule.OrePiece;
import wrought.bloomery.rule.Outcome;
import wrought.bloomery.rule.Smelt;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Technical test 4, the Java side (spec section 17): random charges, for stable answers, mass balance and time. The
 * charges come from {@code tools/first-iron/random_charges.py}, which draws them as the reference's test4.py does.
 * Each is smelted from the game's 4 starting points, which is timed, and again from 7. It is a long run, so it only
 * runs when asked for:
 *
 * <pre>
 * python3 tools/first-iron/random_charges.py iron 10000 0 &gt; build/charges_iron.json
 * ./gradlew test --tests wrought.bloomery.RandomChargeRun -Dwrought.randomCharges=build/charges_iron.json
 * </pre>
 *
 * The report is written to {@code build/reports/random_charges_<pool>.txt}. The pass marks are asserted for the iron
 * pool only; a run over all ore types is reported and not judged. {@code -Dwrought.randomChargeThreads} sets how many
 * charges are smelted at once (default 1, so the times are those of one smelt on a quiet machine).
 */
public class RandomChargeRun {
    static final Numbers K = Numbers.SHIPPED;
    /** The second setting: the ladder of the reference's test, from 7 starting points. */
    static final List<double[]> LADDER_B = List.of(new double[] {7, 1.0}, new double[] {8, 1.0}, new double[] {8, 1.01}, new double[] {8, 0.99},
            new double[] {9, 1.03}, new double[] {9, 0.97});

    record Result(int seed, String charge, int measures, String error, boolean failed, boolean failedB, int tries, double seconds, double balance,
                  String worstElement, double diff, String differs) {}

    private static double grams(Map<String, Double> el) {
        double g = 0;
        for (var e : el.entrySet()) g += e.getValue() * wrought.hearth.Thermo.am(e.getKey());
        return g;
    }

    private static String describe(JsonObject c) {
        StringBuilder s = new StringBuilder();
        for (JsonElement e : c.getAsJsonArray("ores")) s.append(e.getAsJsonObject().get("ore").getAsString()).append(" r").append(e.getAsJsonObject().get("roasts").getAsInt()).append(", ");
        s.append(c.get("charcoal").getAsInt()).append(" charcoal");
        if (c.get("scrap").isJsonObject()) s.append(", scrap");
        return s.toString();
    }

    private static Smelt.Charge charge(JsonObject c) {
        List<OrePiece> pieces = new ArrayList<>();
        for (JsonElement e : c.getAsJsonArray("ores")) pieces.add(BloomeryRuleTest.pieces(e.getAsJsonObject().get("ore").getAsString()).get(e.getAsJsonObject().get("roasts").getAsInt()));
        Map<String, Double> scrap = new LinkedHashMap<>();
        if (c.get("scrap").isJsonObject()) c.getAsJsonObject("scrap").entrySet().forEach(e -> scrap.put(e.getKey(), e.getValue().getAsDouble()));
        return new Smelt.Charge(pieces, c.get("charcoal").getAsInt(), scrap);
    }

    private static String pct(Map<String, Double> m, String key) {
        return String.format(Locale.ROOT, "%.3f", m.getOrDefault(key, 0.0));
    }

    /** What differs between the two game results, each with the values that decide it, from 4 and from 7 starting points. */
    private static String differs(Smelt.Chem a, Smelt.Chem b, Outcome ga, Outcome gb) {
        List<String> out = new ArrayList<>();
        if (ga.kind() != gb.kind()) out.add(String.format(Locale.ROOT, "kind %s / %s (carbon %.3f / %.3f%%)", ga.kind(), gb.kind(), a.carbonIn(), b.carbonIn()));
        if (!ga.traits().equals(gb.traits()))
            out.add(String.format(Locale.ROOT, "traits %s / %s (phosphorus %s / %s%%, sulfur %s / %s%%)", ga.traits(), gb.traits(), pct(ga.metalPct(), "p"), pct(gb.metalPct(), "p"),
                    pct(ga.metalPct(), "s"), pct(gb.metalPct(), "s")));
        if (ga.slag() != gb.slag())
            out.add(String.format(Locale.ROOT, "slag %s / %s (iron oxide %.2f / %.2f%%, viscosity %.2f / %.2f Pa s, matte %.2f / %.2f g)", ga.slag(), gb.slag(), a.feoPct(), b.feoPct(),
                    a.visc(), b.visc(), grams(a.matte()), grams(b.matte())));
        if (ga.beads() != gb.beads()) out.add(String.format(Locale.ROOT, "beads %s / %s (iron that ran %.4f / %.4f)", ga.beads(), gb.beads(), a.castShare(), b.castShare()));
        if (ga.lumps() != gb.lumps()) out.add("lumps " + ga.lumps() + " / " + gb.lumps());
        if (!ga.why().equals(gb.why()))
            out.add(String.format(Locale.ROOT, "why %s / %s (yield %.4f / %.4f, ran %.4f / %.4f, viscosity %.2f / %.2f Pa s)", ga.why(), gb.why(), a.yield(), b.yield(), a.castShare(),
                    b.castShare(), a.visc(), b.visc()));
        if (ga.blooms().size() != gb.blooms().size()) out.add(String.format(Locale.ROOT, "blooms %d / %d (units %d / %d)", ga.blooms().size(), gb.blooms().size(), ga.ironOut(), gb.ironOut()));
        return String.join("; ", out);
    }

    static Result one(JsonObject c) {
        int seed = c.get("i").getAsInt();
        String text = describe(c);
        int measures = c.getAsJsonArray("ores").size() + c.get("charcoal").getAsInt() + (c.get("scrap").isJsonObject() ? 1 : 0);
        try {
            Smelt.Charge charge = charge(c);
            long t0 = System.nanoTime();
            Smelt.Chem a = Smelt.solve(charge, K);
            double seconds = (System.nanoTime() - t0) / 1e9;
            Smelt.Chem b = Smelt.solve(charge, K, LADDER_B);
            double balance = 0;
            String worst = "";
            if (!a.failed()) {
                Map<String, Double> total = new LinkedHashMap<>();
                for (Map<String, Double> part : List.of(a.bloom(), a.cast(), a.slagEl(), a.solids(), a.matte(), a.fume())) part.forEach((e, v) -> total.merge(e, v, Double::sum));
                for (var e : a.charged().entrySet()) {
                    if (e.getKey().equals("O") || e.getKey().equals("C")) continue;
                    double off = Math.abs(total.getOrDefault(e.getKey(), 0.0) - e.getValue()) / Math.max(e.getValue(), 1e-9);
                    if (off > balance) {
                        balance = off;
                        worst = e.getKey();
                    }
                }
            }
            double diff = 0;
            String differs = "";
            if (!a.failed() && !b.failed()) {
                double m = grams(a.charged());
                for (int i = 0; i < 3; i++) {
                    Map<String, Double> pa = i == 0 ? a.bloom() : i == 1 ? a.cast() : a.matte(), pb = i == 0 ? b.bloom() : i == 1 ? b.cast() : b.matte();
                    diff = Math.max(diff, Math.abs(grams(pa) - grams(pb)) / m);
                }
                differs = differs(a, b, Outcome.of(a, K, false), Outcome.of(b, K, false));
            } else if (a.failed() != b.failed()) {
                differs = "sintered " + a.failed() + " / " + b.failed();
            }
            return new Result(seed, text, measures, null, a.failed(), b.failed(), a.tries(), seconds, balance, worst, diff, differs);
        } catch (RuntimeException e) {
            return new Result(seed, text, measures, e.toString(), false, false, 0, 0, 0, "", 0, "");
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "wrought.randomCharges", matches = ".+")
    void randomChargesGiveStableAnswersKeepTheirMassAndAreQuick() throws Exception {
        JsonObject file = JsonParser.parseString(Files.readString(Path.of(System.getProperty("wrought.randomCharges")))).getAsJsonObject();
        String pool = file.get("pool").getAsString();
        JsonArray charges = file.getAsJsonArray("charges");
        int threads = Integer.getInteger("wrought.randomChargeThreads", 1);

        // Every ore's table is built, and the solver warmed, before anything is timed.
        Set<String> ores = new TreeSet<>();
        for (JsonElement c : charges) for (JsonElement o : c.getAsJsonObject().getAsJsonArray("ores")) ores.add(o.getAsJsonObject().get("ore").getAsString());
        for (String ore : ores) BloomeryRuleTest.pieces(ore);
        for (int i = 0; i < Math.min(40, charges.size()); i++) one(charges.get(i).getAsJsonObject());

        ExecutorService workers = Executors.newFixedThreadPool(threads);
        List<Future<Result>> waiting = new ArrayList<>();
        for (JsonElement c : charges) waiting.add(workers.submit(() -> one(c.getAsJsonObject())));
        List<Result> all = new ArrayList<>();
        for (Future<Result> f : waiting) all.add(f.get());
        workers.shutdown();

        List<Result> errors = all.stream().filter(r -> r.error() != null).toList();
        List<Result> ok = all.stream().filter(r -> r.error() == null).toList();
        List<Result> sintered = ok.stream().filter(Result::failed).toList();
        List<Result> good = ok.stream().filter(r -> !r.failed()).toList();
        List<Result> both = good.stream().filter(r -> !r.failedB()).toList();
        List<Result> disagree = ok.stream().filter(r -> !r.differs().isEmpty()).toList();
        double[] times = ok.stream().mapToDouble(Result::seconds).sorted().toArray();
        double median = times.length == 0 ? 0 : times[times.length / 2], p95 = times.length == 0 ? 0 : times[(int) (times.length * 0.95)], worst = times.length == 0 ? 0 : times[times.length - 1];
        double worstFull = ok.stream().filter(r -> r.measures() == K.smeltLimit).mapToDouble(Result::seconds).max().orElse(0);
        long full = ok.stream().filter(r -> r.measures() == K.smeltLimit).count();
        double worstBalance = good.stream().mapToDouble(Result::balance).max().orElse(0);
        double agreement = both.isEmpty() ? 1 : 1 - (double) disagree.size() / ok.size();

        List<String> lines = new ArrayList<>();
        lines.add(String.format(Locale.ROOT, "Random charges, %s pool (%d ore types): %d charges, seeds %d to %d, %d at a time", pool, ores.size(), all.size(),
                all.getFirst().seed(), all.getLast().seed(), threads));
        lines.add(String.format(Locale.ROOT, "Exceptions %d; sintered (every step of the ladder failed) %d; needed the ladder %d; sintered from 7 starts %d", errors.size(), sintered.size(),
                good.stream().filter(r -> r.tries() > 1).count(), ok.stream().filter(Result::failedB).count()));
        lines.add(String.format(Locale.ROOT, "Time for one smelt from 4 starts: median %.3f s, 95th percentile %.3f s, worst %.3f s", median, p95, worst));
        lines.add(String.format(Locale.ROOT, "Full charges of %d measures: %d, worst %.3f s", K.smeltLimit, full, worstFull));
        lines.add(String.format(Locale.ROOT, "Mass balance, worst element of the worst charge: %.2e", worstBalance));
        lines.add(String.format(Locale.ROOT, "4 against 7 starts: more than 1%% of the charge apart in %d of %d; game result differs in %d of %d (agreement %.2f%%)",
                both.stream().filter(r -> r.diff() > 0.01).count(), both.size(), disagree.size(), ok.size(), 100 * agreement));
        for (Result r : errors) lines.add("  exception: seed " + r.seed() + " [" + r.charge() + "] " + r.error());
        for (Result r : sintered) lines.add("  sintered: seed " + r.seed() + " [" + r.charge() + "]");
        good.stream().sorted((x, y) -> Double.compare(y.balance(), x.balance())).limit(5)
                .forEach(r -> lines.add(String.format(Locale.ROOT, "  balance: seed %d %.2e on %s [%s]", r.seed(), r.balance(), r.worstElement(), r.charge())));
        ok.stream().sorted((x, y) -> Double.compare(y.seconds(), x.seconds())).limit(5)
                .forEach(r -> lines.add(String.format(Locale.ROOT, "  slowest: seed %d %.3f s [%s]", r.seed(), r.seconds(), r.charge())));
        for (Result r : disagree) lines.add(String.format(Locale.ROOT, "  differs: seed %d, %.4f of the charge apart: %s [%s]", r.seed(), r.diff(), r.differs(), r.charge()));
        Path report = Path.of("build/reports/random_charges_" + pool + ".txt");
        Files.createDirectories(report.getParent());
        Files.write(report, lines);
        lines.stream().limit(6).forEach(System.out::println);

        if (!pool.equals("iron")) return;                       // any other pool is reported, not judged
        List<String> missed = new ArrayList<>();
        if (!errors.isEmpty()) missed.add(errors.size() + " exceptions");
        if (sintered.size() * 1000 >= all.size()) missed.add("sinters " + sintered.size() + " of " + all.size());
        if (worstBalance > 0.002) missed.add("mass balance " + worstBalance);
        if (agreement < 0.99) missed.add("agreement " + agreement);
        if (worstFull >= K.heatSeconds) missed.add("a full charge took " + worstFull + " s");
        // The times are reported, and by the spec a miss on them is not by itself a reason to stop.
        assertTrue(missed.isEmpty(), "pass marks missed: " + missed + Arrays.toString(new String[] {" see " + report}));
    }
}
