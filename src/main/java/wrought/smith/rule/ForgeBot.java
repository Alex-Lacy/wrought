package wrought.smith.rule;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A plain greedy smith: a port of the reference {@code first-iron-whole/reference/forge_bot.py}, whose printed output
 * ({@code forge_bot_out.txt}) it must reproduce line for line. It sees one blow ahead and no further. It is a floor on
 * what a careful person does, it says nothing about feel, and it is not to be given more foresight to make its numbers
 * smaller. Per heat it gets 9 blows at white, then 15 at yellow, then 20 at orange.
 * <p>
 * The bot works at a {@link Bench}. {@link RuleBench} is the rule alone; the game tests give it a bench of real
 * blocks, so the same smith forges through the anvil, the fire and the water.
 */
public final class ForgeBot {
    private ForgeBot() {}

    private static final int W = Grid.W, H = Grid.H;
    static final HeatState[] HEAT_STATE = {HeatState.WHITE, HeatState.YELLOW, HeatState.ORANGE};
    static final int[] HEAT_BLOWS = {9, 15, 20};
    static final ForgeRule.Dir[] DIRS = {ForgeRule.Dir.PY, ForgeRule.Dir.PX, ForgeRule.Dir.NY, ForgeRule.Dir.NX};

    /** Where the bot stands: the piece in front of it, and its hands. */
    public interface Bench {
        /** The piece as it is now. The bot does not change it. */
        Piece piece();

        /** The makeup of the piece. */
        Makeup makeup();

        void pattern(Pattern pattern);

        /** Takes the piece out of a white fire. */
        void heat();

        /** One blow with the piece in this heat state. */
        List<BlowEvent> blow(ForgeRule.Kind kind, int cx, int cy, ForgeRule.Dir fwd, HeatState state, boolean punchHeld);

        void quench();

        /** After a break: the offcut of this many units is laid back alone, as a billet. */
        void lay(int units);
    }

    /** The bench of the reference: the rule and nothing else. */
    public static final class RuleBench implements Bench {
        private Piece p;
        private final Makeup makeup;
        private final WorkingTable table;

        public RuleBench(Piece p, Makeup makeup) {
            this.p = p;
            this.makeup = makeup;
            this.table = WorkingTable.of(makeup);
        }

        @Override
        public Piece piece() {
            return p;
        }

        @Override
        public Makeup makeup() {
            return makeup;
        }

        @Override
        public void pattern(Pattern pattern) {
            ForgeRule.setPattern(p, pattern);
        }

        @Override
        public void heat() {
            ForgeRule.leaveFire(p, HeatState.WHITE);
        }

        @Override
        public List<BlowEvent> blow(ForgeRule.Kind kind, int cx, int cy, ForgeRule.Dir fwd, HeatState state, boolean punchHeld) {
            return AnvilRule.blow(p, kind, cx, cy, fwd, state, punchHeld, false, table, null);
        }

        @Override
        public void quench() {
            AnvilRule.quench(p);
        }

        @Override
        public void lay(int units) {
            p = AnvilRule.lay(new AnvilRule.Stock(units, makeup));
        }
    }

    /** One planned blow. */
    public record Blow(ForgeRule.Kind kind, int cx, int cy, ForgeRule.Dir fwd, HeatState state) {}

    /** The cells the bot wants filled: the pattern's, or for bars the cells of the {@code nBars} squares that hold the most metal. */
    static boolean[] targets(Pattern pat, Grid g, int nBars) {
        boolean[] t = new boolean[Grid.CELLS];
        if (pat == Pattern.BARS) {
            List<int[]> sq = new ArrayList<>(List.of(AnvilRule.BAR_SQUARES));
            sq.sort((a, b) -> Integer.compare(squareMetal(g, b), squareMetal(g, a)));
            for (int[] s : sq.subList(0, Math.min(nBars, sq.size())))
                for (int y = s[1]; y < s[1] + 4; y++) for (int x = s[0]; x < s[0] + 4; x++) t[y * W + x] = true;
            return t;
        }
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) t[y * W + x] = pat.mark(x, y) != '.';
        return t;
    }

    private static int squareMetal(Grid g, int[] s) {
        int n = 0;
        for (int y = s[1]; y < s[1] + 4; y++) for (int x = s[0]; x < s[0] + 4; x++) n += g.h[y * W + x];
        return n;
    }

    /** How far the grid is from its targets: units still missing, then the spare metal weighted by how far it lies from a cell in need. */
    static long score(Grid g, boolean[] t) {
        int deficit = 0;
        List<int[]> need = new ArrayList<>();
        for (int i = 0; i < Grid.CELLS; i++)
            if (t[i]) {
                deficit += Math.max(0, 2 - g.h[i]);
                if (g.h[i] < 2) need.add(new int[] {i % W, i / W});
            }
        int cost = 0;
        if (!need.isEmpty())
            for (int i = 0; i < Grid.CELLS; i++) {
                int spare = g.h[i] - (t[i] ? 2 : 0);
                if (spare <= 0) continue;
                int x = i % W, y = i / W, best = Integer.MAX_VALUE;
                for (int[] n : need) best = Math.min(best, Math.abs(x - n[0]) + Math.abs(y - n[1]));
                cost += spare * best;
            }
        return ((long) deficit << 32) | cost;
    }

    private static boolean done(Piece p, Pattern pat, boolean[] t, int nBars) {
        return pat == Pattern.BARS ? AnvilRule.barsFull(p.g) >= nBars : (score(p.g, t) >>> 32) == 0;
    }

    /**
     * The blow the bot strikes next at this heat, or null if it would stop: every aim within a cell of the metal, face
     * and peen, each of the four ways, tried on a copy, and the first that scores lowest taken. It stops when nothing
     * betters the grid, unless scale is still owed.
     */
    static Blow next(Piece p, boolean[] t, HeatState state, WorkingTable table) {
        Grid g = p.g;
        long cur = score(g, t), best = Long.MAX_VALUE;
        Blow pick = null;
        boolean[] near = new boolean[Grid.CELLS];
        for (int i = 0; i < Grid.CELLS; i++)
            if (g.h[i] > 0)
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++)
                        if (Grid.inside(i % W + dx, i / W + dy)) near[(i / W + dy) * W + i % W + dx] = true;
        // in the reference's order: by x, then by y
        for (int cx = 0; cx < W; cx++)
            for (int cy = 0; cy < H; cy++) {
                if (!near[cy * W + cx]) continue;
                for (ForgeRule.Kind kind : ForgeRule.Kind.values())
                    for (ForgeRule.Dir fwd : DIRS) {
                        Piece q = p.copy();
                        List<BlowEvent> ev = AnvilRule.blow(q, kind, cx, cy, fwd, state, false, false, table, null);
                        if (ForgeRule.uncounted(ev)) continue;
                        long sc = score(q.g, t);
                        if (pick == null || sc < best) {
                            best = sc;
                            pick = new Blow(kind, cx, cy, fwd, state);
                        }
                    }
            }
        if (pick == null || (best >= cur && !p.scaleDue)) return null;
        return pick;
    }

    /** What a stretch of work came to. */
    public record Work(int blows, int heats, boolean done) {}

    /** Forges the piece on the bench toward the pattern, for at most {@code maxHeats} heats. */
    public static Work work(Bench bench, Pattern pat, int nBars, int maxHeats) {
        bench.pattern(pat);
        boolean[] t = targets(pat, bench.piece().g, nBars);
        WorkingTable table = WorkingTable.of(bench.makeup());
        int blows = 0, heats = 0;
        while (heats < maxHeats && !done(bench.piece(), pat, t, nBars)) {
            bench.heat();
            heats++;
            int used = 0;
            for (int s = 0; s < HEAT_STATE.length; s++) {
                for (int k = 0; k < HEAT_BLOWS[s]; k++) {
                    if (done(bench.piece(), pat, t, nBars)) break;
                    Blow b = next(bench.piece(), t, HEAT_STATE[s], table);
                    if (b == null) break;
                    bench.blow(b.kind, b.cx, b.cy, b.fwd, b.state, false);
                    blows++;
                    used++;
                }
                if (done(bench.piece(), pat, t, nBars)) break;
            }
            if (used == 0) break;
        }
        return new Work(blows, heats, done(bench.piece(), pat, t, nBars));
    }

    /** A head forged and punched. */
    public record Head(int blows, int heats, int unitsLeft, int filled, Grade grade, int uses) {
        @Override
        public String toString() {
            return "{'blows': " + blows + ", 'heats': " + heats + ", 'units_left': " + unitsLeft + ", 'filled': " + filled + ", 'grade': "
                    + (grade == null ? "None" : "'" + grade.id() + "'") + ", 'uses': " + (uses < 0 ? "None" : String.valueOf(uses)) + "}";
        }
    }

    public static Head head(Bench bench, Pattern pat) {
        Work w = work(bench, pat, 0, 6);
        int blows = w.blows;
        if (w.done)
            for (int y = 0; y < H; y++)
                for (int x = 0; x < W; x++)
                    if (pat.mark(x, y) == 'E') {
                        bench.blow(ForgeRule.Kind.FACE, x, y, ForgeRule.Dir.PY, HeatState.ORANGE, true);
                        blows++;
                    }
        Piece p = bench.piece();
        // The reference's forge_bot.py still reports the step (head_uses), and its output is reproduced line for line.
        return new Head(blows, w.heats, p.g.metal(), pat.filled(p.g), pat.grade(p.g), AnvilRule.headUsesStep(p, bench.makeup()));
    }

    /** All the bars from one billet, without breaking in between. */
    public record AtOnce(int blows, int heats, int bars, int ironOver) {
        @Override
        public String toString() {
            return "{'blows': " + blows + ", 'heats': " + heats + ", 'bars': " + bars + ", 'iron_over': " + ironOver + "}";
        }
    }

    public static AtOnce barsAtOnce(Bench bench, int n) {
        Work w = work(bench, Pattern.BARS, n, 6);
        return new AtOnce(w.blows, w.heats, AnvilRule.barsFull(bench.piece().g), AnvilRule.ironOver(bench.piece().g));
    }

    /** Bars cut two at a time: fill two squares, quench, break, lay the offcut again, until under a bar is left. */
    public record Chain(int bars, int offcut, int blows, int heats, int breaks, int pullLineSays) {
        @Override
        public String toString() {
            return "{'bars': " + bars + ", 'offcut': " + offcut + ", 'blows': " + blows + ", 'heats': " + heats + ", 'breaks': " + breaks
                    + ", 'pull_line_says': " + pullLineSays + "}";
        }
    }

    public static Chain barsTwoAtATime(Bench bench, int units) {
        int bars = 0, blows = 0, heats = 0, breaks = 0, left, want;
        while (true) {
            left = bench.piece().g.metal();
            want = left >= 96 ? 2 : left >= 40 ? 1 : 0;
            if (want == 0) break;
            Work w = work(bench, Pattern.BARS, want, 6);
            blows += w.blows;
            heats += w.heats;
            if (AnvilRule.barsFull(bench.piece().g) == 0) break;
            bench.quench();
            Grid g = bench.piece().g;
            int at = 0;
            while (g.h[at] == 0) at++;
            List<BlowEvent> ev = bench.blow(ForgeRule.Kind.FACE, at % W, at / W, ForgeRule.Dir.PY, HeatState.DARK, false);
            blows++;
            breaks++;
            bars += ev.get(0).amount();
            int off = ev.get(0).offcut();
            if (off < 34) {
                left = off;
                break;
            }
            bench.lay(off);
        }
        return new Chain(bars, want == 0 ? bench.piece().g.metal() : left, blows, heats, breaks, AnvilRule.barsPromised(units));
    }

    /** Blows to hammer a bloom to a billet, greedily, all at one heat: each blow the one that sends out the most slag. */
    public static int slag(Bench bench, HeatState state) {
        WorkingTable table = WorkingTable.of(bench.makeup());
        int n = 0;
        while (bench.piece().isBloom() && n < 80) {
            Piece p = bench.piece();
            long bestOut = -1, bestSpread = -1;
            int bx = 0, by = 0;
            for (int cy = 0; cy < H; cy++)
                for (int cx = 0; cx < W; cx++) {
                    if (p.g.h[cy * W + cx] == 0) continue;
                    Piece q = p.copy();
                    int out = 0;
                    for (BlowEvent e : AnvilRule.blow(q, ForgeRule.Kind.FACE, cx, cy, ForgeRule.Dir.PY, state, false, false, table, null))
                        if (e.kind() == BlowEvent.Kind.SLAG) out += e.amount();
                    long spread = 0;
                    for (int i = 0; i < Grid.CELLS; i++) spread += (long) q.g.slag[i] * (Math.abs(2 * (i % W) - 11) + Math.abs(2 * (i / W) - 7));
                    if (bestOut < 0 || out > bestOut || (out == bestOut && spread > bestSpread)) {
                        bestOut = out;
                        bestSpread = spread;
                        bx = cx;
                        by = cy;
                    }
                }
            bench.blow(ForgeRule.Kind.FACE, bx, by, ForgeRule.Dir.PY, state, false);
            n++;
        }
        return n;
    }

    /** Where the bot's benches come from: the rule alone, or real blocks in a game test. */
    public interface Benches {
        /** A bench holding a bloom of this many units and this much slag (a bloom-shaped billet when the slag is 0). */
        Bench bloom(int units, int slag, Makeup m);

        /** A bench holding this pile, welded. */
        Bench welded(List<AnvilRule.Stock> pile);
    }

    /** The benches of the reference. */
    public static final Benches RULE = new Benches() {
        @Override
        public Bench bloom(int units, int slag, Makeup m) {
            return new RuleBench(Blooms.of(units, slag), m);
        }

        @Override
        public Bench welded(List<AnvilRule.Stock> pile) {
            return new RuleBench(AnvilRule.welded(pile), AnvilRule.pileMakeup(pile));
        }
    };

    /** Everything the reference's main prints, line for line. */
    public static List<String> report() {
        return report(RULE);
    }

    /** The same report with the bot working at these benches. */
    public static List<String> report(Benches at) {
        Makeup soft = Makeup.carbon(50), steel = Makeup.carbon(410);
        List<String> out = new ArrayList<>();
        out.add("SLAG: blows to a billet, greedy, at yellow / at white");
        Object[][] blooms = {{98, 22, "notch bloom, well tapped"}, {98, 45, "notch bloom, average"}, {98, 70, "notch bloom, slaggy"},
                {122, 28, "122 units, well tapped"}, {166, 38, "brim bloom, well tapped"}, {166, 76, "brim bloom, average"}, {192, 44, "192 units, well tapped"}};
        for (Object[] b : blooms)
            out.add(String.format(Locale.ROOT, "  %-26s slag %3d: %2d / %2d", b[2], b[1],
                    slag(at.bloom((int) b[0], (int) b[1], soft), HeatState.YELLOW), slag(at.bloom((int) b[0], (int) b[1], soft), HeatState.WHITE)));
        Pattern[] heads = {Pattern.PICK_HEAD, Pattern.AXE_HEAD, Pattern.BLADE};
        out.add("HEADS from a 98-unit bloom-shaped billet of soft iron");
        for (Pattern pat : heads) out.add(String.format(Locale.ROOT, "  %-10s %s", pat.name(), head(at.bloom(98, 0, soft), pat)));
        out.add("HEADS from a welded pile of three 0.41% steel bars");
        for (Pattern pat : heads) {
            List<AnvilRule.Stock> pile = List.of(new AnvilRule.Stock(32, steel), new AnvilRule.Stock(32, steel), new AnvilRule.Stock(32, steel));
            out.add(String.format(Locale.ROOT, "  %-10s %s", pat.name(), head(at.welded(pile), pat)));
        }
        out.add("BARS all at once from a bloom-shaped billet");
        Object[][] once = {{98, 2, soft, "soft"}, {98, 3, soft, "soft"}, {122, 3, soft, "soft"}, {166, 4, steel, "steel"}, {166, 5, steel, "steel"},
                {190, 4, steel, "steel"}, {190, 5, steel, "steel"}};
        for (Object[] o : once)
            out.add(String.format(Locale.ROOT, "  %d bars from %3d units of %-5s %s", o[1], o[0], o[3], barsAtOnce(at.bloom((int) o[0], 0, (Makeup) o[2]), (int) o[1])));
        out.add("BARS two at a time: fill two squares, quench, break, lay the offcut again");
        for (int units : new int[] {70, 98, 110, 122, 130, 150, 162, 166, 180, 190, 192}) {
            out.add(String.format(Locale.ROOT, "  %3d units of %-5s %s", units, "soft", barsTwoAtATime(at.bloom(units, 0, soft), units)));
            out.add(String.format(Locale.ROOT, "  %3d units of %-5s %s", units, "steel", barsTwoAtATime(at.bloom(units, 0, steel), units)));
        }
        return out;
    }

    /** One thing the bot did at a bench, and how the piece stood after it. */
    public record Step(Op op, Pattern pattern, Blow blow, boolean punchHeld, List<BlowEvent> events, Piece after) {
        public enum Op { PATTERN, HEAT, BLOW, QUENCH }
    }

    /** A bench of the rule that writes down every step, so that the same forging can be played again elsewhere. */
    public static final class Recorder implements Bench {
        private final RuleBench bench;
        public final List<Step> steps = new ArrayList<>();

        public Recorder(Piece p, Makeup makeup) {
            bench = new RuleBench(p, makeup);
        }

        @Override
        public Piece piece() {
            return bench.piece();
        }

        @Override
        public Makeup makeup() {
            return bench.makeup();
        }

        @Override
        public void pattern(Pattern pattern) {
            bench.pattern(pattern);
            steps.add(new Step(Step.Op.PATTERN, pattern, null, false, List.of(), bench.piece().copy()));
        }

        @Override
        public void heat() {
            bench.heat();
            steps.add(new Step(Step.Op.HEAT, null, null, false, List.of(), bench.piece().copy()));
        }

        @Override
        public List<BlowEvent> blow(ForgeRule.Kind kind, int cx, int cy, ForgeRule.Dir fwd, HeatState state, boolean punchHeld) {
            List<BlowEvent> ev = bench.blow(kind, cx, cy, fwd, state, punchHeld);
            steps.add(new Step(Step.Op.BLOW, null, new Blow(kind, cx, cy, fwd, state), punchHeld, List.copyOf(ev), bench.piece().copy()));
            return ev;
        }

        @Override
        public void quench() {
            bench.quench();
            steps.add(new Step(Step.Op.QUENCH, null, null, false, List.of(), bench.piece().copy()));
        }

        @Override
        public void lay(int units) {
            throw new UnsupportedOperationException("a recorded forging has no break");
        }
    }

    /**
     * One whole forging by the bot, written down: the feel-check bloom of soft iron is heated white, its slag hammered
     * out, the pick pattern laid, and after a second white heat the head is forged and punched. Fine, in 2 heats.
     */
    public static List<Step> walkthrough() {
        Recorder rec = new Recorder(Piece.bloom(), Makeup.SOFT_IRON);
        rec.heat();
        slag(rec, HeatState.WHITE);
        head(rec, Pattern.PICK_HEAD);
        return rec.steps;
    }
}
