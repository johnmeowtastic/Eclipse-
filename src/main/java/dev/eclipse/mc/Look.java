package dev.eclipse.mc;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

final class Look {
    private Look() {}

    private static Vec3 target, aim;
    private static float yawSpeed, pitchSpeed;
    private static long requested, lastFrame;

    static void at(LocalPlayer p, Vec3 t) {
        target = t;
        requested = System.nanoTime();
    }

    static float error(LocalPlayer p) {
        return target == null ? 0 : Math.abs(wrap(yawTo(p, target) - p.getYRot()));
    }

    private static float yawTo(LocalPlayer p, Vec3 to) {
        return (float) Math.toDegrees(Math.atan2(-(to.x - p.getX()), to.z - p.getZ()));
    }

    static boolean active() {
        return (target != null && System.nanoTime() - requested <= 200_000_000L)
                || Math.abs(yawSpeed) > 1f || Math.abs(pitchSpeed) > 1f;
    }

    static void frame(LocalPlayer p) {
        long now = System.nanoTime();
        float dt = Math.min(0.05f, (now - lastFrame) / 1.0e9f);
        lastFrame = now;
        if (p == null || target == null || now - requested > 200_000_000L) {
            yawSpeed = pitchSpeed = 0;
            aim = null;
            return;
        }
        aim = aim == null ? target : aim.lerp(target, 1 - Math.exp(-16 * dt));
        double flat = Math.hypot(aim.x - p.getX(), aim.z - p.getZ());
        float pitch = (float) -Math.toDegrees(Math.atan2(aim.y - p.getEyeY(), flat));
        float turn = wrap(yawTo(p, aim) - p.getYRot());
        if (Math.abs(turn) < 1.5f) turn = 0;
        yawSpeed += (turn * 140f - yawSpeed * 21f) * dt;
        pitchSpeed += ((pitch - p.getXRot()) * 110f - pitchSpeed * 20f) * dt;
        yawSpeed = clamp(yawSpeed, 600f);
        pitchSpeed = clamp(pitchSpeed, 320f);
        p.turn(yawSpeed * dt / 0.15, pitchSpeed * dt / 0.15);
    }

    static void fallback(LocalPlayer p) {
        if (System.nanoTime() - lastFrame > 100_000_000L) frame(p);
    }

    private static float wrap(float a) { return ((a % 360) + 540) % 360 - 180; }

    private static float clamp(float v, float m) { return Math.max(-m, Math.min(m, v)); }
}
