package wrought.smith.rule;

import java.util.Locale;

/**
 * One thing a blow (or a second of burning) did, for sounds, sparks and messages. {@code amount} is the units the event
 * reports, where it reports any; {@code grade} is the new grade of a {@link Kind#GRADE} event (null when the pattern is
 * no longer met).
 */
public record BlowEvent(Kind kind, int amount, Grade grade) {
    public enum Kind {
        /** Nothing under the hammer: not counted as a blow. */
        MISS(false),
        /** A click on an empty cell of the pattern: not counted as a blow. */
        GAP(false),
        /** A punch aimed at a red ring while the piece is still a bloom: refused, not counted as a blow. */
        RAW(false),
        /** A bloom struck below its slag heat. */
        CRUMBLE(false),
        /** Units a crumbling bloom lost. */
        LOST(true),
        /** A dark blow on a billet. */
        COLD(false),
        /** The billet cracked. */
        CRACK(false),
        /** Units of scale knocked off at the first blow of a heat. */
        SCALE(true),
        /** A punch; the amount is the units lost. */
        PUNCH(true),
        PUNCH_TOO_COLD(false),
        /** Units of slag that left. */
        SLAG(true),
        /** Units a face blow moved. */
        FACE(true),
        /** Units a peen blow moved. */
        PEEN(true),
        /** Units an edge blow moved. */
        UPSET(true),
        /** A crack closed. */
        HEAL(false),
        /** The bloom became a billet. */
        BILLET(false),
        /** The grade changed. */
        GRADE(false),
        /** Sulfurous metal struck below yellow: it crumbles under the hammer and nothing moves. A lost event follows. */
        HOT_SHORT(false),
        /** Units lost to a second of burning. */
        BURN(true);

        public final boolean counted;

        Kind(boolean counted) {
            this.counted = counted;
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static BlowEvent of(Kind kind) {
        return new BlowEvent(kind, 0, null);
    }

    public static BlowEvent of(Kind kind, int amount) {
        return new BlowEvent(kind, amount, null);
    }

    public static BlowEvent grade(Grade grade) {
        return new BlowEvent(Kind.GRADE, 0, grade);
    }

    /** Whether this event reports metal that left the piece. */
    public boolean isLoss() {
        return kind == Kind.LOST || kind == Kind.SCALE || kind == Kind.PUNCH || kind == Kind.BURN;
    }
}
