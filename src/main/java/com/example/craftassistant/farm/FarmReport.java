package com.example.craftassistant.farm;

import java.util.Map;
import java.util.TreeMap;

final class FarmReport {
 private long elapsed, last = -1;
 private Map<String,Integer> previous = Map.of();
 final Map<String,Integer> picked = new TreeMap<>(), stored = new TreeMap<>(), harvested = new TreeMap<>();
 final Map<String,Long> timeByCrop = new TreeMap<>();

 void tick(long now, String crop, Map<String,Integer> inventory, boolean collecting) {
  if (last >= 0) {
   long delta = Math.max(0, now - last);
   elapsed += delta;
   if (crop != null) timeByCrop.merge(crop, delta, Long::sum);
   if (collecting) inventory.forEach((item, count) -> {
    int increase = count - previous.getOrDefault(item, 0);
    if (increase > 0) picked.merge(item, increase, Integer::sum);
   });
  }
  previous = inventory;
  last = now;
 }

 void suspend() { last = -1; }
 long seconds() { return elapsed / 1_000_000_000L; }
 int picked(String item) { return picked.getOrDefault(item, 0); }
}
