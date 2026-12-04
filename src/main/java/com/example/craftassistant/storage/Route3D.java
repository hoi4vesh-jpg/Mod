package com.example.craftassistant.storage;
import java.util.*;
import java.util.function.*;
/** Incremental bounded weighted A*: advance on the owning client thread. */
public final class Route3D {
 private Route3D(){}
 public record Point(int x,int y,int z){}
 public record Edge(Point to,double cost){}
 private record Node(Point point,double cost,double score){}
 public enum State{SEARCHING,FOUND,EXHAUSTED,LIMIT}
 public static final class Search{
  private final Point start;private final Function<Point,List<Edge>> neighbors;private final Predicate<Point> goal;
  private final ToDoubleFunction<Point> heuristic;private final int budget;
  private final PriorityQueue<Node> queue=new PriorityQueue<>(Comparator.comparingDouble(Node::score));
  private final Map<Point,Double> cost=new HashMap<>();private final Map<Point,Point> parent=new HashMap<>();
  private final double initial;private double bestH;private Point best;private int expanded;
  private State state=State.SEARCHING;private List<Point> result=List.of();
  public Search(Point start,Function<Point,List<Edge>> neighbors,Predicate<Point> goal,ToDoubleFunction<Point> heuristic,int budget){
   this.start=start;this.neighbors=neighbors;this.goal=goal;this.heuristic=heuristic;this.budget=Math.max(1,budget);
   initial=heuristic.applyAsDouble(start);bestH=initial;best=start;cost.put(start,0d);queue.add(new Node(start,0,initial));
  }
  public State state(){return state;}
  public int expanded(){return expanded;}
  public List<Point> result(){return result;}
  public State advance(int nodes,long maxNanos){
   if(state!=State.SEARCHING)return state;
   long began=System.nanoTime();int processed=0;
   while(!queue.isEmpty()&&expanded<budget&&processed<Math.max(1,nodes)){
    if(processed>0&&System.nanoTime()-began>=maxNanos)break;
    var node=queue.poll();processed++;var point=node.point();
    if(node.cost()>cost.getOrDefault(point,Double.MAX_VALUE))continue;
    expanded++;double h=heuristic.applyAsDouble(point);if(h<bestH){bestH=h;best=point;}
    if(goal.test(point)){result=path(point,parent);return state=State.FOUND;}
    for(var edge:neighbors.apply(point)){
     var next=edge.to();if(Math.abs(next.x()-start.x())>64||Math.abs(next.z()-start.z())>64||Math.abs(next.y()-start.y())>384)continue;
     double nc=node.cost()+edge.cost();if(nc>=cost.getOrDefault(next,Double.MAX_VALUE))continue;
     cost.put(next,nc);parent.put(next,point);queue.add(new Node(next,nc,nc+1.15*heuristic.applyAsDouble(next)));
    }
   }
   if(queue.isEmpty())state=State.EXHAUSTED;else if(expanded>=budget)state=State.LIMIT;
   if(state!=State.SEARCHING&&initial-bestH>=2)result=path(best,parent);
   return state;
  }
 }
 public static List<Point> find(Point start,Function<Point,List<Edge>> neighbors,Predicate<Point> goal,ToDoubleFunction<Point> heuristic,int budget){
  var search=new Search(start,neighbors,goal,heuristic,budget);
  while(search.advance(1024,Long.MAX_VALUE)==State.SEARCHING){}
  return search.result();
 }
 private static List<Point> path(Point p,Map<Point,Point> parent){var out=new ArrayList<Point>();for(;p!=null;p=parent.get(p))out.add(p);Collections.reverse(out);return List.copyOf(out);}
}
