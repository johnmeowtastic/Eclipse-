package dev.eclipse.core.model;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public final class Binds {
    public static final String FORWARD = "forward", BACK = "back", LEFT = "left", RIGHT = "right",
            JUMP = "jump", SNEAK = "sneak", SPRINT = "sprint", ATTACK = "attack", USE = "use";

    private final Map<String, String> tokens = new HashMap<>();

    public Binds(Map<String, String> meta) {
        tokens.put(FORWARD, "key:87");
        tokens.put(BACK, "key:83");
        tokens.put(LEFT, "key:65");
        tokens.put(RIGHT, "key:68");
        tokens.put(JUMP, "key:32");
        tokens.put(SNEAK, "key:340");
        tokens.put(SPRINT, "key:341");
        tokens.put(ATTACK, "mouse:0");
        tokens.put(USE, "mouse:1");
        for (String name : Set.copyOf(tokens.keySet())) {
            String v = meta.get("bind." + name);
            if (v != null && !v.isBlank()) tokens.put(name, v);
        }
    }

    public String token(String name) { return tokens.get(name); }

    public static String keyToken(int code) { return "key:" + code; }

    public static String mouseToken(int button) { return "mouse:" + button; }

    public static String tokenOf(Event e) {
        if (e instanceof Event.Key k) return keyToken(k.code());
        if (e instanceof Event.MouseButton m) return mouseToken(m.button());
        return null;
    }

    public boolean isReactive(String token) {
        if (token == null) return false;
        return token.equals(tokens.get(FORWARD)) || token.equals(tokens.get(BACK)) || token.equals(tokens.get(LEFT))
                || token.equals(tokens.get(RIGHT)) || token.equals(tokens.get(JUMP)) || token.equals(tokens.get(SNEAK))
                || token.equals(tokens.get(ATTACK));
    }
}
