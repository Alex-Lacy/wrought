package io.github.alexlacy.wrought.smith.rule;

import java.util.Arrays;

/**
 * A workpiece's grid: {@link #W} cells along the anvil's long axis (x) by {@link #H} across (y). Each cell holds a
 * metal height 0..{@link #HMAX} (one unit is half a pixel of thickness), slag 0..3, and whether it is a punched eye.
 * Stored as three per-cell layers; {@link #pack} writes them as height (3 bits), slag (2 bits) and eye (1 bit), 72 bytes.
 */
public final class Grid {
    public static final int W = 12, H = 8, HMAX = 7, CELLS = W * H;
    /** Bytes of a packed grid: 36 of height, 24 of slag, 12 of eye. */
    public static final int PACKED = (CELLS * 3 + CELLS * 2 + CELLS) / 8;

    final int[] h = new int[CELLS];
    final int[] slag = new int[CELLS];
    final boolean[] eye = new boolean[CELLS];

    public static boolean inside(int x, int y) {
        return x >= 0 && x < W && y >= 0 && y < H;
    }

    public int h(int x, int y) {
        return h[y * W + x];
    }

    public int slag(int x, int y) {
        return slag[y * W + x];
    }

    public boolean eye(int x, int y) {
        return eye[y * W + x];
    }

    public void set(int x, int y, int height, int slagUnits, boolean isEye) {
        int i = y * W + x;
        h[i] = height;
        slag[i] = slagUnits;
        eye[i] = isEye;
    }

    public int metal() {
        int n = 0;
        for (int v : h) n += v;
        return n;
    }

    public int slagTotal() {
        int n = 0;
        for (int v : slag) n += v;
        return n;
    }

    /** Cells that hold metal. */
    public int footprint() {
        int n = 0;
        for (int v : h) if (v > 0) n++;
        return n;
    }

    public int tallest() {
        int n = 0;
        for (int v : h) n = Math.max(n, v);
        return n;
    }

    public Grid copy() {
        Grid g = new Grid();
        System.arraycopy(h, 0, g.h, 0, CELLS);
        System.arraycopy(slag, 0, g.slag, 0, CELLS);
        System.arraycopy(eye, 0, g.eye, 0, CELLS);
        return g;
    }

    /** Height then slag then eye, each layer packed low bits first. */
    public byte[] pack() {
        byte[] out = new byte[PACKED];
        int bit = 0;
        for (int i = 0; i < CELLS; i++, bit += 3) put(out, bit, 3, h[i]);
        for (int i = 0; i < CELLS; i++, bit += 2) put(out, bit, 2, slag[i]);
        for (int i = 0; i < CELLS; i++, bit += 1) put(out, bit, 1, eye[i] ? 1 : 0);
        return out;
    }

    /** The reverse of {@link #pack}; a short or missing array reads as empty cells. */
    public static Grid unpack(byte[] in) {
        Grid g = new Grid();
        int bit = 0;
        for (int i = 0; i < CELLS; i++, bit += 3) g.h[i] = get(in, bit, 3);
        for (int i = 0; i < CELLS; i++, bit += 2) g.slag[i] = get(in, bit, 2);
        for (int i = 0; i < CELLS; i++, bit += 1) g.eye[i] = get(in, bit, 1) != 0;
        return g;
    }

    private static void put(byte[] out, int bit, int width, int value) {
        for (int k = 0; k < width; k++, bit++)
            if ((value >> k & 1) != 0) out[bit >> 3] |= (byte) (1 << (bit & 7));
    }

    private static int get(byte[] in, int bit, int width) {
        int v = 0;
        for (int k = 0; k < width; k++, bit++)
            if ((bit >> 3) < in.length && (in[bit >> 3] >> (bit & 7) & 1) != 0) v |= 1 << k;
        return v;
    }

    /** From rows of digits, as the reference writes them: '.' or '0' empty, 'o' an eye. Slag rows may be null. */
    public static Grid fromRows(String[] hRows, String[] slagRows) {
        Grid g = new Grid();
        for (int y = 0; y < H; y++)
            for (int x = 0; x < W; x++) {
                char c = hRows[y].charAt(x);
                int i = y * W + x;
                g.eye[i] = c == 'o';
                g.h[i] = c >= '0' && c <= '9' ? c - '0' : 0;
                char s = slagRows == null ? '.' : slagRows[y].charAt(x);
                g.slag[i] = s >= '0' && s <= '9' ? s - '0' : 0;
            }
        return g;
    }

    /** Height rows as the reference writes them: a digit per cell, 'o' for an eye. */
    public String[] rows() {
        String[] out = new String[H];
        for (int y = 0; y < H; y++) {
            StringBuilder b = new StringBuilder(W);
            for (int x = 0; x < W; x++) b.append(eye[y * W + x] ? 'o' : (char) ('0' + h[y * W + x]));
            out[y] = b.toString();
        }
        return out;
    }

    public String[] slagRows() {
        String[] out = new String[H];
        for (int y = 0; y < H; y++) {
            StringBuilder b = new StringBuilder(W);
            for (int x = 0; x < W; x++) b.append((char) ('0' + slag[y * W + x]));
            out[y] = b.toString();
        }
        return out;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Grid g && Arrays.equals(h, g.h) && Arrays.equals(slag, g.slag) && Arrays.equals(eye, g.eye);
    }

    @Override
    public int hashCode() {
        return 31 * (31 * Arrays.hashCode(h) + Arrays.hashCode(slag)) + Arrays.hashCode(eye);
    }
}
