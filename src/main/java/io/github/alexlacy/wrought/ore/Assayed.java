package io.github.alexlacy.wrought.ore;

import java.util.Map;

/** Anything read as an assay: an ore type or a sorted piece. Every value is a mass fraction of the whole lump. */
public interface Assayed {
    Metal metal();

    Map<String, Double> minerals();

    Map<String, Double> traces();

    /** Element mass fractions, largest first. */
    Map<String, Double> elements();

    default double element(String symbol) {
        return elements().getOrDefault(symbol, 0.0);
    }

    /** The metal's share of the lump. */
    default double metalShare() {
        return element(metal().symbol());
    }
}
