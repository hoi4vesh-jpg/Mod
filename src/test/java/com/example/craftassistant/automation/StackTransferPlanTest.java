package com.example.craftassistant.automation;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import static org.junit.jupiter.api.Assertions.*;

class StackTransferPlanTest {
    private static int check(int count, List<StackTransferPlan.Target> targets) {
        var plan = StackTransferPlan.plan(count, 64, targets);
        Map<Integer,Integer> slots = new HashMap<>();
        Map<Integer,Integer> limits = new HashMap<>();
        slots.put(-1, count); limits.put(-1,64);
        for (var t : targets) { slots.put(t.slot(), t.present()); limits.put(t.slot(),t.limit()); }
        int cursor = 0;
        for (var c : plan) {
            int n = slots.get(c.slot());
            if (cursor == 0) {
                cursor = c.button() == 0 ? n : (n+1)/2;
                n -= cursor;
            } else {
                int move = Math.min(c.button()==0 ? cursor : 1, limits.get(c.slot())-n);
                n += move; cursor -= move;
            }
            slots.put(c.slot(),n);
        }
        assertEquals(0,cursor);
        assertEquals(count-targets.stream().mapToInt(StackTransferPlan.Target::amount).sum(), slots.get(-1));
        for (var t : targets) assertEquals(t.present()+t.amount(),slots.get(t.slot()));
        return plan.size();
    }
    @Test void fullAndHalfUseTwoClicks() {
        assertEquals(2,check(64,List.of(new StackTransferPlan.Target(1,0,64,64))));
        assertEquals(2,check(64,List.of(new StackTransferPlan.Target(1,0,64,32))));
    }
    @Test void unevenLargeTransferFasterThanRightClickSpam() {
        assertTrue(check(64,List.of(new StackTransferPlan.Target(1,0,64,50))) < 20);
        assertEquals(3,check(64,List.of(new StackTransferPlan.Target(1,50,64,14))));
    }
    @Test void groupedNineSingleItemsStillFast() {
        var targets=java.util.stream.IntStream.rangeClosed(1,9)
                .mapToObj(i->new StackTransferPlan.Target(i,0,64,1)).toList();
        assertEquals(10,check(9,targets));
        assertEquals(11,check(64,targets));
    }
    @Test void randomizedSplitsPreserveItemsAndExactAmounts() {
        var rng=new java.util.Random(2026);
        for(int i=0;i<500;i++) {
            int count=1+rng.nextInt(64), present=rng.nextInt(64);
            int want=1+rng.nextInt(Math.min(count,64-present));
            check(count,List.of(new StackTransferPlan.Target(1,present,64,want)));
        }
    }
}
