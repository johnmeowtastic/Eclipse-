package dev.eclipse.core.learn;

import dev.eclipse.core.analysis.EncounterAnalyzer;
import dev.eclipse.core.analysis.FocusTrack;
import dev.eclipse.core.analysis.InputTimeline;
import dev.eclipse.core.analysis.Util;
import dev.eclipse.core.model.Binds;
import dev.eclipse.core.model.Event;
import dev.eclipse.core.model.Recording;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class DemonstrationExtractor {
    private DemonstrationExtractor() {}

    public static final long STEP_MS = 250;
    private static final long DAMAGE_LOOKAHEAD_MS = 1000;

    public static List<PolicyModel.Sample> extract(Recording rec) { return extract(rec, EncounterAnalyzer.DEFAULT_PHASES); }

    public static List<PolicyModel.Sample> extract(Recording rec, double[] thr) {
        List<PolicyModel.Sample> out = new ArrayList<>();
        List<Event.Player> ps = rec.of(Event.Player.class);
        if (ps.size() < 2) return out;

        Binds binds = rec.binds();
        FocusTrack focus = FocusTrack.build(rec);
        InputTimeline in = new InputTimeline(rec);
        List<Event.Damage> dmg = rec.of(Event.Damage.class);
        List<Event.Attack> atk = rec.of(Event.Attack.class);
        List<Event.Hotbar> hb = rec.of(Event.Hotbar.class);
        List<Event.Entity> ents = rec.of(Event.Entity.class);

        double outcomeFactor = switch (rec.outcome()) {
            case WIN -> 1.0;
            case LOSS -> 0.35;
            case ABORTED -> 0.2;
            case UNKNOWN -> 0.5;
        };

        Map<Integer, Event.Entity> latest = new HashMap<>();
        int slot = 0, hbi = 0, ei = 0, ai = 0, di = 0;
        long lastAtk = Long.MIN_VALUE / 2;
        long end = ps.get(ps.size() - 1).t();

        for (long t = ps.get(0).t(); t <= end; t += STEP_MS) {
            final long now = t;
            Event.Player p = Util.playerAt(ps, now);
            in.advanceTo(now);
            while (hbi < hb.size() && hb.get(hbi).t() <= now) slot = hb.get(hbi++).slot();
            while (ei < ents.size() && ents.get(ei).t() <= now) { Event.Entity e = ents.get(ei++); latest.put(e.id(), e); }
            while (ai < atk.size() && atk.get(ai).t() <= now) lastAtk = atk.get(ai++).t();
            while (di < dmg.size() && dmg.get(di).t() <= now) di++;
            latest.values().removeIf(e -> now - e.t() > 1500);

            Event.Entity fe = focus.at(now);
            if (fe == null || p == null) continue;

            double nearest = 16;
            for (Event.Entity e : latest.values()) {
                if (e.disp() == Event.Entity.HOSTILE || e.boss()) nearest = Math.min(nearest, Util.dist3(p, e));
            }

            double dx = fe.x() - p.x(), dz = fe.z() - p.z();
            double hd = Math.hypot(dx, dz);
            double ux = hd > 1e-6 ? dx / hd : 0, uz = hd > 1e-6 ? dz / hd : 1;
            double yaw = Math.toRadians(p.yaw());
            double fx = -Math.sin(yaw), fz = Math.cos(yaw);
            double cosA = fx * ux + fz * uz, sinA = fx * uz - fz * ux;

            double hpFrac = focus.hpAt(now);
            int phase = EncounterAnalyzer.phaseOf(hpFrac, thr);
            double[] f = {
                    Math.min(Util.dist3(p, fe), 24) / 16.0,
                    cosA, sinA,
                    Math.min(1.0, p.health() / 20.0),
                    hpFrac,
                    phase / (double) Math.max(1, thr.length),
                    nearest / 16.0,
                    Math.min(2000, now - lastAtk) / 2000.0
            };

            boolean damageSoon = di < dmg.size() && dmg.get(di).t() <= now + DAMAGE_LOOKAHEAD_MS;
            double w = outcomeFactor * (damageSoon ? -1.0 : 1.0);
            out.add(new PolicyModel.Sample(rec.id, f, in.moveLabel(binds), in.isDown(binds.token(Binds.ATTACK)),
                    in.isDown(binds.token(Binds.JUMP)), slot, phase, w));
        }
        return out;
    }
}
