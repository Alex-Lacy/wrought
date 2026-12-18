package io.github.alexlacy.wrought.smith;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.alexlacy.wrought.smith.rule.Grade;
import io.github.alexlacy.wrought.smith.rule.Grid;
import io.github.alexlacy.wrought.smith.rule.Pattern;
import io.github.alexlacy.wrought.smith.rule.Piece;
import java.nio.ByteBuffer;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The item component {@code wrought:workpiece}: a version number, the grid, and the record (starting slag, pattern,
 * crack, cold-blow count, scale owed, heats, blows, grade, and the metal it began with and kept). The grid is three per-cell layers packed into 72 bytes
 * (height 3 bits, slag 2 bits, eye 1 bit); a later version may add layers. A finished head and the pick carry the
 * same component with no cold-blow count and no scale owed. Immutable: {@link #piece()} hands out a working copy.
 */
public final class Workpiece {
    public static final int VERSION = 1;

    private final Piece piece;
    /** Units of metal the piece began with, and the units it still had when it became a head (0 until then). */
    private final int metal0, kept;
    /** Memo of {@link #shape()}; not part of the component's value. */
    private ForgedShape shape;

    private Workpiece(Piece piece, int metal0, int kept) {
        this.piece = piece;
        this.metal0 = metal0;
        this.kept = kept;
    }

    public static Workpiece of(Piece piece, int metal0, int kept) {
        return new Workpiece(piece.copy(), Math.max(0, metal0), Math.max(0, kept));
    }

    /** Units of metal the piece began with as a bloom. */
    public int metal0() {
        return metal0;
    }

    /** Units of metal the smith kept through the forging: fixed when the piece became a head, the metal it has now before that. */
    public int kept() {
        return kept > 0 ? kept : piece.g.metal();
    }

    /**
     * The same record round a changed piece. The metal kept, once fixed, stays fixed: grinding the excess off a head is
     * not the smith losing iron.
     */
    public Workpiece with(Piece changed) {
        return new Workpiece(changed.copy(), metal0 > 0 ? metal0 : changed.g.metal(), kept);
    }

    /** The same piece and starting metal, with the metal kept fixed at what it holds now. */
    public Workpiece finished() {
        return new Workpiece(piece, metal0, piece.g.metal());
    }

    /** A working copy for the rule to change. */
    public Piece piece() {
        return piece.copy();
    }

    /** The piece itself, for reading only. */
    public Piece view() {
        return piece;
    }

    /** What the piece shows on its item, worked out once: the component never changes. */
    public ForgedShape shape() {
        ForgedShape s = shape;
        if (s == null) shape = s = ForgedShape.of(piece);
        return s;
    }

    /** The component as it is written. */
    private record Raw(int version, ByteBuffer grid, int slag0, Optional<String> pattern, boolean crack, int cold, boolean scaleDue, int heats,
                       int blows, Optional<String> grade, int metal0, int kept) {
        static final Codec<Raw> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.optionalFieldOf("version", VERSION).forGetter(Raw::version),
                Codec.BYTE_BUFFER.fieldOf("grid").forGetter(Raw::grid),
                Codec.INT.optionalFieldOf("slag0", 0).forGetter(Raw::slag0),
                Codec.STRING.optionalFieldOf("pattern").forGetter(Raw::pattern),
                Codec.BOOL.optionalFieldOf("crack", false).forGetter(Raw::crack),
                Codec.INT.optionalFieldOf("cold", 0).forGetter(Raw::cold),
                Codec.BOOL.optionalFieldOf("scale_due", false).forGetter(Raw::scaleDue),
                Codec.INT.optionalFieldOf("heats", 0).forGetter(Raw::heats),
                Codec.INT.optionalFieldOf("blows", 0).forGetter(Raw::blows),
                Codec.STRING.optionalFieldOf("grade").forGetter(Raw::grade),
                Codec.INT.optionalFieldOf("metal0", 0).forGetter(Raw::metal0),
                Codec.INT.optionalFieldOf("kept", 0).forGetter(Raw::kept)
        ).apply(i, Raw::new));

        static Raw of(Workpiece w) {
            Piece p = w.piece;
            return new Raw(VERSION, ByteBuffer.wrap(p.g.pack()), p.slag0, Optional.ofNullable(p.pattern).map(Pattern::name), p.crack, p.cold,
                    p.scaleDue, p.heats, p.blows, Optional.ofNullable(p.grade).map(Grade::id), w.metal0, w.kept);
        }

        DataResult<Workpiece> decode() {
            if (version > VERSION) return DataResult.error(() -> "wrought:workpiece version " + version + " is newer than this mod reads");
            byte[] packed = new byte[grid.remaining()];
            grid.duplicate().get(packed);
            Piece p = new Piece(Grid.unpack(packed), Math.max(0, slag0));
            p.pattern = Pattern.byName(pattern.orElse(null));
            p.crack = crack;
            p.cold = Math.max(0, Math.min(2, cold));
            p.scaleDue = scaleDue;
            p.heats = Math.max(0, heats);
            p.blows = Math.max(0, blows);
            // The first build's middle grade was called Clean: a head from it is Sound.
            p.grade = Grade.byId(grade.map(id -> id.equals("clean") ? Grade.SOUND.id() : id).orElse(null));
            return DataResult.success(new Workpiece(p, Math.max(0, metal0), Math.max(0, kept)));
        }
    }

    public static final Codec<Workpiece> CODEC = Raw.CODEC.comapFlatMap(Raw::decode, Raw::of);

    public static final StreamCodec<RegistryFriendlyByteBuf, Workpiece> STREAM_CODEC = ByteBufCodecs.fromCodecWithRegistries(CODEC);

    @Override
    public boolean equals(Object o) {
        return o instanceof Workpiece w && piece.equals(w.piece) && metal0 == w.metal0 && kept == w.kept;
    }

    @Override
    public int hashCode() {
        return 31 * (31 * piece.hashCode() + metal0) + kept;
    }

    @Override
    public String toString() {
        return "Workpiece[" + String.join("/", piece.g.rows()) + ", blows " + piece.blows + ", heats " + piece.heats + ", grade " + piece.grade + "]";
    }
}
