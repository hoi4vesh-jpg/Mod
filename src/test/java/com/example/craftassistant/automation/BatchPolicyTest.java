package com.example.craftassistant.automation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BatchPolicyTest {
    @Test void acceptsFullNativeBatchEvenForSmallerTask() {
        assertTrue(BatchPolicy.validNativeBatch(64));
        assertTrue(BatchPolicy.validNativeBatch(10));
        assertTrue(BatchPolicy.validNativeBatch(1));
    }
    @Test void singleRecipeFillUsesLocalBulkOnlyWhenUseful() {
        assertTrue(BatchPolicy.preferLocalBulk(1, 64));
        assertTrue(BatchPolicy.preferLocalBulk(1, 2));
        assertFalse(BatchPolicy.preferLocalBulk(1, 1));
        assertFalse(BatchPolicy.preferLocalBulk(32, 64));
        assertFalse(BatchPolicy.preferLocalBulk(0, 64));
    }
    @Test void intermediateRefillsUntilReserveOrUnavailable() {
        assertTrue(BatchPolicy.canRefillIntermediate(12, true, false, true));
        assertTrue(BatchPolicy.canRefillIntermediate(34, true, false, true));
        assertFalse(BatchPolicy.canRefillIntermediate(35, true, false, true));
        assertFalse(BatchPolicy.canRefillIntermediate(12, false, false, true));
        assertFalse(BatchPolicy.canRefillIntermediate(12, true, true, true));
        assertFalse(BatchPolicy.canRefillIntermediate(12, true, false, false));
    }
    @Test void onlyUnlockedExactRecipesUseNativeFill() {
        assertTrue(BatchPolicy.nativeBookAllowed("minecraft", true, false, true));
        assertFalse(BatchPolicy.nativeBookAllowed("monolit_items", true, false, true));
        assertFalse(BatchPolicy.nativeBookAllowed("monolit_items", false, false, true));
        assertFalse(BatchPolicy.nativeBookAllowed("minecraft", false, false, true));
        assertFalse(BatchPolicy.nativeBookAllowed("minecraft", true, true, true));
        assertFalse(BatchPolicy.nativeBookAllowed("minecraft", true, false, false));
    }
    @Test void fullFurnaceBatchRequiresEightStacks() {
        assertEquals(8,BatchPolicy.slotsForFullBatch(0,512,64));
        assertEquals(6,BatchPolicy.slotsForFullBatch(128,512,64));
        assertEquals(0,BatchPolicy.slotsForFullBatch(512,512,64));
    }
    @Test void wholeProducerLoadsRespectActualSlots() {
        var cobble=java.util.List.of(new BatchPolicy.RefillInput(0,0,8,64));
        assertEquals(0,BatchPolicy.fullRefillCrafts(cobble,7,64));
        assertEquals(64,BatchPolicy.fullRefillCrafts(cobble,8,64));
        assertEquals(256,BatchPolicy.fullRefillCrafts(cobble,35,64));
        assertEquals(64,BatchPolicy.fullRefillCrafts(java.util.List.of(new BatchPolicy.RefillInput(128,0,8,64)),6,64));
        assertEquals(64,BatchPolicy.fullRefillCrafts(java.util.List.of(
            new BatchPolicy.RefillInput(32,32,1,64),new BatchPolicy.RefillInput(0,0,1,64)),1,64));
        assertEquals(0,BatchPolicy.fullRefillCrafts(java.util.List.of(
            new BatchPolicy.RefillInput(0,0,1,64),new BatchPolicy.RefillInput(0,0,1,64)),1,64));
    }
    @Test void rejectsEmptyAndImpossibleNativeBatches() {
        assertFalse(BatchPolicy.validNativeBatch(0));
        assertFalse(BatchPolicy.validNativeBatch(-1));
        assertFalse(BatchPolicy.validNativeBatch(65));
    }
    @Test void anEmptyGridMustStayEmptyAfterTheLastSlotReturns() {
        int stable=0;
        for(int tick=0;tick<3;tick++)stable=BatchPolicy.stableClearTicks(stable,true);
        assertFalse(BatchPolicy.clearConfirmed(stable));
        stable=BatchPolicy.stableClearTicks(stable,false);
        assertEquals(0,stable);
        for(int tick=0;tick<5;tick++)stable=BatchPolicy.stableClearTicks(stable,true);
        assertTrue(BatchPolicy.clearConfirmed(stable));
    }
}
