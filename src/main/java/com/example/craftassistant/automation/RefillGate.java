package com.example.craftassistant.automation;

import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import java.lang.ref.WeakReference;

/** Snapshot before collection, independent of the recipe book (including custom outputs). */
public final class RefillGate {
    public static final RefillGate MANUAL=new RefillGate();
    private WeakReference<ScreenHandler> owner=new WeakReference<>(null);
    private ItemStack[] pattern=new ItemStack[0];

    public void capture(ScreenHandler table){
        owner=new WeakReference<>(table);
        int size=table instanceof net.minecraft.screen.PlayerScreenHandler?4:9;
        pattern=new ItemStack[size];
        for(int i=0;i<size;i++)pattern[i]=table.getSlot(i+1).getStack().copy();
    }

    public boolean canRepeat(ScreenHandler table,Inventory inventory){
        if(table!=owner.get() || !table.getCursorStack().isEmpty())return false;
        int[] used=new int[Math.min(36,inventory.size())];
        boolean any=false;
        for(int i=0;i<pattern.length;i++){
            ItemStack wanted=pattern[i], present=table.getSlot(i+1).getStack();
            if(!present.isEmpty() && !ItemStack.canCombine(wanted,present))return false;
            if(wanted.isEmpty())continue;
            any=true;
            if(!present.isEmpty())continue;
            int k=0;
            while(k<used.length){
                ItemStack source=inventory.getStack(k);
                if(used[k]<source.getCount() && ItemStack.canCombine(source,wanted))break;
                k++;
            }
            if(k==used.length)return false;
            used[k]++;
        }
        return any;
    }
}
