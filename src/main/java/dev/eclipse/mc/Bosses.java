package dev.eclipse.mc;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

public final class Bosses {
    static final Set<String> MARKED = new HashSet<>();

    static void load(Path file) {
        try {
            if (Files.exists(file)) MARKED.addAll(Files.readAllLines(file));
        } catch (IOException ex) {
            BossLearnerClient.LOG.warn("Could not read marked bosses", ex);
        }
    }

    static LivingEntity mark(Minecraft mc, Path file) {
        if (mc.player == null || mc.level == null) return null;
        Vec3 eye = mc.player.getEyePosition(), view = mc.player.getLookAngle();
        LivingEntity best = null;
        double bestCos = Math.cos(Math.toRadians(10));
        for (Entity e : mc.level.getEntities(mc.player, mc.player.getBoundingBox().inflate(32))) {
            if (!(e instanceof LivingEntity le)) continue;
            double cos = e.getBoundingBox().getCenter().subtract(eye).normalize().dot(view);
            if (cos > bestCos) { bestCos = cos; best = le; }
        }
        if (best == null) return null;
        add(Summoner.type(best), file);
        mc.player.sendOverlayMessage(Component.literal("[Eclipse] boss marked: " + best.getName().getString()));
        return best;
    }

    static void add(String key, Path file) {
        MARKED.add(key);
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, MARKED);
        } catch (IOException ex) {
            BossLearnerClient.LOG.warn("Could not save marked bosses", ex);
        }
    }
}
