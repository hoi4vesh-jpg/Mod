package com.example.craftassistant.automation;

import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CraftFlowTest {
    @Test void idleSupplyRetriesBackOffAndResetOnProgress() {
        var poll = new SupplyPoll();
        for (int delay : new int[]{60, 120, 240, 400, 400}) {
            for (int i=1;i<delay;i++) assertFalse(poll.due());
            assertTrue(poll.due());
        }
        poll.reset();
        for (int i=1;i<60;i++) assertFalse(poll.due());
        assertTrue(poll.due());
    }

    @Test void avoidRedistributingNineReadyHalfStacks() {
        var sources=IntStream.rangeClosed(10,18).mapToObj(i->new GridAllocation.Source(i,"a","a",32)).toList();
        var cells=IntStream.rangeClosed(1,9).mapToObj(i->new GridAllocation.Cell(i,"a","a",1,64)).toList();
        var allocation=GridAllocation.allocate(sources,cells,64);
        assertEquals(32,allocation.crafts());
        assertEquals(9,allocation.moves().size());
        assertTrue(allocation.moves().stream().allMatch(move -> move.count()==32));
    }

    @Test void residualFromThreeStacksSpreadsAcrossDifferentCells() {
        var sources=List.of(new GridAllocation.Source(10,"a","a",62),new GridAllocation.Source(11,"a","a",62),
                new GridAllocation.Source(12,"a","a",11));
        var cells=IntStream.rangeClosed(1,9).mapToObj(i->new GridAllocation.Cell(i,"a","a",1,64)).toList();
        var plan=GridAllocation.allocate(sources,cells,64);
        assertEquals(15,plan.crafts());
        for(int cell=1;cell<=9;cell++){
            int target=cell;
            assertEquals(15,plan.moves().stream().filter(m->m.targetSlot()==target).mapToInt(GridAllocation.Move::count).sum());
        }
        for(var s:sources) {
            var amounts=plan.moves().stream().filter(m->m.sourceSlot()==s.slot()).mapToInt(GridAllocation.Move::count).summaryStatistics();
            assertEquals(s.count(),amounts.getSum());
            assertTrue(amounts.getMax()-amounts.getMin()<=1);
        }
    }

    @Test void mixedRecipeBalancesCobbleWithoutMixingRods(){
        var sources=List.of(new GridAllocation.Source(10,"stone","a",64),new GridAllocation.Source(11,"stone","a",17),
                new GridAllocation.Source(12,"rod","b",27));
        var cells=List.of(new GridAllocation.Cell(2,"rod","b",1,64),new GridAllocation.Cell(4,"stone","a",1,64),
                new GridAllocation.Cell(5,"stone","a",1,64),new GridAllocation.Cell(6,"stone","a",1,64));
        var plan=GridAllocation.allocate(sources,cells,64);
        assertEquals(27,plan.crafts());
        assertTrue(plan.moves().contains(new GridAllocation.Move(12,2,27)));
        assertEquals(3,plan.moves().stream().filter(m->m.sourceSlot()==10).count());
        for(int i=4;i<=6;i++){
            int cell=i;
            assertEquals(27,plan.moves().stream().filter(m->m.targetSlot()==cell).mapToInt(GridAllocation.Move::count).sum());
        }
    }

    @Test void dragPacingHonoursSettingsAndCorrections(){
        assertEquals(1,BatchPolicy.dragDelay(0,0,false));
        assertEquals(2,BatchPolicy.dragDelay(1,0,true));
        assertEquals(4,BatchPolicy.dragDelay(1,4,true));
        assertEquals(7,BatchPolicy.dragDelay(7,2,false));
    }
}
