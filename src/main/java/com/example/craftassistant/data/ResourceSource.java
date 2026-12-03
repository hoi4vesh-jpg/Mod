package com.example.craftassistant.data;

/** Persisted resource source, with conservative migration for older configs. */
public enum ResourceSource {
    CONTAINERS, PICKAXE, ALL;

    public static ResourceSource parse(String value) {
        return "PICKAXE".equals(value) ? PICKAXE : "ALL".equals(value) ? ALL : CONTAINERS;
    }

    public ResourceSource next() {
        return switch (this) { case CONTAINERS -> PICKAXE; case PICKAXE -> ALL; case ALL -> CONTAINERS; };
    }

    public boolean usesPickaxe() { return this != CONTAINERS; }
    public boolean usesContainers() { return this != PICKAXE; }

    public ResourceSource firstSource() {
        return usesPickaxe() ? PICKAXE : CONTAINERS;
    }

    public boolean followsPickaxeWithContainers() {
        return this == ALL;
    }

    /** Exact, explicitly learned title and row count; do not guess at server menus. */
    public static boolean matchesStorage(String expected, int expectedRows, String actual, int actualRows) {
        return expected != null && !expected.isBlank() && expected.equals(actual)
                && expectedRows >= 1 && expectedRows <= 6 && expectedRows == actualRows;
    }
}
