package wrought.bloomery.rule;

import java.util.Locale;

/**
 * What the whole-charge rule calls a bloom, by its carbon ({@link Outcome}). A word of that rule and its fixtures
 * only: no tool, table or tooltip reads it. What a metal is worth is worked out from its makeup
 * ({@link wrought.smith.rule.MetalWorth}).
 */
public enum MetalKind {
    BLOOMERY_IRON, STEELY_IRON, HARD_STEEL;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The kind with this key, or bloomery iron for an unknown one. */
    public static MetalKind byKey(String key) {
        for (MetalKind k : values()) if (k.key().equals(key)) return k;
        return BLOOMERY_IRON;
    }
}
