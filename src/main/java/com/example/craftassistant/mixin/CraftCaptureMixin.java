package com.example.craftassistant.mixin;

import com.example.craftassistant.automation.RefillGate;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayerInteractionManager.class)
abstract class CraftCaptureMixin {
    @Inject(method="clickSlot",at=@At("HEAD"))
    private void ca$capture(int sync,int slot,int button,SlotActionType action,PlayerEntity player,CallbackInfo ci){
        var h=player.currentScreenHandler;
        com.example.craftassistant.diagnostics.InventoryEvents.click(h,slot,button,action.name());
        if(slot==0 && sync==h.syncId && (h instanceof CraftingScreenHandler || h instanceof PlayerScreenHandler)
                && !h.getSlot(0).getStack().isEmpty()){
            if(com.example.craftassistant.diagnostics.InventoryEvents.blocked())RefillGate.MANUAL.cancel();
            else RefillGate.MANUAL.capture(h);
        }
    }
}
