package com.example.craftassistant.automation;

/** A native maximum fill may exceed the requested target but must still be a real grid. */
public final class BatchPolicy {
    private BatchPolicy() {}
    public static boolean validNativeBatch(long crafts) {
        return crafts >= 1 && crafts <= 64;
    }
}
