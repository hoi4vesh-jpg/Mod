package com.example.craftassistant.storage;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class VisitPriorityTest{
 @Test void favorsUsefulBatchOverNearbyTrivialMerge(){assertTrue(VisitPriority.score(640,10,12)>VisitPriority.score(2,2.0/64,1));}
 @Test void equalBatchesPreferNearerChest(){assertTrue(VisitPriority.score(64,1,3)>VisitPriority.score(64,1,15));}
 @Test void noCapacityHasZeroValue(){assertEquals(0,VisitPriority.score(0,0,1));}
}