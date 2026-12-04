package com.example.craftassistant.storage;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class SurveyOrderTest {
 @Test void sweepsAlternatingStripsWithoutReturningToStart(){
  var a=new SurveyOrder.Cell(0,0,0);var b=new SurveyOrder.Cell(10,0,0);
  var c=new SurveyOrder.Cell(10,0,4);var d=new SurveyOrder.Cell(0,0,4);
  assertEquals(List.of(a,b,c,d),List.of(d,b,a,c).stream().sorted(SurveyOrder.fromCorner(0,0)).toList());
 }
}
