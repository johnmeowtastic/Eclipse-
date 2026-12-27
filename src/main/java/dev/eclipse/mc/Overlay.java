package dev.eclipse.mc;

import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class Overlay {
    private Overlay() {}

    static void draw(Minecraft mc, Summoner summoner) {
        if (mc.level == null || mc.player == null || !summoner.playing() || !BossLearnerClient.highlighting()) return;
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        for (int id : summoner.marked()) {
            Entity e = mc.level.getEntity(id);
            if (e == null) continue;
            boolean locked = id == summoner.target();
            box(e.getBoundingBox().move(e.getPosition(partial).subtract(e.position())).inflate(0.15), locked ? 0xFF40FF60 : 0xFFFFC040, locked ? 0x5030FF50 : 0x20FFB030);
        }
        Vec3 last = mc.player.position().add(0, 0.2, 0);
        for (int[] n : summoner.path()) {
            Vec3 next = new Vec3(n[0] + 0.5, n[1] + 0.2, n[2] + 0.5);
            Gizmos.line(last, next, 0xFFFF5555, 3f).setAlwaysOnTop();
            box(new AABB(next, next).inflate(0.15), 0xFFFF5555, 0x40FF3030);
            last = next;
        }
    }

    private static void box(AABB area, int edge, int fill) {
        Gizmos.cuboid(area, GizmoStyle.strokeAndFill(edge, 2f, fill)).setAlwaysOnTop();
    }
}
