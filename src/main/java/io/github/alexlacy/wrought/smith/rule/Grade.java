package io.github.alexlacy.wrought.smith.rule;

import java.util.Locale;

/** How well a workpiece fills its pattern: the shape only. The cells each grade needs come from the {@link Pattern}. */
public enum Grade {
    ROUGH, SOUND, FINE;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The grade of that id, or null for null or an unknown id. */
    public static Grade byId(String id) {
        if (id == null) return null;
        for (Grade g : values()) if (g.id().equals(id)) return g;
        return null;
    }
}
