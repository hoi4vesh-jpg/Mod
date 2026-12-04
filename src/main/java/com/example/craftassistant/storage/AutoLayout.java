package com.example.craftassistant.storage;
import java.util.*;
/** Pure deterministic allocation of categories to observed container capacities.
 * Explicit categories are immutable. Prefer dominant existing stock, then
 * nearby overflow containers; estimate demand in occupied stack slots.
 */
public final class AutoLayout {
    private AutoLayout(){}
    public record Chest(String id,int x,int y,int z,int slots,Map<StorageRules.Category,Integer> stock,StorageRules.Category fixed,boolean source){}
    public static Map<String,StorageRules.Category> plan(List<Chest> chests){
        var demand=new EnumMap<StorageRules.Category,Integer>(StorageRules.Category.class);
        for(var c:chests)c.stock().forEach((cat,n)->demand.merge(cat,n,Integer::sum));
        return plan(chests,demand);
    }
    public static Map<String,StorageRules.Category> plan(List<Chest> chests,Map<StorageRules.Category,Integer> demand){
        var result=new LinkedHashMap<String,StorageRules.Category>();
        var capacity=new EnumMap<StorageRules.Category,Integer>(StorageRules.Category.class);
        for(var c:chests){
            if(c.fixed()!=null&&!c.source()){result.put(c.id(),c.fixed());capacity.merge(c.fixed(),c.slots(),Integer::sum);}
        }
        var available=new ArrayList<>(chests.stream().filter(c->!c.source()&&c.fixed()==null).toList());
        // Largest local stock first; avoid assigning all empty/weak chests to one category.
        available.sort(Comparator.<Chest>comparingInt(c->c.stock().values().stream().mapToInt(Integer::intValue).max().orElse(0)).reversed().thenComparing(Chest::id));
        for(var cat:demand.keySet().stream().sorted(Comparator.<StorageRules.Category>comparingInt(demand::get).reversed()).toList()){
            if(capacity.getOrDefault(cat,0)>0)continue;
            var best=available.stream().max(Comparator.<Chest>comparingDouble(c->retention(c,cat)).thenComparing(Chest::id)).orElse(null);
            if(best==null)break;
            result.put(best.id(),cat);capacity.merge(cat,best.slots(),Integer::sum);available.remove(best);
        }
        while(!available.isEmpty()){
            var cat=demand.keySet().stream().filter(k->demand.get(k)>capacity.getOrDefault(k,0))
                .max(Comparator.<StorageRules.Category>comparingInt(k->demand.get(k)-capacity.getOrDefault(k,0))).orElse(null);
            if(cat==null)break;
            var anchors=chests.stream().filter(c->result.get(c.id())==cat).toList();
            var best=available.stream().min(Comparator.<Chest>comparingDouble(c->-retention(c,cat))
                .thenComparingLong(c->anchors.stream().mapToLong(a->distance(c,a)).min().orElse(0)).thenComparing(Chest::id)).orElseThrow();
            result.put(best.id(),cat);capacity.merge(cat,best.slots(),Integer::sum);available.remove(best);
        }
        return Map.copyOf(result);
    }
    public static Map<StorageRules.Category,Integer> shortages(List<Chest> chests,Map<StorageRules.Category,Integer> demand,Map<String,StorageRules.Category> layout){
        var capacity=new EnumMap<StorageRules.Category,Integer>(StorageRules.Category.class);
        for(var chest:chests){var cat=layout.get(chest.id());if(cat!=null&&!chest.source())capacity.merge(cat,chest.slots(),Integer::sum);}
        var missing=new EnumMap<StorageRules.Category,Integer>(StorageRules.Category.class);
        demand.forEach((cat,n)->{int rest=n-capacity.getOrDefault(cat,0);if(rest>0)missing.put(cat,rest);});
        return Map.copyOf(missing);
    }
    private static double retention(Chest c,StorageRules.Category cat){
        int own=c.stock().getOrDefault(cat,0);
        int competing=c.stock().entrySet().stream().filter(e->e.getKey()!=cat).mapToInt(Map.Entry::getValue).max().orElse(0);
        return own-.6*competing;
    }
    private static long distance(Chest a,Chest b){return Math.abs(a.x()-(long)b.x())+Math.abs(a.y()-(long)b.y())+Math.abs(a.z()-(long)b.z());}
}
