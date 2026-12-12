package com.example.craftassistant.automation;

import java.util.*;

/** One vanilla drag followed by an exact ordinary transfer of the remainder.
 * Each sequence starts and ends with an empty cursor. No client-only item changes.
 */
public final class MixedDragPlan {
    private MixedDragPlan(){}
    public record Plan(int mode,List<Integer> slots,int share,boolean returnCursor,List<StackTransferPlan.Click> rest) {
        public Plan { slots=List.copyOf(slots);rest=List.copyOf(rest); }
        public int actions(){return (mode<0?0:2+(returnCursor?1:0))+rest.size();}
    }
    public static Plan choose(int held,int limit,List<StackTransferPlan.Target> targets,boolean allowDrag){
        // Exact drags across four or more distinct cells always beat the
        // lower bound of one ordinary action per cell plus pickup.
        if(allowDrag && held>0 && held<=limit && limit<=64 && targets.size()>=4
                && targets.stream().allMatch(x->x.limit()<=64)){
            int mode=EqualDrag.mode(held,targets);
            if(mode>=0){
                int share=mode==0?held/targets.size():1;
                return new Plan(mode,targets.stream().map(StackTransferPlan.Target::slot).toList(),
                    share,held>share*targets.size(),List.of());
            }
        }
        // A 64-stack spread over nine cells leaves one on the cursor. Put it
        // directly into the cell needing eight instead of storing and re-taking it.
        if(allowDrag && targets.size()>=4 && held>=targets.size() && held<=limit && limit<=64
                && held%targets.size()==1){
            int share=held/targets.size();
            var extra=targets.stream().filter(t->t.amount()==share+1).toList();
            var slots=targets.stream().map(StackTransferPlan.Target::slot).distinct().toList();
            if(extra.size()==1 && slots.size()==targets.size() && targets.stream().allMatch(t->
                    t.present()>=0 && t.limit()<=64 && t.present()+t.amount()<=t.limit()
                    && (t.amount()==share || t.amount()==share+1))){
                return new Plan(0,slots,share,false,List.of(new StackTransferPlan.Click(false,extra.get(0).slot(),0)));
            }
        }
        var ordinary=StackTransferPlan.plan(held,limit,targets);
        Plan best=new Plan(-1,List.of(),0,false,ordinary);
        if(!allowDrag||targets.size()<2)return best;
        var ordered=new ArrayList<>(targets);
        ordered.sort(Comparator.comparingInt(StackTransferPlan.Target::amount).reversed());
        // Try the largest feasible left-drag group and then a right-drag group.
        // A left drag only works when each selected cell has enough unmet demand.
        for(int mode=0;mode<=1;mode++){
            for(int n=Math.min(held,ordered.size());n>=2;n--){
                int share=mode==0?held/n:1;
                if(share<1||ordered.subList(0,n).stream().anyMatch(x->x.amount()<share||x.present()+share>x.limit()))continue;
                var slots=ordered.subList(0,n).stream().map(StackTransferPlan.Target::slot).toList();
                Set<Integer> selected=new HashSet<>(slots);
                var remaining=new ArrayList<StackTransferPlan.Target>();
                for(var target:targets){
                    int moved=selected.contains(target.slot())?share:0;
                    if(target.amount()>moved)remaining.add(new StackTransferPlan.Target(target.slot(),target.present()+moved,target.limit(),target.amount()-moved));
                }
                int left=held-share*n;
                var rest=remaining.isEmpty()?List.<StackTransferPlan.Click>of():StackTransferPlan.plan(left,limit,remaining);
                var candidate=new Plan(mode,slots,share,left>0,rest);
                if(candidate.actions()<best.actions())best=candidate;
                // Smaller groups rarely improve this candidate and would repeat the exact search.
                break;
            }
        }
        return best;
    }
}
