package com.example.craftassistant.mixin;
import com.example.craftassistant.CraftAssistantClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.GameMenuScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(MinecraftClient.class)
public abstract class PauseScreenMixin {
 @Inject(method="setScreen",at=@At("HEAD"),cancellable=true)
 private void ca$ignorePause(Screen screen,CallbackInfo ci){
  var c=(MinecraftClient)(Object)this;
  if(screen instanceof GameMenuScreen && c.player!=null && !c.isInSingleplayer()
   &&(CraftAssistantClient.FARM.active()||CraftAssistantClient.SORTER.active()||CraftAssistantClient.AUTOMATION.isActive()||CraftAssistantClient.QUICK_AUTOMATION.isActive()))ci.cancel();
 }
}