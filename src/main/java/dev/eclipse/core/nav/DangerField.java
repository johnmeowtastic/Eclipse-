package dev.eclipse.core.nav;

import java.util.HashMap;
import java.util.Map;

public final class DangerField implements AStar.CostModifier {
    private static final int BUCKET = 2;
    private static final double CAP = 12.0;

    private final Map<Long, Double> heat = new HashMap<>();
    private final double scale;

    public DangerField(double scale) { this.scale = scale; }

    private static long key(int bx, int bz) { return ((long) bx << 32) ^ (bz & 0xFFFFFFFFL); }

    public void add(double x, double z, double amount) {
        long k = key(Math.floorDiv((int) Math.floor(x), BUCKET), Math.floorDiv((int) Math.floor(z), BUCKET));
        heat.merge(k, amount, Double::sum);
    }

    public void addDisc(double x, double z, double radius, double amount) {
        int r = (int) Math.ceil(radius);
        for (int dx = -r; dx <= r; dx += BUCKET)
            for (int dz = -r; dz <= r; dz += BUCKET) {
                double d = Math.hypot(dx, dz);
                if (d <= radius) add(x + dx, z + dz, amount * (1.0 - d / (radius + 1)));
            }
    }

    public double heatAt(int x, int z) {
        Double h = heat.get(key(Math.floorDiv(x, BUCKET), Math.floorDiv(z, BUCKET)));
        return h == null ? 0 : h;
    }

    public double max() {
        double m = 0;
        for (double v : heat.values()) m = Math.max(m, v);
        return m;
    }

    @Override
    public double extra(int x, int y, int z) { return Math.min(CAP, scale * heatAt(x, z)); }
}
