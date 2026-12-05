package com.example.craftassistant.storage;

/** Conservative overlap with the standing player's vanilla item collection box. */
public final class PickupReach {
    private PickupReach() {}
    public static boolean overlaps(double x,double y,double z,double itemX,double itemY,double itemZ) {
        return Math.abs(x-itemX)<=1.24 && Math.abs(z-itemZ)<=1.24 && itemY>=y-.48 && itemY<=y+2.20;
    }
}
