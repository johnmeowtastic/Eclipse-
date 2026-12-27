package dev.eclipse.core.learn;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PolicyModel {

    public record Sample(String enc, double[] f, String move, boolean atk, boolean jump, int slot, int phase, double w) {}

    public record Prediction(String move, double moveConfidence, boolean attack, boolean jump, int slot) {}

    public record CvReport(int encounters, int samples,
                           double moveAcc, double moveBase, double atkAcc, double atkBase,
                           double jumpAcc, double jumpBase, double slotAcc, double slotBase) {}

    public static final int K = 9;
    static final double[] FEATURE_WEIGHT = {1.5, 1.0, 1.0, 0.5, 0.5, 0.5, 1.0, 0.4};

    private final List<Sample> data;

    public PolicyModel(Collection<Sample> train) { this.data = new ArrayList<>(train); }

    public int size() { return data.size(); }

    private static double dist2(double[] a, double[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) {
            double d = (a[i] - b[i]) * FEATURE_WEIGHT[i];
            s += d * d;
        }
        return s;
    }

    public Prediction predict(double[] f) {
        int k = Math.min(K, data.size());
        if (k == 0) return new Prediction("N", 0, false, false, 0);
        double[] bd = new double[k];
        int[] bi = new int[k];
        java.util.Arrays.fill(bd, Double.POSITIVE_INFINITY);
        java.util.Arrays.fill(bi, -1);
        for (int i = 0; i < data.size(); i++) {
            double d = dist2(f, data.get(i).f());
            if (d >= bd[k - 1]) continue;
            int j = k - 1;
            while (j > 0 && bd[j - 1] > d) { bd[j] = bd[j - 1]; bi[j] = bi[j - 1]; j--; }
            bd[j] = d;
            bi[j] = i;
        }
        Map<String, Double> move = new HashMap<>();
        Map<Integer, Double> slot = new HashMap<>();
        double atkT = 0, atkF = 0, jT = 0, jF = 0, absSum = 0;
        for (int j = 0; j < k; j++) {
            if (bi[j] < 0) continue;
            Sample s = data.get(bi[j]);
            double v = s.w() / (0.05 + Math.sqrt(bd[j]));
            absSum += Math.abs(v);
            move.merge(s.move(), v, Double::sum);
            slot.merge(s.slot(), v, Double::sum);
            if (s.atk()) atkT += v; else atkF += v;
            if (s.jump()) jT += v; else jF += v;
        }
        String bestMove = "N";
        double bestV = Double.NEGATIVE_INFINITY;
        for (Map.Entry<String, Double> e : move.entrySet()) if (e.getValue() > bestV) { bestV = e.getValue(); bestMove = e.getKey(); }
        int bestSlot = 0;
        double bestSlotV = Double.NEGATIVE_INFINITY;
        for (Map.Entry<Integer, Double> e : slot.entrySet()) if (e.getValue() > bestSlotV) { bestSlotV = e.getValue(); bestSlot = e.getKey(); }
        double conf = absSum > 0 ? Math.max(0, bestV) / absSum : 0;
        return new Prediction(bestMove, conf, atkT > atkF, jT > jF, bestSlot);
    }

    private record Baseline(String move, boolean atk, boolean jump, int slot) {
        static Baseline of(List<Sample> train) {
            Map<String, Integer> m = new HashMap<>();
            Map<Integer, Integer> s = new HashMap<>();
            int a = 0, j = 0, n = 0;
            for (Sample x : train) {
                if (x.w() <= 0) continue;
                n++;
                m.merge(x.move(), 1, Integer::sum);
                s.merge(x.slot(), 1, Integer::sum);
                if (x.atk()) a++;
                if (x.jump()) j++;
            }
            String bm = "N";
            int bc = -1;
            for (Map.Entry<String, Integer> e : m.entrySet()) if (e.getValue() > bc) { bc = e.getValue(); bm = e.getKey(); }
            int bs = 0;
            bc = -1;
            for (Map.Entry<Integer, Integer> e : s.entrySet()) if (e.getValue() > bc) { bc = e.getValue(); bs = e.getKey(); }
            return new Baseline(bm, a * 2 > n, j * 2 > n, bs);
        }
    }

    private static List<Sample> heldOut(List<Sample> all, int cap) {
        List<Sample> pos = new ArrayList<>();
        for (Sample s : all) if (s.w() > 0) pos.add(s);
        if (pos.size() <= cap) return pos;
        List<Sample> out = new ArrayList<>();
        double stride = pos.size() / (double) cap;
        for (double i = 0; i < pos.size() && out.size() < cap; i += stride) out.add(pos.get((int) i));
        return out;
    }

    private static double[] score(PolicyModel m, Baseline b, List<Sample> test) {
        double[] r = new double[8];
        for (Sample s : test) {
            Prediction p = m.predict(s.f());
            if (p.move().equals(s.move())) r[0]++;
            if (p.attack() == s.atk()) r[1]++;
            if (p.jump() == s.jump()) r[2]++;
            if (p.slot() == s.slot()) r[3]++;
            if (b.move().equals(s.move())) r[4]++;
            if (b.atk() == s.atk()) r[5]++;
            if (b.jump() == s.jump()) r[6]++;
            if (b.slot() == s.slot()) r[7]++;
        }
        return r;
    }

    public static CvReport leaveOneEncounterOut(Map<String, List<Sample>> byEnc) {
        double[] tot = new double[8];
        int n = 0, all = 0;
        for (List<Sample> l : byEnc.values()) all += l.size();
        if (byEnc.size() >= 2) {
            for (String held : byEnc.keySet()) {
                List<Sample> train = new ArrayList<>();
                for (Map.Entry<String, List<Sample>> e : byEnc.entrySet()) if (!e.getKey().equals(held)) train.addAll(e.getValue());
                List<Sample> test = heldOut(byEnc.get(held), 1200);
                double[] r = score(new PolicyModel(train), Baseline.of(train), test);
                for (int i = 0; i < 8; i++) tot[i] += r[i];
                n += test.size();
            }
        }
        if (n == 0) return new CvReport(byEnc.size(), all, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN);
        return new CvReport(byEnc.size(), all, tot[0] / n, tot[4] / n, tot[1] / n, tot[5] / n, tot[2] / n, tot[6] / n, tot[3] / n, tot[7] / n);
    }

    public static List<Double> learningCurve(List<List<Sample>> chronological) {
        List<Double> curve = new ArrayList<>();
        List<Sample> train = new ArrayList<>();
        for (int i = 0; i < chronological.size(); i++) {
            if (i > 0) {
                List<Sample> test = heldOut(chronological.get(i), 800);
                if (test.isEmpty()) curve.add(Double.NaN);
                else curve.add(score(new PolicyModel(train), Baseline.of(train), test)[0] / test.size());
            }
            train.addAll(chronological.get(i));
        }
        return curve;
    }
}
