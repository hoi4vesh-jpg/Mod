package com.example.craftassistant.storage;

import java.util.*;
import java.util.function.Predicate;

/** Bounded four-neighbor BFS. The caller supplies live collision/floor checks. */
public final class FlatRoute {
    private FlatRoute() {}
    public record Point(int x,int z) {}
    public static List<Point> find(Point start,Predicate<Point> walkable,Predicate<Point> goal,int radius) {
        if(radius<1||radius>32||!walkable.test(start))return List.of();
        ArrayDeque<Point> queue=new ArrayDeque<>();
        Map<Point,Point> parent=new HashMap<>();
        queue.add(start);parent.put(start,null);
        int[][] steps={{1,0},{-1,0},{0,1},{0,-1}};
        while(!queue.isEmpty()){
            Point current=queue.removeFirst();
            if(goal.test(current)){
                List<Point> path=new ArrayList<>();
                for(Point pos=current;pos!=null;pos=parent.get(pos))path.add(pos);
                Collections.reverse(path);return List.copyOf(path);
            }
            for(int[] step:steps){
                Point next=new Point(current.x()+step[0],current.z()+step[1]);
                if(Math.abs(next.x()-start.x())>radius||Math.abs(next.z()-start.z())>radius
                    ||parent.containsKey(next)||!walkable.test(next))continue;
                parent.put(next,current);queue.addLast(next);
            }
        }
        return List.of();
    }
}
