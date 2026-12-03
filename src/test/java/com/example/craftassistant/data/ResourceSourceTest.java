package com.example.craftassistant.data;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ResourceSourceTest {
    @Test void oldAndUnknownConfigDefaultsToContainers() {
        assertEquals(ResourceSource.CONTAINERS, ResourceSource.parse(null));
        assertEquals(ResourceSource.CONTAINERS, ResourceSource.parse(""));
        assertEquals(ResourceSource.CONTAINERS, ResourceSource.parse("unknown"));
    }
    @Test void persistedPickaxeAndToggle() {
        assertEquals(ResourceSource.PICKAXE, ResourceSource.parse("PICKAXE"));
        assertEquals(ResourceSource.PICKAXE, ResourceSource.CONTAINERS.next());
        assertEquals(ResourceSource.CONTAINERS, ResourceSource.PICKAXE.next());
    }
    @Test void onlyLearnedStorageIsAccepted() {
        assertTrue(ResourceSource.matchesStorage("Хранилище кирки", 6, "Хранилище кирки", 6));
        assertFalse(ResourceSource.matchesStorage("", 6, "Хранилище кирки", 6));
        assertFalse(ResourceSource.matchesStorage("Хранилище кирки", 6, "Улучшения", 6));
        assertFalse(ResourceSource.matchesStorage("Хранилище кирки", 6, "Хранилище кирки", 3));
        assertFalse(ResourceSource.matchesStorage("Хранилище кирки", 0, "Хранилище кирки", 0));
    }
}
