package com.example.craftassistant.automation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pure allocation of inventory sources into exact grid cells.
 * Recipe identity and physical stack identity are deliberately separate.
 */
public final class GridAllocation {
    private GridAllocation() {}

    public record Source(int slot, String kind, String variant, int count) {}
    public record Cell(int slot, String kind, String preferred, int perCraft, int limit) {}
    public record Move(int sourceSlot, int targetSlot, int count) {}
    public record Plan(int crafts, List<Move> moves) {
        public Plan { moves = List.copyOf(moves); }
    }

    private static Plan equalSources(List<Source> sources, List<Cell> cells, int maximum) {
        if (cells.size() < 2) return null;
        Cell first = cells.get(0);
        if (cells.stream().anyMatch(c -> !c.kind().equals(first.kind()) || c.perCraft() != first.perCraft()
                || c.limit() != first.limit() || !c.preferred().equals(first.preferred()))) return null;
        var relevant = sources.stream().filter(s -> s.kind().equals(first.kind()))
                .sorted(java.util.Comparator.comparingInt(Source::count).reversed()).toList();
        if (relevant.isEmpty() || relevant.stream().anyMatch(s -> !s.variant().equals(relevant.get(0).variant()))) return null;
        int total = relevant.stream().mapToInt(Source::count).sum();
        int n = cells.size();
        int batch = Math.min(Math.min(64, maximum), Math.min(first.limit()/first.perCraft(),total/(n*first.perCraft())));
        if (batch < 1) return null;
        int need = batch * first.perCraft();
        int[] left = relevant.stream().mapToInt(Source::count).toArray();
        int[] demand = new int[n];
        java.util.Arrays.fill(demand,need);
        var moves = new ArrayList<Move>();
        // Whole-slot transfers are optimal at full batch size.
        if (need == first.limit() || relevant.stream().filter(s -> s.count()==need).count()>=n) return null;
        for (int i=0;i<relevant.size();i++) {
            int share = left[i]/n;
            if (share == 0 || share > demand[0]) continue;
            for (int j=0;j<n;j++) {
                moves.add(new Move(relevant.get(i).slot(),cells.get(j).slot(),share));
                demand[j]-=share;
            }
            left[i]-=share*n;
        }
        // Distribute residuals round-robin. Otherwise two stacks with a
        // remainder both overfill the first cell relative to their drag share.
        int next=0, remaining=demand[0]*n;
        for(int i=0;i<left.length && remaining>0;i++) {
            int take=Math.min(remaining,left[i]);
            for(int j=0;j<take;j++){
                moves.add(new Move(relevant.get(i).slot(),cells.get(next).slot(),1));
                next=(next+1)%n;
            }
            remaining-=take;
        }
        // Combine repeated source/target portions; a drag is only chosen if
        // the resulting grouped move is still exactly representable.
        var merged = new LinkedHashMap<String,Move>();
        for(var move:moves) {
            String key=move.sourceSlot()+":"+move.targetSlot();
            var old=merged.get(key);
            merged.put(key,new Move(move.sourceSlot(),move.targetSlot(),move.count()+(old==null?0:old.count())));
        }
        return new Plan(batch,new ArrayList<>(merged.values()));
    }

    public static Plan allocate(List<Source> sources, List<Cell> cells, int maximum) {
        return allocate(sources,cells,maximum,true);
    }

    public static Plan allocate(List<Source> sources, List<Cell> cells, int maximum, boolean allowDrag) {
        if (cells.isEmpty() || maximum < 1) return new Plan(0, List.of());
        java.util.Set<Integer> positions = new java.util.HashSet<>();
        for (Cell cell : cells) {
            if (cell.perCraft() < 1 || cell.limit() < 1 || !positions.add(cell.slot())) return new Plan(0, List.of());
        }
        // Homogeneous ingredients: use an equal distribution when one stack
        // can contribute the same amount to every cell, before the general allocator.
        Plan balanced = allowDrag ? equalSources(sources, cells, maximum) : null;
        if (balanced != null) return balanced;
        // Larger demands first. Prefer exact-sized or larger physical source stacks.
        var ordered = new ArrayList<>(cells);
        ordered.sort(java.util.Comparator.comparingInt(Cell::perCraft).reversed());
        for (int batch = Math.min(64, maximum); batch > 0; batch--) {
            int[] remaining = sources.stream().mapToInt(Source::count).toArray();
            List<Move> moves = new ArrayList<>();
            boolean possible = true;
            for (Cell cell : ordered) {
                int need = cell.perCraft() * batch;
                if (need > cell.limit()) { possible = false; break; }
                Map<String, Integer> totals = new LinkedHashMap<>();
                for (int i = 0; i < sources.size(); i++) {
                    Source s = sources.get(i);
                    if (s.kind().equals(cell.kind()) && remaining[i] > 0)
                        totals.merge(s.variant(), remaining[i], Integer::sum);
                }
                String selected = totals.getOrDefault(cell.preferred(), 0) >= need ? cell.preferred() : null;
                if (selected == null) {
                    for (var entry : totals.entrySet()) {
                        if (entry.getValue() >= need &&
                                (selected == null || entry.getValue() > totals.get(selected))) selected = entry.getKey();
                    }
                }
                if (selected == null) { possible = false; break; }
                var candidates = new ArrayList<Integer>();
                for (int i = 0; i < sources.size(); i++) candidates.add(i);
                final int demand = need;
                candidates.sort(java.util.Comparator.<Integer>comparingInt(i -> remaining[i] == demand ? 0 : 1)
                        .thenComparing(java.util.Comparator.<Integer>comparingInt(i -> remaining[i]).reversed()));
                for (int i : candidates) {
                    if (need <= 0) break;
                    Source s = sources.get(i);
                    if (!s.kind().equals(cell.kind()) || !s.variant().equals(selected)) continue;
                    int count = Math.min(remaining[i], need);
                    if (count <= 0) continue;
                    moves.add(new Move(s.slot(), cell.slot(), count));
                    remaining[i] -= count;
                    need -= count;
                }
            }
            if (possible) {
                // In a mixed grid, e.g. brewing stands, the rarest ingredient
                // sets the common batch. Balance repeated groups independently
                // only when there is no large surplus requiring a costly split.
                if (allowDrag && cells.stream().map(Cell::kind).distinct().count()>1) {
                    var groups=new LinkedHashMap<String,List<Cell>>();
                    for (Cell cell:cells) groups.computeIfAbsent(cell.kind(),k->new ArrayList<>()).add(cell);
                    for (var entry:groups.entrySet()) {
                        var group=entry.getValue();
                        if(group.size()<3)continue;
                        int total=sources.stream().filter(src->src.kind().equals(entry.getKey())).mapToInt(Source::count).sum();
                        int required=group.stream().mapToInt(Cell::perCraft).sum()*batch;
                        if(total-required>=group.size())continue;
                        Plan sub=equalSources(sources,group,batch);
                        if(sub==null || sub.crafts()!=batch)continue;
                        moves.removeIf(move->group.stream().anyMatch(cell->cell.slot()==move.targetSlot()));
                        moves.addAll(sub.moves());
                    }
                }
                return new Plan(batch, moves);
            }
        }
        return new Plan(0, List.of());
    }
}
