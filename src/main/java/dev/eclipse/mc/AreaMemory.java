package dev.eclipse.mc;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.eclipse.core.nav.NavGrid;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

final class AreaMemory {
    static final Set<Long> TRAIL = ConcurrentHashMap.newKeySet();

    static final List<double[]> WAYPOINTS = new ArrayList<>();

    private final Path folder, exports;
    private CompletableFuture<Void> writing = CompletableFuture.completedFuture(null);
    private String key;
    private int age;

    AreaMemory(Path folder, Path exports) {
        this.folder = folder;
        this.exports = exports;
    }

    String key() {
        return key;
    }

    void tick(Minecraft mc, WorldScanner scanner, boolean hunting, boolean learning) {
        LocalPlayer p = mc.player;
        String now = p == null || !ExecutionGuard.automationAllowed(mc) ? null : name(mc);
        if (now == null ? key != null : !now.equals(key)) {
            save(scanner);
            key = now;
            WAYPOINTS.clear();
            scanner.reset();
            TRAIL.clear();
            if (key != null) load(scanner);
        }
        if (key == null) return;
        if (!hunting && learning) {
            scanner.tick(mc.level, p.blockPosition(), 900);
            if (p.onGround() && mc.gui.screen() == null) {
                TRAIL.add(NavGrid.pack(p.getBlockX(), p.getBlockY(), p.getBlockZ()));
            }
        }
        if (++age % 2400 == 0) save(scanner);
    }

    boolean addWaypoint(Minecraft mc, WorldScanner scanner) {
        if (key == null || mc.player == null) return false;
        WAYPOINTS.add(new double[]{mc.player.getX(), mc.player.getY(), mc.player.getZ()});
        save(scanner);
        return true;
    }

    void clearWaypoints(WorldScanner scanner) {
        WAYPOINTS.clear();
        save(scanner);
    }

    Path exportFile() {
        return key == null ? null : exports.resolve(key + ".json");
    }

    void close(WorldScanner scanner) {
        save(scanner);
        writing.join();
    }

    private static String name(Minecraft mc) {
        var local = mc.getSingleplayerServer();
        var remote = mc.getCurrentServer();
        String world = local != null ? local.getWorldData().getLevelName() : remote != null ? remote.ip : "world";
        return (world + "_" + mc.level.dimension()).replaceAll("[^A-Za-z0-9]+", "_");
    }

    void save(WorldScanner scanner) {
        if (key == null || (scanner.grid().size() == 0 && WAYPOINTS.isEmpty())) return;
        NavGrid grid = scanner.grid().copy();
        long[] trail = TRAIL.stream().mapToLong(Long::longValue).toArray();
        List<double[]> points = new ArrayList<>(WAYPOINTS);
        Path target = folder.resolve(key + ".map");
        Path points_file = folder.resolve(key + ".waypoints");
        Path spawns = folder.resolve(key + ".spots");
        Path json = exportFile();
        writing = writing.thenRunAsync(() -> {
            write(target, grid, trail);
            export(json, points_file, spawns, grid, trail, points);
        });
    }

    private static void export(Path json, Path pointsFile, Path spawns, NavGrid grid, long[] trail, List<double[]> points) {
        try {
            Files.createDirectories(json.getParent());
            Files.createDirectories(pointsFile.getParent());
            Files.write(pointsFile, points.stream().map(w -> w[0] + " " + w[1] + " " + w[2]).toList());
            StringBuilder out = new StringBuilder("{\n\"waypoints\": [");
            out.append(String.join(",", points.stream().map(w -> "[" + w[0] + "," + w[1] + "," + w[2] + "]").toList()));
            out.append("],\n\"spawns\": [");
            if (Files.exists(spawns)) {
                out.append(String.join(",", Files.readAllLines(spawns).stream()
                        .map(l -> "[" + l.trim().replace(' ', ',') + "]").toList()));
            }
            out.append("],\n\"trail\": [");
            for (int i = 0; i < trail.length; i++) out.append(i > 0 ? "," : "").append(trail[i]);
            out.append("],\n\"cells\": [");
            int[] count = {0};
            grid.forEachCell((x, y, z, cls) -> out.append(count[0]++ > 0 ? "," : "")
                    .append('[').append(x).append(',').append(y).append(',').append(z).append(',').append(cls).append(']'));
            out.append("]\n}\n");
            Files.writeString(json, out);
        } catch (IOException ex) {
            BossLearnerClient.LOG.warn("Could not export cave", ex);
        }
    }

    private void importCave(WorldScanner scanner) {
        try (InputStream stored = Files.exists(exportFile()) ? Files.newInputStream(exportFile())
                : AreaMemory.class.getResourceAsStream("/assets/eclipse/caves/" + key + ".json")) {
            if (stored == null) return;
            JsonObject cave = JsonParser.parseReader(new InputStreamReader(stored, StandardCharsets.UTF_8)).getAsJsonObject();
            for (var entry : cave.getAsJsonArray("cells")) {
                var c = entry.getAsJsonArray();
                scanner.grid().set(c.get(0).getAsInt(), c.get(1).getAsInt(), c.get(2).getAsInt(), c.get(3).getAsByte());
            }
            for (var step : cave.getAsJsonArray("trail")) TRAIL.add(step.getAsLong());
            for (var entry : cave.getAsJsonArray("waypoints")) {
                var w = entry.getAsJsonArray();
                WAYPOINTS.add(new double[]{w.get(0).getAsDouble(), w.get(1).getAsDouble(), w.get(2).getAsDouble()});
            }
            List<String> spawns = new ArrayList<>();
            for (var entry : cave.getAsJsonArray("spawns")) {
                var w = entry.getAsJsonArray();
                spawns.add(w.get(0).getAsDouble() + " " + w.get(1).getAsDouble() + " " + w.get(2).getAsDouble());
            }
            Files.createDirectories(folder);
            Path spots = folder.resolve(key + ".spots");
            if (!Files.exists(spots)) Files.write(spots, spawns);
        } catch (IOException | RuntimeException ex) {
            BossLearnerClient.LOG.warn("Could not import cave", ex);
        }
    }

    private void loadWaypoints() {
        Path file = folder.resolve(key + ".waypoints");
        if (!Files.exists(file)) return;
        try {
            for (String line : Files.readAllLines(file)) {
                String[] a = line.split(" ");
                if (a.length == 3) WAYPOINTS.add(new double[]{Double.parseDouble(a[0]), Double.parseDouble(a[1]), Double.parseDouble(a[2])});
            }
        } catch (IOException | RuntimeException ex) {
            BossLearnerClient.LOG.warn("Could not read waypoints", ex);
        }
    }

    private static void write(Path target, NavGrid grid, long[] trail) {
        try {
            Files.createDirectories(target.getParent());
            Path temp = target.resolveSibling(target.getFileName() + ".tmp");
            var cells = new ArrayList<long[]>();
            grid.forEachCell((x, y, z, cls) -> cells.add(new long[]{NavGrid.pack(x, y, z), cls}));
            try (var out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(temp))))) {
                out.writeInt(cells.size());
                for (long[] cell : cells) {
                    out.writeLong(cell[0]);
                    out.writeByte((int) cell[1]);
                }
                out.writeInt(trail.length);
                for (long step : trail) out.writeLong(step);
            }
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            BossLearnerClient.LOG.warn("Could not save area map", ex);
        }
    }

    private void load(WorldScanner scanner) {
        Path source = folder.resolve(key + ".map");
        writing.join();
        if (!Files.exists(source)) {
            importCave(scanner);
            return;
        }
        loadWaypoints();
        try (var in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(source))))) {
            NavGrid grid = scanner.grid();
            for (int i = in.readInt(); i > 0; i--) {
                long cell = in.readLong();
                grid.set(NavGrid.unpackX(cell), NavGrid.unpackY(cell), NavGrid.unpackZ(cell), in.readByte());
            }
            for (int i = in.readInt(); i > 0; i--) TRAIL.add(in.readLong());
        } catch (IOException ex) {
            BossLearnerClient.LOG.warn("Could not load area map", ex);
        }
    }
}
