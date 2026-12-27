package dev.eclipse.mc;

import com.mojang.blaze3d.platform.InputConstants;
import dev.eclipse.mc.ui.MenuScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class Summoner {
    private static final String BOSS_LINE = "SLAYER BOSS!(?:\\s*The)?\\s*(.+?)\\s*spawned";
    private static final String MINI_LINE = "MINIBOSS!";
    private boolean justSelected;

    boolean tookSelectAction() {
        boolean v = justSelected;
        justSelected = false;
        return v;
    }

    private final Path file;
    private Path spotFile;
    private final Set<String> mobs = new HashSet<>();
    private final Set<String> bosses = new HashSet<>();
    private final List<double[]> spots = new ArrayList<>();
    private final Map<Integer, Integer> seen = new HashMap<>();
    private final java.util.Random random = new java.util.Random();
    private final Walker walker = new Walker();
    private Pattern bossLevel = levels("512");
    private Pattern protection = Pattern.compile("protected\\s*\\((?:[5-9]\\d|100)%", Pattern.CASE_INSENSITIVE);
    private int protectedUntil;
    private Pattern bossMessage = Pattern.compile(BOSS_LINE, Pattern.CASE_INSENSITIVE);
    private Pattern miniMessage = Pattern.compile(MINI_LINE, Pattern.CASE_INSENSITIVE);
    private int miniClaimedAt = -1000, miniId = -1;
    private String expected = "";
    private boolean playing, holding, dirty, learnCave = true;
    private Pattern cocoon = Pattern.compile("you cocooned your slayer boss"),
            autopet = Pattern.compile("autopet equipped your\\D*200\\b");
    private boolean fighting;
    private String possessedTag = "possess";
    private int lostAt, cocoonUntil;
    private final Map<Integer, Double> lastYs = new HashMap<>();
    private final Map<Integer, Integer> stableTicks = new HashMap<>();
    private Vec3 bossSpot;
    private static final Pattern AMOUNT = Pattern.compile("([0-9][0-9.,]*)\\s*([kKmMbB]?)");
    private static final Pattern HEALTH = Pattern.compile("([0-9][0-9.,]*\\s*[kKmMbB]?)\\s*(?:/\\s*[0-9]|\u2764)");
    private double nextClick;
    private int busyAt;
    private final Path toggleFile;
    private boolean dynamicWeapon, powerOrb;
    private double finishHealth = 19_800_000;
    private int orbAt = -1, orbSlot = -1, previous = -1;
    private Vec3 orbSpot;
    private static final Pattern OWNER = Pattern.compile("([A-Za-z0-9_]{1,16})['\u2019]s\\s", Pattern.CASE_INSENSITIVE);
    private final Map<Integer, String> owners = new HashMap<>();
    private final Map<Integer, String> labels = new HashMap<>();
    private final Map<Integer, String> rawLabels = new HashMap<>();
    private Set<Integer> marked = Set.of();
    private final Map<Integer, Integer> ignored = new HashMap<>();
    private double closest;
    private int progressAt, walkedAt = -10;
    private int age, patrol, claimedAt = -1000, bossId = -1, targetId = -1;

    public Summoner(Path file) {
        this.file = file;
        this.toggleFile = file.resolveSibling("toggles.txt");
        try {
            if (Files.exists(toggleFile)) {
                List<String> on = Files.readAllLines(toggleFile);
                dynamicWeapon = on.contains("dynamic_weapon");
                powerOrb = on.contains("power_orb");
                learnCave = !on.contains("learn_off");
            }
        } catch (IOException ex) {
            BossLearnerClient.LOG.warn("Could not read toggles", ex);
        }
    }

    public boolean playing() { return playing; }

    void area(String key) {
        Path next = key == null ? null : file.resolveSibling("maps").resolve(key + ".spots");
        if (java.util.Objects.equals(next, spotFile)) return;
        saveSpots();
        spotFile = next;
        spots.clear();
        try {
            loadSpots();
            if (spotFile != null) load();
        } catch (IOException | RuntimeException ex) {
            BossLearnerClient.LOG.warn("Could not read spots", ex);
        }
    }

    private void loadSpots() throws IOException {
        if (spotFile == null || !Files.exists(spotFile)) return;
        for (String line : Files.readAllLines(spotFile)) {
            String[] a = line.split(" ");
            if (a.length == 3) spots.add(new double[]{Double.parseDouble(a[0]), Double.parseDouble(a[1]), Double.parseDouble(a[2])});
        }
    }

    private void saveSpots() {
        if (!dirty || spotFile == null) return;
        try {
            Files.createDirectories(spotFile.getParent());
            Files.write(spotFile, spots.stream().map(s -> s[0] + " " + s[1] + " " + s[2]).toList());
            dirty = false;
        } catch (IOException ex) {
            BossLearnerClient.LOG.warn("Could not save spots", ex);
        }
    }

    public boolean dynamicWeapon() { return dynamicWeapon; }

    public boolean powerOrb() { return powerOrb; }

    public boolean learnCave() { return learnCave; }

    public void toggleLearnCave() {
        learnCave = !learnCave;
        saveToggles();
    }

    public void toggleDynamicWeapon() {
        dynamicWeapon = !dynamicWeapon;
        saveToggles();
    }

    public void togglePowerOrb() {
        powerOrb = !powerOrb;
        saveToggles();
    }

    private void saveToggles() {
        List<String> on = new ArrayList<>();
        if (dynamicWeapon) on.add("dynamic_weapon");
        if (powerOrb) on.add("power_orb");
        if (!learnCave) on.add("learn_off");
        try {
            Files.createDirectories(toggleFile.getParent());
            Files.write(toggleFile, on);
        } catch (IOException ex) {
            BossLearnerClient.LOG.warn("Could not save toggles", ex);
        }
    }

    private void select(LocalPlayer p, int slot) {
        justSelected = true;
        p.getInventory().setSelectedSlot(slot);
    }

    private static double amount(String text) {
        var match = AMOUNT.matcher(text);
        if (!match.find()) return -1;
        double value = Double.parseDouble(match.group(1).replace(",", ""));
        return value * switch (match.group(2).toLowerCase(Locale.ROOT)) {
            case "k" -> 1e3;
            case "m" -> 1e6;
            case "b" -> 1e9;
            default -> 1;
        };
    }

    private double health(Minecraft mc, LivingEntity boss) {
        List<String> tags = new ArrayList<>();
        tags.add(boss.getName().getString());
        for (Entity e : mc.level.getEntities(boss, boss.getBoundingBox().inflate(0.5, 2.5, 0.5))) {
            if (e instanceof ArmorStand && owns(mc, boss, e)) tags.add(e.getName().getString());
        }
        for (String tag : tags) {
            var match = HEALTH.matcher(tag.replaceAll("\u00a7.", ""));
            if (match.find()) return amount(match.group(1));
        }
        return -1;
    }

    private void placeOrb(Minecraft mc, LocalPlayer p) {
        int step = age - orbAt;
        release(mc);
        if (step <= 1) {
            orbSlot = -1;
            for (int i = 0; i < 8; i++) {
                if (p.getInventory().getItem(i).getHoverName().getString().toLowerCase(Locale.ROOT).contains("power orb")) {
                    orbSlot = i;
                    break;
                }
            }
            double yaw = Math.toRadians(p.getYRot());
            orbSpot = p.position().add(-Math.sin(yaw), 0, Math.cos(yaw));
        }
        if (orbSlot < 0 || step > 16) {
            orbAt = -1;
            return;
        }
        select(p, orbSlot);
        Look.at(p, orbSpot);
        if (step == 12) KeyMapping.click(InputConstants.getKey(mc.options.keyUse.saveString()));
    }


    private void load() throws IOException {
        if (!Files.exists(file)) {
            Files.createDirectories(file.getParent());
            Files.write(file, List.of("mob=restless spirit", "mob=poochtergeist", "boss=packmaster soul", "boss_level=512",
                    "boss_message=" + BOSS_LINE, "mini_message=" + MINI_LINE));
        }
        mobs.clear();
        bosses.clear();
        List<String> lines = new ArrayList<>(Files.readAllLines(file));
        if (lines.removeIf(l -> l.equals("message=boss") || l.equals("mob=poltergeist"))) {
            for (String l : List.of("mob=poochtergeist", "boss=packmaster soul",
                    "boss_message=" + BOSS_LINE, "mini_message=" + MINI_LINE)) if (!lines.contains(l)) lines.add(l);
            Files.write(file, lines);
        }
        if (lines.stream().noneMatch(l -> l.startsWith("boss_level="))) {
            lines.add("boss_level=512");
            Files.write(file, lines);
        }
        for (String line : lines) {
            String[] a = line.split("=", 2);
            if (a.length < 2 || a[1].isBlank()) continue;
            String value = a[1].trim();
            switch (a[0].trim()) {
                case "cocoon" -> cocoon = Pattern.compile(value.toLowerCase(Locale.ROOT));
                case "autopet" -> autopet = Pattern.compile(value.toLowerCase(Locale.ROOT));
                case "finish_health" -> finishHealth = amount(value);
                case "possessed" -> possessedTag = value.toLowerCase(Locale.ROOT);
                case "mob" -> mobs.add(value.toLowerCase(Locale.ROOT));
                case "boss" -> bosses.add(value.toLowerCase(Locale.ROOT));
                case "boss_level" -> bossLevel = levels(value);
                case "boss_message" -> bossMessage = Pattern.compile(value, Pattern.CASE_INSENSITIVE);
                case "mini_message" -> miniMessage = Pattern.compile(value, Pattern.CASE_INSENSITIVE);
                default -> {}
            }
        }
    }

    public void togglePlay(Minecraft mc, WorldScanner scanner) {
        if (playing) {
            stop(mc, "hunt stopped");
            return;
        }
        if (!ExecutionGuard.automationAllowed(mc)) {
            say(mc, "singleplayer or LAN only");
            return;
        }
        try {
            load();
            if (mc.hitResult instanceof EntityHitResult h && h.getEntity() instanceof LivingEntity le
                    && !(le instanceof Player) && !(le instanceof ArmorStand) && mobs.add(name(le))) {
                Files.write(file, (Files.readString(file).stripTrailing() + "\nmob=" + name(le) + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        } catch (IOException | RuntimeException ex) {
            say(mc, "bad hunt.txt: " + ex.getMessage());
            return;
        }
        walker.reset();
        orbAt = -1;
        patrol = 0;
        targetId = -1;
        playing = true;
        say(mc, "hunting " + String.join(", ", mobs));
    }

    void chat(Minecraft mc, String raw) {
        if (mc.player == null || mc.level == null) return;
        String text = raw.replaceAll("\u00a7.", "");
        var boss = bossMessage.matcher(text);
        boolean isBoss = boss.find();
        if (!isBoss && !miniMessage.matcher(text).find()) return;
        String me = mc.player.getName().getString();
        if (!text.contains(me) && mc.level.players().stream()
                .anyMatch(o -> o != mc.player && text.contains(o.getName().getString()))) return;
        if (isBoss) {
            claimedAt = lostAt = age;
            bossId = -1;
            fighting = true;
            bossSpot = null;
            cocoonUntil = 0;
            protectedUntil = 0;
            if (playing && powerOrb) orbAt = age;
            expected = boss.groupCount() > 0 ? clean(boss.group(1)) : "";
            if (!expected.isEmpty()) bosses.add(expected);
            say(mc, "boss spawned, switching to it");
        } else {
            miniClaimedAt = age;
            miniId = -1;
        }
    }

    public void claim(LivingEntity le) {
        bossId = le.getId();
        fighting = true;
        lostAt = age;
        bosses.add(name(le));
    }

    public void tick(Minecraft mc, WorldScanner scanner) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            playing = false;
            seen.clear();
            bossId = miniId = -1;
            fighting = false;
            claimedAt = miniClaimedAt = -1000;
            return;
        }
        age++;
        if (!ExecutionGuard.automationAllowed(mc)) {
            if (playing) stop(mc, "hunt stopped");
            return;
        }
        for (Entity e : mc.level.getEntities(p, p.getBoundingBox().inflate(48))) {
            if (e instanceof LivingEntity) seen.putIfAbsent(e.getId(), age);
        }
        if (age % (fighting ? 4 : 10) == 0) {
            labels.clear();
            owners.clear();
            rawLabels.clear();
        }
        findBoss(mc, p);
        if (playing) {
            play(mc, p, scanner);
        } else if (learnCave && age % 10 == 0) {
            for (Entity e : mc.level.getEntities(p, p.getBoundingBox().inflate(48))) {
                if (e instanceof LivingEntity le && wanted(mc, le)) remember(le);
            }
        }
        if (dirty && age % 200 == 0) saveSpots();
        if (age % 5 == 0) marked = targets(mc);
    }

    private void findBoss(Minecraft mc, LocalPlayer p) {
        if (mc.level.getEntity(bossId) instanceof LivingEntity b) {
            if (!b.isDeadOrDying()) {
                lostAt = age;
                bossSpot = b.position();
            } else {
                fighting = false;
                claimedAt = -1000;
                bossId = -1;
            }
        } else {
            bossId = -1;
        }
        LivingEntity held = living(mc, bossId);
        if (held != null && taken(mc, held)) bossId = -1;
        if (fighting) watchProtection(mc, p);
        boolean wrongTarget = age < protectedUntil;
        if (fighting && wrongTarget) {
            LivingEntity current = living(mc, bossId);
            if (current != null && !isSoul(mc, current)) bossId = -1;
        }
        if (fighting && age % 2 == 0) {
            LivingEntity current = living(mc, bossId);
            LivingEntity soul = soul(mc, p);
            if (soul != null) {
                if (current == null || current.getId() != soul.getId()) bossId = soul.getId();
            } else if (!wrongTarget) {
                LivingEntity possessed = possessed(mc, p, current);
                if (possessed != null) bossId = possessed.getId();
            }
            LivingEntity chosen = living(mc, bossId);
            if (chosen != null) {
                lostAt = age;
                bossSpot = chosen.position();
            }
        }
        if (fighting && living(mc, bossId) == null) {
            LivingEntity found = spawned(mc, p, claimedAt, expected, !wrongTarget && age - claimedAt > 20 && age - claimedAt <= 200);
            if (found != null) {
                bossId = found.getId();
                lostAt = age;
                bossSpot = found.position();
            } else if (age < cocoonUntil) {
                lostAt = age;
            } else if (age - lostAt > 100) {
                fighting = false;
                claimedAt = -1000;
            }
        }
        if (!(mc.level.getEntity(miniId) instanceof LivingEntity mini && mini.isAlive())) {
            miniId = -1;
            if (age - miniClaimedAt <= 100) {
                LivingEntity found = spawned(mc, p, miniClaimedAt, "", true);
                if (found != null && found.getId() != bossId && mine(mc, found) && p.distanceTo(found) < 24) {
                    miniId = found.getId();
                    miniClaimedAt = -1000;
                }
            }
        }
    }

    void status(String raw) {
        String text = raw.replaceAll("\u00a7.", "").toLowerCase(Locale.ROOT);
        if (cocoon.matcher(text).find() || autopet.matcher(text).find()) cocoonUntil = age + 160;
        if (protection.matcher(text).find()) protectedUntil = age + 20;
    }

    private static Pattern levels(String list) {
        String numbers = list.replaceAll("[^0-9,]", "").replaceAll("^,+|,+$", "").replaceAll(",+", "|");
        return Pattern.compile(numbers.isEmpty() ? "(?!)" : "lv\\.?\\s*(?:" + numbers + ")(?!\\d)", Pattern.CASE_INSENSITIVE);
    }

    private void watchProtection(Minecraft mc, LocalPlayer p) {
        Vec3 around = bossSpot == null ? p.position() : bossSpot;
        for (Entity e : mc.level.getEntities(p, p.getBoundingBox().inflate(16))) {
            if (e instanceof ArmorStand && e.position().distanceTo(around) < 12
                    && protection.matcher(e.getName().getString().replaceAll("\u00a7.", "")).find()) {
                protectedUntil = age + 20;
                return;
            }
        }
    }

    private boolean isSoul(Minecraft mc, LivingEntity le) {
        if (bossLevel.matcher(rawLabel(mc, le).replaceAll("\u00a7.", "")).find()) return true;
        String label = label(mc, le);
        if (label.contains(possessedTag)) return false;
        return !expected.isEmpty() && label.contains(expected) || bosses.stream().anyMatch(label::contains);
    }

    private String rawLabel(Minecraft mc, LivingEntity le) {
        String cached = rawLabels.get(le.getId());
        if (cached != null) return cached;
        StringBuilder raw = new StringBuilder(le.getName().getString());
        for (Entity e : mc.level.getEntities(le, le.getBoundingBox().inflate(0.5, 2.5, 0.5))) {
            if (e instanceof ArmorStand && owns(mc, le, e)) raw.append(' ').append(e.getName().getString());
        }
        String built = raw.toString();
        rawLabels.put(le.getId(), built);
        return built;
    }

    private LivingEntity soul(Minecraft mc, LocalPlayer p) {
        LivingEntity best = null;
        for (Entity e : mc.level.getEntities(p, p.getBoundingBox().inflate(24))) {
            if (!(e instanceof LivingEntity le) || !foe(le) || !isSoul(mc, le) || taken(mc, le)) continue;
            int newer = best == null ? 1 : Boolean.compare(mine(mc, le), mine(mc, best));
            if (newer == 0) newer = Integer.compare(seen.getOrDefault(le.getId(), 0), seen.getOrDefault(best.getId(), 0));
            if (newer > 0 || newer == 0 && p.distanceTo(le) < p.distanceTo(best)) best = le;
        }
        return best;
    }

    private LivingEntity possessed(Minecraft mc, LocalPlayer p, LivingEntity current) {
        if (current != null && label(mc, current).contains(possessedTag)) return current;
        LivingEntity best = null;
        for (Entity e : mc.level.getEntities(p, p.getBoundingBox().inflate(24))) {
            if (e instanceof LivingEntity le && foe(le) && label(mc, le).contains(possessedTag) && !taken(mc, le)
                    && (bossSpot == null || le.position().distanceTo(bossSpot) < 10)
                    && (best == null || p.distanceTo(le) < p.distanceTo(best))) best = le;
        }
        return best;
    }

    private static boolean owns(Minecraft mc, LivingEntity le, Entity stand) {
        double mine = Math.hypot(le.getX() - stand.getX(), le.getZ() - stand.getZ());
        for (Entity e : mc.level.getEntities(stand, stand.getBoundingBox().inflate(1.0, 3.0, 1.0))) {
            if (e != le && e instanceof LivingEntity && !(e instanceof ArmorStand) && !(e instanceof Player)
                    && Math.hypot(e.getX() - stand.getX(), e.getZ() - stand.getZ()) < mine - 0.05) return false;
        }
        return true;
    }

    private static boolean foe(Entity e) {
        return e instanceof LivingEntity le && le.isAlive() && !(e instanceof Player) && !(e instanceof ArmorStand);
    }

    private void fight(Minecraft mc, LocalPlayer p, WorldScanner scanner) {
        LivingEntity boss = living(mc, bossId);
        if (boss == null) {
            release(mc);
            if (bossSpot != null) Look.at(p, bossSpot.add(0, 1, 0));
            return;
        }
        double health = dynamicWeapon ? health(mc, boss) : -1;
        select(p, health >= 0 && health <= finishHealth ? 1 : 0);
        engage(mc, p, scanner, boss);
    }

    private LivingEntity spawned(Minecraft mc, LocalPlayer p, int since, String name, boolean guess) {
        LivingEntity best = null;
        double score = 0;
        for (Entity e : mc.level.getEntities(p, p.getBoundingBox().inflate(32))) {
            if (!(e instanceof LivingEntity le) || !le.isAlive() || le instanceof Player
                    || le instanceof ArmorStand || taken(mc, le)) continue;
            String label = label(mc, le);
            boolean named = name.isEmpty() ? bosses.stream().anyMatch(label::contains) && since == claimedAt
                    : label.contains(name);
            boolean fresh = seen.getOrDefault(le.getId(), age) >= since - 20;
            boolean ordinary = mobs.stream().anyMatch(label::contains);
            double value = named ? 1_000_000 : guess && fresh && (since == miniClaimedAt || !ordinary)
                    ? (ordinary ? 1 : 10_000) + le.getMaxHealth() - p.distanceTo(le) / 100 : 0;
            if (value > score) {
                score = value;
                best = le;
            }
        }
        return best;
    }

    private String label(Minecraft mc, LivingEntity le) {
        String cached = labels.get(le.getId());
        if (cached != null) return cached;
        StringBuilder label = new StringBuilder(name(le));
        for (Entity e : mc.level.getEntities(le, le.getBoundingBox().inflate(0.5, 2.5, 0.5))) {
            if (e instanceof ArmorStand && owns(mc, le, e)) label.append(' ').append(name(e));
        }
        String built = label.toString();
        labels.put(le.getId(), built);
        return built;
    }

    private String owner(Minecraft mc, LivingEntity le) {
        String cached = owners.get(le.getId());
        if (cached != null) return cached;
        List<String> tags = new ArrayList<>();
        tags.add(le.getName().getString());
        for (Entity e : mc.level.getEntities(le, le.getBoundingBox().inflate(0.5, 2.5, 0.5))) {
            if (e instanceof ArmorStand && owns(mc, le, e)) tags.add(e.getName().getString());
        }
        String found = "";
        for (String tag : tags) {
            var match = OWNER.matcher(tag.replaceAll("\u00a7.", ""));
            if (match.find()) found = match.group(1);
        }
        owners.put(le.getId(), found);
        return found;
    }

    private boolean mine(Minecraft mc, LivingEntity le) {
        String owner = owner(mc, le);
        return owner.isEmpty() || owner.equalsIgnoreCase(mc.player.getName().getString());
    }

    private boolean taken(Minecraft mc, LivingEntity le) {
        return !owner(mc, le).isEmpty() && !mine(mc, le);
    }

    private boolean wanted(Minecraft mc, LivingEntity le) {
        if (le instanceof Player || le instanceof ArmorStand || !le.isAlive()) return false;
        String name = label(mc, le);
        if (bosses.stream().anyMatch(name::contains)) return false;
        return mobs.stream().anyMatch(name::contains) && !taken(mc, le);
    }

    private void play(Minecraft mc, LocalPlayer p, WorldScanner scanner) {
        if (mc.gui.screen() instanceof MenuScreen) {
            release(mc);
            return;
        }
        if (mc.gui.screen() != null || !p.isAlive()) {
            stop(mc, "hunt stopped");
            return;
        }
        if (p.getHealth() <= 6) {
            stop(mc, "low health, you take over");
            return;
        }
        scanner.tick(mc.level, p.blockPosition(), 1200);
        if (age < cocoonUntil) {
            release(mc);
            return;
        }
        if (orbAt >= 0) {
            placeOrb(mc, p);
            return;
        }
        if (fighting) {
            fight(mc, p, scanner);
            return;
        }
        LivingEntity best = living(mc, miniId);
        if (best == null) {
            ignored.values().removeIf(until -> until < age);
            best = living(mc, targetId);
            if (best != null && (ignored.containsKey(best.getId()) || p.distanceTo(best) > 48)) best = null;
            if (best != null) {
                double d = p.distanceTo(best);
                if (d < closest - 1 || d < 4) {
                    closest = d;
                    progressAt = age;
                } else if (age - progressAt > 200) {
                    ignored.put(best.getId(), age + 600);
                    best = null;
                }
            }
        }
        if (best == null) {
            double score = Double.MAX_VALUE;
            for (Entity e : mc.level.getEntities(p, p.getBoundingBox().inflate(48))) {
                if (!(e instanceof LivingEntity le) || ignored.containsKey(le.getId()) || !wanted(mc, le)) continue;
                remember(le);
                double d = p.distanceTo(le) + (airborne(mc, le) ? 100 : 0);
                if (d < score) {
                    score = d;
                    best = le;
                }
            }
            if (best != null) {
                closest = p.distanceTo(best);
                progressAt = age;
            }
        }
        if (best != null) {
            busyAt = age;
            select(p, dynamicWeapon ? 1 : 0);
            engage(mc, p, scanner, best);
            if (walker.takeUnreachable()) {
                ignored.put(best.getId(), age + 600);
                targetId = -1;
                release(mc);
            }
            return;
        }
        List<double[]> route = AreaMemory.WAYPOINTS.isEmpty() ? spots : AreaMemory.WAYPOINTS;
        if (route.isEmpty() || age - busyAt < 10) {
            release(mc);
            return;
        }
        patrol = Math.floorMod(patrol, route.size());
        double[] go = route.get(patrol);
        walk(mc, p, scanner, go[0], go[1], go[2]);
        if (walker.takeUnreachable() || Math.hypot(go[0] - p.getX(), go[2] - p.getZ()) < 3 || age % 600 == 0) {
            patrol = nextStop(p, route);
        }
    }

    private int nextStop(LocalPlayer p, List<double[]> route) {
        List<Integer> near = new ArrayList<>();
        for (int i = 0; i < route.size(); i++) if (i != patrol && i != previous) near.add(i);
        near.sort(java.util.Comparator.comparingDouble(i ->
                Math.hypot(route.get(i)[0] - p.getX(), route.get(i)[2] - p.getZ())));
        previous = patrol;
        return near.isEmpty() ? (patrol + 1) % route.size() : near.get(random.nextInt(Math.min(3, near.size())));
    }

    private void remember(LivingEntity le) {
        if (seen.getOrDefault(le.getId(), 0) < age - 20 || !le.onGround()) return;
        for (double[] s : spots) if (Math.hypot(s[0] - le.getX(), s[2] - le.getZ()) < 6) return;
        spots.add(new double[]{le.getX(), le.getY(), le.getZ()});
        dirty = true;
    }

    private void engage(Minecraft mc, LocalPlayer p, WorldScanner scanner, LivingEntity t) {
        Vec3 center = t.getBoundingBox().getCenter();
        double floor = ground(mc, t);
        double gap = Double.isNaN(floor) ? 99 : t.getY() - floor;
        if (t.getId() != targetId) {
            targetId = t.getId();
            if (lastYs.size() > 400) {
                lastYs.clear();
                stableTicks.clear();
            }
        }
        double prevY = lastYs.getOrDefault(t.getId(), t.getY());
        double rise = t.getY() - prevY;
        lastYs.put(t.getId(), t.getY());
        boolean onFloor = gap <= 0.3;
        int stable = onFloor && rise <= 0.03 ? stableTicks.getOrDefault(t.getId(), 0) + 1 : 0;
        stableTicks.put(t.getId(), stable);
        holding = fighting && (!onFloor || stable < 6);
        if (holding) {
            release(mc);
            Look.at(p, center);
        } else if ( t.getBoundingBox().distanceToSqr(p.getEyePosition()) <= (mc.options.keyUp.isDown() ? 7.0 : 9.0) && p.hasLineOfSight(t)) {
            release(mc);
            Look.at(p, center);
            if (Look.error(p) < 45 && age >= nextClick) {
                nextClick = Math.max(nextClick, age - 1) + 20.0 / (6 + random.nextDouble() * 4);
                mc.gameMode.attack(p, t);
                p.swing(InteractionHand.MAIN_HAND);
            }
        } else if (Math.hypot(t.getX() - p.getX(), t.getZ() - p.getZ()) < 8 && Math.abs(t.getY() - p.getY()) < 1
                && p.hasLineOfSight(t) && Walker.clear(scanner.grid(), p,
                        new int[]{t.getBlockX(), p.getBlockY(), t.getBlockZ()})) {
            release(mc);
            Look.at(p, new Vec3(t.getX(), p.getEyeY() - 0.3, t.getZ()));
            mc.options.keyUp.setDown(Look.error(p) < 60);
            mc.options.keyJump.setDown(false);
            p.setSprinting(Look.error(p) < 35);
        } else {
            walk(mc, p, scanner, t.getX(), Double.isNaN(floor) ? p.getY() : floor, t.getZ());
        }
    }

    private static double ground(Minecraft mc, Entity e) {
        BlockPos pos = BlockPos.containing(e.getX(), e.getY() + 0.1, e.getZ());
        for (int i = 0; i < 24; i++) {
            BlockPos below = pos.below(i);
            var shape = mc.level.getBlockState(below).getCollisionShape(mc.level, below);
            if (!shape.isEmpty()) return below.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
        }
        return Double.NaN;
    }

    private static boolean airborne(Minecraft mc, Entity e) {
        double ground = ground(mc, e);
        return Double.isNaN(ground) || e.getY() - ground > 2.5;
    }

    private void walk(Minecraft mc, LocalPlayer p, WorldScanner scanner, double x, double y, double z) {
        walkedAt = age;
        walker.walk(mc, p, scanner, x, y, z);
    }

    Set<Integer> targets(Minecraft mc) {
        Set<Integer> ids = new HashSet<>();
        if (!playing || mc.player == null || mc.level == null) return ids;
        if (mc.level.getEntity(bossId) != null) ids.add(bossId);
        if (mc.level.getEntity(miniId) != null) ids.add(miniId);
        if (fighting) {
            ids.remove(miniId);
            ids.removeIf(id -> id != bossId);
            return ids;
        }
        for (Entity e : mc.level.getEntities(mc.player, mc.player.getBoundingBox().inflate(48))) {
            if (e instanceof LivingEntity le && wanted(mc, le)) ids.add(e.getId());
        }
        return ids;
    }

    Set<Integer> marked() {
        return playing ? marked : Set.of();
    }

    List<int[]> path() {
        return playing && age - walkedAt <= 1 ? walker.remaining() : List.of();
    }

    int target() {
        return playing ? targetId : -1;
    }

    private static LivingEntity living(Minecraft mc, int id) {
        return mc.level.getEntity(id) instanceof LivingEntity le && le.isAlive() ? le : null;
    }

    public void panicStop(Minecraft mc, String why) {
        stop(mc, why);
    }

    private void stop(Minecraft mc, String why) {
        playing = false;
        release(mc);
        say(mc, why);
    }

    private static void release(Minecraft mc) {
        mc.options.keyUp.setDown(false);
        mc.options.keyJump.setDown(false);
        mc.options.keySprint.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
        mc.options.keyDown.setDown(false);
        if (mc.player != null) mc.player.setSprinting(false);
    }

    private static String name(Entity e) {
        return clean(e.getName().getString());
    }

    private static String clean(String text) {
        return text.replaceAll("\\S*\\d\\S*", " ").replaceAll("[^\\p{L} ]", " ")
                .replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    static String type(Entity e) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()) + "|" + name(e);
    }

    private static void say(Minecraft mc, String msg) {
        if (mc.player != null) mc.player.sendOverlayMessage(Component.literal("[Eclipse] " + msg));
    }
}
