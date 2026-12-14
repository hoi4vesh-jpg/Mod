package com.example.craftassistant.automation;

/** A native maximum fill may exceed the requested target but must still be a real grid. */
public final class BatchPolicy {
    private BatchPolicy() {}
    public static int dragDelay(int configured, int recovery, boolean afterDrag) {
        return Math.max(Math.max(configured, recovery), afterDrag ? 2 : 1);
    }

    public static boolean preferLocalBulk(long filled, long possible) {
        return filled == 1 && possible > 1;
    }

    /** Leave one of the 36 normal inventory slots available for result/return. */
    public static boolean canRefillIntermediate(int occupied, boolean canStoreOutput,
                                               boolean targetReached, boolean usesPickaxe) {
        return usesPickaxe && !targetReached && canStoreOutput && occupied < 35;
    }

    /** Only unlocked, visible vanilla recipes with verified output may use native fill. */
    public static boolean nativeBookAllowed(String namespace, boolean unlocked, boolean ignored, boolean exactOutput) {
        return "minecraft".equals(namespace) && unlocked && !ignored && exactOutput;
    }

    public static int slotsForFullBatch(long held, long required, int stackLimit) {
        if (stackLimit < 1) throw new IllegalArgumentException("stackLimit");
        long deficit = Math.max(0, required - held);
        return (int)Math.min(Integer.MAX_VALUE, (deficit + stackLimit - 1) / stackLimit);
    }

    public record RefillInput(long held, long mergeSpace, long perCraft, int stackLimit) {}

    /** Maximum whole grid-sized batches which fit, sharing free slots across inputs. */
    public static long fullRefillCrafts(java.util.List<RefillInput> inputs,int freeSlots,int gridLimit) {
        if(inputs.isEmpty()||freeSlots<0||gridLimit<1||gridLimit>64)return 0;
        if(inputs.stream().anyMatch(i->i.held()<0||i.mergeSpace()<0||i.perCraft()<1||i.stackLimit()<1))return 0;
        long lo=0,hi=36L*64/gridLimit;
        while(lo<hi){
            long mid=(lo+hi+1)/2,crafts=mid*gridLimit,slots=0;
            for(var i:inputs)slots+=slotsForFullBatch(i.held()+i.mergeSpace(),i.perCraft()*crafts,i.stackLimit());
            if(slots<=freeSlots)lo=mid;else hi=mid-1;
        }
        return lo*gridLimit;
    }

    public static int stableClearTicks(int previous, boolean empty) {
        return empty ? previous + 1 : 0;
    }

    public static boolean clearConfirmed(int stableTicks) {
        return stableTicks >= 5;
    }

    public static boolean validNativeBatch(long crafts) {
        return crafts >= 1 && crafts <= 64;
    }
}
