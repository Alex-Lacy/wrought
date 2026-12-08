package io.github.alexlacy.wrought.chem;

/**
 * Every number the sorting bench uses, start values for Balance to tune. Read from
 * {@code data/wrought/wrought/sorting.json}. Minecraft-free.
 *
 * @param pieces              sorted pieces every sort gives
 * @param extraPieceChance    chance of one piece more
 * @param furnaceNuggets      trade-grade nuggets a sorted piece smelts to in a vanilla furnace
 * @param rockRemoved         share of the plain rock (and accessory minerals) sorted out of each piece
 * @param rockRemovedSpread   that share varies by up to this much either way, rolled once per piece
 * @param impurityMin         lowest factor on each accessory mineral and trace element
 * @param impurityMax         highest factor; factors are log-uniform between the two
 * @param gaugeBuckets        water the bench holds, in buckets
 * @param sortsPerBucket      sorts one bucket of water covers
 */
public record SortingConfig(int pieces, double extraPieceChance, int furnaceNuggets, double rockRemoved, double rockRemovedSpread,
                            double impurityMin, double impurityMax, int gaugeBuckets, int sortsPerBucket) {
    /** Millibuckets in a bucket. */
    public static final int BUCKET = 1000;

    public static final SortingConfig DEFAULT = new SortingConfig(3, 0.75, 3, 0.6, 0.2, 0.5, 2.0, 4, 8);

    /** The most pieces one sort can give: the number of piece slots. */
    public int maxPieces() {
        return pieces + (extraPieceChance > 0 ? 1 : 0);
    }

    /** Water one sort uses, in millibuckets. */
    public int waterPerSort() {
        return Math.max(1, BUCKET / Math.max(1, sortsPerBucket));
    }

    /** Water the gauge holds, in millibuckets. */
    public int gaugeCapacity() {
        return gaugeBuckets * BUCKET;
    }
}
