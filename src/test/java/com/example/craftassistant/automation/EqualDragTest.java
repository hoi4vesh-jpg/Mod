package com.example.craftassistant.automation;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
class EqualDragTest {
    @Test void nineCellsGetSevenAndOneRemains() {
        var targets = java.util.stream.IntStream.rangeClosed(1,9)
            .mapToObj(i -> new StackTransferPlan.Target(i,0,64,7)).toList();
        assertTrue(EqualDrag.exact(64,targets));
    }
    @Test void rightDragDistributesOneEvenFromFullStack() {
        var targets=java.util.stream.IntStream.rangeClosed(1,9)
            .mapToObj(i->new StackTransferPlan.Target(i,0,64,1)).toList();
        assertEquals(1,EqualDrag.mode(64,targets));
        assertEquals(0,EqualDrag.mode(9,targets));
        assertEquals(-1,EqualDrag.mode(8,targets));
    }
    @Test void onlyExactCompatibleDistribution() {
        assertTrue(EqualDrag.exact(16,List.of(new StackTransferPlan.Target(1,4,64,8),new StackTransferPlan.Target(2,0,64,8))));
        assertFalse(EqualDrag.exact(16,List.of(new StackTransferPlan.Target(1,60,64,8),new StackTransferPlan.Target(2,0,64,8))));
        assertFalse(EqualDrag.exact(16,List.of(new StackTransferPlan.Target(1,0,64,7),new StackTransferPlan.Target(2,0,64,9))));
        assertFalse(EqualDrag.exact(16,List.of(new StackTransferPlan.Target(1,0,64,8),new StackTransferPlan.Target(1,0,64,8))));
    }
}
