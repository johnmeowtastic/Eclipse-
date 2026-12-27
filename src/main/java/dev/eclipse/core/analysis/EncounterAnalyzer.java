package dev.eclipse.core.analysis;

import dev.eclipse.core.model.Binds;
import dev.eclipse.core.model.Event;
import dev.eclipse.core.model.Recording;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class EncounterAnalyzer {
    private EncounterAnalyzer() {}

    public static final String[] BAND_LABELS = {"<2", "2-4", "4-6", "6-10", "10+"};
    private static final double[] EDGES = {2, 4, 6, 10};

    public static final double[] DEFAULT_PHASES = {0.66, 0.33};

    private static final double THREAT_RADIUS = 6.0;
    private static final long REACT_WINDOW_MS = 2000;
    private static final long MAX_DT_MS = 500;

    public static int band(double d) {
        for (int i = 0; i < EDGES.length; i++) if (d < EDGES[i]) return i;
        return EDGES.length;
    }

    public static int phaseOf(double hpFraction, double[] thresholds) {
        int p = 0;
        for (double t : thresholds) if (hpFraction <= t) p++;
        return p;
    }

    public static EncounterReport analyze(Recording rec) { return analyze(rec, DEFAULT_PHASES); }

    public static EncounterReport analyze(Recording rec, double[] thr) {
        EncounterReport r = new EncounterReport(rec.id, rec.outcome().name());
        r.durationMs = rec.durationMs();
        List<Event.Player> ps = rec.of(Event.Player.class);
        if (ps.size() < 2) {
            r.findings.add("Too few player samples to analyze.");
            return r;
        }
        Binds binds = rec.binds();
        FocusTrack focus = FocusTrack.build(rec);
        r.focusName = focus.type;

        EncounterReport.PhaseStats[] phases = new EncounterReport.PhaseStats[thr.length + 1];
        for (int i = 0; i < phases.length; i++) phases[i] = new EncounterReport.PhaseStats(i);

        List<Double> dists = new ArrayList<>();
        for (int i = 1; i < ps.size(); i++) {
            Event.Player a = ps.get(i - 1), b = ps.get(i);
            long dt = Math.min(MAX_DT_MS, b.t() - a.t());
            double dx = b.x() - a.x(), dy = b.y() - a.y(), dz = b.z() - a.z();
            r.pathLength += Math.sqrt(dx * dx + dy * dy + dz * dz);
            EncounterReport.PhaseStats p = phases[phaseOf(focus.hpAt(b.t()), thr)];
            p.startMs = Math.min(p.startMs, b.t());
            p.endMs = Math.max(p.endMs, b.t());
            p.activeMs += dt;
            Event.Entity fe = focus.at(b.t());
            if (fe != null) {
                double d = Util.dist3(b, fe);
                dists.add(d);
                r.timeInBandMs[band(d)] += dt;
                p.distSum += d * dt;
                p.distMs += dt;
            }
        }
        Event.Player first = ps.get(0), last = ps.get(ps.size() - 1);
        r.displacement = Math.sqrt(Math.pow(last.x() - first.x(), 2) + Math.pow(last.y() - first.y(), 2) + Math.pow(last.z() - first.z(), 2));
        r.medianFocusDistance = Util.median(dists);

        Map<Long, double[]> spots = new HashMap<>();
        for (Event.Damage d : rec.of(Event.Damage.class)) {
            r.damageTaken += d.amount();
            r.damageBySource.merge(d.sourceType().isEmpty() ? "unknown" : d.sourceType(), (double) d.amount(), Double::sum);
            Event.Player pl = Util.playerAt(ps, d.t());
            Event.Entity fe = focus.at(d.t());
            if (pl != null && fe != null) r.damageInBand[band(Util.dist3(pl, fe))] += d.amount();
            phases[phaseOf(focus.hpAt(d.t()), thr)].damageTaken += d.amount();
            int bx = Math.floorDiv((int) Math.floor(d.x()), EncounterReport.Hotspot.SIZE);
            int bz = Math.floorDiv((int) Math.floor(d.z()), EncounterReport.Hotspot.SIZE);
            double[] s = spots.computeIfAbsent(((long) bx << 32) ^ (bz & 0xFFFFFFFFL), k -> new double[]{0, 0, bx, bz});
            s[0] += d.amount();
            s[1]++;
        }
        List<double[]> ranked = new ArrayList<>(spots.values());
        ranked.sort(Comparator.comparingDouble((double[] a) -> a[0]).reversed());
        for (int i = 0; i < Math.min(5, ranked.size()); i++) {
            double[] s = ranked.get(i);
            r.hotspots.add(new EncounterReport.Hotspot((int) s[2], (int) s[3], s[0], (int) s[1]));
        }

        double prev = Double.NaN;
        for (Map.Entry<Long, Double> en : focus.hpTimeline().entrySet()) {
            double cur = en.getValue();
            if (!Double.isNaN(prev) && cur < prev) {
                phases[phaseOf(cur, thr)].bossHpLost += prev - cur;
                r.bossHpLost += prev - cur;
            }
            prev = cur;
        }
        r.bossHpLost = Math.min(1.0, r.bossHpLost);
        for (EncounterReport.PhaseStats p : phases) r.phases.add(p);

        List<Event.Attack> atk = rec.of(Event.Attack.class);
        r.attacks = atk.size();
        if (!atk.isEmpty()) {
            List<Double> gaps = new ArrayList<>();
            double chargeSum = 0;
            int premature = 0;
            for (int i = 0; i < atk.size(); i++) {
                chargeSum += atk.get(i).charge();
                if (atk.get(i).charge() < 0.8f) premature++;
                if (i > 0) {
                    long gap = atk.get(i).t() - atk.get(i - 1).t();
                    if (gap < 5000) gaps.add((double) gap);
                }
            }
            r.medianAttackIntervalMs = Util.median(gaps);
            r.meanCharge = chargeSum / atk.size();
            r.prematureSwingFraction = premature / (double) atk.size();
        }

        List<Event.Hotbar> hb = rec.of(Event.Hotbar.class);
        for (int i = 0; i < hb.size(); i++) {
            long end = i + 1 < hb.size() ? hb.get(i + 1).t() : rec.endMs();
            r.weaponTimeMs.merge(hb.get(i).item(), Math.max(0, end - hb.get(i).t()), Long::sum);
        }
        for (Event e : rec.events) {
            if (e instanceof Event.Key k && k.action() == 1) {
                String tok = Binds.keyToken(k.code());
                if (tok.equals(binds.token(Binds.LEFT))) r.strafeLeftPresses++;
                if (tok.equals(binds.token(Binds.RIGHT))) r.strafeRightPresses++;
            }
        }

        analyzeThreats(rec, r, ps, binds);
        addFindings(rec, r, phases);
        return r;
    }

    private static void analyzeThreats(Recording rec, EncounterReport r, List<Event.Player> ps, Binds binds) {
        Map<Integer, List<Event.Entity>> byId = new HashMap<>();
        for (Event.Entity e : rec.of(Event.Entity.class)) {
            if (e.disp() == Event.Entity.HOSTILE || e.boss()) byId.computeIfAbsent(e.id(), k -> new ArrayList<>()).add(e);
        }
        List<Long> onsets = new ArrayList<>();
        for (List<Event.Entity> list : byId.values()) {
            boolean inside = false;
            long lastInside = Long.MIN_VALUE / 2;
            for (Event.Entity e : list) {
                Event.Player p = Util.playerAt(ps, e.t());
                if (p == null) continue;
                boolean in = Util.dist3(p, e) < THREAT_RADIUS;
                if (in && !inside && e.t() - lastInside > 1500) onsets.add(e.t());
                if (in) lastInside = e.t();
                inside = in;
            }
        }
        Collections.sort(onsets);
        List<Event.Damage> damage = rec.of(Event.Damage.class);
        List<Double> latAvoided = new ArrayList<>(), latHit = new ArrayList<>();
        long lastKept = Long.MIN_VALUE / 2;
        for (long t0 : onsets) {
            if (t0 - lastKept < 800) continue;
            lastKept = t0;
            long latency = -1;
            for (Event e : rec.events) {
                if (e.t() <= t0) continue;
                if (e.t() > t0 + REACT_WINDOW_MS) break;
                int action = e instanceof Event.Key k ? k.action() : e instanceof Event.MouseButton m ? m.action() : -1;
                if (action >= 0 && binds.isReactive(Binds.tokenOf(e))) { latency = e.t() - t0; break; }
            }
            boolean hit = false;
            for (Event.Damage d : damage) if (d.t() >= t0 && d.t() <= t0 + REACT_WINDOW_MS) { hit = true; break; }
            r.threats++;
            if (hit) {
                r.threatsHit++;
                if (latency >= 0) latHit.add((double) latency);
            } else {
                r.threatsAvoided++;
                if (latency >= 0) latAvoided.add((double) latency);
            }
        }
        r.meanLatencyAvoidedMs = Util.mean(latAvoided);
        r.meanLatencyHitMs = Util.mean(latHit);
    }

    private static void addFindings(Recording rec, EncounterReport r, EncounterReport.PhaseStats[] phases) {
        Locale l = Locale.ROOT;
        double secs = Math.max(1, r.durationSec());
        if (r.damageTaken <= 0) {
            r.findings.add("No damage taken in this encounter.");
        } else {
            double overall = r.damageTaken / secs;
            int worst = -1;
            double worstRate = 0, totalT = 0;
            for (double v : r.timeInBandMs) totalT += v;
            for (int i = 0; i < r.timeInBandMs.length; i++) {
                double s = r.timeInBandMs[i] / 1000.0;
                if (totalT > 0 && r.timeInBandMs[i] / totalT >= 0.05 && s > 0) {
                    double rate = r.damageInBand[i] / s;
                    if (rate > worstRate) { worstRate = rate; worst = i; }
                }
            }
            if (worst >= 0 && worstRate > 1.5 * overall) {
                r.findings.add(String.format(l, "Damage is concentrated at %s blocks from the target: %.2f dmg/s there vs %.2f dmg/s overall.",
                        BAND_LABELS[worst], worstRate, overall));
            }
            if (!r.hotspots.isEmpty()) {
                EncounterReport.Hotspot h = r.hotspots.get(0);
                if (h.hits() >= 2 && h.damage() / r.damageTaken >= 0.35) {
                    r.findings.add(String.format(l, "%.0f%% of damage came from one 4x4 area %s - a route or standing spot to avoid.",
                            100 * h.damage() / r.damageTaken, h.label()));
                }
            }
            EncounterReport.PhaseStats worstPhase = null;
            for (EncounterReport.PhaseStats p : phases) if (worstPhase == null || p.damageTaken > worstPhase.damageTaken) worstPhase = p;
            if (worstPhase != null && phases.length > 1 && worstPhase.damageTaken / r.damageTaken >= 0.5) {
                r.findings.add(String.format(l, "Phase %d caused %.0f%% of the damage taken.", worstPhase.index + 1, 100 * worstPhase.damageTaken / r.damageTaken));
            }
        }
        if (r.attacks >= 8 && r.prematureSwingFraction > 0.25) {
            r.findings.add(String.format(l, "%.0f%% of swings landed below 80%% attack charge; waiting for the cooldown would raise damage per swing.",
                    100 * r.prematureSwingFraction));
        }
        if (!Double.isNaN(r.meanLatencyHitMs) && !Double.isNaN(r.meanLatencyAvoidedMs) && r.meanLatencyHitMs - r.meanLatencyAvoidedMs > 150) {
            r.findings.add(String.format(l, "Reactions were %.0f ms slower on threats that hit you than on ones you avoided.",
                    r.meanLatencyHitMs - r.meanLatencyAvoidedMs));
        }
        if (r.threats >= 3 && r.threatsHit > r.threatsAvoided) {
            r.findings.add(String.format(l, "%d of %d threat windows ended in damage.", r.threatsHit, r.threats));
        }
        if (r.outcome.equals("LOSS") && r.bossHpLost > 0) {
            r.findings.add(String.format(l, "Lost with the boss at roughly %.0f%% health.", 100 * (1 - r.bossHpLost)));
        }
        if (rec.events.isEmpty()) r.findings.add("Recording is empty.");
    }
}
