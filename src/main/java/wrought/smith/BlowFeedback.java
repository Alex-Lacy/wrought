package wrought.smith;

import wrought.smith.rule.AnvilRule;
import wrought.smith.rule.Makeup;
import wrought.smith.rule.MetalWorth;
import wrought.smith.rule.Pattern;
import wrought.smith.rule.WorthRule;
import wrought.smith.rule.BlowEvent;
import wrought.smith.rule.ForgeRule;
import wrought.smith.rule.Grade;
import wrought.smith.rule.HeadLines;
import wrought.smith.rule.HeatState;
import wrought.smith.rule.Piece;
import wrought.smith.rule.Worth;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * What a blow looks and sounds like (spec section 10), played by the server from the blow's events. The sound events
 * are vanilla stand-ins: what matters is the difference the smith can hear. One blow shows at most one message, the
 * most pressing one.
 */
public final class BlowFeedback {
    private BlowFeedback() {}

    /** What the piece was like just before the blow, for telling what the blow changed. */
    public record Before(boolean bloom, boolean crack, Grade grade, boolean runningShort, boolean lowIron, ForgeRule.Aim aim) {
        static Before of(Piece p, ForgeRule.Aim aim) {
            return new Before(p.isBloom(), p.crack, p.grade, Striking.runningShort(p), Worth.lowIron(p), aim);
        }
    }

    static int amount(List<BlowEvent> events, BlowEvent.Kind kind) {
        int n = 0;
        for (BlowEvent e : events) if (e.kind() == kind) n += e.amount();
        return n;
    }

    private static boolean has(List<BlowEvent> events, BlowEvent.Kind kind) {
        for (BlowEvent e : events) if (e.kind() == kind) return true;
        return false;
    }

    /** A cell this high or higher is thick: the only metal the face or the peen moves. It carries the gold dot. */
    public static final int THICK = 3;

    /** Whether any cell of the piece is thick. A piece with none is frozen until a gather thickens it. */
    public static boolean hasThick(wrought.smith.rule.Grid g) {
        for (int y = 0; y < wrought.smith.rule.Grid.H; y++)
            for (int x = 0; x < wrought.smith.rule.Grid.W; x++) if (g.h(x, y) >= THICK) return true;
        return false;
    }

    /** A blow on a hot piece that moved no metal and drove out no slag. */
    static boolean movedNothing(List<BlowEvent> events) {
        boolean shaping = has(events, BlowEvent.Kind.FACE) || has(events, BlowEvent.Kind.PEEN) || has(events, BlowEvent.Kind.UPSET);
        return shaping && amount(events, BlowEvent.Kind.FACE) + amount(events, BlowEvent.Kind.PEEN) + amount(events, BlowEvent.Kind.UPSET)
                + amount(events, BlowEvent.Kind.SLAG) == 0;
    }

    private static void sound(ServerLevel level, BlockPos pos, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, pos, sound, SoundSource.BLOCKS, volume, pitch);
    }

    private static void sparks(ServerLevel level, Vec3 at, ParticleOptions particle, int count, double spread, double speed) {
        if (count > 0) level.sendParticles(particle, at.x, at.y, at.z, count, spread, 0.02, spread, speed);
    }

    /** Droplets of slag a blow throws for each unit it drives out, the most one blow throws, and the billet blow's burst. */
    static final int DROPLETS_PER_SLAG = 3, MAX_DROPLETS = 27, BILLET_DROPLETS = 8;
    /** The slag one blow has to drive out for the loudest hiss. */
    static final int LOUDEST_SLAG = 6;

    /**
     * Slag squirting out from under the hammer: droplets that arc away from the struck cell toward the nearest edge of
     * the grid, fanned out to either side of it, and fall. Each is sent alone, so the client gets the speed as given.
     */
    private static void droplets(ServerLevel level, Direction.Axis axis, Vec3 at, int cx, int cy, int count) {
        if (count <= 0) return;
        // The nearest edge, as a grid direction.
        double left = cx + 0.5, right = Geometry.GRID_W - left, near = cy + 0.5, far = Geometry.GRID_H - near;
        double least = Math.min(Math.min(left, right), Math.min(near, far));
        int gx = least == left ? -1 : least == right ? 1 : 0, gy = gx != 0 ? 0 : least == near ? -1 : 1;
        // The same direction in the world: the grid's axes are a turn of the world's.
        double wx = Geometry.localX(axis, gx, gy) - Geometry.localX(axis, 0, 0), wz = Geometry.localZ(axis, gx, gy) - Geometry.localZ(axis, 0, 0);
        double heading = Math.atan2(wz, wx);
        var random = level.getRandom();
        for (int i = 0; i < count; i++) {
            double turn = heading + (random.nextDouble() - 0.5) * Math.toRadians(110);
            // Slow enough to fall round the anvil's foot, within about half a block of it.
            double out = 0.02 + random.nextDouble() * 0.04, up = 0.08 + random.nextDouble() * 0.08;
            level.sendParticles(SmithContent.SLAG_DROPLET.get(), at.x + (random.nextDouble() - 0.5) * Geometry.PIXEL,
                    at.y, at.z + (random.nextDouble() - 0.5) * Geometry.PIXEL, 0, Math.cos(turn) * out, up, Math.sin(turn) * out, 1.0);
        }
    }

    /** The light tap of a hammer on bare stone: a miss, a gap, or an anvil with no workpiece. */
    static void tap(ServerLevel level, BlockPos pos) {
        sound(level, pos, wrought.bloomery.BloomeryContent.HAMMER_TAPS.get(), 0.35f, 1.7f);
    }

    private static void ring(ServerLevel level, BlockPos pos, float volume, float pitch) {
        sound(level, pos, wrought.bloomery.BloomeryContent.IRON_RINGS.get(), volume, pitch);
    }

    private static void clearRing(ServerLevel level, BlockPos pos) {
        sound(level, pos, wrought.bloomery.BloomeryContent.IRON_RINGS_CLEAR.get(), 0.6f, 1.5f);
    }

    static void play(ServerLevel level, BlockPos pos, Direction.Axis axis, Player player, Before before, Piece after, int cx, int cy, HeatState heat,
            List<BlowEvent> events, boolean deadBlow, boolean peen, boolean slagSlid, boolean stiff, boolean coldSlag) {
        int tx = Math.max(0, Math.min(Geometry.GRID_W - 1, cx)), ty = Math.max(0, Math.min(Geometry.GRID_H - 1, cy));
        Vec3 at = Geometry.cell(pos, axis, Geometry.ANVIL_TOP, tx, ty, (Geometry.drawnHeight(after.g, tx, ty) + 1) * Geometry.UNIT);
        String message = null;

        if (has(events, BlowEvent.Kind.MISS)) {
            tap(level, pos);
            return;
        }
        if (has(events, BlowEvent.Kind.RAW)) {
            tap(level, pos);
            Handling.say(player, "blow.raw");
            return;
        }
        if (has(events, BlowEvent.Kind.GAP)) {
            tap(level, pos);
            Handling.say(player, "blow.gap");
            return;
        }
        if (has(events, BlowEvent.Kind.CRUMBLE)) {
            sound(level, pos, wrought.bloomery.BloomeryContent.METAL_CRUMBLES.get(), 0.8f, 0.8f);
            sparks(level, at, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BLACKSTONE.defaultBlockState()),
                    4 + 4 * amount(events, BlowEvent.Kind.LOST), 0.08, 0.05);
            // A bloom crumbles when it is struck too cold; a billet crumbles from free sulfur, and is told to go hotter.
            if (Striking.runningShort(after) && !before.runningShort()) Striking.sayShort(player, after, false);
            else if (before.bloom()) Handling.say(player, "blow.crumble", amount(events, BlowEvent.Kind.LOST));
            else Handling.say(player, "blow.hot_short");
            return;
        }
        if (has(events, BlowEvent.Kind.COLD)) {
            if (has(events, BlowEvent.Kind.CRACK)) {
                sound(level, pos, wrought.bloomery.BloomeryContent.METAL_CRACKS.get(), 0.9f, 0.7f);
                Handling.say(player, "blow.crack");
            } else {
                sound(level, pos, wrought.bloomery.BloomeryContent.COLD_IRON_CLANKS.get(), 0.6f, 0.55f);
                Handling.say(player, before.crack() ? "blow.cold_cracked" : "blow.cold");
            }
            return;
        }

        int slag = amount(events, BlowEvent.Kind.SLAG);
        int moved = amount(events, BlowEvent.Kind.FACE) + amount(events, BlowEvent.Kind.PEEN) + amount(events, BlowEvent.Kind.UPSET);
        boolean punch = has(events, BlowEvent.Kind.PUNCH), punchCold = has(events, BlowEvent.Kind.PUNCH_TOO_COLD);
        boolean edge = has(events, BlowEvent.Kind.UPSET);

        if (has(events, BlowEvent.Kind.SCALE)) {
            sound(level, pos, wrought.bloomery.BloomeryContent.SCALE_FLAKES.get(), 0.5f, 1.3f);
            sparks(level, at, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COAL_BLOCK.defaultBlockState()), 6, 0.15, 0.05);
        }
        if (punch) {
            sound(level, pos, wrought.bloomery.BloomeryContent.PUNCH_BITES.get(), 0.7f, 0.6f);
            sparks(level, at, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COAL_BLOCK.defaultBlockState()), 2, 0.01, 0.0);
        } else if (punchCold) {
            sound(level, pos, wrought.bloomery.BloomeryContent.HAMMER_THUDS.get(), 0.6f, 0.6f);
            message = "blow.punch_cold";
        } else if (moved + slag == 0 && stiff) {
            // A stiff heat: the metal glows and will not move. The blow is dead, nothing is harmed, and the hammer thuds.
            sound(level, pos, wrought.bloomery.BloomeryContent.HAMMER_THUDS.get(), 0.8f, 0.45f);
            message = "blow.stiff";
        } else if (moved + slag == 0 && !slagSlid) {
            // A dead knock: hot metal, and nothing moved.
            sound(level, pos, wrought.bloomery.BloomeryContent.HAMMER_THUDS.get(), 0.6f, 0.6f);
            // It says so every time, and why (spec 19.2): the peen's line is also where to stand.
            // With no thick metal left on the piece, the line is the way out (spec 20.1).
            // On a cell that holds slag, below the heat at which slag runs, that is the reason (spec 21.2): the cell
            // stands tall with its slag and looks like the thickest metal on the piece.
            if (deadBlow && coldSlag) message = "blow.nothing_moved.slag";
            else if (deadBlow) message = !hasThick(after.g) ? "blow.nothing_moved.flat" : peen ? "blow.nothing_moved.peen" : "blow.nothing_moved";
        } else {
            // A bloom thuds, with no ring; the thud gives way to a ring in three steps as the slag falls below 66%,
            // 33% and 10%. Under it, quietly, the hiss of the slag that left: louder the more this blow drove out.
            double share = before.bloom() ? after.slagShare() : 0;
            float ringVolume = share >= 0.66 ? 0f : share >= 0.33 ? 0.15f : share >= 0.10 ? 0.3f : 0.5f;
            if (share >= 0.10) sound(level, pos, wrought.bloomery.BloomeryContent.SLAG_THUDS.get(), share >= 0.66 ? 0.9f : share >= 0.33 ? 0.7f : 0.5f, 0.55f);
            if (slag > 0) sound(level, pos, wrought.bloomery.BloomeryContent.SLAG_HISSES.get(), 0.06f + 0.24f * Math.min(1f, slag / (float) LOUDEST_SLAG), 1.7f);
            if (ringVolume > 0) {
                // Red rings flatter and shorter; an edge blow lower and heavier.
                if (heat == HeatState.RED) sound(level, pos, wrought.bloomery.BloomeryContent.IRON_RINGS_DULL.get(), ringVolume + 0.2f, 0.8f);
                else ring(level, pos, edge ? ringVolume + 0.1f : ringVolume, edge ? 0.75f : 1.25f);
            }
            // The slag that left squirts from the cell it left, the way it was pushed: sideways from the rim, never from the middle.
            for (BlowEvent e : events) if (e.kind() == BlowEvent.Kind.SQUIRT) squirts(level, pos, axis, after, e.squirts());
            // Two small sparks for metal that moved, unless slag left: the droplets are the show then.
            if (moved > 0 && slag == 0) sparks(level, at, ParticleTypes.CRIT, 2, 0.05, 0.15);
        }

        if (has(events, BlowEvent.Kind.HEAL)) {
            clearRing(level, pos);
            sparks(level, at, ParticleTypes.ELECTRIC_SPARK, 8, 0.2, 0.3);
            message = "blow.heal";
        }
        if (has(events, BlowEvent.Kind.BILLET)) {
            clearRing(level, pos);
            droplets(level, axis, at, tx, ty, BILLET_DROPLETS);
            if (message == null) message = "blow.billet";
        }
        boolean nowShort = Striking.runningShort(after) && !before.runningShort();
        // The one warning that iron is running low. It is said once, so it outranks everything but running short.
        boolean nowLow = !nowShort && Worth.lowIron(after) && !before.lowIron();
        if (nowShort) message = "blow.short";
        else if (nowLow) message = "blow.low_iron";
        if (nowShort) Striking.sayShort(player, after, false);
        else if (message != null && !message.startsWith("blow.nothing_moved")) Handling.say(player, message);
        boolean graded = !nowShort && grade(level, pos, player, before, events, after, !nowLow);
        if (!graded && message != null && message.startsWith("blow.nothing_moved")) Handling.say(player, message);
    }

    /**
     * "Bars: 1 full. Next: 13 of 16. Over: 66.": the full squares, the cells lit in the best square not yet full, and
     * what the break would leave as the offcut. Next is left out when no other square has a lit cell, and Over until a
     * square is full.
     */
    public static Component barLine(Piece p) {
        return barLine(p, 0, 0);
    }

    /** The bar line with what the last blow changed: "Bars: 1 full (+1)." or "Next: 13 of 16 (+2)." */
    static Component barLine(Piece p, int fullDelta, int nextDelta) {
        return barLine(p, fullDelta, nextDelta, true);
    }

    static Component barLine(Piece p, int fullDelta, int nextDelta, boolean over) {
        int[] line = AnvilRule.barLine(p.g);
        String key = "smith.wrought.bars.line" + (line[1] > 0 ? ".next" : "") + (over && line[0] > 0 ? ".over" : "");
        return Component.translatable(key, line[0], line[1], AnvilRule.BAR_SIDE * AnvilRule.BAR_SIDE, line[2], change(fullDelta), change(nextDelta));
    }

    /** The name of a pattern's head for the start of a line: "Pick head". */
    public static Component headName(Pattern pattern) {
        return Component.translatable("smith.wrought.head.cap." + pattern.name());
    }

    /** " (+1)", " (−2)", or nothing for no change: what a blow did to a count (spec 19.2). */
    static String change(int delta) {
        return delta == 0 ? "" : delta > 0 ? " (+" + delta + ")" : " (\u2212" + -delta + ")";
    }

    /**
     * What a pattern counts on a piece, to tell what a blow changed: the cells filled under a tool pattern; the full
     * squares and the cells lit in the next one under the bar pattern. Null with no pattern.
     */
    static int[] tally(Piece p) {
        if (p.pattern == null) return null;
        if (p.pattern != Pattern.BARS) return new int[] {p.pattern.filled(p.g)};
        int[] line = AnvilRule.barLine(p.g);
        return new int[] {line[0], line[1]};
    }

    /** {@link #countStanding(Piece, int)} with no change to show: for the tooltip and the quench. */
    public static Component countStanding(Piece p) {
        return countStanding(p, 0);
    }

    /**
     * Where a piece stands under a tool pattern, in numbers (spec 18.1), with what the last blow changed (spec 19.2):
     * "26 of 32 (+1). Rough from 28." below the pattern, and from Rough on "30 of 32. Sound." A cracked piece that
     * meets it stands at Rough. Two cases the count alone would get wrong: with squares enough and an eye still to
     * punch it says so, and a bloom, which meets no pattern until its slag is out, gets the bare count.
     */
    public static Component countStanding(Piece p, int delta) {
        Pattern pattern = p.pattern;
        int filled = pattern.filled(p.g), cells = pattern.cells(), rough = pattern.need()[Grade.ROUGH.ordinal()];
        String d = change(delta);
        Grade grade = p.gradeNow();
        if (grade != null) {
            Component name = Component.translatable("smith.wrought.grade." + (p.crack ? Grade.ROUGH : grade).id());
            if (p.crack) name = Component.translatable("smith.wrought.standing.cracked", name);
            return Component.translatable("smith.wrought.count.met", filled, cells, name, d);
        }
        if (filled < rough) return Component.translatable("smith.wrought.count.below", filled, cells, Component.translatable("smith.wrought.grade." + Grade.ROUGH.id()), rough, d);
        if (p.isBloom()) return Component.translatable("smith.wrought.count.bare", filled, cells, d);
        return Component.translatable("smith.wrought.count.eye", filled, cells, d);
    }

    /** "Pick head: 26 of 32. Rough from 28.": the count line a tool pattern shows after a blow that said nothing else. */
    public static Component countLine(Piece p) {
        return countLine(p, 0);
    }

    static Component countLine(Piece p, int delta) {
        return Component.translatable("smith.wrought.count.line", headName(p.pattern), countStanding(p, delta));
    }

    /** "Slag: 12 left, rings true at 3.": a bloom's slag, and the tenth of what it started with at which it is a billet (spec 19.3). */
    public static Component slagLine(Piece p) {
        return Component.translatable("smith.wrought.slag.line", p.g.slagTotal(), p.slag0 / 10);
    }

    /**
     * The line after a blow that said nothing else (spec 18.1, 19.2, 19.3): under a pattern its count with what the
     * blow changed, and on a bloom the slag left first. {@code was} is {@link #tally} before the blow, or null to show
     * no change. Null for a billet with no pattern, which has nothing to count.
     */
    public static Component afterLine(Piece p, int[] was) {
        return afterLine(p, was, null);
    }

    /**
     * What a blow did to a bloom's slag (spec 21.2): the units that left at the edge, whether any slid outward, and
     * whether the heat let slag run at all.
     */
    public record SlagBlow(int out, boolean slid, boolean runs) {}

    /**
     * A bloom's slag line after a blow (spec 21.2). Some left: "Slag: 26 left (−2), rings true at 3." Pushed and none
     * left: "Slag: 28 left, pushed outward. Rings true at 3." None under the hammer at a heat where slag runs: "No
     * slag under that blow. Strike the dark slag." With no blow to speak of, the plain line.
     */
    static Component slagLine(Piece p, SlagBlow blow) {
        if (blow == null || !blow.runs()) return slagLine(p);
        if (blow.out() > 0) return Component.translatable("smith.wrought.slag.line.left", p.g.slagTotal(), p.slag0 / 10, change(-blow.out()));
        if (blow.slid()) return Component.translatable("smith.wrought.slag.line.pushed", p.g.slagTotal(), p.slag0 / 10);
        return Component.translatable("smith.wrought.slag.none_under");
    }

    /** {@link #afterLine(Piece, int[])} with what the blow did to the slag, which a bloom's line carries (spec 21.2). */
    public static Component afterLine(Piece p, int[] was, SlagBlow slag) {
        int[] now = tally(p);
        Component count = null;
        if (p.pattern == Pattern.BARS) {
            int full = was == null ? 0 : now[0] - was[0];
            // A square filling moves "Next" to another square: only the full count's change is shown then.
            count = barLine(p, full, was == null || full != 0 ? 0 : now[1] - was[1]);
        } else if (p.pattern != null) count = countLine(p, was == null ? 0 : now[0] - was[0]);
        if (!p.isBloom()) return count;
        // A bloom (spec 20.2): its first blow says where the slag must get to; after that the slag in two words and
        // the count with its finish line. Its bar line drops "Over" to fit: every line with a blow is 50 characters or fewer.
        if (count == null || p.blows <= 1) return slagLine(p, slag);
        if (p.pattern == Pattern.BARS) count = barLine(p, was == null ? 0 : now[0] - was[0], was == null || now[0] != was[0] ? 0 : now[1] - was[1], false);
        return Component.translatable("smith.wrought.slag.with", Component.translatable("smith.wrought.slag.short", p.g.slagTotal(), change(slag == null ? 0 : -slag.out())), count);
    }

    /** Droplets for each squirt of a blow: from the cell the slag left, flying the way it was pushed; straight up for a spurt. */
    private static void squirts(ServerLevel level, BlockPos pos, Direction.Axis axis, Piece after, List<int[]> squirts) {
        var random = level.getRandom();
        int left = MAX_DROPLETS;
        for (int[] q : squirts) {
            Vec3 at = Geometry.cell(pos, axis, Geometry.ANVIL_TOP, q[0], q[1], (Geometry.drawnHeight(after.g, q[0], q[1]) + 1) * Geometry.UNIT);
            double wx = Geometry.localX(axis, q[2], q[3]) - Geometry.localX(axis, 0, 0), wz = Geometry.localZ(axis, q[2], q[3]) - Geometry.localZ(axis, 0, 0);
            boolean up = q[2] == 0 && q[3] == 0;
            double heading = Math.atan2(wz, wx);
            int count = Math.min(left, DROPLETS_PER_SLAG * q[4]);
            left -= count;
            for (int i = 0; i < count; i++) {
                double turn = up ? random.nextDouble() * Math.PI * 2 : heading + (random.nextDouble() - 0.5) * Math.toRadians(50);
                double out = up ? 0.01 + random.nextDouble() * 0.02 : 0.04 + random.nextDouble() * 0.05, rise = up ? 0.16 + random.nextDouble() * 0.08 : 0.06 + random.nextDouble() * 0.06;
                level.sendParticles(SmithContent.SLAG_DROPLET.get(), at.x + (random.nextDouble() - 0.5) * Geometry.PIXEL,
                        at.y, at.z + (random.nextDouble() - 0.5) * Geometry.PIXEL, 0, Math.cos(turn) * out, rise, Math.sin(turn) * out, 1.0);
            }
        }
    }

    /** The weld: a burst of sparks and a heavy ring. */
    static void welded(ServerLevel level, BlockPos pos, Direction.Axis axis) {
        Vec3 at = Geometry.cell(pos, axis, Geometry.ANVIL_TOP, Geometry.GRID_W / 2, Geometry.GRID_H / 2, 8 * Geometry.UNIT);
        sparks(level, at, ParticleTypes.ELECTRIC_SPARK, 24, 0.25, 0.5);
        sparks(level, at, ParticleTypes.LAVA, 4, 0.1, 0.0);
        sound(level, pos, wrought.bloomery.BloomeryContent.WELD_TAKES.get(), 0.7f, 0.6f);
    }

    /** The break: dull for iron, glassy for steel. */
    static void broke(ServerLevel level, BlockPos pos, Makeup makeup) {
        boolean steel = WorthRule.carbonLabel(makeup).ordinal() >= MetalWorth.Label.STEEL.ordinal();
        if (steel) sound(level, pos, wrought.bloomery.BloomeryContent.BARS_BREAK_GLASSY.get(), 0.7f, 1.5f);
        else sound(level, pos, wrought.bloomery.BloomeryContent.METAL_CRACKS.get(), 0.8f, 0.5f);
        sound(level, pos, wrought.bloomery.BloomeryContent.BARS_BREAK.get(), 0.6f, steel ? 1.3f : 0.7f);
    }

    /** How many squares of its outline the piece has still to fill. */
    public static int emptySquares(Piece p) {
        return p.pattern == null ? 0 : p.pattern.cells() - p.pattern.filled(p.g);
    }

    /**
     * "Sound, 1 square empty": where a piece that meets its pattern stands. A cracked one stands at Rough whatever its
     * shape, since that is what the quench will give: "Rough, cracked".
     */
    public static Component standing(Piece p) {
        if (p.crack) return Component.translatable("smith.wrought.standing.cracked", Component.translatable("smith.wrought.grade." + Grade.ROUGH.id()));
        Component name = Component.translatable("smith.wrought.grade." + p.grade.id());
        int empty = emptySquares(p);
        return Component.translatable("smith.wrought." + HeadLines.standing(empty), name, empty);
    }

    /** The pitch of the chime for a grade: whole tones up from the chime's own note. */
    private static float chimePitch(Grade grade) {
        return (float) Math.pow(2, grade.ordinal() * 2 / 12.0);
    }

    /**
     * What a blow did to the head's grade, on the action bar and in the chime.
     * <ul>
     * <li>A rise chimes, one note higher per grade, and says where the head stands and what filling the rest would
     * gain. The count is the real number of empty squares.</li>
     * <li>A fall says what was lost, without the chime; a fall below the pattern says it is no longer a head.</li>
     * <li>A cracked piece will quench Rough whatever its shape, so it is told that, with the Rough chime on a rise,
     * and never promised more.</li>
     * <li>A blow that welds a crack shut names the true grade at once, with its chime: what mending gained.</li>
     * </ul>
     * {@code speak} is whether the action bar is free for it. Returns whether it put a message there.
     */
    static boolean grade(ServerLevel level, BlockPos pos, Player player, Before before, List<BlowEvent> events, Piece after, boolean speak) {
        BlowEvent change = null;
        for (BlowEvent e : events) if (e.kind() == BlowEvent.Kind.GRADE) change = e;
        boolean mended = before.crack() && !after.crack;
        Grade was = before.grade(), now = change != null ? change.grade() : mended ? after.grade : null;
        if (change == null && now == null) return false;
        int empty = emptySquares(after);
        if (now == null) {
            if (!speak || after.pattern == null) return false;
            Handling.say(player, HeadLines.gone(empty), Component.translatable("smith.wrought.head." + after.pattern.name()), empty);
            return true;
        }
        boolean rose = was == null || now.ordinal() > was.ordinal();
        if (after.crack) {
            if (rose) sound(level, pos, wrought.bloomery.BloomeryContent.HEAD_CHIMES.get(), 0.9f, chimePitch(Grade.ROUGH));
            if (speak) Handling.say(player, "blow.head.cracked");
            return speak;
        }
        if (rose || mended) sound(level, pos, wrought.bloomery.BloomeryContent.HEAD_CHIMES.get(), 0.9f, chimePitch(now));
        if (!speak) return false;
        if (rose || mended) Handling.say(player, HeadLines.rise(now, empty), empty, Component.translatable("smith.wrought.tool." + after.pattern.name()));
        else Handling.say(player, HeadLines.fall(empty), Component.translatable("smith.wrought.grade." + now.id()), empty);
        return true;
    }
}
