package com.example.craftassistant.automation;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class SupplyHistoryTest {
    @Test void partialStacksAndAsymmetricGrid(){
        for(int stock=0;stock<=576;stock++)assertEquals(stock/9,RefillGate.capacity(stock,64,new int[9]));
        assertEquals(5,RefillGate.capacity(12,64,new int[]{3,0,0}));
        assertEquals(0,RefillGate.capacity(1,64,new int[]{20,0,0}));
        assertEquals(1,RefillGate.capacity(32,1,new int[]{0,0}));
    }
    @Test void hopperCannotMonopolizeLargeOrders(){
        var h=new SupplyHistory<Integer>();
        var chests=List.of(1,2,3);
        h.visited(1,12);
        assertEquals(List.of(2,3,1),h.pinned(chests,20));
        h.visited(2,30);
        assertEquals(List.of(3,1,2),h.pinned(chests,35));
        assertEquals(chests,h.pinned(chests,500));
        assertTrue(SupplyHistory.topUp(6,64,10000,29,1,false));
        assertFalse(SupplyHistory.topUp(64,64,10000,29,1,false));
        assertFalse(SupplyHistory.topUp(6,64,1,29,1,false));
        assertFalse(SupplyHistory.topUp(6,64,10000,1,1,false));
        assertFalse(SupplyHistory.topUp(6,64,10000,29,0,false));
        assertFalse(SupplyHistory.topUp(6,64,10000,29,1,true));
    }
    @Test void preferStockAndSkipJustEmptiedContainersUntilRefresh(){
        var history=new SupplyHistory<Integer>();
        var chests=List.of(1,2,3,4);
        history.remember(1,Set.of(),20);
        history.remember(2,Set.of("stone"),21);
        history.remember(4,Set.of("rod"),23);
        assertEquals(List.of(4,3),history.order(chests,Set.of("rod"),40));
        assertEquals(List.of(2,3),history.order(chests,Set.of("stone"),40));
        assertEquals(chests,history.order(chests,Set.of("rod"),240));
    }
    @Test void refreshAndSoleCandidateRemainReachable(){
        var history=new SupplyHistory<Integer>();
        history.remember(1,Set.of(),3);
        assertEquals(List.of(1),history.order(List.of(1),Set.of("rod"),4));
        history.clear();
        assertEquals(List.of(1,2),history.order(List.of(1,2),Set.of("rod"),4));
    }
}
