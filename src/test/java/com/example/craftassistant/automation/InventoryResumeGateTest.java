package com.example.craftassistant.automation;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class InventoryResumeGateTest {
    @Test void noChangeNeverResumes() {
        var gate = new InventoryResumeGate(3);
        gate.reset("full");
        for (int i=0;i<20;i++) assertFalse(gate.ready("full",true));
    }

    @Test void consecutiveUnloadingRestartsCooldown() {
        var gate = new InventoryResumeGate(3);
        gate.reset("full");
        assertFalse(gate.ready("one",true));
        assertFalse(gate.ready("one",true));
        assertFalse(gate.ready("two",true));
        assertFalse(gate.ready("two",true));
        assertTrue(gate.ready("two",true));
    }

    @Test void menuOrInsufficientSpacePreventsResume() {
        var gate = new InventoryResumeGate(3);
        gate.reset("full");
        for(int i=0;i<10;i++) assertFalse(gate.ready("free",false));
        assertFalse(gate.ready("free",true));
        assertFalse(gate.ready("free",true));
        assertTrue(gate.ready("free",true));
    }
}
