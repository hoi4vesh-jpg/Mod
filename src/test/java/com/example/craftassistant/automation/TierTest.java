package com.example.craftassistant.automation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TierTest {
    @Test void topUpSixStacksToNineInsteadOfFetchingSixMore() {
        assertEquals(192, TierBudget.refill(384,384,9,64));
        assertEquals(128, TierBudget.refill(448,384,9,64));
        assertEquals(0, TierBudget.refill(576,384,9,64));
        assertEquals(0, TierBudget.refill(384,128,9,64));
        assertEquals(0, TierBudget.refill(384,128,9,16));
    }
    @Test void preferUsefulPartialLoadsBeforeAnyCompressionIsPossible(){
        assertEquals(64,TierBudget.refill(2,64,9,64));
        assertEquals(576,TierBudget.refill(0,896,9,64));
    }
    @Test void allResidualsRespectSpaceAndConsumerSize(){
        for(int cost=2;cost<=9;cost++) for(int held=0;held<640;held++)
            for(int slots=0;slots<=12;slots++){
                long n=TierBudget.refill(held,64L*slots,cost,64);
                assertTrue(n>=0 && n<=64*slots);
                if(n>0 && held>=cost)assertEquals(cost*64,held+n);
            }
    }
    @Test void powderMustNeverBeCollectedOrCounted(){
        var guard=new ResultWindow();
        for(int i=0;i<8;i++)assertFalse(guard.ready(false,64,4));
        for(int i=0;i<3;i++)assertFalse(guard.ready(true,64,4));
        assertTrue(guard.ready(true,64,4));
        assertFalse(guard.ready(true,63,4));
        assertFalse(guard.ready(true,0,4));
    }
}
