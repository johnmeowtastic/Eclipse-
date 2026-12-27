package dev.eclipse;

import dev.eclipse.core.analysis.EncounterAnalyzer;
import dev.eclipse.core.analysis.EncounterReport;
import dev.eclipse.core.eval.StrategyEvaluator;
import dev.eclipse.core.io.TraceReader;
import dev.eclipse.core.io.TraceWriter;
import dev.eclipse.core.learn.BehaviorProfile;
import dev.eclipse.core.learn.DemonstrationExtractor;
import dev.eclipse.core.learn.PolicyModel;
import dev.eclipse.core.model.Event;
import dev.eclipse.core.model.Recording;
import dev.eclipse.core.nav.AStar;
import dev.eclipse.core.nav.DangerField;
import dev.eclipse.core.nav.NavGrid;
import dev.eclipse.core.nav.WalkableRegions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class CoreSelfTest {
    private static int failures = 0;

    private static void check(boolean ok, String msg) {
        if (!ok) failures++;
        System.out.println((ok ? "ok:   " : "FAIL: ") + msg);
    }

    private static int code(String label) {
        return switch (label) { case "L" -> 65; case "R" -> 68; case "F" -> 87; default -> 83; };
    }

    static Recording synth(String id, boolean win, long seed) {
        Random rnd = new Random(seed);
        Map<String, String> meta = new LinkedHashMap<>();
        meta.put("bind.forward", "key:87");
        meta.put("bind.back", "key:83");
        meta.put("bind.left", "key:65");
        meta.put("bind.right", "key:68");
        meta.put("bind.jump", "key:32");
        meta.put("bind.attack", "mouse:0");
        List<Event> ev = new ArrayList<>();
        final int boss = 42;
        double px = (win ? 3.0 : 2.5) + rnd.nextDouble() * 0.4, pz = 0;
        double hp = 20, bossHp = 300;
        String cur = "N";
        long lastAtk = -10_000;
        String outcome = "ABORTED";
        ev.add(new Event.Hotbar(0, 0, "minecraft:diamond_sword"));

        for (long t = 0; t <= 80_000; t += 50) {
            double d = Math.hypot(px, pz);
            double frac = bossHp / 300.0;
            String want = !win ? "L" : (frac > 0.66 ? "L" : frac > 0.33 ? "R" : "L");
            if (!want.equals(cur)) {
                if (!cur.equals("N")) ev.add(new Event.Key(t, code(cur), 0));
                ev.add(new Event.Key(t, code(want), 1));
                cur = want;
            }
            double ux = px / d, uz = pz / d;
            double lx = -uz, lz = ux;
            double sign = cur.equals("L") ? 1 : -1;
            px += sign * lx * 0.25;
            pz += sign * lz * 0.25;
            double target = win ? 4.0 : 2.5;
            px += ux * (target - d) * 0.3;
            pz += uz * (target - d) * 0.3;
            d = Math.hypot(px, pz);

            if (t > 0 && t % 3000 == 0 && d < 3.5) {
                hp -= 4;
                ev.add(new Event.Damage(t, 4f, px, 0, pz, boss, "minecraft:wither"));
            }
            if (t - lastAtk >= 650 && d < 4.5) {
                lastAtk = t;
                ev.add(new Event.MouseButton(t, 0, 1));
                ev.add(new Event.MouseButton(t + 100, 0, 0));
                ev.add(new Event.Attack(t, boss, "minecraft:diamond_sword", 1.0f));
                bossHp -= 5;
            }
            double nd = Math.max(d, 1e-6);
            float yaw = (float) Math.toDegrees(Math.atan2(px / nd, -pz / nd));
            ev.add(new Event.Player(t, px, 0, pz, yaw, 0, 0, 0, 0, true, (float) Math.max(0, hp), 20));
            if (t % 100 == 0) {
                ev.add(new Event.Entity(t, boss, "minecraft:wither", 0, 0, 0, 0, 0, (float) Math.max(0, bossHp), 300f,
                        Event.Entity.HOSTILE, true, true));
                ev.add(new Event.Boss(t, boss, "Wither", (float) Math.max(0, bossHp / 300.0)));
            }
            if (hp <= 0) { outcome = "LOSS"; ev.add(new Event.Result(t, outcome)); break; }
            if (bossHp <= 0) { outcome = "WIN"; ev.add(new Event.Result(t, outcome)); break; }
        }
        return new Recording(id, meta, ev);
    }

    static void testRoundTrip() throws Exception {
        Recording src = synth("roundtrip", true, 7);
        Path f = Files.createTempFile("eclipse", ".bltrace");
        try (TraceWriter w = new TraceWriter(f, src.meta)) {
            for (Event e : src.events) w.offer(e);
        }
        Recording back = TraceReader.read(f);
        boolean same = back.events.size() == src.events.size();
        for (int i = 0; same && i < src.events.size(); i++) same = Event.decode(src.events.get(i).encode()).encode().equals(back.events.get(i).encode());
        check(same, "trace write/read round-trips " + src.events.size() + " events");
        check(back.meta.equals(src.meta), "metadata round-trips");
        check(back.outcome() == src.outcome(), "outcome round-trips (" + back.outcome() + ")");
        TraceReader.appendResult(f, 99_999, "LOSS");
        check(TraceReader.read(f).outcome().name().equals("LOSS"), "appending a Result relabels the recording");
        Files.deleteIfExists(f);
    }

    static EncounterReport lossReport, winReport;

    static void testAnalyzer() {
        lossReport = EncounterAnalyzer.analyze(synth("loss-1", false, 1));
        winReport = EncounterAnalyzer.analyze(synth("win-1", true, 2));
        check(lossReport.outcome.equals("LOSS"), "loss outcome detected");
        check(Math.abs(lossReport.damageTaken - 20) < 1e-6, "loss: 20 damage total (" + lossReport.damageTaken + ")");
        int worst = 0;
        for (int i = 1; i < lossReport.damageInBand.length; i++) if (lossReport.damageInBand[i] > lossReport.damageInBand[worst]) worst = i;
        check(worst == 1, "loss: damage lands in the 2-4 block band (band " + worst + ")");
        check(winReport.damageTaken == 0, "win: no damage");
        check(winReport.bossHpLost > 0.95, "win: boss HP removed " + winReport.bossHpLost);
        boolean allPhases = winReport.phases.size() == 3;
        for (EncounterReport.PhaseStats p : winReport.phases) allPhases &= p.bossHpLost > 0.2;
        check(allPhases, "win: boss HP removal split across 3 phases");
        check(winReport.attacks > 20 && Math.abs(winReport.medianAttackIntervalMs - 650) < 60, "attack interval ~650ms (" + winReport.medianAttackIntervalMs + ")");
        check(winReport.prematureSwingFraction == 0.0, "no premature swings");
        check(winReport.medianFocusDistance > 3.5 && winReport.medianFocusDistance < 4.5, "win distance ~4 (" + winReport.medianFocusDistance + ")");
        check(lossReport.findings.stream().anyMatch(s -> s.contains("Lost with the boss")), "loss finding present");
        check(winReport.findings.stream().anyMatch(s -> s.contains("No damage")), "win finding present");
        check(lossReport.threats >= 1, "threat windows detected (" + lossReport.threats + ")");
    }

    static void testEvaluator() {
        StrategyEvaluator.Evaluation ev = StrategyEvaluator.evaluate(List.of(lossReport, winReport));
        check(ev.ranked().get(0).report() == winReport, "win ranks above loss");
        check(ev.groups().size() == 2, "two distinct style groups (" + ev.groups().size() + ")");
        check(ev.insights().stream().anyMatch(s -> s.startsWith("Wins averaged")), "winner-vs-loser insight present");
        check(StrategyEvaluator.compare(lossReport, winReport).contains("damage taken"), "comparison table renders");
    }

    static void testNav() {
        NavGrid g = new NavGrid();
        for (int x = 0; x < 20; x++)
            for (int z = -10; z <= 10; z++) {
                g.set(x, -1, z, NavGrid.SOLID);
                for (int y = 0; y <= 3; y++) g.set(x, y, z, NavGrid.AIR);
            }
        for (int z = -10; z <= 8; z++) for (int y = 0; y <= 3; y++) g.set(10, y, z, NavGrid.SOLID);
        for (int z = -3; z <= 3; z++) g.set(5, -1, z, NavGrid.HAZARD);
        AStar.Result r = AStar.find(g, new int[]{0, 0, 0}, new int[]{19, 0, 0}, null, 100_000);
        check(r.reached(), "A* reaches goal across wall and lava (" + r.expanded() + " expansions, cost " + String.format("%.1f", r.cost()) + ")");
        boolean throughGap = false, onLava = false;
        for (int[] c : r.path()) {
            if (c[0] == 10 && c[2] >= 9) throughGap = true;
            if (c[0] == 5 && Math.abs(c[2]) <= 3) onLava = true;
        }
        check(throughGap, "path goes through the gap in the wall");
        check(!onLava, "path never crosses lava");

        DangerField danger = new DangerField(1.0);
        for (int[] c : r.path()) danger.add(c[0], c[2], 50);
        AStar.Result detour = AStar.find(g, new int[]{0, 0, 0}, new int[]{19, 0, 0}, danger, 100_000);
        check(detour.reached() && detour.cost() > r.cost(), "danger heat is priced into route cost");

        WalkableRegions.Summary sum = WalkableRegions.build(g);
        check(sum.regions().size() == 1 && sum.walkableCells() > 100, "one connected walkable region (" + sum.walkableCells() + " cells)");
        check(sum.hazardCells() == 7, "7 hazard cells counted (" + sum.hazardCells() + ")");

        NavGrid line = new NavGrid();
        for (int x = 0; x <= 5; x++) {
            int floor = x < 3 ? -1 : 0;
            line.set(x, floor, 0, NavGrid.SOLID);
            for (int y = floor + 1; y <= floor + 4; y++) line.set(x, y, 0, NavGrid.AIR);
        }
        AStar.Result up = AStar.find(line, new int[]{0, 0, 0}, new int[]{5, 1, 0}, null, 10_000);
        check(up.reached() && up.path().get(up.path().size() - 1)[1] == 1, "A* steps up a one-block ledge");

        NavGrid copy = g.copy();
        copy.set(0, 0, 0, NavGrid.SOLID);
        check(g.get(0, 0, 0) == NavGrid.AIR, "grid copy is independent of the original");
        int[] neg = {0};
        NavGrid negGrid = new NavGrid();
        negGrid.set(-5, -3, -7, NavGrid.SOLID);
        negGrid.forEachCell((x, y, z, c) -> { if (x == -5 && y == -3 && z == -7 && c == NavGrid.SOLID) neg[0]++; });
        check(neg[0] == 1, "negative coordinates pack/unpack correctly");
    }

    static void testLearning() {
        Map<String, List<PolicyModel.Sample>> byEnc = new LinkedHashMap<>();
        List<List<PolicyModel.Sample>> chronological = new ArrayList<>();
        List<PolicyModel.Sample> all = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            Recording r = synth("train-" + i, true, 100 + i);
            List<PolicyModel.Sample> s = DemonstrationExtractor.extract(r);
            byEnc.put(r.id, s);
            chronological.add(s);
            all.addAll(s);
        }
        PolicyModel.CvReport cv = PolicyModel.leaveOneEncounterOut(byEnc);
        System.out.printf("      CV: encounters=%d samples=%d move=%.3f (baseline %.3f) attack=%.3f (%.3f) jump=%.3f (%.3f)%n",
                cv.encounters(), cv.samples(), cv.moveAcc(), cv.moveBase(), cv.atkAcc(), cv.atkBase(), cv.jumpAcc(), cv.jumpBase());
        check(cv.moveAcc() > 0.85 && cv.moveAcc() > cv.moveBase() + 0.1, "held-out movement accuracy beats majority baseline");
        check(cv.atkAcc() > 0.8, "held-out attack timing accuracy > 0.8 (" + String.format("%.2f", cv.atkAcc()) + ")");
        List<Double> curve = PolicyModel.learningCurve(chronological);
        check(curve.size() == 4 && curve.get(curve.size() - 1) > 0.8, "learning curve has 4 points, last > 0.8 " + curve);

        PolicyModel model = new PolicyModel(all);
        PolicyModel.Prediction p = model.predict(new double[]{4.0 / 16, 1, 0, 1.0, 0.9, 0.0, 1.0, 0.3});
        check(p.move().equals("L"), "boss at 90% HP -> model strafes left (" + p.move() + ")");
        p = model.predict(new double[]{4.0 / 16, 1, 0, 1.0, 0.5, 0.5, 1.0, 0.3});
        check(p.move().equals("R"), "boss at 50% HP -> model strafes right (" + p.move() + ")");

        List<PolicyModel.Sample> mix = new ArrayList<>();
        double[] f = {0.2, 1, 0, 1, 0.9, 0, 1, 0.5};
        for (int i = 0; i < 6; i++) mix.add(new PolicyModel.Sample("a", f.clone(), "F", false, false, 0, 0, -1.0));
        for (int i = 0; i < 3; i++) mix.add(new PolicyModel.Sample("b", f.clone(), "B", false, false, 0, 0, 1.0));
        check(new PolicyModel(mix).predict(f).move().equals("B"), "moves that led to damage are voted down");

        String profile = BehaviorProfile.describe(all);
        check(profile.contains("Phase 1") && profile.contains("Phase 3"), "style profile covers phases");
    }

    public static void main(String[] args) throws Exception {
        testRoundTrip();
        testAnalyzer();
        testEvaluator();
        testNav();
        testLearning();
        System.out.println(failures == 0 ? "ALL PASSED" : failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }
}
