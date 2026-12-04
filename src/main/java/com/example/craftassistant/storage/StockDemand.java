package com.example.craftassistant.storage;
import java.util.*;
public final class StockDemand {
 private StockDemand(){}
 public record Stack(String key,StorageRules.Category category,int count,int limit){}
 public static Map<StorageRules.Category,Integer> slots(List<Stack> stacks){
  record Key(String id,StorageRules.Category category,int limit){}
  Map<Key,Long> totals=new HashMap<>();
  for(var s:stacks)if(s.category()!=null&&s.count()>0&&s.limit()>0)totals.merge(new Key(s.key(),s.category(),s.limit()),(long)s.count(),Long::sum);
  var result=new EnumMap<StorageRules.Category,Integer>(StorageRules.Category.class);
  totals.forEach((k,n)->result.merge(k.category(),(int)Math.min(Integer.MAX_VALUE,(n+k.limit()-1)/k.limit()),(x,y)->(int)Math.min(Integer.MAX_VALUE,(long)x+y)));
  return result;
 }
}
