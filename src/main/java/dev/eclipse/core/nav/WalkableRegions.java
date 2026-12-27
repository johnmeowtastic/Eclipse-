package dev.eclipse.core.nav;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class WalkableRegions {
    private WalkableRegions() {}

    public record Region(int id, int cells, int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
                         double cx, double cy, double cz) {}

    public record Summary(List<Region> regions, int walkableCells, int hazardCells, int solidCells) {
        public Region largest() {
            Region best = null;
            for (Region r : regions) if (best == null || r.cells() > best.cells()) best = r;
            return best;
        }
    }

    public static Summary build(NavGrid g) {
        List<long[]> standable = new ArrayList<>();
        int[] counts = new int[3];
        g.forEachCell((x, y, z, cls) -> {
            if (cls == NavGrid.HAZARD) counts[0]++;
            else if (cls == NavGrid.SOLID) counts[1]++;
            if (cls == NavGrid.AIR && g.standable(x, y, z)) standable.add(new long[]{NavGrid.pack(x, y, z)});
        });

        Set<Long> seen = new HashSet<>();
        List<Region> regions = new ArrayList<>();
        int id = 0;
        for (long[] seed : standable) {
            if (!seen.add(seed[0])) continue;
            int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            double[] sum = new double[3];
            int[] n = {0};
            ArrayDeque<int[]> queue = new ArrayDeque<>();
            queue.add(new int[]{NavGrid.unpackX(seed[0]), NavGrid.unpackY(seed[0]), NavGrid.unpackZ(seed[0])});
            while (!queue.isEmpty()) {
                int[] c = queue.poll();
                n[0]++;
                box[0] = Math.min(box[0], c[0]); box[1] = Math.min(box[1], c[1]); box[2] = Math.min(box[2], c[2]);
                box[3] = Math.max(box[3], c[0]); box[4] = Math.max(box[4], c[1]); box[5] = Math.max(box[5], c[2]);
                sum[0] += c[0]; sum[1] += c[1]; sum[2] += c[2];
                Moves.forEach(g, c[0], c[1], c[2], (nx, ny, nz, cost) -> {
                    if (seen.add(NavGrid.pack(nx, ny, nz))) queue.add(new int[]{nx, ny, nz});
                });
            }
            regions.add(new Region(id++, n[0], box[0], box[1], box[2], box[3], box[4], box[5],
                    sum[0] / n[0], sum[1] / n[0], sum[2] / n[0]));
        }
        regions.sort((a, b) -> Integer.compare(b.cells(), a.cells()));
        return new Summary(regions, standable.size(), counts[0], counts[1]);
    }
}
