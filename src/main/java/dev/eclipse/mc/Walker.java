package dev.eclipse.mc;

import dev.eclipse.core.nav.AStar;
import dev.eclipse.core.nav.NavGrid;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

final class Walker {
    private List<int[]> path = List.of();
    private CompletableFuture<AStar.Result> pending;
    private boolean unreachable;
    private int[] asked, from;
    private Vec3 heading;
    private NavGrid snapshot;
    private final Map<Long, Integer> blocked = new HashMap<>();
    private int tick, snapshotTick, pathTick, index, stuckTicks;
    private double goalX, goalY, goalZ, lastX, lastZ;

    void reset() {
        path = List.of();
        pending = null;
        heading = null;
        unreachable = false;
        snapshot = null;
        blocked.clear();
        index = stuckTicks = 0;
    }

    List<int[]> remaining() {
        return path.subList(Math.min(index, path.size()), path.size());
    }

    void walk(Minecraft mc, LocalPlayer p, WorldScanner scanner, double x, double y, double z) {
        tick++;
        if (pending != null && pending.isDone()) {
            AStar.Result found = pending.join();
            path = found.path();
            if (!found.reached() && !path.isEmpty() && asked != null
                    && Math.hypot(asked[0] + 0.5 - x, asked[2] + 0.5 - z) < 3
                    && Math.hypot(asked[0] - from[0], asked[2] - from[2]) < 18) {
                int[] end = path.get(path.size() - 1);
                unreachable = Math.hypot(end[0] - asked[0], end[2] - asked[2]) > 2.5 || Math.abs(end[1] - asked[1]) > 2.5;
            }
            pending = null;
            index = 0;
            double near = Double.MAX_VALUE;
            for (int i = 0; i < path.size(); i++) {
                double d = flat(p, path.get(i)) + Math.abs(path.get(i)[1] - p.getY());
                if (d < near) {
                    near = d;
                    index = i;
                }
            }
        }
        advance(p);
        boolean moved = Math.abs(x - goalX) + Math.abs(y - goalY) + Math.abs(z - goalZ) > 3;
        boolean spent = path.size() < 2 || index >= path.size() - 1;
        boolean strayed = !spent && flat(p, path.get(index)) > 2.0;
        if (pending == null && (spent || strayed || (moved && tick - pathTick > 15) || tick - pathTick > 200)) {
            request(p, scanner, x, y, z);
        }
        if (spent) {
            int[] direct = {(int) Math.floor(x), p.getBlockY(), (int) Math.floor(z)};
            if (flat(p, direct) > 0.8 && flat(p, direct) < 6 && Math.abs(y - p.getY()) < 1.5
                    && clear(scanner.grid(), p, direct)) {
                Look.at(p, new Vec3(x, p.getEyeY(), z));
                mc.options.keyUp.setDown(Look.error(p) < 50);
                mc.options.keyJump.setDown(false);
                mc.options.keySprint.setDown(false);
            } else {
                release(mc);
            }
            return;
        }
        NavGrid grid = scanner.grid();
        int[] next = path.get(index + 1);
        int[] aim = next;
        for (int i = index + 2; i <= Math.min(index + 8, path.size() - 1); i++) {
            if (!clear(grid, p, path.get(i))) break;
            aim = path.get(i);
        }
        Vec3 step = new Vec3(aim[0] + 0.5, p.getEyeY(), aim[2] + 0.5);
        int[] far = path.get(Math.min(index + 7, path.size() - 1));
        Vec3 ahead = new Vec3(far[0] + 0.5, p.getEyeY(), far[2] + 0.5);
        if (heading == null || Math.hypot(heading.x - p.getX(), heading.z - p.getZ()) < 3
                || Math.abs(turn(angle(p, ahead) - angle(p, heading))) > 25) heading = ahead;
        float drift = turn(angle(p, step) - p.getYRot());
        if (p.horizontalCollision || Math.abs(drift) > 100) heading = step;
        Look.at(p, new Vec3(heading.x, p.getEyeY(), heading.z));
        boolean facing = Math.abs(drift) <= 112;
        boolean forward = facing && Math.abs(drift) < 67.5f;
        mc.options.keyUp.setDown(forward);
        mc.options.keyRight.setDown(facing && drift > 22.5f);
        mc.options.keyLeft.setDown(facing && drift < -22.5f);
        p.setSprinting(forward && Math.abs(drift) < 22.5f && path.size() - index > 2);
        int[] after = path.get(Math.min(index + 2, path.size() - 1));
        boolean rise = Math.max(next[1], after[1]) > p.getY() + 0.6;
        mc.options.keyJump.setDown(facing && p.onGround() && rise && p.horizontalCollision && stuckTicks > 12);
        if (!facing || Math.hypot(p.getX() - lastX, p.getZ() - lastZ) > 0.08) stuckTicks = 0;
        else stuckTicks++;
        lastX = p.getX();
        lastZ = p.getZ();
        if (stuckTicks > 15) {
            blocked.put(NavGrid.pack(next[0], next[1], next[2]), tick + 6000);
            path = List.of();
            stuckTicks = 0;
        }
    }

    boolean takeUnreachable() {
        boolean result = unreachable;
        unreachable = false;
        return result;
    }

    private static float angle(LocalPlayer p, Vec3 to) {
        return (float) Math.toDegrees(Math.atan2(-(to.x - p.getX()), to.z - p.getZ()));
    }

    private static float turn(float a) {
        return ((a % 360) + 540) % 360 - 180;
    }

    private void advance(LocalPlayer p) {
        for (int i = Math.min(index + 8, path.size() - 1); i > index; i--) {
            int[] n = path.get(i);
            if (flat(p, n) < 0.6 && Math.abs(n[1] - p.getY()) < 1.2) {
                index = i;
                return;
            }
        }
    }

    private void request(LocalPlayer p, WorldScanner scanner, double x, double y, double z) {
        if (snapshot == null || tick - snapshotTick > (snapshot.size() > 200_000 ? 400 : 60)) {
            snapshot = scanner.grid().copy();
            snapshotTick = tick;
        }
        pathTick = tick;
        asked = new int[]{(int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)};
        from = new int[]{p.getBlockX(), p.getBlockY(), p.getBlockZ()};
        goalX = x;
        goalY = y;
        goalZ = z;
        blocked.values().removeIf(until -> until < tick);
        Map<Long, Integer> avoid = Map.copyOf(blocked);
        NavGrid snap = snapshot;
        int[] start = {p.getBlockX(), p.getBlockY(), p.getBlockZ()};
        int[] goal = {(int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)};
        pending = CompletableFuture.supplyAsync(() -> AStar.find(snap, start, goal,
                (a, b, c) -> {
                    long cell = NavGrid.pack(a, b, c);
                    double cost = avoid.containsKey(cell) ? 40 : 0;
                    return AreaMemory.TRAIL.isEmpty() || AreaMemory.TRAIL.contains(cell) ? cost : cost + 0.5;
                }, 30_000));
    }

    private static double flat(LocalPlayer p, int[] n) {
        return Math.hypot(n[0] + 0.5 - p.getX(), n[2] + 0.5 - p.getZ());
    }

    static boolean clear(NavGrid grid, LocalPlayer p, int[] to) {
        int y = p.getBlockY();
        double dx = to[0] + 0.5 - p.getX(), dz = to[2] + 0.5 - p.getZ();
        double len = Math.hypot(dx, dz);
        if (len < 1.0e-3) return to[1] == y;
        double sx = -dz / len * 0.4, sz = dx / len * 0.4;
        int steps = (int) Math.ceil(len * 4);
        for (int i = 1; i <= steps; i++) {
            double cx = p.getX() + dx * i / steps, cz = p.getZ() + dz * i / steps;
            int level = level(grid, (int) Math.floor(cx), y, (int) Math.floor(cz));
            if (level == Integer.MIN_VALUE) return false;
            y = level;
            for (int side = -1; side <= 1; side += 2) {
                if (level(grid, (int) Math.floor(cx + sx * side), y, (int) Math.floor(cz + sz * side)) == Integer.MIN_VALUE) {
                    return false;
                }
            }
        }
        return to[1] == y;
    }

    private static int level(NavGrid grid, int x, int y, int z) {
        if (grid.standable(x, y, z)) return y;
        return grid.standable(x, y - 1, z) ? y - 1 : Integer.MIN_VALUE;
    }

    void release(Minecraft mc) {
        mc.options.keyUp.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
        mc.options.keyJump.setDown(false);
        mc.options.keySprint.setDown(false);
    }
}
