package com.example.craftassistant.automation;

import java.util.*;

/** Short-lived hints from closed physical menus. Never a source of inventory counts. */
final class SupplyHistory<T> {
    private record Seen(Set<String> kinds,int tick) {}
    private final Map<T,Seen> seen=new HashMap<>();

    void remember(T chest,Set<String> remaining,int tick) {
        seen.put(chest,new Seen(Set.copyOf(remaining),tick));
    }

    List<T> order(List<T> candidates,Set<String> wanted,int tick){
        seen.values().removeIf(entry->tick-entry.tick()>=200);
        if(candidates.size()<2 || seen.isEmpty() || wanted.isEmpty())return candidates;
        var ready=new ArrayList<T>();
        var unseen=new ArrayList<T>();
        for(T chest:candidates){
            Seen last=seen.get(chest);
            if(last==null)unseen.add(chest);
            else if(!Collections.disjoint(wanted,last.kinds()))ready.add(chest);
        }
        ready.addAll(unseen);
        // No alternatives: allow a fresh pass in case someone just stocked a chest.
        return ready.isEmpty()?candidates:ready;
    }

    private final Map<T,Integer> lastVisit=new HashMap<>();
    void visited(T chest,int tick){lastVisit.put(chest,tick);}
    List<T> pinned(List<T> candidates,int tick){
        lastVisit.values().removeIf(t->tick-t>=400);
        var ordered=new ArrayList<>(candidates);
        ordered.sort(Comparator.comparingInt(c->lastVisit.getOrDefault(c,-1)));
        return ordered;
    }
    static boolean topUp(long available,int limit,long outstanding,int free,int alternatives,boolean satisfied){
        return alternatives>0 && !satisfied && free>=2 && outstanding>2
                && available<Math.min(limit,outstanding);
    }
    void clear(){seen.clear();lastVisit.clear();}
}
