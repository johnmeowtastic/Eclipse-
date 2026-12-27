package dev.eclipse.core.analysis;

import dev.eclipse.core.model.Binds;
import dev.eclipse.core.model.Event;
import dev.eclipse.core.model.Recording;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class InputTimeline {
    private final List<Event> inputs = new ArrayList<>();
    private final Set<String> down = new HashSet<>();
    private int cursor = 0;

    public InputTimeline(Recording rec) {
        for (Event e : rec.events) if (e instanceof Event.Key || e instanceof Event.MouseButton) inputs.add(e);
    }

    public void advanceTo(long t) {
        while (cursor < inputs.size() && inputs.get(cursor).t() <= t) {
            Event e = inputs.get(cursor++);
            String tok = Binds.tokenOf(e);
            int action = e instanceof Event.Key k ? k.action() : ((Event.MouseButton) e).action();
            if (action == 1) down.add(tok);
            else if (action == 0) down.remove(tok);
        }
    }

    public void reset() {
        cursor = 0;
        down.clear();
    }

    public boolean isDown(String token) { return token != null && down.contains(token); }

    public String moveLabel(Binds b) {
        boolean f = isDown(b.token(Binds.FORWARD)), bk = isDown(b.token(Binds.BACK));
        boolean l = isDown(b.token(Binds.LEFT)), r = isDown(b.token(Binds.RIGHT));
        String v = f == bk ? "" : (f ? "F" : "B");
        String h = l == r ? "" : (l ? "L" : "R");
        String s = v + h;
        return s.isEmpty() ? "N" : s;
    }
}
