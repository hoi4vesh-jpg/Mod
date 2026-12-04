package com.example.craftassistant.storage;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class FlatRouteTest {
    @Test void goesAroundWallUsingCardinalSteps(){
        var start=new FlatRoute.Point(0,0);var goal=new FlatRoute.Point(2,0);
        Set<FlatRoute.Point> wall=Set.of(new FlatRoute.Point(1,0));
        var path=FlatRoute.find(start,p->!wall.contains(p),goal::equals,4);
        assertEquals(5,path.size());assertEquals(start,path.get(0));assertEquals(goal,path.get(4));
        for(int i=1;i<path.size();i++)assertEquals(1,Math.abs(path.get(i).x()-path.get(i-1).x())+Math.abs(path.get(i).z()-path.get(i-1).z()));
        assertFalse(path.contains(new FlatRoute.Point(1,0)));
    }
    @Test void safeProgressSegmentsApproachDistantTarget(){
        var start=new FlatRoute.Point(0,0);
        var path=FlatRoute.find(start,p->p.z()==0,p->p.x()==20,8,p->Math.abs(20-p.x()));
        assertEquals(new FlatRoute.Point(8,0),path.get(path.size()-1));
        assertTrue(FlatRoute.find(start,start::equals,p->false,8,p->Math.abs(20-p.x())).isEmpty());
    }
    @Test void refusesUnreachableOrOutOfRange(){
        var start=new FlatRoute.Point(0,0);
        assertTrue(FlatRoute.find(start,start::equals,new FlatRoute.Point(1,0)::equals,4).isEmpty());
        assertTrue(FlatRoute.find(start,p->true,new FlatRoute.Point(5,0)::equals,4).isEmpty());
    }
}
