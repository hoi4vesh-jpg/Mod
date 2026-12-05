package com.example.craftassistant.storage;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class MotionSteeringTest{
     @Test void allowsCardinalDropsOfUpToThreeBlocks() {
        for(int blocks=1;blocks<=3;blocks++)assertTrue(WarehouseWalk.heightAllowed(-16*blocks,false));
        assertFalse(WarehouseWalk.heightAllowed(-49,false));
        assertFalse(WarehouseWalk.heightAllowed(-16,true));
        assertFalse(WarehouseWalk.heightAllowed(17,false));
    }

@Test void shortestTurnAcrossAngleBoundary(){assertEquals(185f,MotionSteering.turn(175,-175,16));assertEquals(-185f,MotionSteering.turn(-175,175,16));}
 @Test void turningIsBounded(){assertEquals(16f,MotionSteering.turn(0,90,16));}
 @Test void onlyAcceptSafePassedWaypoint(){assertTrue(MotionSteering.passed(1.1,.1,0,0,1,0));assertFalse(MotionSteering.passed(1.1,.7,0,0,1,0));assertFalse(MotionSteering.passed(.8,0,0,0,1,0));}
}