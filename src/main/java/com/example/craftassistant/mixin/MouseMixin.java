package com.example.craftassistant.mixin;

import com.example.craftassistant.ui.CraftChestPicker;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mouse.class)
public abstract class MouseMixin {
    // Consume the press before vanilla can start breaking or open a container.
    @Inject(method="onMouseButton", at=@At("HEAD"), cancellable=true)
    private void ca$pickSupply(long window,int button,int action,int mods,CallbackInfo ci){
        if(CraftChestPicker.mouse(window,button,action))ci.cancel();
    }
}
