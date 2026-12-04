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
    @Test void hiddenAndCustomRecipesNeverUseNativeFill() {
        assertTrue(BatchPolicy.nativeBookAllowed("minecraft", true, false, true));
        assertFalse(BatchPolicy.nativeBookAllowed("monolit_items", true, false, true));
        assertFalse(BatchPolicy.nativeBookAllowed("minecraft", false, false, true));
        assertFalse(BatchPolicy.nativeBookAllowed("minecraft", true, true, true));
        assertFalse(BatchPolicy.nativeBookAllowed("minecraft", true, false, false));
    }
    @Test void fullFurnaceBatchRequiresEightStacks() {
        assertEquals(8,BatchPolicy.slotsForFullBatch(0,512,64));
        assertEquals(6,BatchPolicy.slotsForFullBatch(128,512,64));
        assertEquals(0,BatchPolicy.slotsForFullBatch(512,512,64));
    }
    @Test void rejectsEmptyAndImpossibleNativeBatches() {
        assertFalse(BatchPolicy.validNativeBatch(0));
        assertFalse(BatchPolicy.validNativeBatch(-1));
        assertFalse(BatchPolicy.validNativeBatch(65));
    }
}
