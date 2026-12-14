package com.example.craftassistant.automation;

/** Counts eligible idle ticks only. A scan can take longer than the interval. */
final class SupplyPoll {
    private int interval = 60;
    private int remaining = interval;

    boolean due() {
        if (--remaining > 0) return false;
        interval = Math.min(400, interval * 2);
        remaining = interval;
        return true;
    }

    void reset() {
        remaining = interval = 60;
    }
}
