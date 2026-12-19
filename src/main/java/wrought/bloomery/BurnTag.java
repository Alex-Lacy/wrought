package wrought.bloomery;

import net.minecraft.nbt.CompoundTag;
import wrought.bloomery.rule.Burn;
import wrought.bloomery.rule.BurnNumbers;
import wrought.bloomery.rule.OreTable;

/**
 * A burn as it is saved with its furnace: every number of {@link Burn}, exactly. NBT keeps a double bit for bit, so a
 * burn that is saved and loaded goes on step for step as one that never left memory. The numbers and the ore table are
 * not saved: a loaded burn takes those in force when it loads.
 */
final class BurnTag {
    private BurnTag() {}

    static CompoundTag write(Burn b) {
        CompoundTag t = new CompoundTag();
        t.putInt("n", b.n);
        t.putInt("room", b.room);
        t.putBoolean("lit", b.lit);
        t.putBoolean("dead", b.dead);
        t.putInt("lit_steps", b.litSteps);
        t.putDouble("bed", b.bed);
        t.putDouble("c", b.c);
        t.putDouble("metal_g", b.metalG);
        t.putDouble("ran_g", b.ranG);
        t.putDouble("over_g", b.overG);
        t.putDouble("best_g", b.bestG);
        t.putDouble("won_g", b.wonG);
        t.putDouble("carbon", b.carbon);
        t.putDouble("pool_g", b.poolG);
        t.putDouble("slag_made_g", b.slagMadeG);
        t.putBoolean("choked", b.choked);
        t.putInt("choked_steps", b.chokedSteps);
        t.putInt("low_steps", b.lowSteps);
        t.putDouble("mark", b.mark);
        t.putInt("rise_steps", b.riseSteps);
        t.putBoolean("tipped", b.tipped);
        t.putInt("still_steps", b.stillSteps);
        if (b.whyDead != null) t.putString("why_dead", b.whyDead.id);
        t.putLongArray("cold", bits(b.cold.stream().mapToDouble(Double::doubleValue).toArray()));
        t.putIntArray("coming_left", b.coming.stream().mapToInt(p -> p.left).toArray());
        t.putLongArray("coming_worth", bits(b.coming.stream().mapToDouble(p -> p.worth).toArray()));
        t.putIntArray("drawing", b.drawing.stream().mapToInt(p -> p[0]).toArray());
        t.putIntArray("smelting_left", b.smelting.stream().mapToInt(p -> p.left).toArray());
        t.putIntArray("smelting_ore", b.smelting.stream().mapToInt(p -> p.ore ? 1 : 0).toArray());
        t.putLongArray("smelting_grams", bits(b.smelting.stream().mapToDouble(p -> p.grams).toArray()));
        t.putLongArray("smelting_carbon", bits(b.smelting.stream().mapToDouble(p -> p.carbon).toArray()));
        t.putLongArray("smelting_slag", bits(b.smelting.stream().mapToDouble(p -> p.slagGrams).toArray()));
        return t;
    }

    static Burn read(CompoundTag t, BurnNumbers k, OreTable table) {
        Burn b = new Burn(k, table);
        b.n = t.getIntOr("n", 0);
        b.room = t.getIntOr("room", 0);
        b.lit = t.getBooleanOr("lit", false);
        b.dead = t.getBooleanOr("dead", false);
        b.litSteps = t.getIntOr("lit_steps", 0);
        b.bed = t.getDoubleOr("bed", 0);
        b.c = t.getDoubleOr("c", k.cMin);
        b.metalG = t.getDoubleOr("metal_g", 0);
        b.ranG = t.getDoubleOr("ran_g", 0);
        b.overG = t.getDoubleOr("over_g", 0);
        b.bestG = t.getDoubleOr("best_g", 0);
        b.wonG = t.getDoubleOr("won_g", 0);
        b.carbon = t.getDoubleOr("carbon", 0);
        b.poolG = t.getDoubleOr("pool_g", 0);
        b.slagMadeG = t.getDoubleOr("slag_made_g", 0);
        b.choked = t.getBooleanOr("choked", false);
        b.chokedSteps = t.getIntOr("choked_steps", 0);
        b.lowSteps = t.getIntOr("low_steps", 0);
        b.mark = t.getDoubleOr("mark", 0);
        b.riseSteps = t.getIntOr("rise_steps", 0);
        b.tipped = t.getBooleanOr("tipped", false);
        b.stillSteps = t.getIntOr("still_steps", 0);
        b.whyDead = Burn.Ended.byId(t.getStringOr("why_dead", ""));
        for (long v : t.getLongArray("cold").orElse(new long[0])) b.cold.add(Double.longBitsToDouble(v));
        int[] comingLeft = t.getIntArray("coming_left").orElse(new int[0]);
        long[] comingWorth = t.getLongArray("coming_worth").orElse(new long[0]);
        for (int i = 0; i < Math.min(comingLeft.length, comingWorth.length); i++) b.coming.add(new Burn.Coming(comingLeft[i], Double.longBitsToDouble(comingWorth[i])));
        for (int left : t.getIntArray("drawing").orElse(new int[0])) b.drawing.add(new int[] {left});
        int[] left = t.getIntArray("smelting_left").orElse(new int[0]), ore = t.getIntArray("smelting_ore").orElse(new int[0]);
        long[] grams = t.getLongArray("smelting_grams").orElse(new long[0]), carbon = t.getLongArray("smelting_carbon").orElse(new long[0]),
                slag = t.getLongArray("smelting_slag").orElse(new long[0]);
        int pieces = Math.min(Math.min(left.length, ore.length), Math.min(grams.length, Math.min(carbon.length, slag.length)));
        for (int i = 0; i < pieces; i++)
            b.smelting.add(new Burn.Smelting(left[i], ore[i] != 0, Double.longBitsToDouble(grams[i]), Double.longBitsToDouble(carbon[i]), Double.longBitsToDouble(slag[i])));
        return b;
    }

    private static long[] bits(double[] values) {
        long[] out = new long[values.length];
        for (int i = 0; i < values.length; i++) out[i] = Double.doubleToRawLongBits(values[i]);
        return out;
    }
}
