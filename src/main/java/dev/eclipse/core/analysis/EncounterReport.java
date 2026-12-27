package dev.eclipse.core.analysis;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

public final class EncounterReport {
    public static final class PhaseStats {
        public final int index;
        public long startMs = Long.MAX_VALUE, endMs = Long.MIN_VALUE;
        public double activeMs, damageTaken, bossHpLost, distSum, distMs;

        public PhaseStats(int index) { this.index = index; }

        public double meanDistance() { return distMs > 0 ? distSum / distMs : Double.NaN; }

        public double damagePerSecond() { return activeMs > 0 ? damageTaken / (activeMs / 1000.0) : 0; }
    }

    public record Hotspot(int bucketX, int bucketZ, double damage, int hits) {
        public static final int SIZE = 4;

        public String label() { return "(" + bucketX * SIZE + ".." + (bucketX * SIZE + SIZE) + ", " + bucketZ * SIZE + ".." + (bucketZ * SIZE + SIZE) + ")"; }
    }

    public final String recordingId;
    public final String outcome;
    public long durationMs;
    public String focusName = "none";
    public double damageTaken, bossHpLost;
    public double pathLength, displacement, medianFocusDistance = Double.NaN;
    public final Map<String, Double> damageBySource = new TreeMap<>();
    public final double[] timeInBandMs = new double[EncounterAnalyzer.BAND_LABELS.length];
    public final double[] damageInBand = new double[EncounterAnalyzer.BAND_LABELS.length];
    public final List<PhaseStats> phases = new ArrayList<>();
    public final List<Hotspot> hotspots = new ArrayList<>();
    public int attacks;
    public double medianAttackIntervalMs = Double.NaN, meanCharge = Double.NaN, prematureSwingFraction = Double.NaN;
    public int threats, threatsHit, threatsAvoided;
    public double meanLatencyAvoidedMs = Double.NaN, meanLatencyHitMs = Double.NaN;
    public final Map<String, Long> weaponTimeMs = new TreeMap<>();
    public double strafeLeftPresses, strafeRightPresses;
    public final List<String> findings = new ArrayList<>();

    public EncounterReport(String recordingId, String outcome) {
        this.recordingId = recordingId;
        this.outcome = outcome;
    }

    public double durationSec() { return durationMs / 1000.0; }

    public String mainWeapon() {
        String best = "none";
        long bestMs = -1;
        for (Map.Entry<String, Long> e : weaponTimeMs.entrySet()) if (e.getValue() > bestMs) { bestMs = e.getValue(); best = e.getKey(); }
        return best;
    }

    public double attacksPerSecond() { return durationMs > 0 ? attacks / durationSec() : 0; }

    public String toText() {
        StringBuilder sb = new StringBuilder();
        Locale l = Locale.ROOT;
        sb.append(String.format(l, "Encounter %s  [%s]  %.1fs  focus: %s%n", recordingId, outcome, durationSec(), focusName));
        sb.append(String.format(l, "Damage taken: %.1f   Boss HP removed: %.0f%%   Path: %.0f blocks (net %.0f)%n",
                damageTaken, bossHpLost * 100, pathLength, displacement));
        if (!Double.isNaN(medianFocusDistance)) sb.append(String.format(l, "Median distance to focus: %.1f blocks%n", medianFocusDistance));
        sb.append("Distance bands (blocks): time share / damage / dmg per s\n");
        double totalT = 0;
        for (double v : timeInBandMs) totalT += v;
        for (int i = 0; i < timeInBandMs.length; i++) {
            double sec = timeInBandMs[i] / 1000.0;
            sb.append(String.format(l, "  %-5s %5.1f%%  %6.1f  %5.2f%n", EncounterAnalyzer.BAND_LABELS[i],
                    totalT > 0 ? 100 * timeInBandMs[i] / totalT : 0, damageInBand[i], sec > 0 ? damageInBand[i] / sec : 0));
        }
        for (PhaseStats p : phases) {
            if (p.activeMs <= 0) continue;
            sb.append(String.format(l, "Phase %d: %.1fs  dmg taken %.1f (%.2f/s)  boss HP removed %.0f%%  mean dist %.1f%n",
                    p.index + 1, p.activeMs / 1000.0, p.damageTaken, p.damagePerSecond(), p.bossHpLost * 100, p.meanDistance()));
        }
        if (attacks > 0) {
            sb.append(String.format(l, "Attacks: %d (%.2f/s)  median interval %.0f ms  mean charge %.2f  premature swings %.0f%%%n",
                    attacks, attacksPerSecond(), medianAttackIntervalMs, meanCharge, prematureSwingFraction * 100));
        }
        if (threats > 0) {
            sb.append(String.format(l, "Threat windows: %d  hit %d  avoided %d  reaction avoided/hit: %.0f / %.0f ms%n",
                    threats, threatsHit, threatsAvoided, meanLatencyAvoidedMs, meanLatencyHitMs));
        }
        if (!damageBySource.isEmpty()) sb.append("Damage by source: ").append(damageBySource).append('\n');
        if (!hotspots.isEmpty()) {
            sb.append("Damage hotspots: ");
            for (Hotspot h : hotspots) sb.append(String.format(l, "%s %.1f; ", h.label(), h.damage()));
            sb.append('\n');
        }
        if (!weaponTimeMs.isEmpty()) sb.append("Held items (ms): ").append(weaponTimeMs).append('\n');
        if (!findings.isEmpty()) {
            sb.append("Findings:\n");
            for (String f : findings) sb.append("  - ").append(f).append('\n');
        }
        return sb.toString();
    }
}
