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
 * crack, cold-blow count, scale owed, heats, blows and grade). The grid is three per-cell layers packed into 72 bytes
 * (height 3 bits, slag 2 bits, eye 1 bit); a later version may add layers. A finished head and the pick carry the
 * same component with no cold-blow count and no scale owed. Immutable: {@link #piece()} hands out a working copy.
 */
public final class Workpiece {
    public static final int VERSION = 1;

    private final Piece piece;

    private Workpiece(Piece piece) {
        this.piece = piece;
    }

    public static Workpiece of(Piece piece) {
        return new Workpiece(piece.copy());
    }

    /** A working copy for the rule to change. */
    public Piece piece() {
        return piece.copy();
    }

    /** The piece itself, for reading only. */
    public Piece view() {
        return piece;
    }

    /** The component as it is written. */
    private record Raw(int version, ByteBuffer grid, int slag0, Optional<String> pattern, boolean crack, int cold, boolean scaleDue, int heats,
                       int blows, Optional<String> grade) {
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
                Codec.STRING.optionalFieldOf("grade").forGetter(Raw::grade)
        ).apply(i, Raw::new));

        static Raw of(Workpiece w) {
            Piece p = w.piece;
            return new Raw(VERSION, ByteBuffer.wrap(p.g.pack()), p.slag0, Optional.ofNullable(p.pattern).map(Pattern::name), p.crack, p.cold,
                    p.scaleDue, p.heats, p.blows, Optional.ofNullable(p.grade).map(Grade::id));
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
            p.grade = Grade.byId(grade.orElse(null));
            return DataResult.success(new Workpiece(p));
        }
    }

    public static final Codec<Workpiece> CODEC = Raw.CODEC.comapFlatMap(Raw::decode, Raw::of);

    public static final StreamCodec<RegistryFriendlyByteBuf, Workpiece> STREAM_CODEC = ByteBufCodecs.fromCodecWithRegistries(CODEC);

    @Override
    public boolean equals(Object o) {
        return o instanceof Workpiece w && piece.equals(w.piece);
    }

    @Override
    public int hashCode() {
        return piece.hashCode();
    }

    @Override
    public String toString() {
        return "Workpiece[" + String.join("/", piece.g.rows()) + ", blows " + piece.blows + ", heats " + piece.heats + ", grade " + piece.grade + "]";
    }
}
