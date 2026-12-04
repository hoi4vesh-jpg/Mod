package com.example.craftassistant.storage;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class BatchPackingTest{
 @Test void cannotDoubleCountFreeSlots(){
  var a=new BatchPacking.Stack("a",64,64);var b=new BatchPacking.Stack("b",64,64);
  assertEquals(64,BatchPacking.fit(List.of(a,b),List.of(new BatchPacking.Stack("",0,64))));
 }
 @Test void mergesAndAccountsForItemSpecificLimits(){
  assertEquals(20,BatchPacking.fit(List.of(new BatchPacking.Stack("a",16,16),new BatchPacking.Stack("a",16,16)),
    List.of(new BatchPacking.Stack("a",12,16),new BatchPacking.Stack("",0,64))));
 }
}
