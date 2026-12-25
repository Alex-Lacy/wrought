package wrought.smith.rule;

import java.util.Objects;

/**
 * A workpiece as the rule works on it: the grid and the record. Mutable; {@link ForgeRule} changes it in place.
 * {@code slag0} is the slag it started with, {@code cold} the dark blows in a row (0 to 2), {@code scaleDue} whether the
 * next blow knocks scale off, {@code heats} and {@code blows} the counts kept for the finished tool.
 */
public final class Piece {
    public Grid g;
    public int slag0;
    public Pattern pattern;
    public boolean crack;
    public int cold;
    public boolean scaleDue;
    public int heats;
    public int blows;
    public Grade grade;
    /** Cooled in water since it last left a fire. It arms the break of bar stock; leaving a fire takes it off. */
    public boolean quenched;
    /** How many pieces were welded into this one; 1 for a piece that came from one bloom, bar or offcut. */
    public int pieces = 1;

    public Piece(Grid g, int slag0) {
        this.g = g;
        this.slag0 = slag0;
    }

    /** The feel-check bloom: 98 units of metal and 45 of slag over 26 cells. */
    public static Piece bloom() {
        Grid g = Grid.fromRows(new String[] {
                "............",
                "............",
                "....3333....",
                "...345543...",
                "...445544...",
                "...345543...",
                "....3333....",
                "............"}, new String[] {
                "............",
                "............",
                "....2122....",
                "...212212...",
                "...122321...",
                "...221212...",
                "....2212....",
                "............"});
        return new Piece(g, g.slagTotal());
    }

    /** A bloom while its slag is above 10% of what it started with; after that a billet. */
    public boolean isBloom() {
        return g.slagTotal() * 10 > slag0;
    }

    /** The grade this piece would be given now: none without a pattern, and none for a bloom, however well it fills one. */
    public Grade gradeNow() {
        return pattern == null || isBloom() ? null : pattern.grade(g);
    }

    /** Slag left, as a share of what it started with (0 if it started with none). */
    public double slagShare() {
        return slag0 <= 0 ? 0 : g.slagTotal() / (double) slag0;
    }

    public Piece copy() {
        Piece p = new Piece(g.copy(), slag0);
        p.pattern = pattern;
        p.crack = crack;
        p.cold = cold;
        p.scaleDue = scaleDue;
        p.heats = heats;
        p.blows = blows;
        p.grade = grade;
        p.quenched = quenched;
        p.pieces = pieces;
        return p;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Piece p && g.equals(p.g) && slag0 == p.slag0 && pattern == p.pattern && crack == p.crack && cold == p.cold
                && scaleDue == p.scaleDue && heats == p.heats && blows == p.blows && grade == p.grade && quenched == p.quenched && pieces == p.pieces;
    }

    @Override
    public int hashCode() {
        return Objects.hash(g, slag0, pattern == null ? null : pattern.name(), crack, cold, scaleDue, heats, blows, grade);
    }
}
