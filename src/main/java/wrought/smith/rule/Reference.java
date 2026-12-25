package wrought.smith.rule;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the reference's fixture files ({@code forge_rule_fixtures.json}, {@code forge_rule_walkthrough.json}) and
 * replays them against {@link ForgeRule}. A case is {@code {"name", "initial": snapshot, "steps": [...]}}; each step
 * has an {@code op} ({@code leave_fire}, {@code set_pattern}, {@code burn} or {@code blow}), its arguments, the
 * {@code events} it returned and the snapshot {@code after} it. A blow step also has {@code free} and {@code moves}, the
 * unit moves {@code [sx, sy, dx, dy]} in order; the preview from the piece before the step must return the same events
 * and moves.
 */
public final class Reference {
    private Reference() {}

    /** One step of a case. Only the fields its op uses are set. */
    public record Step(String op, HeatState state, Pattern pattern, ForgeRule.Kind kind, int cx, int cy, ForgeRule.Dir fwd, boolean punchHeld,
                       boolean free, List<ForgeRule.Move> moves, JsonArray events, JsonObject after) {
        public boolean isBlow() {
            return op.equals("blow");
        }
    }

    public record Case(String name, JsonObject initial, List<Step> steps) {}

    /** The walkthrough shipped with the mod: one whole forging, 25 blows over 2 heats to a Fine head with 92 units left. */
    public static Case walkthrough() {
        try (InputStream in = Reference.class.getResourceAsStream("/wrought/forge_rule_walkthrough.json")) {
            if (in == null) throw new IllegalStateException("forge_rule_walkthrough.json is missing");
            return parseCase(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public static List<Case> cases(Reader reader) {
        JsonElement root = JsonParser.parseReader(reader);
        List<Case> out = new ArrayList<>();
        if (root.isJsonArray()) for (JsonElement e : root.getAsJsonArray()) out.add(parseCase(e.getAsJsonObject()));
        else out.add(parseCase(root.getAsJsonObject()));
        return out;
    }

    public static Case parseCase(JsonObject o) {
        List<Step> steps = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("steps")) {
            JsonObject s = e.getAsJsonObject();
            String op = s.get("op").getAsString();
            HeatState state = s.has("state") ? HeatState.byId(s.get("state").getAsString()) : null;
            Pattern pattern = s.has("pattern") ? Pattern.byName(s.get("pattern").getAsString()) : null;
            ForgeRule.Kind kind = s.has("kind") ? (s.get("kind").getAsString().equals("peen") ? ForgeRule.Kind.PEEN : ForgeRule.Kind.FACE) : null;
            ForgeRule.Dir fwd = null;
            if (s.has("fwd")) {
                JsonArray f = s.getAsJsonArray("fwd");
                fwd = new ForgeRule.Dir(f.get(0).getAsInt(), f.get(1).getAsInt());
            }
            List<ForgeRule.Move> moves = new ArrayList<>();
            if (s.has("moves")) {
                for (JsonElement m : s.getAsJsonArray("moves")) {
                    JsonArray a = m.getAsJsonArray();
                    moves.add(new ForgeRule.Move(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt(), a.get(3).getAsInt()));
                }
            }
            steps.add(new Step(op, state, pattern, kind, s.has("cx") ? s.get("cx").getAsInt() : 0, s.has("cy") ? s.get("cy").getAsInt() : 0, fwd,
                    s.has("punch_held") && s.get("punch_held").getAsBoolean(), s.has("free") && s.get("free").getAsBoolean(), moves,
                    s.getAsJsonArray("events"), s.getAsJsonObject("after")));
        }
        return new Case(o.get("name").getAsString(), o.getAsJsonObject("initial"), steps);
    }

    /** The piece a snapshot describes. */
    public static Piece piece(JsonObject snap) {
        Grid g = Grid.fromRows(rows(snap.getAsJsonArray("h")), rows(snap.getAsJsonArray("slag")));
        Piece p = new Piece(g, snap.get("slag0").getAsInt());
        p.pattern = snap.get("pattern").isJsonNull() ? null : Pattern.byName(snap.get("pattern").getAsString());
        p.crack = snap.get("crack").getAsBoolean();
        p.cold = snap.get("cold").getAsInt();
        p.scaleDue = snap.get("scale_due").getAsBoolean();
        p.heats = snap.get("heats").getAsInt();
        p.blows = snap.get("blows").getAsInt();
        p.grade = snap.get("grade").isJsonNull() ? null : Grade.byId(snap.get("grade").getAsString());
        if (snap.has("quenched")) p.quenched = snap.get("quenched").getAsBoolean();
        if (snap.has("pieces")) p.pieces = snap.get("pieces").getAsInt();
        return p;
    }

    private static String[] rows(JsonArray a) {
        String[] out = new String[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsString();
        return out;
    }

    /** Events as the reference writes them: a bare name, or [name, amount], or ["grade", name or null]. */
    public static JsonArray json(List<BlowEvent> events) {
        JsonArray out = new JsonArray();
        for (BlowEvent e : events) {
            if (e.kind() == BlowEvent.Kind.GRADE) {
                JsonArray a = new JsonArray();
                a.add("grade");
                if (e.grade() == null) a.add(com.google.gson.JsonNull.INSTANCE);
                else a.add(e.grade().id());
                out.add(a);
            } else if (e.kind() == BlowEvent.Kind.SQUIRT) {
                JsonArray a = new JsonArray(), list = new JsonArray();
                a.add("squirt");
                for (int[] q : e.squirts()) {
                    JsonArray one = new JsonArray();
                    for (int v : q) one.add(v);
                    list.add(one);
                }
                a.add(list);
                out.add(a);
            } else if (e.kind() == BlowEvent.Kind.BREAK) {
                JsonArray a = new JsonArray();
                a.add("break");
                a.add(e.amount());
                a.add(e.offcut());
                out.add(a);
            } else if (e.kind().counted) {
                JsonArray a = new JsonArray();
                a.add(e.kind().id());
                a.add(e.amount());
                out.add(a);
            } else {
                out.add(e.kind().id());
            }
        }
        return out;
    }

    /** Runs one step on the piece and returns its events. */
    public static List<BlowEvent> apply(Piece p, Step s, WorkingTable metal) {
        return apply(p, s, metal, null);
    }

    /** Runs one step on the piece and returns its events; a blow's unit moves are added to {@code moves} if it is not null. */
    public static List<BlowEvent> apply(Piece p, Step s, WorkingTable metal, List<ForgeRule.Move> moves) {
        switch (s.op) {
            case "leave_fire" -> {
                ForgeRule.leaveFire(p, s.state);
                return new ArrayList<>();
            }
            case "set_pattern" -> {
                return ForgeRule.setPattern(p, s.pattern);
            }
            case "burn" -> {
                return ForgeRule.burn(p);
            }
            case "blow" -> {
                return ForgeRule.blow(p, s.kind, s.cx, s.cy, s.fwd, s.state, s.punchHeld, s.free, metal, moves);
            }
            default -> throw new IllegalArgumentException("unknown op " + s.op);
        }
    }

    /** Why the piece differs from the snapshot, or null if it matches in grid, slag and every record field. */
    public static String mismatch(Piece p, JsonObject snap) {
        Piece want = piece(snap);
        if (!String.join("/", p.g.rows()).equals(String.join("/", want.g.rows()))) return "heights " + String.join("/", p.g.rows()) + " want " + String.join("/", want.g.rows());
        if (!String.join("/", p.g.slagRows()).equals(String.join("/", want.g.slagRows()))) return "slag " + String.join("/", p.g.slagRows()) + " want " + String.join("/", want.g.slagRows());
        if (p.slag0 != want.slag0) return "slag0 " + p.slag0 + " want " + want.slag0;
        if (p.pattern != want.pattern) return "pattern";
        if (p.crack != want.crack) return "crack " + p.crack;
        if (p.cold != want.cold) return "cold " + p.cold + " want " + want.cold;
        if (p.scaleDue != want.scaleDue) return "scale_due " + p.scaleDue;
        if (p.heats != want.heats) return "heats " + p.heats + " want " + want.heats;
        if (p.blows != want.blows) return "blows " + p.blows + " want " + want.blows;
        if (p.grade != want.grade) return "grade " + p.grade + " want " + want.grade;
        if (p.isBloom() != snap.get("bloom").getAsBoolean()) return "bloom " + p.isBloom();
        if (p.quenched != want.quenched) return "quenched " + p.quenched;
        if (p.pieces != want.pieces) return "pieces " + p.pieces + " want " + want.pieces;
        return null;
    }

    /**
     * Replays a whole case; returns the first difference from the reference, or null if every step matches: events,
     * moves, grid, slag and record. Before each blow the preview is run too: it must give the step's events and moves
     * and leave the piece unchanged.
     */
    public static String replay(Case c, WorkingTable metal) {
        Piece p = piece(c.initial);
        String m = mismatch(p, c.initial);
        if (m != null) return c.name + " initial: " + m;
        for (int i = 0; i < c.steps.size(); i++) {
            Step s = c.steps.get(i);
            String at = c.name + " step " + i + " (" + s.op + "): ";
            if (s.isBlow()) {
                Piece was = p.copy();
                ForgeRule.Preview pre = ForgeRule.preview(p, s.kind, s.cx, s.cy, s.fwd, s.state, s.punchHeld, s.free, metal);
                if (!p.equals(was)) return at + "the preview changed the piece";
                if (!json(pre.events()).equals(s.events)) return at + "preview events " + json(pre.events()) + " want " + s.events;
                if (!pre.moves().equals(s.moves)) return at + "preview moves " + pre.moves() + " want " + s.moves;
            }
            List<ForgeRule.Move> moves = new ArrayList<>();
            JsonArray got = json(apply(p, s, metal, moves));
            if (!got.equals(s.events)) return at + "events " + got + " want " + s.events;
            if (s.isBlow() && !moves.equals(s.moves)) return at + "moves " + moves + " want " + s.moves;
            m = mismatch(p, s.after);
            if (m != null) return c.name + " step " + i + " (" + s.op + "): " + m;
        }
        return null;
    }
}
