package com.example.craftassistant.automation;

/** A pause resumes only after a change followed by a quiet interval. */
public final class InventoryResumeGate {
    private final int delay;
    private String previous;
    private int quiet;
    private boolean changed;

    public InventoryResumeGate(int delay) {
        if (delay < 1) throw new IllegalArgumentException("delay");
        this.delay = delay;
    }

    public void reset(String snapshot) {
        previous = snapshot;
        quiet = 0;
        changed = false;
    }

    public boolean ready(String snapshot, boolean eligible) {
        if (!java.util.Objects.equals(previous, snapshot)) {
            previous = snapshot;
            quiet = 0;
            changed = true;
        }
        if (!eligible) {
            quiet = 0;
            return false;
        }
        return changed && ++quiet >= delay;
    }
}
