package dev.eclipse.core.analysis;

import dev.eclipse.core.model.Event;

import java.util.Arrays;
import java.util.List;

public final class Util {
    private Util() {}

    public static Event.Player playerAt(List<Event.Player> ps, long t) {
        int lo = 0, hi = ps.size() - 1, ans = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (ps.get(mid).t() <= t) { ans = mid; lo = mid + 1; } else hi = mid - 1;
        }
        return ans < 0 ? null : ps.get(ans);
    }

    public static double dist3(Event.Player p, Event.Entity e) {
        double dx = p.x() - e.x(), dy = p.y() - e.y(), dz = p.z() - e.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    public static double median(double[] v, int n) {
        if (n == 0) return Double.NaN;
        double[] c = Arrays.copyOf(v, n);
        Arrays.sort(c);
        return n % 2 == 1 ? c[n / 2] : 0.5 * (c[n / 2 - 1] + c[n / 2]);
    }

    public static double median(List<Double> v) {
        double[] a = new double[v.size()];
        for (int i = 0; i < a.length; i++) a[i] = v.get(i);
        return median(a, a.length);
    }

    public static double mean(List<Double> v) {
        if (v.isEmpty()) return Double.NaN;
        double s = 0;
        for (double d : v) s += d;
        return s / v.size();
    }

    public static double std(List<Double> v) {
        if (v.size() < 2) return 0;
        double m = mean(v), s = 0;
        for (double d : v) s += (d - m) * (d - m);
        return Math.sqrt(s / (v.size() - 1));
    }
}
