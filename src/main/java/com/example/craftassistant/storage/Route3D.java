package com.example.craftassistant.storage;
import java.util.*;
import java.util.function.*;
/** Bounded weighted A* with partial progress toward distant goals. */
public final class Route3D {
 private Route3D(){}
 public record Point(int x,int y,int z){}
 public record Edge(Point to,double cost){}
 private record Node(Point point,double cost,double score){}
 public static List<Point> find(Point start,Function<Point,List<Edge>> neighbors,Predicate<Point> goal,ToDoubleFunction<Point> heuristic,int budget){
  var queue=new PriorityQueue<Node>(Comparator.comparingDouble(Node::score));
  Map<Point,Double> cost=new HashMap<>();Map<Point,Point> parent=new HashMap<>();
  cost.put(start,0d);queue.add(new Node(start,0,heuristic.applyAsDouble(start)));
  Point best=start;double initial=heuristic.applyAsDouble(start),bestH=initial;
  for(int n=0;n<budget&&!queue.isEmpty();){
   var node=queue.poll();var point=node.point();if(node.cost()>cost.getOrDefault(point,Double.MAX_VALUE))continue;n++;
   double h=heuristic.applyAsDouble(point);if(h<bestH){bestH=h;best=point;}
   if(goal.test(point))return path(point,parent);
   for(var edge:neighbors.apply(point)){
    var next=edge.to();if(Math.abs(next.x()-start.x())>64||Math.abs(next.z()-start.z())>64||Math.abs(next.y()-start.y())>384)continue;
    double nc=node.cost()+edge.cost();if(nc>=cost.getOrDefault(next,Double.MAX_VALUE))continue;
    cost.put(next,nc);parent.put(next,point);queue.add(new Node(next,nc,nc+1.15*heuristic.applyAsDouble(next)));
   }
  }
  return initial-bestH>=2?path(best,parent):List.of();
 }
 private static List<Point> path(Point p,Map<Point,Point> parent){var out=new ArrayList<Point>();for(;p!=null;p=parent.get(p))out.add(p);Collections.reverse(out);return List.copyOf(out);}
}