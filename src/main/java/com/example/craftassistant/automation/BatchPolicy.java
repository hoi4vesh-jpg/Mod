package com.example.craftassistant.automation;

/** A native maximum fill may exceed the requested target but must still be a real grid. */
public final class BatchPolicy {
    private BatchPolicy() {}
    public static boolean preferLocalBulk(long filled, long possible) {
        return filled == 1 && possible > 1;
    }

    /** Leave one of the 36 normal inventory slots available for result/return. */
    public static boolean canRefillIntermediate(int occupied, boolean canStoreOutput,
                                               boolean targetReached, boolean usesPickaxe) {
        return usesPickaxe && !targetReached && canStoreOutput && occupied < 35;
    }

    /** Hidden/custom server recipes are deliberately placed using the saved grid. */
    public static boolean nativeBookAllowed(String namespace, boolean unlocked, boolean ignored, boolean exactOutput) {
        return "minecraft".equals(namespace) && unlocked && !ignored && exactOutput;
    }

    public static int slotsForFullBatch(long held, long required, int stackLimit) {
        if (stackLimit < 1) throw new IllegalArgumentException("stackLimit");
        long deficit = Math.max(0, required - held);
        return (int)Math.min(Integer.MAX_VALUE, (deficit + stackLimit - 1) / stackLimit);
    }

    public static boolean validNativeBatch(long crafts) {
        return crafts >= 1 && crafts <= 64;
    }
}
