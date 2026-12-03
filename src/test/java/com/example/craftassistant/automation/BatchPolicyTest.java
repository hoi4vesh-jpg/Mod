package com.example.craftassistant.automation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BatchPolicyTest {
    @Test void acceptsFullNativeBatchEvenForSmallerTask() {
        assertTrue(BatchPolicy.validNativeBatch(64));
        assertTrue(BatchPolicy.validNativeBatch(10));
        assertTrue(BatchPolicy.validNativeBatch(1));
    }
    @Test void rejectsEmptyAndImpossibleNativeBatches() {
        assertFalse(BatchPolicy.validNativeBatch(0));
        assertFalse(BatchPolicy.validNativeBatch(-1));
        assertFalse(BatchPolicy.validNativeBatch(65));
    }
}
