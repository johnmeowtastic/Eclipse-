package dev.eclipse.core.io;

import dev.eclipse.core.model.Event;
import dev.eclipse.core.model.Recording;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class TraceReader {
    private TraceReader() {}

    public static Recording read(Path file) throws IOException {
        Map<String, String> meta = new LinkedHashMap<>();
        List<Event> events = new ArrayList<>();
        try (BufferedReader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String line = r.readLine();
            if (line == null || !line.startsWith("#eclipse")) {
                throw new IOException("not an eclipse trace: " + file);
            }
            while ((line = r.readLine()) != null) {
                if (line.isEmpty()) continue;
                if (line.startsWith("#meta\t")) {
                    String[] p = line.split("\t", 3);
                    if (p.length == 3) meta.put(p[1], p[2]);
                    continue;
                }
                if (line.startsWith("#")) continue;
                try {
                    events.add(Event.decode(line));
                } catch (RuntimeException badLine) {

                }
            }
        }
        String name = file.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return new Recording(dot > 0 ? name.substring(0, dot) : name, meta, events);
    }

    public static void appendResult(Path file, long t, String outcome) throws IOException {
        Files.writeString(file, new Event.Result(t, outcome).encode() + "\n", StandardCharsets.UTF_8,
                java.nio.file.StandardOpenOption.APPEND);
    }
}
