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
        assertEquals(ResourceSource.ALL, ResourceSource.PICKAXE.next());
        assertEquals(ResourceSource.CONTAINERS, ResourceSource.ALL.next());
        assertEquals(ResourceSource.ALL, ResourceSource.parse("ALL"));
    }
    @Test void sourceOrderAndMovementPolicy() {
        assertEquals(ResourceSource.PICKAXE, ResourceSource.ALL.firstSource());
        assertEquals(ResourceSource.PICKAXE, ResourceSource.PICKAXE.firstSource());
        assertEquals(ResourceSource.CONTAINERS, ResourceSource.CONTAINERS.firstSource());
        assertTrue(ResourceSource.ALL.followsPickaxeWithContainers());
        assertFalse(ResourceSource.PICKAXE.followsPickaxeWithContainers());
        assertFalse(ResourceSource.PICKAXE.usesContainers());
        assertTrue(ResourceSource.ALL.usesContainers());
    }
    @Test void onlyLearnedStorageIsAccepted() {
        assertTrue(ResourceSource.matchesStorage("Хранилище кирки", 6, "Хранилище кирки", 6));
        assertFalse(ResourceSource.matchesStorage("", 6, "Хранилище кирки", 6));
        assertFalse(ResourceSource.matchesStorage("Хранилище кирки", 6, "Улучшения", 6));
        assertFalse(ResourceSource.matchesStorage("Хранилище кирки", 6, "Хранилище кирки", 3));
        assertFalse(ResourceSource.matchesStorage("Хранилище кирки", 0, "Хранилище кирки", 0));
    }
}
