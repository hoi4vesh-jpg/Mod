package com.example.craftassistant.automation;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Exact PICKUP-only transfer: chooses grouped distribution or shorter two-slot paths.
 * Each path ends with an empty cursor and preserves the total number of items.
 */
public final class StackTransferPlan {
    private StackTransferPlan() {}
    public record Target(int slot, int present, int limit, int amount) {}
    public record Click(boolean source, int slot, int button) {}
    private record State(int source, int target, int cursor) {}
    private record Link(State previous, Click click) {}
    private record SplitKey(int count, int sourceLimit, int present, int limit, int amount) {}
    private static final Map<SplitKey, List<Click>> CACHE = new java.util.LinkedHashMap<>(128, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<SplitKey, List<Click>> e) { return size() > 512; }
    };

    public static List<Click> plan(int sourceCount, int sourceLimit, List<Target> targets) {
        if (sourceCount < 1 || sourceCount > sourceLimit || sourceLimit > 64 || targets.isEmpty())
            throw new IllegalArgumentException("source");
        int total = targets.stream().mapToInt(Target::amount).sum();
        if (total > sourceCount) throw new IllegalArgumentException("amount");
        var grouped = new ArrayList<Click>();
        grouped.add(new Click(true, -1, 0));
        int cursor = sourceCount;
        for (Target t : targets) {
            if (t.present() < 0 || t.limit() > 64 || t.amount() < 1 ||
                    t.present() + t.amount() > t.limit()) throw new IllegalArgumentException("target");
            if (Math.min(cursor, t.limit() - t.present()) == t.amount()) {
                grouped.add(new Click(false, t.slot(), 0));
            } else {
                for (int i = 0; i < t.amount(); i++) grouped.add(new Click(false, t.slot(), 1));
            }
            cursor -= t.amount();
        }
        if (cursor > 0) grouped.add(new Click(true, -1, 0));
        // A grouped one-item distribution is already optimal.
        if (grouped.size() <= targets.size() + 2 && targets.size() > 1) return List.copyOf(grouped);
        var separate = new ArrayList<Click>();
        int remaining = sourceCount;
        for (Target t : targets) {
            separate.addAll(shortest(remaining, sourceLimit, t));
            remaining -= t.amount();
            if (separate.size() >= grouped.size()) return List.copyOf(grouped);
        }
        return List.copyOf(separate);
    }

    private static List<Click> shortest(int count, int sourceLimit, Target target) {
        if (count < target.amount()) throw new IllegalArgumentException("amount");
        if (count == target.amount() || (count + 1) / 2 == target.amount())
            return List.of(new Click(true, -1, count == target.amount() ? 0 : 1),
                    new Click(false, target.slot(), 0));
        if (target.limit() - target.present() == target.amount())
            return List.of(new Click(true, -1, 0), new Click(false, target.slot(), 0), new Click(true, -1, 0));
        SplitKey key = new SplitKey(count, sourceLimit, target.present(), target.limit(), target.amount());
        List<Click> path;
        synchronized (CACHE) {
            path = CACHE.get(key);
            if (path == null) {
                path = List.copyOf(search(count, sourceLimit, new Target(0, target.present(), target.limit(), target.amount())));
                CACHE.put(key, path);
            }
        }
        return path.stream().map(c -> c.source() ? c : new Click(false, target.slot(), c.button())).toList();
    }

    private static List<Click> search(int count, int sourceLimit, Target target) {
        State start = new State(count, target.present(), 0);
        State goal = new State(count - target.amount(), target.present() + target.amount(), 0);
        var queue = new ArrayDeque<State>();
        Map<State, Link> links = new HashMap<>();
        queue.add(start);
        links.put(start, null);
        while (!queue.isEmpty()) {
            State state = queue.removeFirst();
            if (state.equals(goal)) {
                var path = new ArrayList<Click>();
                for (State current = goal; !current.equals(start); ) {
                    Link link = links.get(current);
                    path.add(link.click());
                    current = link.previous();
                }
                java.util.Collections.reverse(path);
                return path;
            }
            for (int s = 0; s < 2; s++) for (int button = 0; button < 2; button++) {
                boolean fromSource = s == 0;
                int slot = fromSource ? state.source() : state.target();
                int limit = fromSource ? sourceLimit : target.limit();
                int held = state.cursor();
                int moved;
                if (held == 0) {
                    moved = button == 0 ? slot : (slot + 1) / 2;
                    slot -= moved;
                    held += moved;
                } else {
                    moved = Math.min(button == 0 ? held : 1, limit - slot);
                    slot += moved;
                    held -= moved;
                }
                if (moved <= 0) continue;
                State next = fromSource ? new State(slot, state.target(), held)
                        : new State(state.source(), slot, held);
                if (links.containsKey(next)) continue;
                links.put(next, new Link(state, new Click(fromSource, fromSource ? -1 : target.slot(), button)));
                queue.addLast(next);
            }
        }
        throw new IllegalStateException("No valid transfer");
    }
}
