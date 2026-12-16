package io.github.alexlacy.wrought.smith.rule;

import java.util.Locale;

/**
 * The five heat states a player reads a hot piece by. They are colour bands only, the same for every metal; what a
 * state allows comes from the metal's {@link WorkingTable}.
 */
public enum HeatState {
    DARK(Double.NEGATIVE_INFINITY, 0x000000, 0),
    RED(550, 0xC22A0E, 4),
    ORANGE(800, 0xF27A1A, 8),
    YELLOW(1150, 0xFFD25A, 12),
    WHITE(1300, 0xFFF6DC, 15);

    /** The state starts at this temperature (°C). */
    public final double fromC;
    /** The flat colour of a piece in this state (RGB). Dark has none: the piece shows as plain metal. */
    public final int rgb;
    /** Block light from a piece on an anvil or resting on a block. */
    public final int light;

    HeatState(double fromC, int rgb, int light) {
        this.fromC = fromC;
        this.rgb = rgb;
        this.light = light;
    }

    private static final HeatState[] ALL = values();

    public static HeatState of(double tempC) {
        HeatState s = DARK;
        for (HeatState x : ALL) if (tempC >= x.fromC) s = x;
        return s;
    }

    public static HeatState byIndex(int i) {
        return ALL[Math.max(0, Math.min(ALL.length - 1, i))];
    }

    public boolean atLeast(HeatState other) {
        return ordinal() >= other.ordinal();
    }

    /** The next state down, or null for Dark. */
    public HeatState below() {
        return this == DARK ? null : ALL[ordinal() - 1];
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static HeatState byId(String id) {
        return valueOf(id.toUpperCase(Locale.ROOT));
    }
}
