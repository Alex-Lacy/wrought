package io.github.alexlacy.wrought.smith.rule;

import java.util.Locale;

/**
 * The surface a finished head is left with. The {@link Grade} counts the shape only; the finish counts the heats, since
 * every heat leaves fire scale on the skin. How many heats each finish allows belongs to the {@link Pattern}, so a
 * larger tool can allow more. What a finish is worth is in {@link Worth}.
 */
public enum Finish {
    /** The pattern's bright heats or fewer: a bright surface and a little more durability. */
    BRIGHT,
    PLAIN,
    /** The pattern's scaled heats or more: dark flecks, a look only. */
    SCALED;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Finish of(int heats, Pattern pattern) {
        return heats <= pattern.brightHeats() ? BRIGHT : heats >= pattern.scaledHeats() ? SCALED : PLAIN;
    }

    /** The finish this piece has, or would have if it were finished now. Plain without a pattern. */
    public static Finish of(Piece p) {
        return p == null || p.pattern == null ? PLAIN : of(p.heats, p.pattern);
    }
}
