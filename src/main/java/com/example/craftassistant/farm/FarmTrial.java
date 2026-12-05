package com.example.craftassistant.farm;

import java.util.*;

final class FarmTrial {
 static final long DURATION_NANOS=300_000_000_000L;
 private long elapsed,last=-1;
 private Map<String,Integer> previous=Map.of();
 final Map<String,Integer> picked=new TreeMap<>(),stored=new TreeMap<>();
 final Map<FarmRules.Crop,Integer> harvested=new EnumMap<>(FarmRules.Crop.class);
 final Map<String,Long> timeByActivity=new TreeMap<>();

 void tick(long now,String activity,Map<String,Integer> inventory,boolean collecting){
  if(last>=0){
   long delta=Math.min(DURATION_NANOS-elapsed,Math.max(0,now-last));
   elapsed+=delta;
   timeByActivity.merge(activity,delta,Long::sum);
   if(collecting&&delta>0)inventory.forEach((item,count)->{
    int increase=count-previous.getOrDefault(item,0);
    if(increase>0)picked.merge(item,increase,Integer::sum);
   });
  }
  previous=inventory;last=now;
 }
 void suspend(){last=-1;}
 long seconds(){return elapsed/1_000_000_000L;}
 boolean finished(){return elapsed>=DURATION_NANOS;}
}
