package dev.eclipse.core.learn;

import dev.eclipse.core.analysis.Util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class BehaviorProfile {
    private BehaviorProfile() {}

    public static String describe(List<PolicyModel.Sample> samples) {
        Map<Integer, List<PolicyModel.Sample>> byPhase = new HashMap<>();
        for (PolicyModel.Sample s : samples) if (s.w() > 0) byPhase.computeIfAbsent(s.phase(), k -> new ArrayList<>()).add(s);
        if (byPhase.isEmpty()) return "No demonstrations yet. Record an encounter to build your style profile.\n";

        StringBuilder sb = new StringBuilder();
        Locale l = Locale.ROOT;
        List<Integer> phases = new ArrayList<>(byPhase.keySet());
        java.util.Collections.sort(phases);
        for (int ph : phases) {
            List<PolicyModel.Sample> ss = byPhase.get(ph);
            List<Double> dists = new ArrayList<>();
            int left = 0, right = 0, atk = 0, jump = 0;
            Map<Integer, Integer> slots = new HashMap<>();
            for (PolicyModel.Sample s : ss) {
                dists.add(s.f()[0] * 16.0);
                if (s.move().contains("L")) left++;
                if (s.move().contains("R")) right++;
                if (s.atk()) atk++;
                if (s.jump()) jump++;
                slots.merge(s.slot(), 1, Integer::sum);
            }
            int topSlot = 0, topN = -1;
            for (Map.Entry<Integer, Integer> e : slots.entrySet()) if (e.getValue() > topN) { topN = e.getValue(); topSlot = e.getKey(); }
            String strafe = left + right == 0 ? "no strafing" : String.format(l, "%.0f%% left / %.0f%% right", 100.0 * left / (left + right), 100.0 * right / (left + right));
            sb.append(String.format(l, "Phase %d (%d samples): fights at ~%.1f blocks, strafes %s, attacking %.0f%% of the time, jumping %.0f%%, favors hotbar slot %d%n",
                    ph + 1, ss.size(), Util.median(dists), strafe, 100.0 * atk / ss.size(), 100.0 * jump / ss.size(), topSlot + 1));
        }
        return sb.toString();
    }
}
