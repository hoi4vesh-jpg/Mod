package com.example.craftassistant.mixin;

import com.example.craftassistant.CraftAssistantClient;
import net.minecraft.client.Keyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Keyboard.class)
public abstract class KeyboardMixin {
    @Inject(method = "onKey", at = @At("HEAD"), cancellable = true)
    private void ca$globalKeys(long window, int key, int scan, int action, int mods, CallbackInfo ci) {
        if (CraftAssistantClient.handleGlobalKey(window, key, scan, action)) ci.cancel();
    }
}
