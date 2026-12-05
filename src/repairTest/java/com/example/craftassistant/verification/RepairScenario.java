package com.example.craftassistant.verification;

import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.farm.Blueprint;
import com.example.craftassistant.farm.BuildPalette;
import java.util.Comparator;
import java.util.Map;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.block.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.vehicle.HopperMinecartEntity;
import net.minecraft.item.*;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.*;
import net.minecraft.world.GameMode;

public final class RepairScenario implements ClientModInitializer {
 private Blueprint plan;
 private BlockPos gap,hatch;
 private volatile boolean fixtureReady;
 private boolean started,sawOpen,disturbed;
 private int ticks,stable;
 @Override public void onInitializeClient(){ClientTickEvents.END_CLIENT_TICK.register(this::tick);}
 private void tick(MinecraftClient client){
  if(client.player==null||client.world==null||client.getServer()==null)return;
  if(plan==null){
   plan=Blueprint.create(Blueprint.Design.CANE,1,Blocks.COBBLESTONE,new BlockPos(0,80,0),0,false,Blocks.DIRT,false,
       Map.of(BuildPalette.Role.WALL,Blocks.WHITE_STAINED_GLASS,BuildPalette.Role.OUTPUT,Blocks.CHEST));
   gap=plan.position(2,1,1);hatch=plan.position(2,1,0);
   var server=client.getServer();var uuid=client.player.getUuid();
   server.execute(()->{
    var player=server.getPlayerManager().getPlayer(uuid);
    prepare(server.getOverworld(),player);fixtureReady=true;
   });
   return;
  }
  if(!fixtureReady)return;
  if(++ticks>2400)throw new IllegalStateException("Survival repair timed out. "+CraftAssistantClient.FARM.status()+" hatch="+client.world.getBlockState(hatch)+" carts="+count(client,gap));
  if(!started){
   if(client.player.getBlockY()!=80||!client.world.getBlockState(hatch).isOf(Blocks.WHITE_STAINED_GLASS)
       ||client.player.getInventory().count(Items.HOPPER_MINECART)!=1||client.currentScreen!=null)return;
   String result=CraftAssistantClient.FARM.applyBlueprint(client,plan);
   if(!result.isEmpty())throw new IllegalStateException("Builder did not start: "+result);
   started=true;System.out.println("REPAIR_SCENARIO_STARTED");return;
  }
  var world=client.world;
  if(!world.getBlockState(gap.up()).isOf(Blocks.DIRT)||!world.getBlockState(gap.up().south()).getFluidState().isStill())
   throw new IllegalStateException("The wet bed was disturbed during a side repair");
  if(world.getBlockState(hatch).isAir())sawOpen=true;
  // A player removes an already completed block while the repair runs.
  if(sawOpen&&!disturbed){
   disturbed=true;var server=client.getServer();
   server.execute(()->server.getOverworld().removeBlock(plan.position(5,2,0),false));
  }
  if(sawOpen&&count(client,gap)==1&&world.getBlockState(hatch).isOf(Blocks.WHITE_STAINED_GLASS)
      &&world.getBlockState(plan.position(5,2,0)).isOf(Blocks.WHITE_STAINED_GLASS)){
   if(++stable>=45){
    for(int x=1;x<=4;x++)if(count(client,plan.position(x,1,1))!=1)throw new IllegalStateException("Incorrect cart count at "+x);
    System.out.println("CRAFT_ASSISTANT_SURVIVAL_REPAIR_OK");client.scheduleStop();
   }
  }else stable=0;
 }
 private int count(MinecraftClient c,BlockPos rail){
  return c.world.getEntitiesByClass(HopperMinecartEntity.class,new Box(rail),e->rail.equals(e.getBlockPos())).size();
 }
 private void prepare(ServerWorld world,ServerPlayerEntity player){
  for(var p:BlockPos.iterate(-6,79,-6,12,79,10))world.setBlockState(p,Blocks.STONE.getDefaultState());
  plan.cells().stream().sorted(Comparator.comparingInt(Blueprint.Cell::phase)).forEach(cell->{
   var state=cell.block().getDefaultState();
   if(cell.facing()!=null)state=cell.block()==Blocks.HOPPER?state.with(HopperBlock.FACING,cell.facing()):state.with(FacingBlock.FACING,cell.facing());
   world.setBlockState(cell.pos(),state);
  });
  for(int x:new int[]{1,3,4}){var p=plan.position(x,1,1);world.spawnEntity(new HopperMinecartEntity(world,p.getX()+.5,p.getY()+.0625,p.getZ()+.5));}
  player.changeGameMode(GameMode.SURVIVAL);
  player.teleport(world,2.5,80,-2.5,0,0);
  player.giveItemStack(new ItemStack(Items.HOPPER_MINECART));
  player.giveItemStack(new ItemStack(Items.WHITE_STAINED_GLASS,8));
  player.giveItemStack(new ItemStack(Items.DIAMOND_PICKAXE));
  world.setTimeOfDay(1000);
 }
}
