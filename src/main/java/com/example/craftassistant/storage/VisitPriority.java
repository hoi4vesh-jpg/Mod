package com.example.craftassistant.storage;
public final class VisitPriority {
 private VisitPriority(){}
 /** Estimate value per trip. Prefer large batches, but keep nearby small merges useful. */
 public static double score(long count,double stacks,double distance){
  if(count<=0||stacks<=0)return 0;
  return (stacks+Math.min(1,count/64.0)*.20)/(1.0+Math.max(0,distance)*.14);
 }
}
