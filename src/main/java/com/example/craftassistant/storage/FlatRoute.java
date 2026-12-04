package com.example.craftassistant.storage;

import java.util.*;
import java.util.function.Predicate;

/** Bounded four-neighbor BFS. The caller supplies live collision/floor checks. */
public final class FlatRoute {
    private FlatRoute() {}
    public record Point(int x,int z) {}
    public static List<Point> find(Point start,Predicate<Point> walkable,Predicate<Point> goal,int radius) { return find(start,walkable,goal,radius,null); }
    public static List<Point> find(Point start,Predicate<Point> walkable,Predicate<Point> goal,int radius,java.util.function.ToDoubleFunction<Point> distance) {
        if(radius<1||radius>64||!walkable.test(start))return List.of();
        ArrayDeque<Point> queue=new ArrayDeque<>();
        Map<Point,Point> parent=new HashMap<>();
        queue.add(start);parent.put(start,null);
        Point best=start;double initial=distance==null?0:distance.applyAsDouble(start),bestDistance=initial;
        int[][] steps={{1,0},{-1,0},{0,1},{0,-1}};
        while(!queue.isEmpty()){
            Point current=queue.removeFirst();
            if(distance!=null){double value=distance.applyAsDouble(current);if(value<bestDistance){bestDistance=value;best=current;}}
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
        if(distance!=null&&initial-bestDistance>=3){var path=new ArrayList<Point>();for(Point pos=best;pos!=null;pos=parent.get(pos))path.add(pos);Collections.reverse(path);return List.copyOf(path);}
        return List.of();
    }
}
