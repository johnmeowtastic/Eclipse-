package dev.eclipse.core.model;

import java.util.Locale;

public sealed interface Event {
    long t();

    String encode();

    private static String f(double v) { return String.format(Locale.ROOT, "%.3f", v); }
    private static String s(String v) { return v == null ? "" : v.replace('\t', ' ').replace('\n', ' ').replace('\r', ' '); }
    private static String b(boolean v) { return v ? "1" : "0"; }
    private static double d(String v) { return Double.parseDouble(v); }
    private static float fl(String v) { return Float.parseFloat(v); }
    private static int i(String v) { return Integer.parseInt(v); }
    private static boolean bo(String v) { return v.equals("1"); }

    record Player(long t, double x, double y, double z, float yaw, float pitch,
                  double vx, double vy, double vz, boolean onGround, float health, int food) implements Event {
        public String encode() {
            return "P\t" + t + "\t" + f(x) + "\t" + f(y) + "\t" + f(z) + "\t" + f(yaw) + "\t" + f(pitch) + "\t"
                    + f(vx) + "\t" + f(vy) + "\t" + f(vz) + "\t" + b(onGround) + "\t" + f(health) + "\t" + food;
        }
    }

    record Key(long t, int code, int action) implements Event {
        public String encode() { return "K\t" + t + "\t" + code + "\t" + action; }
    }

    record MouseButton(long t, int button, int action) implements Event {
        public String encode() { return "B\t" + t + "\t" + button + "\t" + action; }
    }

    record MouseMove(long t, double dx, double dy) implements Event {
        public String encode() { return "M\t" + t + "\t" + f(dx) + "\t" + f(dy); }
    }

    record Hotbar(long t, int slot, String item) implements Event {
        public String encode() { return "S\t" + t + "\t" + slot + "\t" + s(item); }
    }

    record Inventory(long t, String desc) implements Event {
        public String encode() { return "I\t" + t + "\t" + s(desc); }
    }

    record Effect(long t, String effect, int amplifier, int durationTicks, boolean gained) implements Event {
        public String encode() { return "X\t" + t + "\t" + s(effect) + "\t" + amplifier + "\t" + durationTicks + "\t" + b(gained); }
    }

    record Entity(long t, int id, String type, double x, double y, double z, double vx, double vz,
                  float hp, float maxHp, int disp, boolean boss, boolean facingPlayer) implements Event {
        public static final int NEUTRAL = 0, HOSTILE = 1, FRIENDLY = 2;

        public String encode() {
            return "E\t" + t + "\t" + id + "\t" + s(type) + "\t" + f(x) + "\t" + f(y) + "\t" + f(z) + "\t"
                    + f(vx) + "\t" + f(vz) + "\t" + f(hp) + "\t" + f(maxHp) + "\t" + disp + "\t" + b(boss) + "\t" + b(facingPlayer);
        }
    }

    record Damage(long t, float amount, double x, double y, double z, int sourceId, String sourceType) implements Event {
        public String encode() {
            return "D\t" + t + "\t" + f(amount) + "\t" + f(x) + "\t" + f(y) + "\t" + f(z) + "\t" + sourceId + "\t" + s(sourceType);
        }
    }

    record Attack(long t, int targetId, String item, float charge) implements Event {
        public String encode() { return "A\t" + t + "\t" + targetId + "\t" + s(item) + "\t" + f(charge); }
    }

    record Boss(long t, int id, String name, float hpFraction) implements Event {
        public String encode() { return "O\t" + t + "\t" + id + "\t" + s(name) + "\t" + f(hpFraction); }
    }

    record BlockChange(long t, int x, int y, int z, int cls) implements Event {
        public String encode() { return "C\t" + t + "\t" + x + "\t" + y + "\t" + z + "\t" + cls; }
    }

    record Result(long t, String outcome) implements Event {
        public String encode() { return "R\t" + t + "\t" + s(outcome); }
    }

    static Event decode(String line) {
        String[] p = line.split("\t", -1);
        long t = Long.parseLong(p[1]);
        return switch (p[0]) {
            case "P" -> new Player(t, d(p[2]), d(p[3]), d(p[4]), fl(p[5]), fl(p[6]), d(p[7]), d(p[8]), d(p[9]), bo(p[10]), fl(p[11]), i(p[12]));
            case "K" -> new Key(t, i(p[2]), i(p[3]));
            case "B" -> new MouseButton(t, i(p[2]), i(p[3]));
            case "M" -> new MouseMove(t, d(p[2]), d(p[3]));
            case "S" -> new Hotbar(t, i(p[2]), p[3]);
            case "I" -> new Inventory(t, p[2]);
            case "X" -> new Effect(t, p[2], i(p[3]), i(p[4]), bo(p[5]));
            case "E" -> new Entity(t, i(p[2]), p[3], d(p[4]), d(p[5]), d(p[6]), d(p[7]), d(p[8]), fl(p[9]), fl(p[10]), i(p[11]), bo(p[12]), bo(p[13]));
            case "D" -> new Damage(t, fl(p[2]), d(p[3]), d(p[4]), d(p[5]), i(p[6]), p[7]);
            case "A" -> new Attack(t, i(p[2]), p[3], fl(p[4]));
            case "O" -> new Boss(t, i(p[2]), p[3], fl(p[4]));
            case "C" -> new BlockChange(t, i(p[2]), i(p[3]), i(p[4]), i(p[5]));
            case "R" -> new Result(t, p[2]);
            default -> throw new IllegalArgumentException("unknown event kind: " + p[0]);
        };
    }
}
