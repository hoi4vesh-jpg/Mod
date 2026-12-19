package com.example.craftassistant.automation;

import com.example.craftassistant.diagnostics.InventoryEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

/** One IPN request per collected result. Only execute complete source-to-grid transactions. */
public final class RefillGate {
    public static final RefillGate MANUAL=new RefillGate();
    private WeakReference<ScreenHandler> owner=new WeakReference<>(null);
    private ItemStack[] pattern=new ItemStack[0];
    private int pending;
    private boolean armed;

    public void cancel(){pending=0;armed=false;}
    public void capture(ScreenHandler table){
        cancel();
        owner=new WeakReference<>(table);
        int size=table instanceof net.minecraft.screen.PlayerScreenHandler?4:9;
        pattern=new ItemStack[size];
        for(int i=0;i<size;i++)pattern[i]=table.getSlot(i+1).getStack().copy();
        armed=true;
    }
    public boolean request(ScreenHandler table){
        if(!armed||owner.get()!=table)return false;
        armed=false;
        pending=80;
        return true;
    }

    static int capacity(int stock,int limit,int[] present){
        int low=0,high=limit;
        while(low<high){
            int mid=(low+high+1)/2,need=0;
            for(int count:present)need+=Math.max(0,mid-count);
            if(need<=stock)low=mid;
            else high=mid-1;
        }
        return low;
    }

    public boolean canRepeat(ScreenHandler h,net.minecraft.inventory.Inventory inventory){
        if(h!=owner.get()||!h.getCursorStack().isEmpty())return false;
        var stacks=new ArrayList<ItemStack>();
        for(int i=0;i<Math.min(36,inventory.size());i++)stacks.add(inventory.getStack(i));
        return batch(h,stacks)>0;
    }

    private int batch(ScreenHandler h,List<ItemStack> sources){
        int maximum=64;
        boolean any=false;
        for(int i=0;i<pattern.length;i++){
            var wanted=pattern[i];
            var live=h.getSlot(i+1).getStack();
            if(!live.isEmpty()&&!ItemStack.canCombine(wanted,live))return 0;
            if(wanted.isEmpty())continue;
            any=true;
            int stock=0;
            for(var stack:sources){
                if(ItemStack.canCombine(stack,wanted))stock+=stack.getCount();
            }
            var counts=new java.util.ArrayList<Integer>();
            for(int j=0;j<pattern.length;j++)if(ItemStack.canCombine(wanted,pattern[j]))
                counts.add(h.getSlot(j+1).getStack().getCount());
            maximum=Math.min(maximum,capacity(stock,Math.min(wanted.getMaxCount(),h.getSlot(i+1).getMaxItemCount(wanted)),
                    counts.stream().mapToInt(Integer::intValue).toArray()));
        }
        return any?maximum:0;
    }

    public void tick(MinecraftClient c){
        if(pending<=0)return;
        var h=owner.get();
        if(c.player==null||c.interactionManager==null||h==null||h!=c.player.currentScreenHandler
                ||!(c.currentScreen instanceof net.minecraft.client.gui.screen.ingame.HandledScreen<?>)
                ||InventoryEvents.blocked()){cancel();return;}
        pending--;
        if(!h.getCursorStack().isEmpty())return; // do not touch the user's output
        var sources=new ArrayList<Integer>();
        for(var slot:h.slots)if(slot.inventory==c.player.getInventory()&&slot.getIndex()>=0&&slot.getIndex()<36
                &&slot.hasStack()&&slot.canTakeItems(c.player))sources.add(slot.id);
        int n=batch(h,sources.stream().map(i->h.getSlot(i).getStack()).toList());
        if(n==0){InventoryEvents.record("refill incomplete sync="+h.syncId);cancel();return;}
        for(int source:sources){
            var held=h.getSlot(source).getStack().copy();
            int left=held.getCount();
            var targets=new ArrayList<StackTransferPlan.Target>();
            for(int i=0;i<pattern.length&&left>0;i++){
                if(!ItemStack.canCombine(held,pattern[i]))continue;
                var cell=h.getSlot(i+1);
                int have=cell.getStack().getCount(),move=Math.min(left,n-have);
                if(move<=0)continue;
                targets.add(new StackTransferPlan.Target(i+1,have,cell.getMaxItemCount(held),move));
                left-=move;
            }
            if(targets.isEmpty())continue;
            try{
                var plan=MixedDragPlan.choose(held.getCount(),held.getMaxCount(),targets,true);
                if(plan.mode()>=0){
                    pickup(c,h,source,0);
                    drag(c,h,plan.slots(),plan.mode());
                    if(!plan.extras().isEmpty())drag(c,h,plan.extras(),1);
                    if(plan.returnCursor())pickup(c,h,source,0);
                }
                for(var op:plan.rest())pickup(c,h,op.source()?source:op.slot(),op.button());
            }catch(IllegalArgumentException|IllegalStateException failure){
                cancel();InventoryEvents.record("refill rejected "+failure);
            }finally{
                if(!h.getCursorStack().isEmpty()&&ItemStack.canCombine(held,h.getCursorStack())){
                    pickup(c,h,source,0);cancel();
                }
            }
            for(var target:targets)if(h.getSlot(target.slot()).getStack().getCount()!=target.present()+target.amount())cancel();
            InventoryEvents.record("refill sync="+h.syncId+" batch="+n+" source="+source+" moved="+(held.getCount()-left)
                    +" cursor="+h.getCursorStack()+" pending="+pending);
            return;
        }
        cancel();
    }
    private static void pickup(MinecraftClient c,ScreenHandler h,int slot,int button){
        c.interactionManager.clickSlot(h.syncId,slot,button,SlotActionType.PICKUP,c.player);
    }
    private static void drag(MinecraftClient c,ScreenHandler h,List<Integer> slots,int mode){
        for(int i=-1;i<=slots.size();i++){
            int phase=i<0?0:i==slots.size()?2:1;
            c.interactionManager.clickSlot(h.syncId,phase==1?slots.get(i):-999,
                    ScreenHandler.packQuickCraftData(phase,mode),SlotActionType.QUICK_CRAFT,c.player);
        }
    }
}
