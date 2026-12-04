package com.example.craftassistant.storage;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class IncrementalRouteTest{
 @Test void searchesAcrossTicksAndKeepsFrontier(){
  var start=new Route3D.Point(0,0,0);
  var search=new Route3D.Search(start,p->p.x()<12?List.of(new Route3D.Edge(new Route3D.Point(p.x()+1,0,0),1)):List.of(),p->p.x()==12,p->12-p.x(),100);
  assertEquals(Route3D.State.SEARCHING,search.advance(2,Long.MAX_VALUE));
  assertEquals(2,search.expanded());
  while(search.advance(2,Long.MAX_VALUE)==Route3D.State.SEARCHING){}
  assertEquals(Route3D.State.FOUND,search.state());assertEquals(13,search.result().size());
 }
 @Test void detourCanInitiallyMoveAwayFromGoal(){
  var a=new Route3D.Point(0,0,0);var b=new Route3D.Point(-1,0,0);var c=new Route3D.Point(-1,0,1);var d=new Route3D.Point(0,0,1);var e=new Route3D.Point(1,0,1);
  var map=Map.of(a,b,b,c,c,d,d,e);
  var search=new Route3D.Search(a,p->map.containsKey(p)?List.of(new Route3D.Edge(map.get(p),1)):List.of(),e::equals,p->Math.hypot(p.x()-1,p.z()-1),30);
  while(search.advance(1,Long.MAX_VALUE)==Route3D.State.SEARCHING){}
  assertEquals(List.of(a,b,c,d,e),search.result());
 }
 @Test void exhaustedAndBudgetLimitedAreDifferent(){
  var a=new Route3D.Point(0,0,0);
  var empty=new Route3D.Search(a,p->List.of(),p->false,p->0,10);
  assertEquals(Route3D.State.EXHAUSTED,empty.advance(10,Long.MAX_VALUE));
  var limited=new Route3D.Search(a,p->List.of(new Route3D.Edge(new Route3D.Point(p.x()+1,0,0),1)),p->false,p->100-p.x(),2);
  assertEquals(Route3D.State.LIMIT,limited.advance(10,Long.MAX_VALUE));
 }
}
