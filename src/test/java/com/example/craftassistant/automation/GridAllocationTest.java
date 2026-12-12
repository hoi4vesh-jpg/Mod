package com.example.craftassistant.automation;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class GridAllocationTest {
    private static GridAllocation.Source source(int slot, String variant, int count) {
        return new GridAllocation.Source(slot, "furnace", variant, count);
    }
    private static GridAllocation.Cell cell(int slot, String preferred, int perCraft) {
        return new GridAllocation.Cell(slot, "furnace", preferred, perCraft, 64);
    }

    @Test void nineCellsShareOneSourceWithoutOverdrawing() {
        var cells = java.util.stream.IntStream.rangeClosed(1, 9)
                .mapToObj(i -> cell(i, "a", 1)).toList();
        var plan = GridAllocation.allocate(List.of(source(10, "a", 64)), cells, 64);
        assertEquals(7, plan.crafts());
        assertEquals(63, plan.moves().stream().mapToInt(GridAllocation.Move::count).sum());
        for (int i = 1; i <= 9; i++) {
            int position = i;
            assertEquals(7, plan.moves().stream().filter(m -> m.targetSlot() == position)
                    .mapToInt(GridAllocation.Move::count).sum());
        }
    }

    @Test void differentNbtVariantsNeverMergeIntoSameCell() {
        var plan = GridAllocation.allocate(List.of(source(10, "a", 4), source(11, "b", 4)),
                List.of(cell(1, "a", 1)), 8);
        assertEquals(4, plan.crafts());
        assertEquals(List.of(new GridAllocation.Move(10, 1, 4)), plan.moves());
    }

    @Test void physicallyMatchingStacksCanCombineAcrossSources() {
        var plan = GridAllocation.allocate(List.of(source(10, "a", 3), source(11, "a", 5)),
                List.of(cell(1, "a", 1)), 8);
        assertEquals(8, plan.crafts());
        assertEquals(2, plan.moves().size());
    }

    @Test void impossibleCustomCountFailsWithoutPartialPlan() {
        var plan = GridAllocation.allocate(List.of(source(10, "a", 1), source(11, "b", 1)),
                List.of(cell(1, "a", 2)), 1);
        assertEquals(0, plan.crafts());
        assertTrue(plan.moves().isEmpty());
    }

    @Test void slotCapacityAndRequestedRemainderAreRespected() {
        var plan = GridAllocation.allocate(List.of(source(10, "a", 64)),
                List.of(new GridAllocation.Cell(1, "furnace", "a", 2, 5)), 64);
        assertEquals(2, plan.crafts());
        assertEquals(4, plan.moves().get(0).count());
        assertEquals(1, GridAllocation.allocate(List.of(source(10, "a", 64)),
                List.of(cell(1, "a", 1)), 1).crafts());
    }

    @Test void partialTierThreeBatchUsesAllWholeGroupsEvenAfterDragRejection() {
        var cells = java.util.stream.IntStream.rangeClosed(1,9).mapToObj(i->cell(i,"tier2",1)).toList();
        var stacks = List.of(source(10,"tier2",64),source(11,"tier2",64),
                source(12,"tier2",64),source(13,"tier2",7));
        for (boolean drag : List.of(true,false)) {
            var plan = GridAllocation.allocate(stacks,cells,64,drag);
            assertEquals(22,plan.crafts());
            int[] used = new int[14];
            for (var move : plan.moves()) {
                used[move.sourceSlot()] += move.count();
                used[move.targetSlot()] += move.count();
            }
            for(int i=1;i<=9;i++)assertEquals(22,used[i]);
            for(var stack:stacks)assertTrue(used[stack.slot()]<=stack.count());
            if(!drag)assertTrue(plan.moves().size()<=12);
        }
    }

    @Test void invalidDuplicateCellsAreRejected() {
        assertEquals(0, GridAllocation.allocate(List.of(source(10, "a", 64)),
                List.of(cell(1, "a", 1), cell(1, "a", 1)), 64).crafts());
    }
}
