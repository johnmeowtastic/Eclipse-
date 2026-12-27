package dev.eclipse.core.eval;

import dev.eclipse.core.analysis.EncounterReport;
import dev.eclipse.core.analysis.Util;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class StrategyEvaluator {
    private StrategyEvaluator() {}

    public record Scored(EncounterReport report, double score, String signature) {}

    public record Group(String signature, int encounters, int wins, double meanScore, double meanDamage, double consistency) {
        public double winRate() { return encounters == 0 ? 0 : wins / (double) encounters; }
    }

    public record Evaluation(List<Scored> ranked, List<Group> groups, List<String> insights) {
        public String toText() {
            StringBuilder sb = new StringBuilder();
            Locale l = Locale.ROOT;
            sb.append("Ranking (best first):\n");
            int i = 1;
            for (Scored s : ranked) {
                sb.append(String.format(l, "  %d. %-28s %-7s score %6.1f  dmg %5.1f  %s%n", i++, s.report().recordingId, s.report().outcome,
                        s.score(), s.report().damageTaken, s.signature()));
            }
            sb.append("Styles:\n");
            for (Group g : groups) {
                sb.append(String.format(l, "  %-40s n=%d  wins=%d  mean score %.1f  mean dmg %.1f  consistency %.2f%n",
                        g.signature(), g.encounters(), g.wins(), g.meanScore(), g.meanDamage(), g.consistency()));
            }
            if (!insights.isEmpty()) {
                sb.append("Insights:\n");
                for (String s : insights) sb.append("  - ").append(s).append('\n');
            }
            return sb.toString();
        }
    }

    public static double score(EncounterReport r) {
        double base = switch (r.outcome) {
            case "WIN" -> 100;
            case "LOSS" -> 0;
            default -> 20;
        };
        return base + 50 * r.bossHpLost - 2.5 * r.damageTaken - 0.1 * r.durationSec();
    }

    public static String signature(EncounterReport r) {
        String range = Double.isNaN(r.medianFocusDistance) ? "range?" : r.medianFocusDistance < 3.5 ? "close" : r.medianFocusDistance < 6 ? "mid" : "far";
        double lr = r.strafeLeftPresses + r.strafeRightPresses;
        String strafe = lr < 4 ? "no-strafe" : r.strafeLeftPresses / lr > 0.65 ? "left-strafe" : r.strafeLeftPresses / lr < 0.35 ? "right-strafe" : "mixed-strafe";
        return range + " / " + strafe + " / " + r.mainWeapon();
    }

    public static Evaluation evaluate(List<EncounterReport> chronological) {
        List<Scored> scored = new ArrayList<>();
        for (EncounterReport r : chronological) scored.add(new Scored(r, score(r), signature(r)));
        List<Scored> ranked = new ArrayList<>(scored);
        ranked.sort(Comparator.comparingDouble(Scored::score).reversed());

        Map<String, List<Scored>> bySig = new LinkedHashMap<>();
        for (Scored s : scored) bySig.computeIfAbsent(s.signature(), k -> new ArrayList<>()).add(s);
        List<Group> groups = new ArrayList<>();
        for (Map.Entry<String, List<Scored>> e : bySig.entrySet()) {
            List<Double> sc = new ArrayList<>(), dm = new ArrayList<>();
            int wins = 0;
            for (Scored s : e.getValue()) {
                sc.add(s.score());
                dm.add(s.report().damageTaken);
                if (s.report().outcome.equals("WIN")) wins++;
            }
            double mean = Util.mean(sc);
            double consistency = Math.max(0, Math.min(1, 1 - Util.std(sc) / (Math.abs(mean) + 25)));
            groups.add(new Group(e.getKey(), e.getValue().size(), wins, mean, Util.mean(dm), consistency));
        }
        groups.sort(Comparator.comparingDouble(Group::meanScore).reversed());

        return new Evaluation(ranked, groups, insights(scored, groups));
    }

    private static List<String> insights(List<Scored> scored, List<Group> groups) {
        List<String> out = new ArrayList<>();
        Locale l = Locale.ROOT;
        List<EncounterReport> wins = new ArrayList<>(), losses = new ArrayList<>();
        for (Scored s : scored) {
            if (s.report().outcome.equals("WIN")) wins.add(s.report());
            else if (s.report().outcome.equals("LOSS")) losses.add(s.report());
        }
        if (!wins.isEmpty() && !losses.isEmpty()) {
            out.add(String.format(l, "Wins averaged %.1f blocks from the target and %.1f damage taken; losses averaged %.1f blocks and %.1f damage.",
                    avg(wins, r -> r.medianFocusDistance), avg(wins, r -> r.damageTaken),
                    avg(losses, r -> r.medianFocusDistance), avg(losses, r -> r.damageTaken)));
            double wp = avg(wins, r -> r.prematureSwingFraction), lp = avg(losses, r -> r.prematureSwingFraction);
            if (!Double.isNaN(wp) && !Double.isNaN(lp) && Math.abs(wp - lp) > 0.1) {
                out.add(String.format(l, "Premature swings: %.0f%% in wins vs %.0f%% in losses.", wp * 100, lp * 100));
            }
        }
        Group best = null;
        for (Group g : groups) if (g.encounters() >= 2 && (best == null || g.winRate() > best.winRate() || (g.winRate() == best.winRate() && g.meanScore() > best.meanScore()))) best = g;
        if (best != null) {
            out.add(String.format(l, "Most reliable style so far: %s (%d/%d wins, consistency %.2f).", best.signature(), best.wins(), best.encounters(), best.consistency()));
        }
        int n = scored.size();
        if (n >= 4) {
            List<Double> a = new ArrayList<>(), b = new ArrayList<>();
            for (int i = 0; i < n; i++) (i < n / 2 ? a : b).add(scored.get(i).score());
            double d = Util.mean(b) - Util.mean(a);
            out.add(String.format(l, "Trend: later attempts score %+.1f vs earlier ones (%s).", d, d > 5 ? "improving" : d < -5 ? "slipping" : "flat"));
        }
        if (out.isEmpty()) out.add("Record more encounters (ideally a mix of wins and losses) to unlock comparisons.");
        return out;
    }

    private interface Pick { double of(EncounterReport r); }

    private static double avg(List<EncounterReport> rs, Pick p) {
        List<Double> v = new ArrayList<>();
        for (EncounterReport r : rs) {
            double x = p.of(r);
            if (!Double.isNaN(x)) v.add(x);
        }
        return Util.mean(v);
    }

    public static String compare(EncounterReport a, EncounterReport b) {
        Locale l = Locale.ROOT;
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(l, "%-26s %-14s %-14s%n", "", trunc(a.recordingId), trunc(b.recordingId)));
        row(sb, "outcome", a.outcome, b.outcome);
        row(sb, "duration (s)", f1(a.durationSec()), f1(b.durationSec()));
        row(sb, "damage taken", f1(a.damageTaken), f1(b.damageTaken));
        row(sb, "boss HP removed (%)", f1(a.bossHpLost * 100), f1(b.bossHpLost * 100));
        row(sb, "median distance", f1(a.medianFocusDistance), f1(b.medianFocusDistance));
        row(sb, "attacks / s", f1(a.attacksPerSecond()), f1(b.attacksPerSecond()));
        row(sb, "premature swings (%)", f1(a.prematureSwingFraction * 100), f1(b.prematureSwingFraction * 100));
        row(sb, "threats hit / total", a.threatsHit + "/" + a.threats, b.threatsHit + "/" + b.threats);
        row(sb, "score", f1(score(a)), f1(score(b)));
        return sb.toString();
    }

    private static String trunc(String s) { return s.length() <= 14 ? s : s.substring(0, 13) + "~"; }

    private static String f1(double v) { return Double.isNaN(v) ? "-" : String.format(Locale.ROOT, "%.1f", v); }

    private static void row(StringBuilder sb, String name, String x, String y) {
        sb.append(String.format(Locale.ROOT, "%-26s %-14s %-14s%n", name, x, y));
    }
}
