package dev.eclipse.core.analysis;

import dev.eclipse.core.model.Event;
import dev.eclipse.core.model.Recording;

import java.util.HashMap;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

public final class FocusTrack {
    public static final int NO_ID = Integer.MIN_VALUE;
    private static final long STALE_MS = 2500;

    public final int id;
    public final String type;
    private final TreeMap<Long, Event.Entity> samples = new TreeMap<>();
    private final TreeMap<Long, Double> hp = new TreeMap<>();

    private FocusTrack(int id, String type) {
        this.id = id;
        this.type = type;
    }

    public boolean present() { return id != NO_ID; }

    public static FocusTrack build(Recording rec) {
        Map<Integer, Integer> bossCount = new HashMap<>(), hostileCount = new HashMap<>();
        Map<Integer, String> types = new HashMap<>();
        for (Event.Entity e : rec.of(Event.Entity.class)) {
            types.put(e.id(), e.type());
            if (e.boss()) bossCount.merge(e.id(), 1, Integer::sum);
            else if (e.disp() == Event.Entity.HOSTILE) hostileCount.merge(e.id(), 1, Integer::sum);
        }
        Map<Integer, Integer> pool = bossCount.isEmpty() ? hostileCount : bossCount;
        int bestId = NO_ID, bestN = 0;
        for (Map.Entry<Integer, Integer> en : pool.entrySet()) {
            if (en.getValue() > bestN) { bestN = en.getValue(); bestId = en.getKey(); }
        }
        if (bestId == NO_ID) return new FocusTrack(NO_ID, "none");

        FocusTrack ft = new FocusTrack(bestId, types.getOrDefault(bestId, "unknown"));
        for (Event.Entity e : rec.of(Event.Entity.class)) if (e.id() == bestId) ft.samples.put(e.t(), e);

        boolean haveBossEvents = false;
        for (Event.Boss b : rec.of(Event.Boss.class)) {
            if (b.id() == bestId || bossCount.isEmpty()) {
                ft.hp.put(b.t(), (double) b.hpFraction());
                haveBossEvents = true;
            }
        }
        if (!haveBossEvents) {
            for (Event.Entity e : ft.samples.values()) {
                if (e.maxHp() > 0) ft.hp.put(e.t(), (double) (e.hp() / e.maxHp()));
            }
        }
        return ft;
    }

    public Event.Entity at(long t) {
        Map.Entry<Long, Event.Entity> e = samples.floorEntry(t);
        if (e == null || t - e.getKey() > STALE_MS) return null;
        return e.getValue();
    }

    public double hpAt(long t) {
        Map.Entry<Long, Double> e = hp.floorEntry(t);
        return e == null ? 1.0 : e.getValue();
    }

    public NavigableMap<Long, Double> hpTimeline() { return hp; }

    public int sampleCount() { return samples.size(); }
}
