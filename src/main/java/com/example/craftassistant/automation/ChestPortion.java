package com.example.craftassistant.automation;

import java.util.ArrayDeque;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.SlotActionType;

/** Exact remainder from a physical chest. Never used with a virtual storage menu. */
final class ChestPortion {
    private final ScreenHandler handler;
    private final int from,to;
    private final ArrayDeque<StackTransferPlan.Click> clicks;
    private ItemStack expectedFrom,expectedTo,expectedCursor;
    private int delay;

    private ChestPortion(ScreenHandler handler,int from,int to,List<StackTransferPlan.Click> sequence){
        this.handler=handler;
        this.from=from;
        this.to=to;
        clicks=new ArrayDeque<>(sequence);
        remember();
    }
    static ChestPortion create(MinecraftClient client,int from,int start,int amount){
        var live=client.player.currentScreenHandler;
        var source=live.getSlot(from);
        var item=source.getStack();
        if(amount<1||amount>=item.getCount()||item.getCount()>item.getMaxCount()||!live.getCursorStack().isEmpty()
                ||!source.canTakeItems(client.player)||!source.canInsert(item))return null;
        for(int pass=0;pass<2;pass++)for(int i=start;i<live.slots.size();i++){
            var dest=live.getSlot(i);
            if(dest.inventory!=client.player.getInventory()||dest.getIndex()>=36||!dest.canInsert(item))continue;
            var old=dest.getStack();
            if(old.isEmpty()!=(pass==1)||(!old.isEmpty()&&!ItemStack.canCombine(old,item)))continue;
            int limit=dest.getMaxItemCount(item);
            if(limit-old.getCount()<amount)continue;
            var target=new StackTransferPlan.Target(i,old.getCount(),limit,amount);
            var sequence=StackTransferPlan.plan(item.getCount(),item.getMaxCount(),List.of(target));
            return new ChestPortion(live,from,i,sequence);
        }
        return null;
    }
    private void remember(){
        expectedFrom=handler.getSlot(from).getStack().copy();
        expectedTo=handler.getSlot(to).getStack().copy();
        expectedCursor=handler.getCursorStack().copy();
    }
    boolean valid(ScreenHandler live){
        return live==handler&&ItemStack.areEqual(expectedFrom,live.getSlot(from).getStack())
                &&ItemStack.areEqual(expectedTo,live.getSlot(to).getStack())
                &&ItemStack.areEqual(expectedCursor,live.getCursorStack());
    }
    boolean tick(MinecraftClient client,int interval,int burst){
        if(delay>0){delay--;return false;}
        for(int i=0;i<Math.min(2,burst)&&!clicks.isEmpty();i++){
            var click=clicks.removeFirst();
            client.interactionManager.clickSlot(handler.syncId,click.source()?from:to,click.button(),SlotActionType.PICKUP,client.player);
            remember();
        }
        delay=Math.max(0,interval-1);
        return clicks.isEmpty();
    }
}
