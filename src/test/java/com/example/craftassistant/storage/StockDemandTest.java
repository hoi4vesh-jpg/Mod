package com.example.craftassistant.storage;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class StockDemandTest {
 @Test void aggregatesPartialStacksAcrossChests(){
  var stone=StorageRules.Category.STONE;
  var stacks=new ArrayList<StockDemand.Stack>();
  for(int i=0;i<100;i++)stacks.add(new StockDemand.Stack("stone",stone,20,64));
  assertEquals(32,StockDemand.slots(stacks).get(stone));
  var chests=List.of(new AutoLayout.Chest("main",0,0,0,27,Map.of(stone,20),null,false),new AutoLayout.Chest("overflow",1,0,0,27,Map.of(),null,false));
  assertEquals(2,AutoLayout.plan(chests,StockDemand.slots(stacks)).size());
 }
 @Test void distinctItemsAndLimitsCannotShareSlots(){
  var cat=StorageRules.Category.OTHER;
  assertEquals(4,StockDemand.slots(List.of(new StockDemand.Stack("a",cat,65,64),new StockDemand.Stack("b",cat,17,16))).get(cat));
 }
}
