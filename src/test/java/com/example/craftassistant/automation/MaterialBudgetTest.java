package com.example.craftassistant.automation;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class MaterialBudgetTest {
    private static BatchPolicy.RefillInput input(int held,int merge,int rate,int limit) {
        return new BatchPolicy.RefillInput(held,merge,rate,limit);
    }
    private final List<BatchPolicy.RefillInput> brewing=List.of(input(0,0,3,64),input(0,0,1,64));
    @Test void tenThousandBrewersDoNotConsumeRodOrResultSlots(){
        assertEquals(512,MaterialBudget.crafts(brewing,33,10000,64));
        assertEquals(64,MaterialBudget.crafts(brewing,5,10000,64));
        assertEquals(21,MaterialBudget.crafts(brewing,3,10000,64));
        assertEquals(0,MaterialBudget.crafts(brewing,2,10000,64));
        assertEquals(7,MaterialBudget.crafts(brewing,33,7,64));
    }
    @Test void mergeSpaceAndDifferentLimitsCountOnce(){
        assertEquals(21,MaterialBudget.crafts(List.of(input(60,4,3,64),input(0,0,1,64)),2,900,64));
        assertEquals(16,MaterialBudget.crafts(List.of(input(0,0,3,64),input(0,0,1,16)),3,900,16));
        assertEquals(3,MaterialBudget.crafts(List.of(input(0,0,1,1),input(0,0,1,64)),5,900,1));
        assertEquals(1,MaterialBudget.crafts(List.of(input(0,0,1,64),input(0,0,1,64)),3,1,64));
    }
    @Test void furnaceChainStillSupportsPartialGridAndExistingStacks(){
        assertEquals(56,MaterialBudget.crafts(List.of(input(0,0,9,64)),9,9000,64));
        assertEquals(64,MaterialBudget.crafts(List.of(input(64,0,9,64)),9,9000,64));
        assertEquals(0,MaterialBudget.crafts(List.of(),36,10,64));
    }
    @Test void wholeStackCannotEatAnotherInputsReservation(){
        assertFalse(MaterialBudget.canTake(2,1,0,64));
        assertTrue(MaterialBudget.canTake(3,1,0,64));
        assertTrue(MaterialBudget.canTake(2,1,64,64));
        assertFalse(MaterialBudget.canTake(2,1,63,64));
    }
}
