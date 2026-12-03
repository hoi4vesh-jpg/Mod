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

    public static Plan allocate(List<Source> sources, List<Cell> cells, int maximum) {
        if (cells.isEmpty() || maximum < 1) return new Plan(0, List.of());
        java.util.Set<Integer> positions = new java.util.HashSet<>();
        for (Cell cell : cells) {
            if (cell.perCraft() < 1 || cell.limit() < 1 || !positions.add(cell.slot())) return new Plan(0, List.of());
        }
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
            if (possible) return new Plan(batch, moves);
        }
        return new Plan(0, List.of());
    }
}
