package dev.eclipse.core.io;

import dev.eclipse.core.model.Event;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicLong;

public final class TraceWriter implements AutoCloseable {
    public static final String MAGIC = "#eclipse\t1";
    private static final Event POISON = new Event.Result(-1, "POISON");

    private final BlockingQueue<Event> queue = new ArrayBlockingQueue<>(1 << 16);
    private final AtomicLong dropped = new AtomicLong();
    private final BufferedWriter out;
    private final Thread thread;
    private volatile IOException failure;

    public TraceWriter(Path file, Map<String, String> meta) throws IOException {
        if (file.getParent() != null) Files.createDirectories(file.getParent());
        out = Files.newBufferedWriter(file, StandardCharsets.UTF_8);
        out.write(MAGIC + "\n");
        for (Map.Entry<String, String> e : meta.entrySet()) {
            out.write("#meta\t" + e.getKey() + "\t" + e.getValue().replace('\t', ' ').replace('\n', ' ') + "\n");
        }
        out.flush();
        thread = new Thread(this::run, "eclipse-writer");
        thread.setDaemon(true);
        thread.start();
    }

    public void offer(Event e) {
        if (!queue.offer(e)) dropped.incrementAndGet();
    }

    public long dropped() { return dropped.get(); }

    public IOException failure() { return failure; }

    private void run() {
        try {
            while (true) {
                Event e = queue.take();
                if (e == POISON) break;
                out.write(e.encode());
                out.write('\n');
                if (queue.isEmpty()) out.flush();
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } catch (IOException ex) {
            failure = ex;
        } finally {
            try {
                out.flush();
                out.close();
            } catch (IOException ex) {
                if (failure == null) failure = ex;
            }
        }
    }

    @Override
    public void close() {
        try {
            queue.put(POISON);
            thread.join(5000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
