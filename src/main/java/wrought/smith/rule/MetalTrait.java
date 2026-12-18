package wrought.smith.rule;

import java.util.Locale;

/**
 * What else a smelt left in the metal. Phosphoric and cold-short crack at the first cold blow; sulfurous metal is hot
 * short. Each changes what the tool is worth. In the order they are named.
 */
public enum MetalTrait {
    COLD_SHORT, PHOSPHORIC, SULFUROUS;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The trait with this key, or null. */
    public static MetalTrait byKey(String key) {
        for (MetalTrait t : values()) if (t.key().equals(key)) return t;
        return null;
    }
}
