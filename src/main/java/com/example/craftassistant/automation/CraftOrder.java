package com.example.craftassistant.automation;

/** A target includes initial stock. Confirmed final output stays credited after unloading. */
final class CraftOrder {
    private final int requested;
    private long outstanding;

    CraftOrder(int requested,long initial){
        this.requested=requested;
        outstanding=Math.max(0,requested-initial);
    }
    void credit(long count){outstanding=Math.max(0,outstanding-count);}
    long outstanding(){return outstanding;}
    int inventoryGoal(long live){return (int)Math.min(requested,live+outstanding);}
}
