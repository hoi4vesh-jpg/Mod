package com.example.craftassistant.automation;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class MixedDragPlanTest {
    @Test void unevenTargetsCanUseDragAndRemainder(){
        var targets=new ArrayList<StackTransferPlan.Target>();
        for(int i=1;i<=9;i++)targets.add(new StackTransferPlan.Target(i,0,64,i==1?8:7));
        var plan=MixedDragPlan.choose(64,64,targets,true);
        assertEquals(0,plan.mode());
        assertEquals(3,plan.actions());
        assertFalse(plan.returnCursor());
        verify(64,targets,plan);
    }
    @Test void distributeSeventeenWithTwoDragsAndNoReclaim(){
        var targets=java.util.stream.IntStream.rangeClosed(1,9)
            .mapToObj(i->new StackTransferPlan.Target(i,i==1?8:7,64,i==1?1:2)).toList();
        var plan=MixedDragPlan.choose(17,64,targets,true);
        assertEquals(3,plan.actions());
        assertEquals(8,plan.extras().size());
        assertTrue(plan.rest().isEmpty());
        verify(17,targets,plan);
        verify(18,targets,MixedDragPlan.choose(18,64,targets,true));
        verify(17,targets,MixedDragPlan.choose(17,64,targets,false));
    }

    @Test void twoDragsWithSurplusReturnOnlyUnusedItems(){
        var targets=java.util.stream.IntStream.rangeClosed(1,9)
            .mapToObj(i->new StackTransferPlan.Target(i,0,64,i<5?2:1)).toList();
        var plan=MixedDragPlan.choose(17,64,targets,true);
        assertEquals(4,plan.actions());assertTrue(plan.returnCursor());
        verify(17,targets,plan);
    }
    @Test void ordinaryCanBeatAnUnevenDrag(){
        var targets=new ArrayList<StackTransferPlan.Target>();
        for(int i=1;i<=8;i++)targets.add(new StackTransferPlan.Target(i,0,64,i==1?9:7));
        var plan=MixedDragPlan.choose(64,64,targets,true);
        assertEquals(-1,plan.mode());
        verify(64,targets,plan);
    }
    @Test void exactDragDoesNotNeedExpensiveSplitSearch(){
        var targets=java.util.stream.IntStream.rangeClosed(1,9)
            .mapToObj(i->new StackTransferPlan.Target(i,0,64,7)).toList();
        var plan=MixedDragPlan.choose(64,64,targets,true);
        assertEquals(0,plan.mode());assertTrue(plan.rest().isEmpty());verify(64,targets,plan);
    }
    @Test void fallbackRemainsExactAndNeverUsesDrag(){
        var targets=List.of(new StackTransferPlan.Target(1,0,64,7),new StackTransferPlan.Target(2,0,64,12));
        var plan=MixedDragPlan.choose(64,64,targets,false);
        assertEquals(-1,plan.mode());verify(64,targets,plan);
    }
    @Test void randomPlansConserveStacks(){
        Random random=new Random(31);
        for(int trial=0;trial<100;trial++){
            int held=1+random.nextInt(64),left=held;
            var targets=new ArrayList<StackTransferPlan.Target>();
            for(int slot=1;slot<=9&&left>0;slot++){
                int amount=1+random.nextInt(left),present=random.nextInt(65-amount);
                targets.add(new StackTransferPlan.Target(slot,present,64,amount));left-=amount;
            }
            var plan=MixedDragPlan.choose(held,64,targets,true);
            verify(held,targets,plan);
            assertTrue(plan.actions()<=StackTransferPlan.plan(held,64,targets).size());
        }
    }
    private void verify(int held,List<StackTransferPlan.Target> targets,MixedDragPlan.Plan plan){
        Map<Integer,Integer> counts=new HashMap<>();
        for(var t:targets)counts.put(t.slot(),t.present());
        int source=held,cursor=0;
        if(plan.mode()>=0){
            cursor=source;source=0;
            int share=plan.mode()==0?cursor/plan.slots().size():1;
            assertEquals(plan.share(),share);
            for(int slot:plan.slots()){counts.merge(slot,share,Integer::sum);cursor-=share;}
            for(int slot:plan.extras()){assertTrue(cursor>0);counts.merge(slot,1,Integer::sum);cursor--;}
            if(plan.returnCursor()){source+=cursor;cursor=0;}
        }
        for(var click:plan.rest()){
            int count=click.source()?source:counts.get(click.slot());
            if(cursor==0){int take=click.button()==0?count:(count+1)/2;count-=take;cursor+=take;}
            else {int moved=Math.min(click.button()==0?cursor:1,64-count);count+=moved;cursor-=moved;}
            if(click.source())source=count;else counts.put(click.slot(),count);
        }
        assertEquals(0,cursor);
        assertEquals(held-targets.stream().mapToInt(StackTransferPlan.Target::amount).sum(),source);
        for(var t:targets)assertEquals(t.present()+t.amount(),counts.get(t.slot()));
    }
}
