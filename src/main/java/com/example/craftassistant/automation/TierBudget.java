package com.example.craftassistant.automation;

/** Top up a homogeneous consumer to one full shift-craft, or compress its
 * available inputs now when an extra trip cannot finish that batch. */
final class TierBudget {
    private TierBudget(){}
    static long refill(long held,long capacity,int perCraft,int limit){
        long gap=Math.max(0,(long)perCraft*limit-held);
        if(held>=perCraft && gap>capacity)return 0;
        return Math.min(capacity,gap);
    }
}
