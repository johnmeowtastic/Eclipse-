package dev.eclipse.core.nav;

import java.util.Arrays;

public final class NavGrid {
    public static final byte UNKNOWN = -1;

    public static final byte AIR = 0;

    public static final byte SOLID = 1;

    public static final byte WATER = 2;

    public static final byte HAZARD = 3;

    public static final byte TALL = 4;

    public interface CellVisitor { void visit(int x, int y, int z, byte cls); }

    private final Table table;

    public NavGrid() { table = new Table(1 << 14); }

    private NavGrid(Table t) { table = t; }

    public NavGrid copy() { return new NavGrid(table.copy()); }

    public int size() { return table.size; }

    public static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (long) ((y + 2048) & 0xFFF);
    }

    public static int unpackX(long k) { return (int) (k >> 38); }

    public static int unpackZ(long k) { return (int) ((k << 26) >> 38); }

    public static int unpackY(long k) { return (int) (k & 0xFFF) - 2048; }

    public byte get(int x, int y, int z) { return table.get(pack(x, y, z)); }

    public byte set(int x, int y, int z, byte cls) { return table.put(pack(x, y, z), cls); }

    public boolean passable(int x, int y, int z) { return get(x, y, z) == AIR; }

    public boolean standable(int x, int y, int z) {
        return get(x, y, z) == AIR && get(x, y + 1, z) == AIR && get(x, y - 1, z) == SOLID;
    }

    public double hazardPenalty(int x, int y, int z) {
        int n = 0;
        for (int dy = -1; dy <= 0; dy++) {
            if (get(x + 1, y + dy, z) == HAZARD) n++;
            if (get(x - 1, y + dy, z) == HAZARD) n++;
            if (get(x, y + dy, z + 1) == HAZARD) n++;
            if (get(x, y + dy, z - 1) == HAZARD) n++;
        }
        return Math.min(6.0, 2.5 * n);
    }

    public double wallPenalty(int x, int y, int z) {
        double n = 0;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                byte feet = get(x + dx, y, z + dz), head = get(x + dx, y + 1, z + dz);
                if (head == SOLID || head == TALL || feet == TALL) n += dx != 0 && dz != 0 ? 0.5 : 1.0;
            }
        return Math.min(3.0, 0.6 * n);
    }

    public int[] snapToStandable(int x, int y, int z, int radius) {
        if (standable(x, y, z)) return new int[]{x, y, z};
        int[] best = null;
        double bestD = Double.MAX_VALUE;
        for (int dx = -radius; dx <= radius; dx++)
            for (int dy = -radius; dy <= radius; dy++)
                for (int dz = -radius; dz <= radius; dz++) {
                    int nx = x + dx, ny = y + dy, nz = z + dz;
                    if (!standable(nx, ny, nz)) continue;
                    double d = dx * dx + dy * dy * 2.0 + dz * dz;
                    if (d < bestD) { bestD = d; best = new int[]{nx, ny, nz}; }
                }
        return best;
    }

    public void forEachCell(CellVisitor v) {
        long[] keys = table.keys;
        byte[] vals = table.vals;
        for (int i = 0; i < keys.length; i++) {
            if (keys[i] != Table.EMPTY) v.visit(unpackX(keys[i]), unpackY(keys[i]), unpackZ(keys[i]), vals[i]);
        }
    }

    private static final class Table {
        static final long EMPTY = Long.MIN_VALUE;
        long[] keys;
        byte[] vals;
        int size, mask;

        Table(int cap) {
            keys = new long[cap];
            Arrays.fill(keys, EMPTY);
            vals = new byte[cap];
            mask = cap - 1;
        }

        Table copy() {
            Table t = new Table(1);
            t.keys = keys.clone();
            t.vals = vals.clone();
            t.size = size;
            t.mask = mask;
            return t;
        }

        static int hash(long k) {
            k ^= k >>> 33;
            k *= 0xff51afd7ed558ccdL;
            k ^= k >>> 33;
            return (int) k;
        }

        byte get(long k) {
            int i = hash(k) & mask;
            while (keys[i] != EMPTY) {
                if (keys[i] == k) return vals[i];
                i = (i + 1) & mask;
            }
            return UNKNOWN;
        }

        byte put(long k, byte v) {
            if (size * 2 >= keys.length) grow();
            int i = hash(k) & mask;
            while (keys[i] != EMPTY) {
                if (keys[i] == k) {
                    byte old = vals[i];
                    vals[i] = v;
                    return old;
                }
                i = (i + 1) & mask;
            }
            keys[i] = k;
            vals[i] = v;
            size++;
            return UNKNOWN;
        }

        void grow() {
            long[] ok = keys;
            byte[] ov = vals;
            int cap = ok.length * 2;
            keys = new long[cap];
            Arrays.fill(keys, EMPTY);
            vals = new byte[cap];
            mask = cap - 1;
            size = 0;
            for (int i = 0; i < ok.length; i++) if (ok[i] != EMPTY) put(ok[i], ov[i]);
        }
    }
}
