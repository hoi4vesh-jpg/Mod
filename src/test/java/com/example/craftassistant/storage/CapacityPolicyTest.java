package com.example.craftassistant.storage;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class CapacityPolicyTest {
    @Test void fullAndMismatchedSlotsGiveNoCapacity(){
        assertEquals(0,CapacityPolicy.capacity(List.of(new CapacityPolicy.Cell(true,false,true,64,64),
            new CapacityPolicy.Cell(true,false,false,1,64),new CapacityPolicy.Cell(false,true,false,0,64))));
    }
    @Test void mergesAndEmptySlotsRespectLimits(){
        assertEquals(68,CapacityPolicy.capacity(List.of(new CapacityPolicy.Cell(true,false,true,12,16),
            new CapacityPolicy.Cell(true,true,false,0,64))));
    }
}
