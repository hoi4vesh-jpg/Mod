package com.example.craftassistant.mixin;

import com.example.craftassistant.diagnostics.InventoryEvents;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets="org.anti_ad.mc.ipnext.event.AutoRefillHandler",remap=false)
abstract class IpnHandsMixin {
 @Inject(method="handleAutoRefill()V",at=@At("HEAD"),cancellable=true,remap=false)
 private void ca$hands(CallbackInfo ci){
  if(InventoryEvents.blocked())ci.cancel();
 }
}
