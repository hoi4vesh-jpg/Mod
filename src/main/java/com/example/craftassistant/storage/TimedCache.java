package com.example.craftassistant.storage;
import java.util.*;
import java.util.function.LongSupplier;
public final class TimedCache<K,V>{
 public static final long TTL_MS=1200000L;
 private record Entry<V>(V value,long time){}
 private final Map<K,Entry<V>> entries=new HashMap<>();
 private final LongSupplier clock;
 public TimedCache(LongSupplier clock){this.clock=clock;}
 public void put(K key,V value){entries.put(key,new Entry<>(value,clock.getAsLong()));}
 public V get(K key){var e=entries.get(key);if(e==null)return null;long age=clock.getAsLong()-e.time();if(age<0||age>=TTL_MS){entries.remove(key);return null;}return e.value();}
 public void remove(K key){entries.remove(key);}
 public void clear(){entries.clear();}
 public int size(){for(var key:new ArrayList<>(entries.keySet()))get(key);return entries.size();}
}