package com.example.craftassistant.automation;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
class ExpansionTest {
 @Test void logsLeaveSpaceForPlanksAndNextStage(){
  var logs=List.of(new BatchPolicy.RefillInput(0,0,1,64));
  assertEquals(384,MaterialBudget.expansion(logs,34,87500,64,4,64,0));
  assertEquals(32,MaterialBudget.expansion(logs,5,87500,64,4,64,0));
 }
 @Test void slabsUseSixPerCraftAndAccountForPartialStacks(){
  var planks=List.of(new BatchPolicy.RefillInput(0,0,3,64));
  assertEquals(11,MaterialBudget.expansion(planks,4,100,64,6,64,2));
  assertEquals(0,MaterialBudget.expansion(planks,1,100,64,6,64,0));
 }
}
