package com.example.craftassistant.automation;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GridRepairTest {
    private List<GridRepair.Cell> grid(int... present) {
        var cells = new ArrayList<GridRepair.Cell>();
        for (int i=0;i<present.length;i++) cells.add(new GridRepair.Cell(i+1,1,64,present[i]));
        return cells;
    }

    @Test void loggedPartialOutputKeepsEveryCorrectStack() {
        var cells = grid(7,7,7,7,7,7,7,7,8);
        var plan = GridRepair.plan(cells, Map.of(10,64), 15, (s,t)->true);
        assertEquals(8,plan.crafts());
        assertEquals(8,plan.moves().size());
        for(var move:plan.moves()){
            assertEquals(10,move.sourceSlot());
            assertEquals(1,move.count());
            assertNotEquals(9,move.targetSlot());
        }
    }

    @Test void repeatedFurnaceCorrectionTrimsOneCellInsteadOfRetryingEight(){
        var cells=grid(3,3,3,3,4,3,3,3,3);
        var plan=GridRepair.plan(cells,Map.of(10,6,11,0),4,(s,t)->true,true);
        assertEquals(3,plan.crafts());
        assertEquals(List.of(new GridAllocation.Move(5,11,1)),plan.moves());
        assertEquals(4,GridRepair.plan(cells,Map.of(10,6,11,6),4,(s,t)->true,true).crafts());
    }

    @Test void noSpareIngredientTrimsOnlySurplus() {
        var plan = GridRepair.plan(grid(8,7,7,7,7,7,7,7,7), Map.of(10,0), 15, (s,t)->true);
        assertEquals(7,plan.crafts());
        assertEquals(List.of(new GridAllocation.Move(1,10,1)),plan.moves());
    }

    @Test void missingCellAndMixedQuantitiesAreRepairedExactly() {
        var cells = List.of(new GridRepair.Cell(1,2,64,5),new GridRepair.Cell(2,1,64,0));
        var plan = GridRepair.plan(cells, Map.of(10,3,11,1), 10,
                (s,t)->s==10&&t==2 || s==11&&t==1);
        assertEquals(3,plan.crafts());
        assertEquals(4,plan.moves().stream().mapToInt(GridAllocation.Move::count).sum());
        assertEquals(0,GridRepair.plan(cells,Map.of(10,64),10,(s,t)->false).crafts());
    }

    @Test void validBatchNeedsNoActionsAndEmptyGridIsNotARepair() {
        var good=GridRepair.plan(grid(6,6,6),Map.of(),21,(s,t)->false);
        assertEquals(6,good.crafts());
        assertTrue(good.moves().isEmpty());
        assertEquals(0,GridRepair.plan(grid(0,0),Map.of(10,64),21,(s,t)->true).crafts());
    }
}
