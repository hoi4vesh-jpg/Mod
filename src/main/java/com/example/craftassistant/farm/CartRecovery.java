package com.example.craftassistant.farm;

import com.example.craftassistant.storage.InventorySync;
import java.util.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.vehicle.HopperMinecartEntity;
import net.minecraft.screen.HopperScreenHandler;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.*;
import net.minecraft.world.RaycastContext;

/** Service only an empty, unnamed surplus collector on a planned shared track. */
final class CartRecovery {
 private HopperMinecartEntity extra;
 private BlockPos source,gap;
 private int swings;
 private boolean inspected;
 private long serial,deadline,nextHit;
 private final Map<BlockPos,Long> cooldown=new HashMap<>();

 private record Sample(Vec3d point,long tick){}
 private final Map<UUID,Sample> samples=new HashMap<>();
 // Packed carts can retain a velocity pointing into an end stop indefinitely.
 boolean fast(HopperMinecartEntity cart,long now){
  var point=cart.getPos();var sample=samples.get(cart.getUuid());
  if(sample==null||point.squaredDistanceTo(sample.point())>.01){
   sample=new Sample(point,now);samples.put(cart.getUuid(),sample);
  }
  return now-sample.tick()<6&&cart.getVelocity().horizontalLengthSquared()>=.0064;
 }
 static Map<BlockPos,List<HopperMinecartEntity>> traffic(MinecraftClient c,Set<BlockPos> segment){
  var box=new Box(segment.iterator().next());
  for(var p:segment)box=box.union(new Box(p));
  var result=new LinkedHashMap<BlockPos,List<HopperMinecartEntity>>();
  for(var cart:c.world.getEntitiesByClass(HopperMinecartEntity.class,box.expand(.4,.6,.4),e->e.isAlive())){
   var p=cart.getBlockPos();if(!segment.contains(p))p=p.down();
   if(segment.contains(p)&&BlueprintBuilder.cartOnRail(p,cart.getPos()))result.computeIfAbsent(p,k->new ArrayList<>()).add(cart);
  }
  return result;
 }
 static boolean canAdd(int occupied,int capacity,boolean moving){return !moving&&occupied<capacity;}
 static boolean visible(MinecraftClient c,HopperMinecartEntity cart){
  var eye=c.player.getEyePos();var point=cart.getBoundingBox().getCenter();
  return eye.squaredDistanceTo(point)<=9&&c.world.raycast(new RaycastContext(eye,point,RaycastContext.ShapeType.OUTLINE,
      RaycastContext.FluidHandling.NONE,c.player)).getType()==HitResult.Type.MISS;
 }
 boolean begin(MinecraftClient c,BlockPos from,BlockPos empty,HopperMinecartEntity candidate){
  if(extra!=null||candidate.hasCustomName()||cooldown.getOrDefault(from,0L)>c.world.getTime()||!visible(c,candidate)
      ||c.player.currentScreenHandler!=c.player.playerScreenHandler||c.player.isSneaking())return false;
  extra=candidate;source=from;gap=empty;inspected=false;swings=0;serial=InventorySync.serial();deadline=c.world.getTime()+45;
  c.interactionManager.interactEntity(c.player,candidate,Hand.MAIN_HAND);
  return true;
 }
 boolean cooling(BlockPos p,long now){return cooldown.getOrDefault(p,0L)>now;}
 boolean active(){return extra!=null;}
 boolean expectsMenu(MinecraftClient c){return active()&&!inspected&&c.player.currentScreenHandler instanceof HopperScreenHandler;}
 void cancel(MinecraftClient c){
  if(c.player!=null&&expectsMenu(c)&&c.player.currentScreenHandler.getCursorStack().isEmpty())c.player.closeHandledScreen();
  extra=null;
 }
 void tick(MinecraftClient c,Blueprint plan,FarmAssistant farm){
  long now=c.world.getTime();
  if(!extra.isAlive()){
   farm.buildLog("CART_SURPLUS_REMOVED source="+source+" gap="+gap);
   cooldown.put(source,now+40);cancel(c);return;
  }
  var track=traffic(c,plan.railSegment(source));
  boolean valid=track.getOrDefault(source,List.of()).size()>1&&!track.containsKey(gap)&&!extra.hasCustomName()
      &&BlueprintBuilder.cartOnRail(source,extra.getPos())&&track.values().stream().flatMap(List::stream)
          .noneMatch(e->fast(e,now));
  if(!valid||!visible(c,extra)||now>=deadline){
   cooldown.put(source,now+160);cancel(c);return;
  }
  if(!inspected){
   if(!(c.player.currentScreenHandler instanceof HopperScreenHandler h)||!InventorySync.after(h,serial))return;
   if(!h.getCursorStack().isEmpty()){cancel(c);return;}
   for(int i=0;i<5;i++)if(h.getSlot(i).hasStack()){
    farm.buildLog("CART_WAIT_UNLOAD source="+source);cooldown.put(source,now+200);cancel(c);return;
   }
   c.player.closeHandledScreen();inspected=true;nextHit=now+1;deadline=now+55;
   farm.buildLog("CART_SURPLUS_EMPTY source="+source+" gap="+gap+" entity="+extra.getUuid());return;
  }
  if(c.player.currentScreenHandler!=c.player.playerScreenHandler||now<nextHit||swings>=8)return;
  c.interactionManager.attackEntity(c.player,extra);c.player.swingHand(Hand.MAIN_HAND);swings++;nextHit=now+5;
 }
}
