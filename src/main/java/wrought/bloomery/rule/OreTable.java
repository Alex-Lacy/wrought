package wrought.bloomery.rule;

import java.util.List;

/**
 * What one piece of an ore gives across the range of the fire's richness: the whole-charge rule ({@link Smelt}) run
 * for that ore at each charcoal-per-ore ratio, per piece. The live burn reads four things from it and invents nothing.
 * The reference is {@code hematite_table.json} and the functions of {@code burn_rule.py} that read it.
 */
public record OreTable(List<Row> rows) {
    /**
     * @param c        charcoal per ore
     * @param bloomG   grams of solid metal one piece gives
     * @param castG    grams of liquid metal one piece gives
     * @param carbonIn the carbon (%) that fire gives the metal
     * @param slagG    grams of slag one piece gives
     */
    public record Row(double c, double bloomG, double castG, double carbonIn, double slagG) {}

    /** The charge the table is worked out from, and the ratios it is sampled at: 6 pieces with 6 to 27 charcoal. */
    public static final int PIECES = 6, CHARCOAL_FROM = 6, CHARCOAL_TO = 27;

    public OreTable {
        rows = List.copyOf(rows);
        if (rows.size() < 2) throw new IllegalArgumentException("an ore table needs at least two rows");
    }

    /**
     * Works the table out for one ore piece with the whole-charge rule: {@link #PIECES} of it with each count of
     * charcoal from {@link #CHARCOAL_FROM} to {@link #CHARCOAL_TO}. 22 solves: call it off the server thread.
     */
    public static OreTable of(OrePiece piece, Numbers k) {
        List<Row> rows = new java.util.ArrayList<>();
        List<OrePiece> pieces = java.util.Collections.nCopies(PIECES, piece);
        for (int charcoal = CHARCOAL_FROM; charcoal <= CHARCOAL_TO; charcoal++) {
            Smelt.Chem chem = Smelt.solve(new Smelt.Charge(pieces, charcoal, java.util.Map.of()), k);
            rows.add(new Row((double) charcoal / PIECES, OrePiece.grams(chem.bloom()) / PIECES, OrePiece.grams(chem.cast()) / PIECES, chem.carbonIn(),
                    chem.slagG() / PIECES));
        }
        return new OreTable(rows);
    }

    private interface Column {
        double of(Row r);
    }

    private double interp(double c, Column key) {
        c = Math.max(rows.getFirst().c, Math.min(rows.getLast().c, c));
        for (int n = 0; n + 1 < rows.size(); n++) {
            Row a = rows.get(n), b = rows.get(n + 1);
            if (a.c <= c && c <= b.c) {
                double t = b.c > a.c ? (c - a.c) / (b.c - a.c) : 0.0;
                return key.of(a) + t * (key.of(b) - key.of(a));
            }
        }
        return key.of(rows.getLast());
    }

    /** Grams of metal one ore piece gives at richness c, solid and liquid together: melting is handled in time. */
    public double ironG(double c) {
        return interp(c, Row::bloomG) + interp(c, Row::castG);
    }

    /** The carbon (%) a fire of richness c gives. */
    public double carbonTarget(double c) {
        return interp(c, Row::carbonIn);
    }

    /** Grams of slag one ore piece gives at richness c. */
    public double slagG(double c) {
        return interp(c, Row::slagG);
    }
}
