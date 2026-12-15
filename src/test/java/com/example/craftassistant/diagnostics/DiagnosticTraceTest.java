package com.example.craftassistant.diagnostics;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DiagnosticTraceTest {
    @org.junit.jupiter.api.Test void ipnLogIsScoped(){
        org.junit.jupiter.api.Assertions.assertTrue(InventoryEvents.source("Inventory Profiles Next"));
        org.junit.jupiter.api.Assertions.assertTrue(InventoryEvents.source("org.anti_ad.mc.ipnext.event.AutoRefillHandler"));
        org.junit.jupiter.api.Assertions.assertFalse(InventoryEvents.source("net.minecraft.client.ChatHud"));
    }
    @TempDir Path temp;

    @Test void keepsRecentTransitionsAndDeduplicatesConsecutiveStates() {
        DiagnosticTrace trace = new DiagnosticTrace(2);
        trace.record("A", "first");
        trace.record("A", "duplicate");
        trace.record("B", "second");
        assertEquals(List.of("first", "second"), trace.snapshot());
        trace.record("A", "third");
        assertEquals(List.of("second", "third"), trace.snapshot());
    }

    @Test void clearResetsDeduplication() {
        DiagnosticTrace trace = new DiagnosticTrace(1);
        trace.record("A", "first");
        trace.clear();
        assertTrue(trace.snapshot().isEmpty());
        trace.record("A", "new task");
        assertEquals(List.of("new task"), trace.snapshot());
    }

    @Test void rotatesAtUtf8ByteLimitWithoutLosingNewestEntry() throws IOException {
        Path path = temp.resolve("diagnostics.log");
        DiagnosticTrace.append(path, "аб", 5);
        DiagnosticTrace.append(path, "x", 5);
        assertEquals("абx", Files.readString(path));
        DiagnosticTrace.append(path, "next", 5);
        assertEquals("next", Files.readString(path));
        assertEquals("абx", Files.readString(temp.resolve("diagnostics.log.1")));
    }

    @Test void rejectsOversizeEntryWithoutOverwritingExistingLog() throws IOException {
        Path path = temp.resolve("diagnostics.log");
        DiagnosticTrace.append(path, "ok", 4);
        assertThrows(IOException.class, () -> DiagnosticTrace.append(path, "12345", 4));
        assertEquals("ok", Files.readString(path));
    }
}
