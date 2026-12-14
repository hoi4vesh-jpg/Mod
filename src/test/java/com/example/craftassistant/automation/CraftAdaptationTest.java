package com.example.craftassistant.automation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CraftAdaptationTest {
    @Test void confirmedOutputSurvivesUnloadingButIsNotDoubleCounted(){
        var order=new CraftOrder(10000,11);
        assertEquals(10000,order.inventoryGoal(11));
        order.credit(64);
        assertEquals(10000,order.inventoryGoal(75));
        assertEquals(9925,order.inventoryGoal(0));
        order.credit(9925);
        assertEquals(0,order.inventoryGoal(0));
    }

    @Test void bigNativeBatchCanReachMinimumAndFinish(){
        var order=new CraftOrder(1,0);
        order.credit(64);
        assertEquals(0,order.inventoryGoal(0));
        assertEquals(1,order.inventoryGoal(64));
    }

    @Test void rollbackBudgetFollowsProgressNotLifetimeRetries(){
        var retries=new GridRetries();
        for(int next=32;next>0;next--) {
            assertTrue(retries.allow(next));
            assertTrue(retries.allow(next));
            assertFalse(retries.allow(next));
        }
        assertFalse(retries.allow(16));
        retries.reset();
        assertTrue(retries.allow(16));
    }

    @Test void observedGridProgressResetsStreakButOscillationDoesNot(){
        var retries=new GridRetries();
        // Last recorded batch: 3,0,0,0,3,0,0,0,1 becomes 3,3,0,0,3,0,0,0,1.
        assertTrue(retries.advanced(7));
        assertTrue(retries.advanced(9));
        assertTrue(retries.advanced(10));
        assertFalse(retries.advanced(7));
        assertFalse(retries.advanced(10));
        assertTrue(retries.advanced(11));
        retries.reset();
        assertFalse(retries.advanced(0));
        assertTrue(retries.advanced(1));
    }
}
