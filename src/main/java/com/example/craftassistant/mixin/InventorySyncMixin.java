package com.example.craftassistant.mixin;
import com.example.craftassistant.storage.InventorySync;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.InventoryS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(ClientPlayNetworkHandler.class)
public abstract class InventorySyncMixin {
 @Inject(method="onBlockUpdate",at=@At("TAIL"))
 private void ca$block(net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket packet,CallbackInfo ci){
  var c=MinecraftClient.getInstance();var f=com.example.craftassistant.CraftAssistantClient.FARM;
  if(c.isOnThread()&&f.watchingBeds(c))f.serverBlock(packet.getPos(),packet.getState());
 }
 @Inject(method="onChunkDeltaUpdate",at=@At("TAIL"))
 private void ca$blocks(net.minecraft.network.packet.s2c.play.ChunkDeltaUpdateS2CPacket packet,CallbackInfo ci){
  var c=MinecraftClient.getInstance();var f=com.example.craftassistant.CraftAssistantClient.FARM;
  if(c.isOnThread()&&f.watchingBeds(c))packet.visitUpdates(f::serverBlock);
 }
 @Inject(method="onInventory",at=@At("TAIL"))
 private void ca$inventory(InventoryS2CPacket packet,CallbackInfo ci){
   var c=MinecraftClient.getInstance();
   if(c.isOnThread()&&c.player!=null&&c.player.currentScreenHandler.syncId==packet.getSyncId())InventorySync.received(c.player.currentScreenHandler);
 }
}