package wrought.smith.rule;

import java.util.Locale;

/** What a bloom is, by its carbon. The kind picks the working table and the worth of what is forged from it. */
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
