package com.example.craftassistant.automation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RefilledResultTest {
    @Test void fullStandBatchCanSettleWithTheNextGridStillVisible(){
        var window=new ResultWindow();
        for(int tick=1;tick<6;tick++)assertFalse(window.refilled(64,64,64,6));
        assertTrue(window.refilled(64,64,64,6));
        window.reset();
        assertFalse(window.refilled(64,64,64,6));
    }
    @Test void partialTransferOrChangedGridCannotCreditAnotherBatch(){
        var window=new ResultWindow();
        for(int tick=0;tick<50;tick++){
            assertFalse(window.refilled(63,64,64,4));
            assertFalse(window.refilled(64,64,0,4));
            assertFalse(window.refilled(65,64,64,4));
        }
        for(int tick=0;tick<20;tick++)assertFalse(window.refilled(64,64,64-tick%2,4));
        assertFalse(window.ready(true,64,4));
    }
}
