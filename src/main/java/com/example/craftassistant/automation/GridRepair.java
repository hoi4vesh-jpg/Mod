package com.example.craftassistant.automation;

import java.util.*;
import java.util.function.BiPredicate;

/** Restore an exact batch without dismantling a working grid. Slots are handler slot IDs. */
final class GridRepair {
    record Cell(int slot, int unit, int limit, int present) {}
    private static final GridAllocation.Plan NONE = new GridAllocation.Plan(0,List.of());

    static GridAllocation.Plan plan(List<Cell> cells, Map<Integer,Integer> inventory,
                                    long ceiling, BiPredicate<Integer,Integer> compatible) {
        return plan(cells,inventory,ceiling,compatible,false);
    }

    static GridAllocation.Plan plan(List<Cell> cells, Map<Integer,Integer> inventory,
                                    long ceiling, BiPredicate<Integer,Integer> compatible, boolean rollback) {
        int high=0, low=64;
        for(var c:cells) {
            if(c.unit()<1 || c.present()<0 || c.present()>c.limit())return NONE;
            high=Math.max(high,(c.present()+c.unit()-1)/c.unit());
            low=Math.min(low,c.present()/c.unit());
        }
        if(high==0 || high>ceiling)return NONE;
        var left=new LinkedHashMap<>(inventory);
        var moves=new ArrayList<GridAllocation.Move>();
        boolean full=true;
        for(var c:cells){
            int need=high*c.unit()-c.present();
            if(high*c.unit()>c.limit()){full=false;break;}
            for(var src:left.entrySet()){
                if(need==0)break;
                if(src.getValue()<1 || !compatible.test(src.getKey(),c.slot()))continue;
                int n=Math.min(need,src.getValue());
                moves.add(new GridAllocation.Move(src.getKey(),c.slot(),n));
                src.setValue(src.getValue()-n);
                need-=n;
            }
            if(need>0){full=false;break;}
        }
        // After a correction prefer trimming a single overfilled cell to replaying
        // numerous rejected single-item clicks. Preserve the upward plan if no spare slot.
        var upward=full?new GridAllocation.Plan(high,moves):NONE;
        if(full && (!rollback||low==0||moves.size()<3))return upward;
        if(low==0)return NONE;

        // A whole batch exists but there isn't enough stock to level upwards.
        // Reserve a separate empty inventory slot for each excess stack.
        moves.clear();
        var reserved=new HashSet<Integer>();
        for(var c:cells){
            int extra=c.present()-low*c.unit();
            if(extra==0)continue;
            int dest=-1;
            for(var slot:inventory.entrySet()){
                if(slot.getValue()==0 && !reserved.contains(slot.getKey())
                        && compatible.test(c.slot(),slot.getKey())){dest=slot.getKey();break;}
            }
            if(dest<0)return upward;
            reserved.add(dest);
            moves.add(new GridAllocation.Move(c.slot(),dest,extra));
        }
        return full&&moves.size()*2>=upward.moves().size()?upward:new GridAllocation.Plan(low,moves);
    }
}
