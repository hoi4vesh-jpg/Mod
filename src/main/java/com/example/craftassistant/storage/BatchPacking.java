package com.example.craftassistant.storage;
import java.util.*;
/** Simulate shared slots: one empty cell cannot be promised to multiple item types. */
public final class BatchPacking{
 private BatchPacking(){}
 public record Stack(String key,int count,int limit){}
 public static long fit(List<Stack> held,List<Stack> stored){
  var slots=new ArrayList<>(stored);long moved=0;
  for(var item:held){
   if(item.count()<=0||item.limit()<1)continue;
   int remaining=item.count();
   for(int pass=0;pass<2&&remaining>0;pass++)for(int i=0;i<slots.size()&&remaining>0;i++){
    var slot=slots.get(i);
    if(pass==0&&(slot.count()==0||!slot.key().equals(item.key())))continue;
    if(pass==1&&slot.count()!=0)continue;
    int limit=slot.count()==0?item.limit():Math.min(item.limit(),slot.limit());
    int n=Math.min(remaining,Math.max(0,limit-slot.count()));
    if(n>0){slots.set(i,new Stack(item.key(),slot.count()+n,limit));remaining-=n;moved+=n;}
   }
  }
  return moved;
 }
}
