package com.example.craftassistant.diagnostics;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.List;

/** Local-only diagnostics; bounded in memory and on disk. */
public final class DiagnosticTrace {
    private final int capacity;
    private final ArrayDeque<String> entries = new ArrayDeque<>();
    private String previousKey;

    public DiagnosticTrace(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("capacity");
        this.capacity = capacity;
    }

    public void record(String key, String detail) {
        if (key.equals(previousKey)) return;
        previousKey = key;
        if (entries.size() == capacity) entries.removeFirst();
        entries.addLast(detail);
    }

    public List<String> snapshot() { return List.copyOf(entries); }

    public void clear() {
        entries.clear();
        previousKey = null;
    }

    public static synchronized void append(Path path, String entry, long maxBytes) throws IOException {
        if (maxBytes < 1) throw new IllegalArgumentException("maxBytes");
        byte[] bytes = entry.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > maxBytes) throw new IOException("Diagnostic entry exceeds limit");
        if (Files.exists(path) && Files.size(path) + bytes.length > maxBytes) {
            Files.move(path, path.resolveSibling(path.getFileName() + ".1"),
                    StandardCopyOption.REPLACE_EXISTING);
        }
        Files.write(path, bytes, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }
}
