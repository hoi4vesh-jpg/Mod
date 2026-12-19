package com.example.craftassistant.mixin;

import com.example.craftassistant.diagnostics.InventoryEvents;
import com.example.craftassistant.automation.RefillGate;
import net.minecraft.client.MinecraftClient;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.screen.PlayerScreenHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets={"org.anti_ad.mc.ipnext.event.ContinuousCraftingHandler$Monitor",
        "org.anti_ad.mc.ipnext.event.ContinuousCraftingHandler$MonitorP"},remap=false)
abstract class InventoryProfilesMixin {
    @Inject(method="autoRefill()Z",at=@At("HEAD"),cancellable=true,require=0,remap=false)
    private void ca$guard(CallbackInfoReturnable<Boolean> cir){
        var player=MinecraftClient.getInstance().player;
        if(player==null || InventoryEvents.blocked()){
            RefillGate.MANUAL.cancel();
            cir.setReturnValue(false);
            return;
        }
        var table=player.currentScreenHandler;
        if(table instanceof CraftingScreenHandler || table instanceof PlayerScreenHandler){
            boolean scheduled=RefillGate.MANUAL.request(table);
            if(scheduled)InventoryEvents.record("refill scheduled sync="+table.syncId);
            cir.setReturnValue(scheduled);
        }
    }
}
