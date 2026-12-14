package com.example.craftassistant.automation;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class SupplyHistoryTest {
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
