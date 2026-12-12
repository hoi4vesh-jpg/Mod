package com.example.craftassistant.storage;

import java.util.*;
import java.util.function.Predicate;

/** Strictly descending destination rank prevents redistribution cycles.
 * Snapshot plans are advisory: the executor must still verify live capacity.
 */
public final class ConsolidationPolicy {
    private ConsolidationPolicy(){}
    public record Stack(String key,int count,int limit,boolean movable){}
    public record Container(String id,int rank,List<Stack> stacks){}
    public record Move(String source,String target,String key,int count){}
    public static long capacity(List<Stack> stacks,Stack wanted){
        long total=0;
        for(var s:stacks){
            if(s.count()==0)total+=wanted.limit();
            else if(s.key().equals(wanted.key()))total+=Math.max(0,Math.min(s.limit(),wanted.limit())-s.count());
        }
        return total;
    }
    public static Optional<Move> choose(List<Container> containers,Predicate<Move> allowed){
        var ordered=containers.stream().sorted(Comparator.comparingInt(Container::rank).thenComparing(Container::id)).toList();
        for(var target:ordered){
            Set<String> partial=new HashSet<>();
            boolean empty=false;
            for(var slot:target.stacks()){
                if(slot.count()==0)empty=true;
                else if(slot.count()<slot.limit())partial.add(slot.key());
            }
            if(!empty&&partial.isEmpty())continue;
            final boolean hasSpace=empty;
            for(int i=ordered.size()-1;i>=0;i--){
                var source=ordered.get(i);
                if(source.rank()<=target.rank())continue;
                // Fill compatible partial stacks first, then empty cells.
                var candidates=source.stacks().stream().filter(s->s.movable()&&s.count()>0&&(hasSpace||partial.contains(s.key())))
                    .sorted(Comparator.<Stack>comparingInt(s->partial.contains(s.key())?0:1)
                    .thenComparing(Comparator.comparingInt(Stack::count).reversed())).toList();
                for(var stack:candidates){
                    if(capacity(target.stacks(),stack)<stack.count())continue;
                    var move=new Move(source.id(),target.id(),stack.key(),stack.count());
                    if(allowed.test(move))return Optional.of(move);
                }
            }
        }
        return Optional.empty();
    }
}
