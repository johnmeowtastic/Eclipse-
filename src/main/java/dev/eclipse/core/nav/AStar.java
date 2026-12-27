package dev.eclipse.core.nav;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.PriorityQueue;

public final class AStar {
    private AStar() {}

    public interface CostModifier {
        CostModifier NONE = (x, y, z) -> 0.0;

        double extra(int x, int y, int z);
    }

    public record Result(List<int[]> path, double cost, int expanded, boolean reached) {}

    private record Rec(long key, int x, int y, int z, double g, double f, Rec parent) {}

    private static double heuristic(int x, int y, int z, int[] goal) {
        double dx = Math.abs(x - goal[0]), dz = Math.abs(z - goal[2]), dy = Math.abs(y - goal[1]);
        double octile = (dx + dz) + (Math.sqrt(2) - 2) * Math.min(dx, dz);
        return octile + 0.25 * dy;
    }

    public static Result find(NavGrid g, int[] start, int[] goal, CostModifier mod, int maxExpand) {
        int[] s = g.snapToStandable(start[0], start[1], start[2], 2);
        int[] e = g.snapToStandable(goal[0], goal[1], goal[2], 3);
        if (s == null) return new Result(List.of(), 0, 0, false);
        if (e == null) e = goal.clone();
        int[] target = e;
        CostModifier modifier = mod == null ? CostModifier.NONE : mod;

        PriorityQueue<Rec> open = new PriorityQueue<>(Comparator.comparingDouble(Rec::f));
        HashMap<Long, Double> best = new HashMap<>();
        long sk = NavGrid.pack(s[0], s[1], s[2]);
        Rec first = new Rec(sk, s[0], s[1], s[2], 0, heuristic(s[0], s[1], s[2], target), null);
        open.add(first);
        best.put(sk, 0.0);

        Rec closest = first;
        double closestH = heuristic(s[0], s[1], s[2], target);
        int expanded = 0;
        Rec frontier = null;
        double frontierScore = Double.MAX_VALUE;

        while (!open.isEmpty() && expanded < maxExpand) {
            Rec cur = open.poll();
            Double known = best.get(cur.key);
            if (known != null && cur.g > known) continue;
            expanded++;
            if (cur.x == target[0] && cur.y == target[1] && cur.z == target[2]) return build(cur, true, expanded);
            double h = heuristic(cur.x, cur.y, cur.z, target);
            if (h < closestH) { closestH = h; closest = cur; }
            if (cur.parent != null && unexplored(g, cur.x, cur.y, cur.z) && h + 0.3 * cur.g < frontierScore) {
                frontierScore = h + 0.3 * cur.g;
                frontier = cur;
            }

            Moves.forEach(g, cur.x, cur.y, cur.z, (nx, ny, nz, base) -> {
                double ng = cur.g + base + g.hazardPenalty(nx, ny, nz) + g.wallPenalty(nx, ny, nz) + modifier.extra(nx, ny, nz);
                long k = NavGrid.pack(nx, ny, nz);
                Double old = best.get(k);
                if (old == null || ng < old) {
                    best.put(k, ng);
                    open.add(new Rec(k, nx, ny, nz, ng, ng + heuristic(nx, ny, nz, target), cur));
                }
            });
        }
        return build(frontier != null ? frontier : closest, false, expanded);
    }

    private static boolean unexplored(NavGrid g, int x, int y, int z) {
        return g.get(x + 1, y, z) == NavGrid.UNKNOWN || g.get(x - 1, y, z) == NavGrid.UNKNOWN
                || g.get(x, y, z + 1) == NavGrid.UNKNOWN || g.get(x, y, z - 1) == NavGrid.UNKNOWN;
    }

    private static Result build(Rec end, boolean reached, int expanded) {
        List<int[]> path = new ArrayList<>();
        for (Rec r = end; r != null; r = r.parent) path.add(new int[]{r.x, r.y, r.z});
        Collections.reverse(path);
        return new Result(path, end.g, expanded, reached);
    }
}
