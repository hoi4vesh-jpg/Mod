package com.example.craftassistant.storage;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class Route3DTest{
 @Test void climbsAndDescends(){var a=new Route3D.Point(0,0,0);var b=new Route3D.Point(1,1,0);var c=new Route3D.Point(2,0,0);
 assertEquals(List.of(a,b,c),Route3D.find(a,p->p.equals(a)?List.of(new Route3D.Edge(b,2)):p.equals(b)?List.of(new Route3D.Edge(c,2)):List.of(),c::equals,p->Math.abs(p.x()-2),100));}
 @Test void avoidsExpensiveDirectEdge(){var a=new Route3D.Point(0,0,0);var b=new Route3D.Point(0,0,1);var c=new Route3D.Point(1,0,0);
 assertEquals(List.of(a,b,c),Route3D.find(a,p->p.equals(a)?List.of(new Route3D.Edge(c,9),new Route3D.Edge(b,1)):p.equals(b)?List.of(new Route3D.Edge(c,1)):List.of(),c::equals,p->0,100));}
 @Test void unreachableIsEmpty(){var a=new Route3D.Point(0,0,0);assertTrue(Route3D.find(a,p->List.of(),p->false,p->5,100).isEmpty());}
}