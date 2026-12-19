package wrought.bloomery.rule;

import java.util.ArrayList;
import java.util.List;

/**
 * The live burn: pieces are fed while the furnace burns, the fire's richness follows the charcoal bed, and the bloom,
 * its carbon and the slag pool follow the fire. One bloom per burn. Minecraft-free.
 *
 * <p>This is a port of {@code burn_rule.py} (spec section 4) and is tested against its fixtures sample by sample:
 * doubles throughout, the statement order of {@link #step()} as the reference has it, time counted in whole steps, and
 * rounding only by {@link BurnNumbers#halfUp} and {@link BurnNumbers#r2}. Change nothing here without the reference.
 */
public final class Burn {
    /** How a burn ended. */
    public enum Ended {
        PULLED("pulled"), DROWNED("drowned"), BURNT_OUT("burnt out");

        public final String id;

        Ended(String id) {
            this.id = id;
        }

        public static Ended byId(String id) {
            for (Ended e : values()) if (e.id.equals(id)) return e;
            return null;
        }
    }

    /** The flame's look. */
    public enum Flame {
        OUT("out"), STARVED("starved"), IRON("iron"), STEEL("steel"), TOO_RICH("too_rich");

        public final String id;

        Flame(String id) {
            this.id = id;
        }
    }

    /** Fed charcoal still coming into the bed. */
    public static final class Coming {
        public int left;
        public final double worth;

        public Coming(int left, double worth) {
            this.left = left;
            this.worth = worth;
        }
    }

    /** A piece giving up its iron: ore, or scrap with its grams of metal, its carbon and its grams of slag. */
    public static final class Smelting {
        public int left;
        public final boolean ore;
        public final double grams, carbon, slagGrams;

        public Smelting(int left, boolean ore, double grams, double carbon, double slagGrams) {
            this.left = left;
            this.ore = ore;
            this.grams = grams;
            this.carbon = carbon;
            this.slagGrams = slagGrams;
        }
    }

    /** What the furnace shows after a step. Decimals are rounded to two places, as the reference prints them. */
    public record Read(int n, double c, double bed, Flame flame, int units, double carbon, int sparks, boolean drips, int ranUnits, double pool,
                       int poolLook, boolean choked, boolean guttering, boolean dying, boolean rising, boolean stalled, int room) {}

    /** What was made, when the burn has ended. Carbon is in whole hundredths of a percent: the number stored on the bloom. */
    public record Result(int units, int carbonHundredths, int ranUnits, int nuggets, int overUnits, int leanUnits, boolean lean, int slagUnits,
                         boolean slaggy, Ended ended) {}

    public final BurnNumbers k;
    public final OreTable table;

    /** Steps taken. */
    public int n;
    /** Worths of the charcoal loaded before lighting. */
    public final List<Double> cold = new ArrayList<>();
    public final List<Coming> coming = new ArrayList<>();
    /** Steps left of each ore's and scrap's draw on the bed. */
    public final List<int[]> drawing = new ArrayList<>();
    public final List<Smelting> smelting = new ArrayList<>();
    /** Room in the shaft, in pieces. */
    public int room;
    public boolean lit, dead;
    public int litSteps;
    /** Charcoal in the hearth bed (pieces). */
    public double bed;
    /** The fire's richness. */
    public double c;
    /** The bloom, the iron that melted and ran, and the iron that found no room in a full hearth (grams). */
    public double metalG, ranG, overG;
    /** What the ore fed so far would have given in a good fire, and what it gave (grams). */
    public double bestG, wonG;
    /** Bulk carbon of the bloom (%). */
    public double carbon;
    /** Slag in the hearth, and all the slag made (grams). */
    public double poolG, slagMadeG;
    public boolean choked;
    public int chokedSteps;
    /** Steps the fire has guttered. */
    public int lowSteps;
    /** The shimmer's mark: the carbon the bloom has to beat to be on new ground (%). */
    public double mark;
    /** Steps of shimmer left. */
    public int riseSteps;
    /** The flame has shown white tips (or roared) since the bloom stopped growing. */
    public boolean tipped;
    /** Steps since then that the bloom has gone without shimmering. */
    public int stillSteps;
    public Ended whyDead;

    public Burn(BurnNumbers k, OreTable table) {
        this.k = k;
        this.table = table;
        this.c = k.cMin;
    }

    public int units() {
        return Math.min(k.bloomCap, BurnNumbers.halfUp(metalG / k.unitG));
    }

    /** The bloom as it will be if the fire stays as it is: what is there plus what the pieces in the fire still owe. */
    public double unitsComing() {
        double g = metalG;
        for (Smelting p : smelting) g += ((double) p.left / k.smeltSteps) * (p.ore ? table.ironG(c) : p.grams);
        return g / k.unitG;
    }

    public boolean burning() {
        return lit && !dead;
    }

    public boolean guttering() {
        return burning() && bed < k.deadBed && coming.isEmpty() && litSteps > k.rampSteps;
    }

    /** Units of iron the bloom is losing each second. */
    public double dripRate() {
        if (metalG <= 0 || carbon <= k.solidusC || !burning()) return 0.0;
        double liquid = Math.min(1.0, (carbon - k.solidusC) / (k.liquidusC - k.solidusC));
        return liquid * metalG / k.drainS / k.unitG;
    }

    public boolean dripping() {
        return dripRate() >= k.dripUnitsS;
    }

    // ---- player actions: each returns true when the furnace takes it ----

    /** A piece of charcoal of this worth. */
    public boolean feedCharcoal(double worth) {
        if (dead) return false;
        if (!lit) {
            if (cold.size() >= k.lightCharcoal) return false;
            cold.add(worth);
            return true;
        }
        if (choked) return false;                               // a drowned blast takes nothing until it is tapped
        if (room < 1 && !guttering()) return false;             // a dying fire always takes charcoal
        room = Math.max(0, room - 1);
        coming.add(new Coming(k.rampSteps, worth));
        return true;
    }

    /**
     * Whether the bloom, with what the pieces in the fire still owe, is short of the notch. Ore is taken exactly while
     * it is, whatever the fire: a bloom that stops growing short of the notch can always be fed another.
     */
    public boolean shortOfNotch() {
        return BurnNumbers.halfUp(unitsComing()) < k.pickMark;
    }

    /** Whether a piece of ore would be taken now. */
    public boolean takesOre() {
        if (dead || !lit || choked || room < 1) return false;
        return shortOfNotch() || dripping();   // ore always goes in to save a melting bloom
    }

    public boolean feedOre() {
        if (!takesOre()) return false;
        room -= 1;
        drawing.add(new int[] {k.drawSteps});
        smelting.add(new Smelting(k.smeltSteps, true, 0.0, 0.0, 0.0));
        return true;
    }

    /** Whether a cold piece of bloom or a head of this many units would be taken now. */
    public boolean takesScrap(int units) {
        if (dead || !lit || choked || room < 1) return false;
        return !(unitsComing() + units > k.bloomCap);
    }

    /** A cold piece of bloom or a head: its units of metal, its carbon (%) and its units of slag. */
    public boolean feedScrap(int units, double scrapCarbon, int slagUnits) {
        if (!takesScrap(units)) return false;
        room -= 1;
        drawing.add(new int[] {k.drawSteps});
        smelting.add(new Smelting(k.smeltSteps, false, units * k.unitG, scrapCarbon, slagUnits * k.slagUnitG));
        return true;
    }

    public boolean light() {
        if (lit || cold.size() < k.lightCharcoal) return false;
        lit = true;
        room = 1;
        coming.clear();
        for (double w : cold) coming.add(new Coming(k.rampSteps, w));
        cold.clear();
        return true;
    }

    public boolean tap() {
        if (!burning() || poolG < k.tapMinG) return false;
        poolG = 0.0;
        choked = false;
        chokedSteps = 0;
        lowSteps = 0;
        return true;
    }

    /** The door is opened: the burn ends as it stands. What has not smelted yet is lost. */
    public boolean pull() {
        if (!lit || dead) return false;
        dead = true;
        whyDead = Ended.PULLED;
        return true;
    }

    public void step() {
        n += 1;
        if (!burning()) return;
        if (riseSteps > 0) riseSteps -= 1;
        litSteps += 1;
        // 1. the breath: room for one more piece
        if (litSteps % k.breathSteps == 0 && room < k.shaftRoom) room += 1;
        // 2. a drowned blast: nothing burns and nothing smelts, the fire sinks
        choked = poolG >= k.poolFullG;
        if (choked) {
            chokedSteps += 1;
            c += (k.cMin - c) * k.dt / k.fireS;
            if (chokedSteps >= k.chokeDeathSteps) {
                dead = true;
                whyDead = Ended.DROWNED;
            }
            return;
        }
        // 3. the bed: fed charcoal comes in, fed ore and scrap draw on it, the blast burns it
        for (Coming p : coming) {
            bed += p.worth / k.rampSteps;
            p.left -= 1;
        }
        coming.removeIf(p -> p.left <= 0);
        for (int[] p : drawing) {
            bed -= k.oreDraw / k.drawSteps;
            p[0] -= 1;
        }
        drawing.removeIf(p -> p[0] <= 0);
        bed = Math.max(0.0, bed - bed * k.dt / k.bedS);
        // 4. guttering
        if (bed < k.deadBed && coming.isEmpty() && litSteps > k.rampSteps) {
            lowSteps += 1;
            if (lowSteps >= k.gutterSteps) {
                dead = true;
                whyDead = Ended.BURNT_OUT;
                return;
            }
        } else {
            lowSteps = 0;
        }
        // 5. the fire follows the bed
        c += (k.bedRichness(bed) - c) * k.dt / k.fireS;
        double c = this.c;
        double ct = table.carbonTarget(c);
        // 6. pieces in the fire give up iron and slag
        for (Smelting p : smelting) {
            double g, gc, sl;
            if (p.ore) {
                g = table.ironG(c) / k.smeltSteps;
                gc = ct;
                sl = table.slagG(c) / k.smeltSteps;
                bestG += table.ironG(k.flameSteel) / k.smeltSteps;
                wonG += g;
            } else {
                g = p.grams / k.smeltSteps;
                gc = p.carbon;
                sl = p.slagGrams / k.smeltSteps;
            }
            poolG += sl;
            slagMadeG += sl;
            p.left -= 1;
            double space = k.bloomCap * k.unitG - metalG;
            if (g > space) {
                overG += g - space;
                g = Math.max(0.0, space);
            }
            if (g > 0) {
                carbon = (carbon * metalG + gc * g) / (metalG + g);
                metalG += g;
            }
        }
        smelting.removeIf(p -> p.left <= 0);
        // 7. the bloom's carbon follows the fire's: up only as far as the slag bath lets it, down freely
        if (metalG > 0) {
            if (ct > carbon) carbon += (ct - carbon) * (1.0 - Math.min(1.0, poolG / k.slagHalfG)) * k.dt / k.carbonUpS;
            else carbon += (ct - carbon) * k.dt / k.carbonDownS;
            // 8. over the solidus the bloom melts and iron runs out of it
            if (carbon > k.solidusC) {
                double liquid = Math.min(1.0, (carbon - k.solidusC) / (k.liquidusC - k.solidusC));
                double out = Math.min(metalG, liquid * metalG * k.dt / k.drainS);
                if (metalG - out > 1e-9) carbon = Math.max(k.solidusC * 0.98, (carbon * metalG - k.liquidusC * out) / (metalG - out));
                metalG -= out;
                ranG += out;
            }
        }
        // 9. the shimmer and the stall
        double cb = Math.min(carbon, k.solidusC);
        if (cb >= mark + k.riseGain) {
            mark = cb;
            riseSteps = k.riseHoldSteps;
        } else {
            mark = Math.min(mark, cb + (!smelting.isEmpty() ? k.riseGain : k.riseSlack));
        }
        if (!smelting.isEmpty() || units() < k.sparkMinUnits) tipped = false;
        else if (this.c >= k.flameSteel) tipped = true;
        if (riseSteps > 0 || poolG >= k.slagHalfG || !tipped) stillSteps = 0;
        else stillSteps += 1;
    }

    /** The shimmer: the bloom is taking up carbon it has not held before. */
    public boolean rising() {
        return burning() && riseSteps > 0 && units() >= k.sparkMinUnits;
    }

    /**
     * A grown bloom whose flame has reached white tips and which has stopped shimmering: this flame has given all it
     * can. Not said of a bloom at bursting sparks, nor while slag is what keeps the carbon out, nor before the flame
     * has shown white tips.
     */
    public boolean stalled() {
        return burning() && !choked && stillSteps >= k.stallSteps && k.sparkLevel(Math.min(carbon, k.solidusC)) < 3 && !dripping();
    }

    public Flame flame() {
        if (!burning()) return Flame.OUT;
        if (c < k.flameStarved) return Flame.STARVED;
        if (c < k.flameSteel) return Flame.IRON;
        if (c < k.flameRich) return Flame.STEEL;
        return Flame.TOO_RICH;
    }

    /** Sparks off the bloom: 0 none, 1 a few, 2 steady, 3 bursting. A small bloom throws none. */
    public int sparks() {
        return units() >= k.sparkMinUnits ? k.sparkLevel(Math.min(carbon, k.solidusC)) : 0;
    }

    public boolean dying() {
        return burning() && lowSteps >= k.gutterWarnSteps;
    }

    public int ranUnits() {
        return (int) (ranG / k.unitG);
    }

    /** How far up its three marks the slag line stands: 0 nothing shows, 1 low, 2 half, 3 brimming. */
    public int poolLook() {
        int look = 0;
        for (double g : k.poolLooksG) if (poolG >= g) look++;
        return look;
    }

    public Read read() {
        return new Read(n, BurnNumbers.r2(c), BurnNumbers.r2(bed), flame(), units(), BurnNumbers.r2(Math.min(carbon, k.solidusC)), sparks(), dripping(),
                ranUnits(), BurnNumbers.r2(poolG), poolLook(), choked, guttering(), dying(), rising(), stalled(), room);
    }

    /** The bloom's carbon in whole hundredths of a percent: the number stored on it. */
    public int carbonHundredths() {
        return BurnNumbers.halfUp(Math.min(carbon, k.solidusC) * 100.0);
    }

    public Result result() {
        int units = units();
        double untapped = slagMadeG > 0 ? poolG / slagMadeG : 0.0;
        double factor = k.slagTapped + untapped;
        int lean = (int) (Math.max(0.0, bestG - wonG) / k.unitG);
        return new Result(units, carbonHundredths(), ranUnits(), ranUnits() / k.nuggetUnits, (int) (overG / k.unitG), lean, lean >= k.leanUnits,
                BurnNumbers.halfUp(k.bloomSlag * factor * units / k.bloomFull), factor >= k.slaggy, whyDead);
    }
}
