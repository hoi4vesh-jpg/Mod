package com.example.craftassistant.storage;

import java.util.*;
import java.util.function.LongSupplier;
import java.util.function.ToDoubleFunction;

/** Score once per physical container. Keep all world reads on the client thread. */
final class AuditPass<T> {
    private final List<T> candidates;
    private final Map<T,Double> scores=new LinkedHashMap<>();
    private int index;

    AuditPass(Collection<T> candidates){this.candidates=List.copyOf(candidates);}
    int processed(){return index;}
    int size(){return candidates.size();}

    boolean advance(ToDoubleFunction<T> evaluate,LongSupplier clock) {
        long start=clock.getAsLong();
        int end=Math.min(size(),index+8);
        while(index<end) {
            T item=candidates.get(index++);
            double score=evaluate.applyAsDouble(item);
            if(score>=0)scores.put(item,score);
            if(clock.getAsLong()-start>=2_500_000L)break;
        }
        return index==size();
    }

    List<T> ordered(Set<T> temporary,Comparator<T> tieBreak){
        return scores.keySet().stream().sorted(Comparator.<T>comparingInt(p->temporary.contains(p)?1:0)
                .thenComparing(Comparator.<T>comparingDouble(scores::get).reversed())
                .thenComparing(tieBreak)).toList();
    }
}
