package dev.eclipse.core.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public final class Recording {
    public final String id;
    public final Map<String, String> meta;
    public final List<Event> events;

    public Recording(String id, Map<String, String> meta, List<Event> events) {
        this.id = id;
        this.meta = meta;
        List<Event> sorted = new ArrayList<>(events);
        sorted.sort(Comparator.comparingLong(Event::t));
        this.events = sorted;
    }

    public <T extends Event> List<T> of(Class<T> type) {
        List<T> out = new ArrayList<>();
        for (Event e : events) if (type.isInstance(e)) out.add(type.cast(e));
        return out;
    }

    public long durationMs() {
        if (events.isEmpty()) return 0;
        return events.get(events.size() - 1).t() - events.get(0).t();
    }

    public long startMs() { return events.isEmpty() ? 0 : events.get(0).t(); }

    public long endMs() { return events.isEmpty() ? 0 : events.get(events.size() - 1).t(); }

    public Outcome outcome() {
        Outcome o = Outcome.UNKNOWN;
        for (Event e : events) if (e instanceof Event.Result r) o = Outcome.parse(r.outcome());
        return o;
    }

    public Binds binds() { return new Binds(meta); }
}
