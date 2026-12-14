package com.example.craftassistant.automation;

import java.util.List;

/** Share the 36 ordinary inventory slots across the entire recipe, including a result slot.
 * Existing items are counted separately from the space left in compatible partial stacks.
 */
final class MaterialBudget {
    private MaterialBudget(){}
    static long crafts(List<BatchPolicy.RefillInput> inputs,int free,long demand,int grid){
        if(inputs.isEmpty()||free<1||demand<1||grid<1)return 0;
        long lo=0,hi=Math.min(36L*64,demand);
        while(lo<hi){
            long mid=(lo+hi+1)/2;
            long slots=1;
            for(var i:inputs){
                slots+=BatchPolicy.slotsForFullBatch(i.held()+i.mergeSpace(),mid*i.perCraft(),i.stackLimit());
            }
            if(slots<=free)lo=mid;
            else hi=mid-1;
        }
        // Avoid half-loads between sources when the order spans multiple inventories.
        return lo<demand && lo>=grid ? lo/grid*grid : lo;
    }

    // Reserve room for the expanding output and two downstream stacks.
    // Count both inputs and outputs so a partly consumed source need not vanish.
    static long expansion(List<BatchPolicy.RefillInput> inputs,int free,long demand,int grid,
                          int yieldCount,int limit,long merge){
        if(free<1||grid<1||yieldCount<1||limit<1)return 0;
        long lo=0,hi=Math.min(demand,36L*64);
        int reserve=Math.min(2,Math.max(0,free-2));
        while(lo<hi){
            long n=(lo+hi+1)/2;
            long slots=reserve+BatchPolicy.slotsForFullBatch(merge,n*yieldCount,limit);
            for(var i:inputs)slots+=BatchPolicy.slotsForFullBatch(i.held()+i.mergeSpace(),n*i.perCraft(),i.stackLimit());
            if(slots<=free)lo=n;else hi=n-1;
        }
        return lo<demand&&lo>=grid?lo/grid*grid:lo;
    }

    static boolean canTake(int free,int reservedForOthers,long mergeSpace,int incoming){
        return free >= 1 + reservedForOthers + (incoming>mergeSpace?1:0);
    }
}
