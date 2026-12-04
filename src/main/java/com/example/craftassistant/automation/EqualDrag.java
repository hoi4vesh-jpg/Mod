package com.example.craftassistant.automation;

import java.util.List;

/** Vanilla left drag splits the held count evenly, preserving the remainder. */
public final class EqualDrag {
    private EqualDrag() {}
    public static boolean exact(int held, List<StackTransferPlan.Target> targets) {
        if (targets.size() < 2 || held < targets.size()) return false;
        int share = held / targets.size();
        var seen = new java.util.HashSet<Integer>();
        for (var target : targets) {
            if (!seen.add(target.slot()) || target.amount() != share
                    || target.present() < 0 || target.present() + share > target.limit()) return false;
        }
        return true;
    }
}
