package com.example.craftassistant.automation;

import java.util.List;

/** Vanilla left drag splits the held count evenly, preserving the remainder. */
public final class EqualDrag {
    private EqualDrag() {}
    /** Return vanilla drag mode 0 (equal), 1 (one each), or -1. */
    public static int mode(int held,List<StackTransferPlan.Target> targets) {
        if(exact(held,targets))return 0;
        if(targets.size()<2||held<targets.size())return -1;
        var seen=new java.util.HashSet<Integer>();
        for(var target:targets)if(!seen.add(target.slot())||target.amount()!=1||target.present()<0||target.present()>=target.limit())return -1;
        return 1;
    }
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
