package com.example.craftassistant.storage;
import java.util.Comparator;
public final class SurveyOrder {
 private SurveyOrder(){}
 public record Cell(int x,int y,int z){}
 public static Comparator<Cell> fromCorner(int minX,int minZ){
  // Sweep in four-block strips, alternating the direction across each strip.
  return Comparator.<Cell>comparingInt(p->Math.floorDiv(p.z()-minZ,4))
    .thenComparingLong(p->Math.floorMod(Math.floorDiv(p.z()-minZ,4),2)==0?(long)p.x()-minX:(long)minX-p.x())
    .thenComparingInt(Cell::z).thenComparingInt(Cell::y);
 }
}
