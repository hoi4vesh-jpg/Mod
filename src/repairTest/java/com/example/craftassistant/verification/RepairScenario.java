package com.example.craftassistant.verification;

import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.ui.CraftChestPicker;
import com.example.craftassistant.storage.*;
import com.example.craftassistant.farm.Blueprint;
import com.example.craftassistant.farm.BuildPalette;
import java.util.Comparator;
import org.lwjgl.glfw.GLFW;
import java.util.Map;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.block.*;
import net.minecraft.potion.*;
import com.example.craftassistant.farm.BrewRun;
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
 private boolean started,sawOpen,disturbed,grown;
 private volatile boolean delivered;
 private int ticks,stable,stage;
 private long launch=System.currentTimeMillis();
 @Override public void onInitializeClient(){ClientTickEvents.END_CLIENT_TICK.register(this::tick);}
 private void tick(MinecraftClient client){
  if(client.player==null||client.world==null||client.getServer()==null){
   if(System.currentTimeMillis()-launch>120000)throw new IllegalStateException("Fixture did not load. Screen "+client.currentScreen);
   return;
  }
  if(Boolean.getBoolean("craftassistant.batch")){batch(client);return;}
  if(Boolean.getBoolean("craftassistant.wall")){wall(client);return;}
  if(Boolean.getBoolean("craftassistant.machine")){machine(client);return;}
  if(stage==15){production(client);return;}
  if(stage==14){brewSpeed(client);return;}
  if(stage==13){refilledBrewing(client);return;}
  if(stage==12){composters(client);return;}
  if(stage==11){earlyCraftAndStop(client);return;}
  if(stage==10){replenishedChain(client);return;}
  if(stage==9){brewing(client);return;}
  if(stage==8){storageStress(client);return;}
  if(stage==7){warehouse(client);return;}
  if(stage==6){craftRecovery(client);return;}
  if(stage==5){
   if(++ticks<3)return;
   if(CraftAssistantClient.FARM.active())throw new IllegalStateException("Global stop did not pause farming");
   System.out.println("GLOBAL_KEYS_OK");
   CraftAssistantClient.FARM.reset(client);
   if(client.currentScreen!=null)client.player.closeHandledScreen();
   stage=6;ticks=0;started=false;fixtureReady=false;
   var server=client.getServer();var uuid=client.player.getUuid();
   server.execute(()->{
    var world=server.getOverworld();var player=server.getPlayerManager().getPlayer(uuid);
    world.setBlockState(new BlockPos(219,81,0),Blocks.CRAFTING_TABLE.getDefaultState());
    player.teleport(world,217.5,81,.5,0,0);
    player.getInventory().clear();
    for(int i=9;i<=12;i++)player.getInventory().setStack(i,new ItemStack(Items.IRON_INGOT,i==12?7:64));
    player.currentScreenHandler.sendContentUpdates();
    fixtureReady=true;
   });
   return;
  }
  if(stage==4){foodAndBerries(client);return;}
  if(stage==3){stairsAndTools(client);return;}
  if(stage==2){excavate(client);return;}
  if(plan==null){
   plan=Blueprint.create(Blueprint.Design.CANE,1,Blocks.COBBLESTONE,new BlockPos(stage*24,80,0),0,false,Blocks.DIRT,stage==1,
       Map.of(BuildPalette.Role.WALL,Blocks.WHITE_STAINED_GLASS,BuildPalette.Role.OUTPUT,Blocks.CHEST));
   gap=plan.position(stage==0?2:3,1,1);hatch=gap.north();
   var server=client.getServer();var uuid=client.player.getUuid();
   server.execute(()->{
    var player=server.getPlayerManager().getPlayer(uuid);
    prepare(server.getOverworld(),player);fixtureReady=true;
   });
   return;
  }
  if(!fixtureReady)return;
  if(++ticks%100==0)System.out.println("REPAIR_PROGRESS stage="+stage+" tick="+ticks+" state="+CraftAssistantClient.FARM.status()+" player="+client.player.getPos()+" gui="+client.currentScreen+" tracks="+plan.tracks()
      +" ground="+client.world.getBlockState(gap.down())+" entities="+client.world.getEntitiesByClass(HopperMinecartEntity.class,
      new Box(gap).expand(8),e->true).stream().map(e->e.getId()+"@"+e.getPos()+" v="+e.getVelocity()).toList());
  if(ticks>1100)throw new IllegalStateException("Survival repair timed out. "+CraftAssistantClient.FARM.status()+" hatch="+client.world.getBlockState(hatch)+" carts="+count(client,gap));
  if(!started){
   if(client.player.getBlockY()!=80||!client.world.getBlockState(hatch).isOf(Blocks.WHITE_STAINED_GLASS)
       ||client.player.getInventory().count(Items.HOPPER_MINECART)!=1||client.currentScreen!=null)return;
   String result=CraftAssistantClient.FARM.applyBlueprint(client,plan);
   if(!result.isEmpty())throw new IllegalStateException("Builder did not start: "+result);
   started=true;System.out.println("REPAIR_SCENARIO_STARTED");return;
  }
  var world=client.world;
  if(!world.getBlockState(gap.up()).isOf(Blocks.DIRT)||!world.getBlockState(gap.up().south()).isOf(Blocks.WATER)||!world.getBlockState(gap.up().south()).getFluidState().isStill())
   throw new IllegalStateException("The wet bed was disturbed during a side repair");
  if(world.getBlockState(hatch).isAir()||stage==0&&world.getBlockState(hatch.east()).isAir())sawOpen=true;
  // A player removes an already completed block while the repair runs.
  if(sawOpen&&!disturbed&&stage==0){
   disturbed=true;var server=client.getServer();
   server.execute(()->server.getOverworld().removeBlock(plan.position(5,2,0),false));
  }
  if(sawOpen&&(stage==0?world.getBlockState(hatch.east()).isOf(Blocks.WHITE_STAINED_GLASS):world.getBlockState(hatch.north()).isAir()&&world.getBlockState(hatch.up()).isOf(Blocks.WHITE_STAINED_GLASS)&&world.getBlockState(hatch.up(2)).isOf(Blocks.WHITE_STAINED_GLASS))&&count(client,gap)==1&&world.getBlockState(hatch).isOf(Blocks.WHITE_STAINED_GLASS)
      &&world.getBlockState(plan.position(5,2,0)).isOf(Blocks.WHITE_STAINED_GLASS)){
   if(++stable>=45){
    for(var cell:plan.cells())if(cell.block()==Blocks.RAIL&&count(client,cell.pos())!=1)throw new IllegalStateException("Incorrect cart count at "+cell.pos());
    if(!grown){
     grown=true;var server=client.getServer();
     server.execute(()->{
      var w=server.getOverworld();w.setBlockState(gap.up(3),Blocks.SUGAR_CANE.getDefaultState());
      w.setBlockState(gap.up(4),Blocks.SUGAR_CANE.getDefaultState());
     });
     return;
    }
    if(!delivered){
     if(ticks%5==0){var server=client.getServer();server.execute(()->{
      var output=server.getOverworld().getBlockEntity(plan.position(0,0,1));
      if(output instanceof net.minecraft.inventory.Inventory inventory)delivered=inventory.count(Items.SUGAR_CANE)>=2;
     });}
     return;
    }
    if(stage==0){
     System.out.println("REPAIR_SIDE_OK");CraftAssistantClient.FARM.reset(client);
     stage++;grown=false;delivered=false;plan=null;started=false;sawOpen=false;disturbed=false;fixtureReady=false;stable=0;ticks=0;return;
    }
    CraftAssistantClient.FARM.reset(client);
    stage=2;started=false;fixtureReady=false;ticks=0;
    var server=client.getServer();var uuid=client.player.getUuid();
    server.execute(()->{
     var w=server.getOverworld();
     for(var p:BlockPos.iterate(47,84,-6,148,84,6))w.setBlockState(p,Blocks.STONE.getDefaultState());
     for(var p:BlockPos.iterate(131,80,-6,148,83,6))w.setBlockState(p,Blocks.STONE.getDefaultState());
     // A nearby lower ledge leads into a dead end behind solid rock.
     for(int x=126;x<=130;x++)for(int z=-2;z<=2;z++)w.removeBlock(new BlockPos(x,84,z),false);
     for(var floor:BlockPos.iterate(126,80,-2,130,80,2))w.setBlockState(floor,Blocks.STONE.getDefaultState());
     for(var ledge:BlockPos.iterate(126,82,-2,126,82,2))w.setBlockState(ledge,Blocks.STONE.getDefaultState());
     var player=server.getPlayerManager().getPlayer(uuid);
     player.getInventory().clear();player.giveItemStack(new ItemStack(Items.DIAMOND_PICKAXE));
     player.teleport(w,52.5,85,.5,0,0);
     fixtureReady=true;
    });
   }
  }else stable=0;
 }
 private void excavate(MinecraftClient client){
  if(!fixtureReady)return;
  var farm=CraftAssistantClient.FARM;
  if(++ticks>2000)throw new IllegalStateException("Approach to lower farm timed out: "+farm.status()+" at "+client.player.getPos());
  if(!started){
   if(client.player.getBlockX()!=52||client.player.getBlockY()!=85||!client.world.getBlockState(new BlockPos(52,84,0)).isOf(Blocks.STONE))return;
   var scope=com.example.craftassistant.storage.StorageConfig.scope(client);
   var zone=com.example.craftassistant.farm.FarmConfig.Zone.of(scope,new BlockPos(134,80,-4),new BlockPos(142,80,4),
       com.example.craftassistant.farm.FarmRules.Crop.CARROT);
   String error=farm.rebuild(client,zone,null);
   if(!error.isEmpty())throw new IllegalStateException("Lower site did not start: "+error);
   started=true;System.out.println("FARM_DESCENT_SCENARIO_STARTED");return;
  }
  if(ticks%100==0)System.out.println("FARM_DESCENT_PROGRESS "+client.player.getPos()+" "+farm.status());
  if(client.player.getBlockX()>=126&&client.player.getBlockX()<=130&&client.player.getBlockY()<84)
   throw new IllegalStateException("Builder entered the disconnected lower ledge");
  if(client.player.getBlockX()<131||client.player.getBlockY()>82)return;
  for(var p:BlockPos.iterate(134,82,-4,142,82,4)){
   if(client.world.getBlockState(p).isAir()){
    System.out.println("FARM_DESCENT_SCENARIO_OK");
    farm.reset(client);stage=3;started=false;fixtureReady=false;ticks=0;
    var server=client.getServer();var uuid=client.player.getUuid();
    server.execute(()->{
     var w=server.getOverworld();
     for(var floor:BlockPos.iterate(168,80,-6,196,80,6))w.setBlockState(floor,Blocks.STONE.getDefaultState());
     for(var floor:BlockPos.iterate(168,84,-1,175,84,1))w.setBlockState(floor,Blocks.STONE.getDefaultState());
     for(int i=1;i<=8;i++){
      int height=84-i/2;
      w.setBlockState(new BlockPos(175+i,height,0),i%2==0?Blocks.STONE.getDefaultState():Blocks.STONE_SLAB.getDefaultState());
     }
     for(int x=175;x<=183;x++)for(int y=81;y<=86;y++){
      w.setBlockState(new BlockPos(x,y,-1),Blocks.STONE.getDefaultState());
      w.setBlockState(new BlockPos(x,y,1),Blocks.STONE.getDefaultState());
     }
     w.setBlockState(new BlockPos(171,85,0),Blocks.CHEST.getDefaultState());
     if(w.getBlockEntity(new BlockPos(171,85,0)) instanceof net.minecraft.inventory.Inventory chest)
      chest.setStack(0,new ItemStack(Items.DIAMOND_PICKAXE));
     w.setBlockState(new BlockPos(187,82,0),Blocks.STONE.getDefaultState());
     var player=server.getPlayerManager().getPlayer(uuid);
     player.getInventory().clear();player.teleport(w,174.5,85,.5,0,0);
     fixtureReady=true;
    });return;
   }
  }
 }
 private void stairsAndTools(MinecraftClient client){
  if(!fixtureReady)return;
  var farm=CraftAssistantClient.FARM;
  var rock=new BlockPos(187,82,0);
  if(++ticks>1800)throw new IllegalStateException("Stairs and tool pickup timed out: "+farm.status()+" at "+client.player.getPos()+" pick="+client.player.getInventory().count(Items.DIAMOND_PICKAXE));
  if(!started){
   if(client.player.getBlockX()!=174||!client.world.getBlockState(rock).isOf(Blocks.STONE))return;
   var scope=com.example.craftassistant.storage.StorageConfig.scope(client);
   farm.config().chest(scope,new BlockPos(171,85,0),true,false);
   if(farm.config().chests(scope,true).isEmpty())throw new IllegalStateException("Tool chest was not registered for "+scope);
   var zone=com.example.craftassistant.farm.FarmConfig.Zone.of(scope,new BlockPos(185,80,-3),new BlockPos(193,80,3),
       com.example.craftassistant.farm.FarmRules.Crop.WART);
   String error=farm.rebuild(client,zone,null);
   if(!error.isEmpty())throw new IllegalStateException("Stair site did not start: "+error);
   started=true;System.out.println("FARM_STAIRS_TOOL_STARTED");return;
  }
  if(ticks%100==0)System.out.println("FARM_STAIRS_TOOL_PROGRESS "+client.player.getPos()+" "+farm.status());
  if(!client.world.getBlockState(rock).isAir()||client.player.getInventory().count(Items.DIAMOND_PICKAXE)!=1)return;
  for(int i=1;i<=8;i++)if(!client.world.getBlockState(new BlockPos(175+i,84-i/2,0)).isOf(i%2==0?Blocks.STONE:Blocks.STONE_SLAB))
   throw new IllegalStateException("Existing tread was removed at step "+i);
  System.out.println("FARM_STAIRS_TOOL_OK");
  farm.reset(client);stage=4;ticks=0;started=false;fixtureReady=false;sawOpen=false;
  var server=client.getServer();var uuid=client.player.getUuid();
  server.execute(()->{
   var world=server.getOverworld();
   for(var pos:BlockPos.iterate(new BlockPos(200,80,-5),new BlockPos(224,80,5)))
    world.setBlockState(pos,Blocks.DIRT.getDefaultState());
   for(int x=210;x<=215;x++)
    world.setBlockState(new BlockPos(x,81,1),Blocks.SWEET_BERRY_BUSH.getDefaultState().with(SweetBerryBushBlock.AGE,3));
   world.setBlockState(new BlockPos(203,81,0),Blocks.CHEST.getDefaultState());
   var foodChest=new BlockPos(209,81,-2);
   world.setBlockState(foodChest,Blocks.CHEST.getDefaultState());
   if(world.getBlockEntity(foodChest) instanceof net.minecraft.inventory.Inventory inventory)
    inventory.setStack(0,new ItemStack(Items.GOLDEN_CARROT,8));
   var player=server.getPlayerManager().getPlayer(uuid);
   player.getInventory().clear();player.getInventory().setStack(0,new ItemStack(Items.IRON_HOE));
   player.teleport(world,205.5,81,.5,0,0);
   player.getHungerManager().setFoodLevel(7);
   fixtureReady=true;
  });
 }
 private boolean rejectedPickup, alteredGrid;
 private void craftRecovery(MinecraftClient client){
  var craft=CraftAssistantClient.QUICK_AUTOMATION;
  var inventory=client.player.getInventory();
  if(++ticks>600)throw new IllegalStateException("Craft recovery timed out "+craft.status()
      +" ingots="+inventory.count(Items.IRON_INGOT)+" blocks="+inventory.count(Items.IRON_BLOCK));
  if(!started){
   if(!fixtureReady||client.player.getBlockX()!=217||inventory.count(Items.IRON_INGOT)!=199
       ||!client.world.getBlockState(new BlockPos(219,81,0)).isOf(Blocks.CRAFTING_TABLE))return;
   var cells=new java.util.ArrayList<com.example.craftassistant.data.RecipeDefinition.Ingredient>();
   for(int i=0;i<9;i++)cells.add(new com.example.craftassistant.data.RecipeDefinition.Ingredient(i,new ItemStack(Items.IRON_INGOT)));
   var recipe=new com.example.craftassistant.data.RecipeDefinition("Local 3x3","test",2,
       new ItemStack(Items.IRON_BLOCK),cells,"fixture:custom_block");
   craft.armQuickCraft(client,recipe);started=true;return;
  }
  if(client.player.currentScreenHandler instanceof net.minecraft.screen.CraftingScreenHandler h){
   // Use real clicks to reproduce both a rolled-back pickup and a different
   // leftover destination after the drag. No synthetic client inventory edits.
   if(!rejectedPickup && h.getCursorStack().getCount()==64 && h.getSlot(10).getStack().isEmpty()){
    client.interactionManager.clickSlot(h.syncId,10,0,net.minecraft.screen.slot.SlotActionType.PICKUP,client.player);
    rejectedPickup=true;return;
   }
   if(!alteredGrid && h.getCursorStack().getCount()==1 && h.getSlot(9).getStack().getCount()==7){
    client.interactionManager.clickSlot(h.syncId,9,0,net.minecraft.screen.slot.SlotActionType.PICKUP,client.player);
    alteredGrid=true;return;
   }
   if(alteredGrid && inventory.count(Items.IRON_BLOCK)==0 && h.getSlot(1).getStack().isEmpty())
    throw new IllegalStateException("Discarded a usable partial batch");
  }
  if(craft.isActive())return;
  if(!rejectedPickup||!alteredGrid||inventory.count(Items.IRON_BLOCK)!=22||inventory.count(Items.IRON_INGOT)!=1
     ||!client.player.currentScreenHandler.getCursorStack().isEmpty())
   throw new IllegalStateException("Craft conservation failed "+craft.status()+" replay="+rejectedPickup+" repair="+alteredGrid
     +" ingots="+inventory.count(Items.IRON_INGOT)+" blocks="+inventory.count(Items.IRON_BLOCK));
  System.out.println("CRAFT_GRID_RECOVERY_OK 199 -> 22 + 1 ticks="+ticks);
  if(client.currentScreen!=null)client.player.closeHandledScreen();
  stage=7;ticks=0;started=false;fixtureReady=false;
  var server=client.getServer();var uuid=client.player.getUuid();
  server.execute(()->{
   var world=server.getOverworld();var player=server.getPlayerManager().getPlayer(uuid);
   player.getInventory().clear();player.currentScreenHandler.sendContentUpdates();
   for(var floor:BlockPos.iterate(new BlockPos(215,80,-3),new BlockPos(234,80,4))){
    world.setBlockState(floor,Blocks.STONE.getDefaultState());
    for(int h=1;h<=3;h++)world.setBlockState(floor.up(h),Blocks.AIR.getDefaultState());
   }
   player.teleport(world,217.5,81,.5,0,0);
   for(var p:java.util.List.of(input,stone,wood,ignored))
    world.setBlockState(p,Blocks.CHEST.getDefaultState());
   var chest=(net.minecraft.inventory.Inventory)world.getBlockEntity(input);
   chest.setStack(0,new ItemStack(Items.COBBLESTONE,64));
   chest.setStack(1,new ItemStack(Items.COBBLESTONE,7));
   chest.setStack(2,new ItemStack(Items.OAK_LOG,25));
   ((net.minecraft.inventory.Inventory)world.getBlockEntity(ignored)).setStack(0,new ItemStack(Items.DIAMOND,4));
   fixtureReady=true;
  });
 }
 private final BlockPos input=new BlockPos(218,81,2),stone=new BlockPos(224,81,2),wood=new BlockPos(231,81,2),ignored=new BlockPos(221,81,2);
 private boolean walked,sawTarget;
 private volatile String warehouseResult;
 private void warehouse(MinecraftClient client){
  var sorter=CraftAssistantClient.SORTER;var cfg=sorter.config();String sc=StorageConfig.scope(client);
  if(++ticks>1300)throw new IllegalStateException("Warehouse timeout: "+sorter.status()+" target="+sorter.target());
  if(!started){
   if(!fixtureReady||client.currentScreen!=null||!StorageAssistant.container(client,wood)||client.player.getInventory().count(Items.IRON_BLOCK)>0)return;
   cfg.addZone(sc,input,stone,null,false,true);
   var local=cfg.selected(sc,input);
   var zone=local.withBlock(ignored,false).withBlock(wood,true);
   cfg.resize(local,zone,Map.of(input,new StorageConfig.Role(null,true,false),wood,new StorageConfig.Role(StorageRules.Category.WOOD,false,false)));
   cfg.addZone(sc,input.add(4000,0,0),stone.add(4000,0,0),null,false,true);
   if(!zone.equals(cfg.selected(sc,input)))throw new IllegalStateException("Remote warehouse selected");
   cfg.visible(true);
   StorageEdit.resizeInWorld(client,zone,zone);
   started=true;ticks=0;return;
  }
  if(ticks<8)return;
  if(ticks==8){
   StorageEdit.endResize();sorter.start(client,StorageAssistant.Source.AUTO);return;
  }
  if(ticks%100==0)System.out.println("WAREHOUSE_PROGRESS "+sorter.status()+" pos="+client.player.getPos()+" goal="+sorter.target());
  if(sorter.suspended())throw new IllegalStateException("Unexpected warehouse pause "+sorter.status());
  if(sorter.active()){
   walked|=client.player.getX()>222;
   if(sorter.target()!=null){
    sawTarget=true;
    if(!java.util.List.of(input,stone,wood).contains(sorter.target()))throw new IllegalStateException("Wrong target "+sorter.target());
   }
   return;
  }
  if(warehouseResult==null){
   if(!walked||!sawTarget||sorter.surveyedCount()!=3||cfg.destination(sc,stone)!=StorageRules.Category.STONE
     ||cfg.destination(sc,wood)!=StorageRules.Category.WOOD||cfg.generated(sc,wood))
    throw new IllegalStateException("Warehouse assignment failed "+sorter.status()+" surveyed="+sorter.surveyedCount());
   warehouseResult="checking";var server=client.getServer();
   server.execute(()->{
    var world=server.getOverworld();
    var a=(net.minecraft.inventory.Inventory)world.getBlockEntity(input);
    var b=(net.minecraft.inventory.Inventory)world.getBlockEntity(stone);
    var d=(net.minecraft.inventory.Inventory)world.getBlockEntity(wood);
    var e=(net.minecraft.inventory.Inventory)world.getBlockEntity(ignored);
    warehouseResult=a.isEmpty()+" "+b.count(Items.COBBLESTONE)+" "+d.count(Items.OAK_LOG)+" "+e.count(Items.DIAMOND);
   });return;
  }
  if(warehouseResult.equals("checking"))return;
  if(!warehouseResult.equals("true 71 25 4"))throw new IllegalStateException("Warehouse contents "+warehouseResult+" "+sorter.status());
  System.out.println("WAREHOUSE_SORT_OK "+warehouseResult+" ticks="+ticks);
  stage=8;started=false;fixtureReady=false;warehouseResult=null;ticks=0;
  var server=client.getServer();var uuid=client.player.getUuid();
  server.execute(()->{
   var world=server.getOverworld();
   var player=server.getPlayerManager().getPlayer(uuid);
   player.teleport(world,222.5,81,.5,180,0);
   for(int i=0;i<39;i++){
    var pos=barrel(i);
    world.setBlockState(pos,Blocks.BARREL.getDefaultState());
    var b=(net.minecraft.inventory.Inventory)world.getBlockEntity(pos);
    for(int j=0;j<27;j++){
     int slot=i*27+j;
     if(slot<286){
      var tagged=new ItemStack(Items.PAPER);
      tagged.getOrCreateNbt().putString("fixture","variant-"+slot+"-"+"custom".repeat(12));
      b.setStack(j,tagged);
     }else if(slot==286 || i>=11 && slot<39*27-1)b.setStack(j,new ItemStack(Items.COBBLESTONE,64));
    }
   }
   fixtureReady=true;
  });
 }
 private static BlockPos barrel(int i){return new BlockPos(216+i%13,81+i/13,-2);}
 private void storageStress(MinecraftClient client){
  var sorter=CraftAssistantClient.SORTER;var cfg=sorter.config();String sc=StorageConfig.scope(client);
  if(++ticks>2000)throw new IllegalStateException("Warehouse stress timeout: "+sorter.status()+" "+sorter.target());
  if(!started){
   if(!fixtureReady||!StorageAssistant.container(client,barrel(38))||client.currentScreen!=null)return;
   cfg.addZone(sc,barrel(0),barrel(38),null,false,true);
   var old=new java.util.HashMap<BlockPos,StorageRules.Category>();
   for(int i=cfg.points(sc).size();i<176;i++)old.put(new BlockPos(5000+i,5,0),StorageRules.Category.OTHER);
   cfg.applyAssignments(sc,old,java.util.Set.of(),old.keySet());
   cfg.visible(false);
   sorter.start(client,StorageAssistant.Source.AUTO);started=true;return;
  }
  if(ticks%100==0)System.out.println("STRESS_PROGRESS "+sorter.surveyedCount()+" "+sorter.status()+" "+sorter.target());
  if(sorter.suspended())throw new IllegalStateException("Warehouse stress pause "+sorter.status());
  if(sorter.active())return;
  if(sorter.surveyedCount()!=39)throw new IllegalStateException("Incomplete stress survey "+sorter.surveyedCount());
  if(warehouseResult==null){
   warehouseResult="checking";var server=client.getServer();
   server.execute(()->{
    var world=server.getOverworld();
    var unique=new java.util.HashSet<String>();int blocks=0,wrong=0;
    for(int i=0;i<39;i++){
     var b=(net.minecraft.inventory.Inventory)world.getBlockEntity(barrel(i));
     blocks+=b.count(Items.COBBLESTONE);
     for(int j=0;j<27;j++){
      var item=b.getStack(j);
      if(item.isOf(Items.PAPER)&&item.hasNbt())unique.add(item.getNbt().getString("fixture"));
      if(i<11&&item.isOf(Items.COBBLESTONE)||i>=11&&item.isOf(Items.PAPER))wrong++;
     }
    }
    warehouseResult=unique.size()+" "+blocks+" "+wrong;
   });
   return;
  }
  if(warehouseResult.equals("checking"))return;
  if(!warehouseResult.equals("286 48384 0"))throw new IllegalStateException("Stress contents "+warehouseResult+" "+sorter.status());
  System.out.println("STORAGE_STRESS_OK "+warehouseResult+" ticks="+ticks+" peakAuditUs="+sorter.peakAuditMicros());
  if(sorter.peakAuditMicros()>500000)throw new IllegalStateException("Audit took over half a second");
  stage=9;started=false;fixtureReady=false;warehouseResult=null;ticks=0;
  var server=client.getServer();var uuid=client.player.getUuid();
  server.execute(()->{
   var world=server.getOverworld();var player=server.getPlayerManager().getPlayer(uuid);
   player.teleport(world,222.5,81,.5,180,0);
   player.getInventory().clear();
   for(int i=0;i<31;i++)player.getInventory().setStack(i,new ItemStack(Items.DIRT,64));
   player.currentScreenHandler.sendContentUpdates();
   world.setBlockState(new BlockPos(221,81,0),Blocks.CRAFTING_TABLE.getDefaultState());
   world.setBlockState(supply,Blocks.BARREL.getDefaultState());
   world.setBlockState(decoy,Blocks.BARREL.getDefaultState());
   var chest=(net.minecraft.inventory.Inventory)world.getBlockEntity(supply);
   for(int i=0;i<10;i++)chest.setStack(i,new ItemStack(Items.COBBLESTONE,64));
   for(int i=10;i<12;i++)chest.setStack(i,new ItemStack(Items.BLAZE_ROD,64));
   ((net.minecraft.inventory.Inventory)world.getBlockEntity(decoy)).setStack(0,new ItemStack(Items.BLAZE_ROD,64));
   fixtureReady=true;
  });
 }
 private final BlockPos supply=new BlockPos(224,81,0),decoy=new BlockPos(222,81,1);
 private int powderTicks;
 private int silentTable=-1, wrongTable=-1, wrongTicks;
 private boolean freshTable;
 private void brewing(MinecraftClient client){
  var craft=CraftAssistantClient.AUTOMATION;
  var inv=client.player.getInventory();
  if(++ticks>800)throw new IllegalStateException("Brewing timeout "+craft.status()+" rods="+inv.count(Items.BLAZE_ROD)+" stone="+inv.count(Items.COBBLESTONE)+" stands="+inv.count(Items.BREWING_STAND));
  if(!started){
   if(!fixtureReady||inv.count(Items.DIRT)!=31*64||client.currentScreen!=null||!StorageAssistant.container(client,supply))return;
   var cells=new java.util.ArrayList<com.example.craftassistant.data.RecipeDefinition.Ingredient>();
   cells.add(new com.example.craftassistant.data.RecipeDefinition.Ingredient(1,new ItemStack(Items.BLAZE_ROD)));
   for(int i=3;i<6;i++)cells.add(new com.example.craftassistant.data.RecipeDefinition.Ingredient(i,new ItemStack(Items.COBBLESTONE)));
   var recipe=new com.example.craftassistant.data.RecipeDefinition("Brewing","test",0,new ItemStack(Items.BREWING_STAND),cells,"fixture:brewing");
   var store=CraftAssistantClient.STORE;
   String scope=StorageConfig.scope(client);
   store.add(recipe);store.bindCraftChest(scope,recipe,supply);
   store.load();
   if(!supply.equals(store.craftChest(scope,recipe))||store.craftChest("other",recipe)!=null)throw new IllegalStateException("Lost binding");
   craft.arm(client,recipe,65);started=true;return;
  }
  if(client.player.currentScreenHandler instanceof net.minecraft.screen.CraftingScreenHandler bench){
   if(silentTable<0)silentTable=bench.syncId;
   // Hide the result for this entire session. Repeating in the same window cannot succeed.
   if(bench.syncId==silentTable)bench.getSlot(0).setStack(ItemStack.EMPTY);
   else if(wrongTable<0 || bench.syncId==wrongTable){
    wrongTable=bench.syncId;
    if(!bench.getSlot(2).getStack().isEmpty() && !bench.getSlot(6).getStack().isEmpty()){
     bench.getSlot(0).setStack(new ItemStack(Items.BLAZE_POWDER,2));
     wrongTicks++;
    }
   }else if(!freshTable){
    if(wrongTicks<3 || inv.count(Items.BLAZE_POWDER)!=0)throw new IllegalStateException("Wrong preview collected");
    System.out.println("WRONG_PREVIEW_REOPEN_OK ticks="+wrongTicks);
    if(inv.count(Items.BREWING_STAND)!=0)throw new IllegalStateException("Collected invisible result");
    freshTable=true;
    System.out.println("TABLE_REOPEN_OK old="+silentTable+" new="+bench.syncId);
   }
  }
  if(inv.count(Items.BREWING_STAND)==64 && powderTicks<4
     && client.player.currentScreenHandler instanceof net.minecraft.screen.CraftingScreenHandler h){
   // Simulate transient slot 0 updates between the rod and cobblestone packets.
   h.getSlot(0).setStack(++powderTicks<4?new ItemStack(Items.BLAZE_POWDER,2):ItemStack.EMPTY);
  }
  if(inv.count(Items.COBBLESTONE)>192)throw new IllegalStateException("No room left for rods");
  if(craft.isActive())return;
  if(!freshTable||powderTicks!=4||inv.count(Items.BREWING_STAND)!=65||inv.count(Items.DIRT)!=1984||inv.count(Items.BLAZE_ROD)!=0
    ||inv.count(Items.COBBLESTONE)!=0||!client.player.currentScreenHandler.getCursorStack().isEmpty())
    throw new IllegalStateException("Wrong inventory "+craft.status()+" stands="+inv.count(Items.BREWING_STAND));
  if(warehouseResult==null){
   warehouseResult="checking";var server=client.getServer();
   server.execute(()->{
    var world=server.getOverworld();
    var chest=(net.minecraft.inventory.Inventory)world.getBlockEntity(supply);
    var other=(net.minecraft.inventory.Inventory)world.getBlockEntity(decoy);
    warehouseResult=chest.count(Items.COBBLESTONE)+" "+chest.count(Items.BLAZE_ROD)+" "+other.count(Items.BLAZE_ROD);
   });return;
  }
  if(warehouseResult.equals("checking"))return;
  if(!warehouseResult.equals("445 63 64"))throw new IllegalStateException("Wrong chest totals "+warehouseResult);
  System.out.println("BREWING_BUDGET_OK stands=65 cobble=195 rods=65 decoy=64 ticks="+ticks);
  if(client.currentScreen!=null)client.player.closeHandledScreen();
  stage=10;started=false;fixtureReady=false;ticks=0;
  var server=client.getServer();var uuid=client.player.getUuid();
  server.execute(()->{
   var world=server.getOverworld();var player=server.getPlayerManager().getPlayer(uuid);
   player.getInventory().clear();
   player.currentScreenHandler.sendContentUpdates();
   ((net.minecraft.inventory.Inventory)world.getBlockEntity(supply)).clear();
   fixtureReady=true;
  });
 }
 private boolean replenished,advancedDrag;
 private com.example.craftassistant.data.RecipeDefinition compression(Item input,Item output){
  var cells=new java.util.ArrayList<com.example.craftassistant.data.RecipeDefinition.Ingredient>();
  for(int i=0;i<9;i++)cells.add(new com.example.craftassistant.data.RecipeDefinition.Ingredient(i,new ItemStack(input)));
  return new com.example.craftassistant.data.RecipeDefinition(output.toString(),"test",2,new ItemStack(output),cells,"fixture:"+output);
 }
 private void replenishedChain(MinecraftClient client){
  var craft=CraftAssistantClient.AUTOMATION;var inv=client.player.getInventory();
  if(++ticks>800)throw new IllegalStateException("Idle refill timeout "+craft.status()+" nuggets="+inv.count(Items.GOLD_NUGGET)+" ingots="+inv.count(Items.GOLD_INGOT));
  if(!started){
   if(!fixtureReady||inv.count(Items.DIRT)!=0||client.currentScreen!=null)return;
   var store=CraftAssistantClient.STORE;
   store.setChestSearchRadius(2);store.setMaxContainerSweeps(1);
   var producer=compression(Items.GOLD_NUGGET,Items.GOLD_INGOT);
   var target=compression(Items.GOLD_INGOT,Items.GOLD_BLOCK);
   store.add(producer);store.add(target);
   try {
    var full=com.example.craftassistant.automation.CraftPlanner.create(store.all(),Map.of(),target,1);
    if(full.scheduledCrafts()!=10||full.missingResources().size()!=1||full.missingResources().get(0).count()!=81)
     throw new IllegalStateException("Incorrect chain demand");
    var large=com.example.craftassistant.automation.CraftPlanner.window(store.all(),Map.of(),target,1000000);
    if(large.scheduledCrafts()<=0||large.scheduledCrafts()>10000000||large.missingResources().get(0).count()%81!=0)
     throw new IllegalStateException("Invalid bounded chain");
    var stock=Map.of(com.example.craftassistant.data.RecipeStore.matchKey(producer.output()),9L,
                     com.example.craftassistant.data.RecipeStore.matchKey(new ItemStack(Items.GOLD_NUGGET)),64L);
    if(com.example.craftassistant.automation.CraftPlanner.remainingDemand(store.all(),stock,target,1,producer)!=0)
     throw new IllegalStateException("Requested surplus intermediates");
   } catch(com.example.craftassistant.automation.CraftPlanner.PlanningException error){throw new IllegalStateException(error);}
   craft.arm(client,target,1);started=true;return;
  }
  if(!replenished&&craft.isWaitingForResources()&&client.currentScreen==null){
   replenished=true;
   var server=client.getServer();server.execute(()->{
    var chest=(net.minecraft.inventory.Inventory)server.getOverworld().getBlockEntity(supply);
    chest.setStack(0,new ItemStack(Items.GOLD_NUGGET,64));chest.setStack(1,new ItemStack(Items.GOLD_NUGGET,17));
    chest.markDirty();
   });return;
  }
  if(!advancedDrag && client.player.currentScreenHandler instanceof net.minecraft.screen.CraftingScreenHandler h
        && h.getCursorStack().isOf(Items.GOLD_NUGGET)&&h.getCursorStack().getCount()==1&&h.getSlot(1).getStack().getCount()==7){
   // Replay the 8,7,...,7 server snapshot with an already consumed drag remainder.
   client.interactionManager.clickSlot(h.syncId,1,0,net.minecraft.screen.slot.SlotActionType.PICKUP,client.player);
   advancedDrag=true;return;
  }
  if(craft.isActive())return;
  if(!advancedDrag||!replenished||inv.count(Items.GOLD_BLOCK)!=1||inv.count(Items.GOLD_NUGGET)!=0||inv.count(Items.GOLD_INGOT)!=0
      ||!client.player.currentScreenHandler.getCursorStack().isEmpty())throw new IllegalStateException("Wrong chain result "+craft.status());
  System.out.println("IDLE_REFILL_CHAIN_OK 64+17 => 9 => 1 ticks="+ticks);
  if(client.currentScreen!=null)client.player.closeHandledScreen();
  stage=11;started=false;fixtureReady=false;ticks=0;
  var server=client.getServer();
  server.execute(()->{
   var world=server.getOverworld();
   for(var pos:new BlockPos[]{supply,decoy}){
    var chest=(net.minecraft.inventory.Inventory)world.getBlockEntity(pos);
    chest.clear();
    chest.setStack(0,new ItemStack(Items.DIAMOND,9));chest.markDirty();
   }
   fixtureReady=true;
  });
 }
 private int openedSupplies,stopTick;
 private net.minecraft.screen.ScreenHandler lastSupply;
 private void earlyCraftAndStop(MinecraftClient client){
  var craft=CraftAssistantClient.AUTOMATION;var inv=client.player.getInventory();
  if(++ticks>450)throw new IllegalStateException("Early craft timeout "+craft.status());
  if(!started){
   if(!fixtureReady||client.currentScreen!=null)return;
   var target=compression(Items.DIAMOND,Items.DIAMOND_BLOCK);
   var store=CraftAssistantClient.STORE;
   String scope=StorageConfig.scope(client);store.add(target);
   CraftChestPicker.begin(client,target,()->{});
   CraftChestPicker.select(client,supply,true);
   CraftChestPicker.select(client,decoy,true);
   CraftChestPicker.select(client,supply,true);
   store.load();
   if(!store.craftChests(scope,target).equals(java.util.List.of(supply,decoy)) ||
      !store.craftChests("other",target).isEmpty())throw new IllegalStateException("Multi binding failed");
   CraftChestPicker.select(client,supply,false);
   if(!store.craftChests(scope,target).equals(java.util.List.of(decoy)))throw new IllegalStateException("LMB removed both");
   CraftChestPicker.select(client,supply,true);
   CraftChestPicker.back(client);
   if(CraftChestPicker.active())throw new IllegalStateException("Picker still active");
   com.example.craftassistant.ui.LayoutProbe.verify(client,target);
   System.out.println("MULTI_CHEST_OK");
   craft.arm(client,target,2);started=true;return;
  }
  var handler=client.player.currentScreenHandler;
  if(handler instanceof net.minecraft.screen.GenericContainerScreenHandler && handler!=lastSupply){
   lastSupply=handler;
   if(++openedSupplies>1&&inv.count(Items.DIAMOND_BLOCK)==0)
    throw new IllegalStateException("Visited next container before using nine diamonds");
  }
  if(stopTick==0&&inv.count(Items.DIAMOND_BLOCK)==1&&handler instanceof net.minecraft.screen.CraftingScreenHandler
          &&handler.getCursorStack().isOf(Items.DIAMOND)){
   long w=client.getWindow().getHandle();
   if(!CraftAssistantClient.handleGlobalKey(w,GLFW.GLFW_KEY_KP_1,0,GLFW.GLFW_PRESS)||craft.isActive())
    throw new IllegalStateException("Keypad stop delayed on workbench");
   stopTick=ticks;return;
  }
  if(stopTick==0||ticks-stopTick<12)return;
  if(openedSupplies>3)throw new IllegalStateException("Reopened a depleted container "+openedSupplies);
  if(craft.isActive()||inv.count(Items.DIAMOND_BLOCK)!=1||inv.count(Items.DIAMOND)!=9
      ||!handler.getCursorStack().isEmpty())throw new IllegalStateException("Queued clicks continued after stop");
  CraftAssistantClient.QUICK_AUTOMATION.armQuickCraft(client,compression(Items.DIAMOND,Items.DIAMOND_BLOCK));
  if(!CraftAssistantClient.QUICK_AUTOMATION.isActive()
      ||!CraftAssistantClient.handleGlobalKey(client.getWindow().getHandle(),GLFW.GLFW_KEY_1,0,GLFW.GLFW_PRESS)
      ||CraftAssistantClient.QUICK_AUTOMATION.isActive())throw new IllegalStateException("Top row stop failed");
  System.out.println("EARLY_CRAFT_PICKER_STOP_OK opened="+openedSupplies+" ticks="+ticks);
  client.player.closeHandledScreen();
  stage=12;ticks=0;started=false;fixtureReady=false;
  var server=client.getServer();var uuid=client.player.getUuid();
  server.execute(()->{
   var world=server.getOverworld();var player=server.getPlayerManager().getPlayer(uuid);
   player.getInventory().clear();
   for(int i=0;i<2;i++)player.getInventory().setStack(i,new ItemStack(Items.DIRT,64));
   player.currentScreenHandler.sendContentUpdates();
   var chest=(net.minecraft.inventory.Inventory)world.getBlockEntity(supply);chest.clear();
   for(int i=0;i<27;i++)chest.setStack(i,new ItemStack(Items.OAK_LOG,64));
   chest.markDirty();fixtureReady=true;
  });
 }
 private com.example.craftassistant.data.RecipeDefinition wood(Item in, Item out,int count,String id,int... slots){
  var cells=new java.util.ArrayList<com.example.craftassistant.data.RecipeDefinition.Ingredient>();
  for(int slot:slots)cells.add(new com.example.craftassistant.data.RecipeDefinition.Ingredient(slot,new ItemStack(in)));
  return new com.example.craftassistant.data.RecipeDefinition(id,"wood",0,new ItemStack(out,count),cells,"minecraft:"+id);
 }
 private int peakLogs;
 private void composters(MinecraftClient client){
  var craft=CraftAssistantClient.AUTOMATION;var inv=client.player.getInventory();
  if(++ticks>1400)throw new IllegalStateException("Wood timeout "+craft.status());
  if(!started){
   if(!fixtureReady||inv.count(Items.DIRT)!=128||client.currentScreen!=null)return;
   var store=CraftAssistantClient.STORE;
   store.add(wood(Items.OAK_LOG,Items.OAK_PLANKS,4,"oak_planks",4));
   store.add(wood(Items.OAK_PLANKS,Items.OAK_SLAB,6,"oak_slab",6,7,8));
   var target=wood(Items.OAK_SLAB,Items.COMPOSTER,1,"composter",0,2,3,5,6,7,8);
   store.add(target);store.bindCraftChest(StorageConfig.scope(client),target,supply);
   craft.arm(client,target,100000);started=true;return;
  }
  peakLogs=Math.max(peakLogs,inv.count(Items.OAK_LOG));
  if(!craft.isActive()||craft.waitingForSpace()||peakLogs>448)throw new IllegalStateException("Wood overflow "+peakLogs+" "+craft.status());
  if(inv.count(Items.COMPOSTER)<128)return;
  craft.stop(client);
  System.out.println("COMPOSTERS_OK made="+inv.count(Items.COMPOSTER)+" peakLogs="+peakLogs+" ticks="+ticks);
  if(client.currentScreen!=null)client.player.closeHandledScreen();
  stage=13;ticks=0;started=false;fixtureReady=false;
 }
 private void prepareRefill(MinecraftClient client){
  var server=client.getServer();var uuid=client.player.getUuid();
  server.execute(()->{
   var player=server.getPlayerManager().getPlayer(uuid);
   // The previous craft can still own the server handler after the client closes it.
   if(fixtureReady||player.currentScreenHandler!=player.playerScreenHandler)return;
   player.getInventory().clear();
   server.getRecipeManager().get(new net.minecraft.util.Identifier("minecraft:brewing_stand")).ifPresent(recipe->player.unlockRecipes(java.util.List.of(recipe)));
   for(int i=9;i<17;i++)player.getInventory().setStack(i,new ItemStack(i<11?Items.BLAZE_ROD:Items.COBBLESTONE,i==10?63:64));
   player.currentScreenHandler.sendContentUpdates();
   fixtureReady=true;
  });
 }
 private volatile boolean refilled;
 private boolean requestedRefill;
 private void refilledBrewing(MinecraftClient client){
  var craft=CraftAssistantClient.AUTOMATION;var inv=client.player.getInventory();
  if(++ticks>450)throw new IllegalStateException("Refill timeout "+craft.status()+" ready="+fixtureReady+" menu="+client.currentScreen+" rods="+inv.count(Items.BLAZE_ROD)+" stone="+inv.count(Items.COBBLESTONE));
  if(!fixtureReady&&ticks%5==0&&client.currentScreen==null)prepareRefill(client);
  if(!started){
   if(!fixtureReady||client.currentScreen!=null||inv.count(Items.BLAZE_ROD)!=127||inv.count(Items.COBBLESTONE)!=384)return;
   var base=CraftAssistantClient.STORE.findByOutput(new ItemStack(Items.BREWING_STAND));
   var recipe=new com.example.craftassistant.data.RecipeDefinition("Stands","test",0,base.output(),base.ingredients(),"minecraft:brewing_stand");
   var table=new net.minecraft.screen.CraftingScreenHandler(123,inv);
   for(int slot:new int[]{2,4,5,6})table.getSlot(slot).setStack(new ItemStack(slot==2?Items.BLAZE_ROD:Items.COBBLESTONE));
   table.getSlot(0).setStack(new ItemStack(Items.BREWING_STAND));
   var gate=new com.example.craftassistant.automation.RefillGate();
   gate.capture(table);
   for(int slot:new int[]{2,4,5,6})table.getSlot(slot).setStack(ItemStack.EMPTY);
   var materials=new net.minecraft.inventory.SimpleInventory(4);
   materials.setStack(0,new ItemStack(Items.COBBLESTONE,2));
   materials.setStack(1,new ItemStack(Items.BLAZE_ROD));
   if(gate.canRepeat(table,materials))throw new IllegalStateException("Partial recipe permitted");
   materials.setStack(2,new ItemStack(Items.COBBLESTONE));
   if(!gate.canRepeat(table,materials))throw new IllegalStateException("Complete recipe rejected");
   materials.setStack(1,ItemStack.EMPTY);
   if(gate.canRepeat(table,materials))throw new IllegalStateException("Missing rod permitted");
   System.out.println("REFILL_GATE_OK");
   craft.arm(client,recipe,127);started=true;return;
  }
  if(!requestedRefill && inv.count(Items.BREWING_STAND)==64){
   requestedRefill=true;
   var server=client.getServer();var uuid=client.player.getUuid();
   server.execute(()->{
    var player=server.getPlayerManager().getPlayer(uuid);
    var table=player.currentScreenHandler;
    if(!(table instanceof net.minecraft.screen.CraftingScreenHandler)||player.getInventory().count(Items.BREWING_STAND)!=64)return;
    // Replay a server that immediately loads the next four stacks without
    // opening another menu. Only move real stacks from this test player's inventory.
    for(int slot:new int[]{2,4,5,6}){
     var item=slot==2?Items.BLAZE_ROD:Items.COBBLESTONE;
     for(int i=0;i<36;i++)if(player.getInventory().getStack(i).isOf(item)){
      table.getSlot(slot).setStack(player.getInventory().removeStack(i,64));break;
     }
    }
    table.sendContentUpdates();
    refilled=true;
   });
  }
  if(craft.isActive())return;
  if(!refilled || inv.count(Items.COBBLESTONE_SLAB)!=0 || inv.count(Items.BREWING_STAND)!=127 || inv.count(Items.COBBLESTONE)!=3 ||
      inv.count(Items.BLAZE_ROD)!=0 || !craft.lastError().isEmpty() || !client.player.currentScreenHandler.getCursorStack().isEmpty())
   throw new IllegalStateException("Refill failure "+craft.status()+" refilled="+refilled+" stands="+inv.count(Items.BREWING_STAND));
  System.out.println("BREWING_REFILL_OK stands=127 returned=3 ticks="+ticks);
  if(client.currentScreen!=null)client.player.closeHandledScreen();
  stage=14;ticks=0;started=false;fixtureReady=false;stable=0;
  var host=client.getServer();var id=client.player.getUuid();
  host.execute(()->{
   var level=host.getOverworld();var actor=host.getPlayerManager().getPlayer(id);
   for(int x=236;x<249;x++)for(int z=-5;z<=8;z++)for(int y=80;y<=85;y++)
    level.setBlockState(new BlockPos(x,y,z),(y==80?Blocks.STONE:Blocks.AIR).getDefaultState());
   actor.teleport(level,242.5,81,1.5,180,0);
   var bag=actor.getInventory();bag.clear();
   bag.setStack(0,new ItemStack(Items.COBBLESTONE,6));
   bag.setStack(1,new ItemStack(Items.BREWING_STAND,6));
   int n=2;
   for(var ingredient:new Item[]{Items.BLAZE_POWDER,Items.NETHER_WART,Items.SUGAR,Items.GLOWSTONE_DUST})
    bag.setStack(n++,new ItemStack(ingredient,6));
   for(int j=0;j<18;j++)bag.setStack(n++,PotionUtil.setPotion(new ItemStack(Items.POTION),Potions.WATER));
   actor.currentScreenHandler.sendContentUpdates();fixtureReady=true;
  });
 }
 private void brewSpeed(MinecraftClient client){
  var farm=CraftAssistantClient.FARM;
  var bag=client.player.getInventory();
  if(++ticks>3200)throw new IllegalStateException("Speed timeout "+stable+" "+farm.status()+" "+BrewRun.status()+" "+client.player.getPos());
  if(!fixtureReady)return;
  if(client.player.getBlockX()<235){if(started)throw new IllegalStateException("Builder left brewing area");return;}
  if(ticks%100==0)System.out.println("BREW_PROGRESS "+stable+" "+ticks+" "+farm.status()+" "+BrewRun.status()+" "+client.player.getPos());
  if(stable<3){
   if(!started){
    if(client.currentScreen!=null||bag.count(Items.BREWING_STAND)==0)return;
    var type=new Blueprint.Design[]{Blueprint.Design.BREW,Blueprint.Design.BREW_ROW,Blueprint.Design.BREW_BANK}[stable];
    plan=Blueprint.create(type,1,Blocks.COBBLESTONE,new BlockPos(242,81,0));
    String problem=farm.applyBlueprint(client,plan);
    if(!problem.isEmpty())throw new IllegalStateException(problem);
    started=true;return;
   }
   if(farm.hasJob())return;
   if(plan.cells().stream().anyMatch(cell->!cell.matches(client.world.getBlockState(cell.pos()))))return;
   System.out.println("BREW_BUILD_OK "+plan.design+" tick="+ticks);
   stable++;started=false;return;
  }
  if(!started){
   String issue=BrewRun.start(client,plan);
   if(!issue.isEmpty())throw new IllegalStateException(issue+" "+client.player.getPos());
   started=true;return;
  }
  if(BrewRun.active())return;
  int speed=0;
  for(int n=0;n<36;n++)if(bag.getStack(n).isOf(Items.POTION)&&PotionUtil.getPotion(bag.getStack(n))==Potions.STRONG_SWIFTNESS)speed++;
  if(speed!=18||!client.player.currentScreenHandler.getCursorStack().isEmpty())throw new IllegalStateException("Speed count "+speed+" "+BrewRun.status());
  System.out.println("BREW_SPEED_II_OK count="+speed+" tick="+ticks);
  stage=15;stable=ticks=0;started=fixtureReady=false;
  var host=client.getServer();var id=client.player.getUuid();
  plan=Blueprint.create(Blueprint.Design.LINE,1,Blocks.STONE,new BlockPos(258,81,0));
  host.execute(()->{
   var level=host.getOverworld();var actor=host.getPlayerManager().getPlayer(id);
   for(int x=250;x<270;x++)for(int z=-6;z<10;z++)for(int y=80;y<=86;y++)
    level.setBlockState(new BlockPos(x,y,z),(y==80?Blocks.STONE:Blocks.AIR).getDefaultState());
   actor.teleport(level,258.5,81,1.5,0,0);
   var lineBag=actor.getInventory();lineBag.clear();
   lineBag.setStack(0,new ItemStack(Items.STONE,5));
   lineBag.setStack(1,new ItemStack(Items.BREWING_STAND));
   lineBag.setStack(2,new ItemStack(Items.BARREL,2));
   lineBag.setStack(3,new ItemStack(Items.WATER_BUCKET));
   actor.currentScreenHandler.sendContentUpdates();fixtureReady=true;
  });
 }
 private void batch(MinecraftClient c){
  var host=c.getServer();var uuid=c.player.getUuid();var craft=CraftAssistantClient.AUTOMATION;
  var a=new BlockPos(-2,100,2);var b=new BlockPos(2,100,2);var table=new BlockPos(10,100,0);
  if(++ticks>1000)throw new IllegalStateException("Batch timeout "+stage+" "+craft.status()+" pos="+c.player.getPos());
  if(ticks==1){
   host.execute(()->{
    var w=host.getOverworld();var actor=host.getPlayerManager().getPlayer(uuid);
    for(int x=-5;x<=14;x++)for(int z=-4;z<=5;z++)for(int y=99;y<=104;y++)
     w.setBlockState(new BlockPos(x,y,z),(y==99?Blocks.STONE:Blocks.AIR).getDefaultState());
    actor.changeGameMode(GameMode.SURVIVAL);actor.teleport(w,.5,100,.5,0,0);
    actor.getInventory().clear();actor.currentScreenHandler.sendContentUpdates();
    w.setBlockState(table,Blocks.CRAFTING_TABLE.getDefaultState());
    for(var pos:new BlockPos[]{a,b}){
     w.setBlockState(pos,Blocks.CHEST.getDefaultState());
     var chest=(net.minecraft.inventory.Inventory)w.getBlockEntity(pos);
     chest.setStack(0,new ItemStack(Items.GOLD_NUGGET,pos.equals(a)?9:54));chest.markDirty();
    }
    fixtureReady=true;
   });
   return;
  }
  if(!fixtureReady)return;
  var h=c.player.currentScreenHandler;
  var bag=c.player.getInventory();
  if(!started){
   if(c.currentScreen!=null||c.player.getBlockY()!=100||!StorageAssistant.container(c,b))return;
   var recipe=compression(Items.GOLD_NUGGET,Items.GOLD_INGOT);
   var store=CraftAssistantClient.STORE;store.add(recipe);
   for(var pos:new BlockPos[]{a,b})store.bindCraftChest(StorageConfig.scope(c),recipe,pos);
   craft.arm(c,recipe,7);started=true;return;
  }
  if(stage==0){
   if(h instanceof net.minecraft.screen.CraftingScreenHandler&&!sawOpen){
    sawOpen=true;
    if(bag.count(Items.GOLD_NUGGET)!=63)throw new IllegalStateException("Left before collecting both inputs");
   }
   if(craft.isActive())return;
   if(bag.count(Items.GOLD_INGOT)!=7||c.player.getX()<5)throw new IllegalStateException("Batch or walk failed "+craft.status());
   System.out.println("BATCH_WALK_OK "+c.player.getPos());
   if(!(h instanceof net.minecraft.screen.CraftingScreenHandler)){
    if(ticks%10==0)c.interactionManager.interactBlock(c.player,net.minecraft.util.Hand.MAIN_HAND,WarehouseWalk.visible(c,c.player.getEyePos(),table));
    return;
   }
   stage=1;
   host.execute(()->{
    var actor=host.getPlayerManager().getPlayer(uuid);var menu=actor.currentScreenHandler;
    actor.getInventory().setStack(12,new ItemStack(Items.GOLD_NUGGET,64));
    for(int i=1;i<=9;i++)menu.getSlot(i).setStack(new ItemStack(Items.GOLD_NUGGET));
    menu.sendContentUpdates();
   });
   return;
  }
  if(stage==1){
   if(ticks%40==0)System.out.println("MANUAL_WAIT "+h.syncId+" stock="+bag.count(Items.GOLD_NUGGET)+" result="+h.getSlot(0).getStack());
   if(bag.count(Items.GOLD_NUGGET)!=64||!h.getSlot(0).getStack().isOf(Items.GOLD_INGOT))return;
   c.interactionManager.clickSlot(h.syncId,0,0,net.minecraft.screen.slot.SlotActionType.QUICK_MOVE,c.player);
   // Only the real IPN after-craft event may initiate refill.
   stage=2;stable=ticks;return;
  }
  if(stage==2&&ticks-stable>30){
   if(!h.getCursorStack().isEmpty()||bag.count(Items.GOLD_NUGGET)!=1)throw new IllegalStateException("Wrong refill "+h.getCursorStack()+" remaining="+bag.count(Items.GOLD_NUGGET));
   for(int i=1;i<=9;i++)if(h.getSlot(i).getStack().getCount()!=7)throw new IllegalStateException("Wrong cell "+i);
   System.out.println("IPN_REFILL_OK 64 = 9x7 + 1");c.scheduleStop();
  }
 }
 private void wall(MinecraftClient client){
  var host=client.getServer();var id=client.player.getUuid();var farm=CraftAssistantClient.FARM;
  var depot=new BlockPos(-3,100,1);
  if(plan==null){
   plan=Blueprint.create(Blueprint.Design.WALL,Blueprint.wallSize(12,2,10),Blocks.BRICKS,new BlockPos(0,100,0));
   host.execute(()->{
    var level=host.getOverworld();var actor=host.getPlayerManager().getPlayer(id);
    for(int x=-5;x<15;x++)for(int z=-3;z<=6;z++)for(int y=99;y<=112;y++)
     level.setBlockState(new BlockPos(x,y,z),(y==99?Blocks.SMOOTH_STONE:Blocks.AIR).getDefaultState());
    actor.changeGameMode(GameMode.SURVIVAL);
    actor.teleport(level,-1.5,100,1.5,0,0);
    level.setBlockState(depot,Blocks.CHEST.getDefaultState());
    var chest=(net.minecraft.inventory.Inventory)level.getBlockEntity(depot);
    for(int i=0;i<6;i++)chest.setStack(i,new ItemStack(i<4?Items.BRICKS:Items.DIRT,64));
    var bag=actor.getInventory();bag.clear();
    bag.setStack(0,new ItemStack(Items.BRICKS,7));
    bag.setStack(1,new ItemStack(Items.DIAMOND_SHOVEL));
    actor.currentScreenHandler.sendContentUpdates();fixtureReady=true;
   });
   return;
  }
  if(++ticks>4500)throw new IllegalStateException("Wall timeout "+farm.status());
  if(!fixtureReady)return;
  if(!started){
   if(client.player.getBlockY()!=100||client.player.getInventory().count(Items.BRICKS)!=7||client.currentScreen!=null)return;
   if(!client.world.getBlockState(depot).isOf(Blocks.CHEST))return;
   com.example.craftassistant.ui.LayoutProbe.wallControls(client,depot);
   String issue=farm.applyBlueprint(client,plan);
   if(!issue.isEmpty())throw new IllegalStateException(issue);
   started=true;return;
  }
  if(ticks%100==0)System.out.println("WALL "+ticks+" "+farm.status()+" at "+client.player.getPos()+" dirt="+plan.scaffold().stream().filter(c->c.matches(client.world.getBlockState(c.pos()))).count());
  if(farm.hasJob())return;
  if(plan.cells().stream().anyMatch(c->!c.matches(client.world.getBlockState(c.pos())))||
     plan.scaffold().stream().anyMatch(c->!client.world.getBlockState(c.pos()).isAir()))throw new IllegalStateException("Incomplete wall");
  if(client.player.getInventory().count(Items.BRICKS)>0)throw new IllegalStateException("Unused bricks not returned");
  System.out.println("WALL_OK "+plan.cells().size());client.scheduleStop();
 }
 private volatile String machineError="";
 private void machine(MinecraftClient client){
  var host=client.getServer();var id=client.player.getUuid();var farm=CraftAssistantClient.FARM;
  if(plan==null){
   plan=Blueprint.create(Blueprint.Design.AUTO_SPEED,1,Blocks.STONE,new BlockPos(0,100,0));
   host.execute(()->{
    var level=host.getOverworld();var actor=host.getPlayerManager().getPlayer(id);
    for(int x=-21;x<=26;x++)for(int z=-17;z<=18;z++)for(int y=99;y<=109;y++)
     level.setBlockState(new BlockPos(x,y,z),(y==99?Blocks.SMOOTH_STONE:Blocks.AIR).getDefaultState());
    actor.changeGameMode(GameMode.SURVIVAL);
    actor.teleport(level,-8.5,100,2.5,0,0);
    var bag=actor.getInventory();bag.clear();
    var counts=new java.util.LinkedHashMap<Item,Integer>();
    for(var cell:plan.cells())counts.merge(cell.item(),1,Integer::sum);
    counts.forEach((item,n)->{
     for(int i=0;i<n;i+=64)actor.giveItemStack(new ItemStack(item,Math.min(n-i,64)));
    });
    actor.currentScreenHandler.sendContentUpdates();fixtureReady=true;
   });
   return;
  }
  if(++ticks>15800||!machineError.isEmpty())throw new IllegalStateException("Machine "+machineError+" "+farm.status());
  if(!fixtureReady)return;
  if(!started){
   if(client.player.getBlockY()!=100||client.player.getInventory().count(Items.REPEATER)!=214||client.currentScreen!=null)return;
   String issue=farm.applyBlueprint(client,plan);
   if(!issue.isEmpty())throw new IllegalStateException(issue);
   started=true;return;
  }
  if(ticks%200==0){
   var open=plan.cells().stream().filter(c->!c.matches(client.world.getBlockState(c.pos()))).toList();
   System.out.println("MACHINE tick="+ticks+" pending="+open.size()+" at="+client.player.getPos()+" "+farm.status()+" first="+open.stream().limit(2).toList());
   if(stable==0){
    if(open.size()==lastPending&&++idleSamples>4)throw new IllegalStateException("Stalled "+farm.status());
    if(open.size()!=lastPending)idleSamples=0;
    lastPending=open.size();
   }
  }
  if(BrewRun.active())throw new IllegalStateException("Client brewing was enabled");
  if(farm.hasJob())return;
  if(stable==0){
   stable=ticks;
   host.execute(()->{
    var level=host.getOverworld();var actor=host.getPlayerManager().getPlayer(id);
    for(var cell:plan.cells())if(!cell.matches(level.getBlockState(cell.pos()))){machineError="not built "+cell;return;}
    System.out.println("MACHINE_BUILD_OK "+plan.cells().size());
    for(var cell:plan.cells()){
     var p=cell.pos();
     if(cell.block()==Blocks.CHEST){
      var item=p.equals(plan.position(-1,7,4))?Items.GLASS_BOTTLE:p.equals(plan.position(-1,7,0))?Items.NETHER_WART:p.equals(plan.position(0,7,-1))?Items.SUGAR:p.equals(plan.position(1,5,1))?Items.BLAZE_POWDER:Items.GLOWSTONE_DUST;
      var inv=(net.minecraft.inventory.Inventory)level.getBlockEntity(p);
      inv.setStack(0,new ItemStack(item,item==Items.GLASS_BOTTLE?6:5));
      inv.markDirty();level.updateComparators(p,cell.block());
     }

    }
   });
  }
  if(ticks==stable+40)host.execute(()->{
   var level=host.getOverworld();var actor=host.getPlayerManager().getPlayer(id);
   var p=plan.position(-16,5,11);
   level.getBlockState(p).onUse(level,actor,net.minecraft.util.Hand.MAIN_HAND,new net.minecraft.util.hit.BlockHitResult(Vec3d.ofCenter(p),Direction.UP,p,false));
  });
  if(ticks==stable+3400)host.execute(()->{
   var level=host.getOverworld();var out=(net.minecraft.inventory.Inventory)level.getBlockEntity(plan.position(1,3,0));
   int n=0;
   for(int i=0;i<out.size();i++)if(!out.getStack(i).isEmpty()){
    if(PotionUtil.getPotion(out.getStack(i))!=Potions.STRONG_SWIFTNESS){machineError="wrong potion";return;}
    n++;
   }
   if(n!=6){machineError="output "+n;return;}
   for(int x=-1;x<=1;x++){
    var in=(net.minecraft.inventory.Inventory)level.getBlockEntity(plan.position(x,x==1?6:5,x==0?-1:0));
    if(in.getStack(0).getCount()!=3){machineError="unexpected ingredient use";return;}
   }
   System.out.println("MACHINE_SPEED_OK 6");
   client.execute(client::scheduleStop);
  });
 }
 private int lastPending=-1,idleSamples;
 private void production(MinecraftClient client){
  var farm=CraftAssistantClient.FARM;
  if(++ticks%100==0)System.out.println("LINE_PROGRESS "+stable+" "+ticks+" "+farm.status()+" "+BrewRun.status()+" "+client.player.getPos());
  if(ticks>4100)throw new IllegalStateException("Production timeout "+stable+" "+farm.status());
  if(!fixtureReady)return;
  var host=client.getServer();var id=client.player.getUuid();
  if(stable==0||stable==3){
   if(!started){
    if(stable==3&&client.player.getY()<100)return;
    if(client.currentScreen!=null||client.player.getInventory().count(stable==0?Items.WATER_BUCKET:Items.GLASS)==0)return;
    if(stable==3)farm.config().chest(StorageConfig.scope(client),new BlockPos(255,101,0),true,true);
    String issue=farm.applyBlueprint(client,plan);
    if(!issue.isEmpty())throw new IllegalStateException(issue);
    started=true;return;
   }
   if(farm.hasJob())return;
   if(plan.cells().stream().anyMatch(cell->!cell.matches(client.world.getBlockState(cell.pos()))))return;
   if(stable==3){
    System.out.println("SKY_OK "+plan.cells().size()+" blocks");
    System.out.println("CRAFT_ASSISTANT_SURVIVAL_REPAIR_OK");client.scheduleStop();return;
   }
   System.out.println("LINE_BUILT");stable=1;fixtureReady=false;
   host.execute(()->{
    var level=host.getOverworld();var actor=host.getPlayerManager().getPlayer(id);
    actor.teleport(level,258.5,81,1.5,0,0);
    var input=(net.minecraft.inventory.Inventory)level.getBlockEntity(plan.position(-1,0,0));
    input.setStack(0,new ItemStack(Items.GLASS_BOTTLE,3));int i=1;
    for(var item:new Item[]{Items.BLAZE_POWDER,Items.SUGAR,Items.NETHER_WART,Items.GLOWSTONE_DUST})input.setStack(i++,new ItemStack(item));
    fixtureReady=true;
   });
   return;
  }
  if(stable==1){
   if(client.player.getPos().squaredDistanceTo(258.5,81,1.5)>.1)return;
   String issue=BrewRun.start(client,plan);
   if(!issue.isEmpty())throw new IllegalStateException(issue);
   stable=2;return;
  }
  if(BrewRun.active())return;
  stable=3;started=fixtureReady=false;
  host.execute(()->{
   var level=host.getOverworld();var actor=host.getPlayerManager().getPlayer(id);
   var output=(net.minecraft.inventory.Inventory)level.getBlockEntity(plan.position(1,0,0));
   int speed=0;
   for(int i=0;i<27;i++)if(PotionUtil.getPotion(output.getStack(i))==Potions.STRONG_SWIFTNESS)speed++;
   if(speed!=3)throw new IllegalStateException("Output "+speed+" "+BrewRun.status());
   System.out.println("LINE_OUTPUT_OK "+speed);
   plan=Blueprint.create(Blueprint.Design.SKY,Blueprint.size(8,8,5),Blocks.COBBLESTONE,new BlockPos(258,100,0));
   for(int x=255;x<258;x++)for(int z=-2;z<3;z++)level.setBlockState(new BlockPos(x,100,z),Blocks.STONE.getDefaultState());
   actor.teleport(level,256.5,101,.5,0,0);
   var bag=actor.getInventory();bag.clear();
   var depot=new BlockPos(255,101,0);
   level.setBlockState(depot,Blocks.CHEST.getDefaultState());
   var chest=(net.minecraft.inventory.Inventory)level.getBlockEntity(depot);
   for(int n=0;n<8;n++)chest.setStack(n,new ItemStack(n<4?Items.COBBLESTONE:Items.GLASS,64));
   bag.setStack(0,new ItemStack(Items.COBBLESTONE,12));
   bag.setStack(1,new ItemStack(Items.GLASS,2));
   actor.currentScreenHandler.sendContentUpdates();fixtureReady=true;
  });

 }
 private void foodAndBerries(MinecraftClient client){
  if(!fixtureReady)return;
  var farm=CraftAssistantClient.FARM;
  var bush=new BlockPos(210,81,1);
  int hunger=client.player.getHungerManager().getFoodLevel();
  if(++ticks>900)throw new IllegalStateException("Food or berry harvest timed out: "+farm.status()+" hunger="+hunger+" pos="+client.player.getPos());
  if(!started){
   if(client.player.getBlockX()!=205||hunger!=7||!client.world.getBlockState(bush).isOf(Blocks.SWEET_BERRY_BUSH))return;
   var scope=com.example.craftassistant.storage.StorageConfig.scope(client);
   farm.config().chest(scope,new BlockPos(203,81,0),true,true);
   farm.config().chest(scope,new BlockPos(209,81,-2),true,true);
   var crop=com.example.craftassistant.farm.FarmRules.Crop.BERRY;
   var zone=com.example.craftassistant.farm.FarmConfig.Zone.of(scope,bush.down(),new BlockPos(215,80,1),crop);
   if(!farm.config().add(zone))throw new IllegalStateException("Berry field setup failed");
   farm.start(client,crop);started=true;return;
  }
  if(client.player.currentScreenHandler instanceof net.minecraft.screen.GenericContainerScreenHandler chest
      &&client.player.getBlockX()==205&&chest.getSlot(0).getStack().isEmpty()&&!sawOpen){
   var before=client.currentScreen;
   long window=client.getWindow().getHandle();
   boolean hidden=CraftAssistantClient.STORE.isInterfaceHidden();
   for(int action:new int[]{GLFW.GLFW_PRESS,GLFW.GLFW_REPEAT,GLFW.GLFW_PRESS}){
    if(!CraftAssistantClient.handleGlobalKey(window,GLFW.GLFW_KEY_MINUS,0,action))
     throw new IllegalStateException("Visibility key ignored in chest");
    if(action==GLFW.GLFW_PRESS)hidden=!hidden;
    if(hidden!=CraftAssistantClient.STORE.isInterfaceHidden()||client.currentScreen!=before)
     throw new IllegalStateException("Visibility toggle changed the container or repeated");
   }
   sawOpen=true;
  }
  if(hunger<13||client.player.getInventory().count(Items.SWEET_BERRIES)==0
      ||client.world.getBlockState(bush).get(SweetBerryBushBlock.AGE)!=1)return;
  if(!sawOpen)throw new IllegalStateException("Expected the first, empty food chest to be checked");
  System.out.println("FARM_FOOD_AND_BERRIES_OK");
  if(!CraftAssistantClient.handleGlobalKey(client.getWindow().getHandle(),GLFW.GLFW_KEY_KP_1,0,GLFW.GLFW_PRESS))
   throw new IllegalStateException("Stop key ignored");
  stage=5;ticks=0;
 }
 private int count(MinecraftClient c,BlockPos rail){
  return c.world.getEntitiesByClass(HopperMinecartEntity.class,new Box(rail),e->rail.equals(e.getBlockPos())).size();
 }
 private void prepare(ServerWorld world,ServerPlayerEntity player){
  world.getGameRules().get(net.minecraft.world.GameRules.RANDOM_TICK_SPEED).set(0,world.getServer());
  for(var p:BlockPos.iterate(plan.position(-6,-1,-6),plan.position(12,-1,10)))world.setBlockState(p,Blocks.STONE.getDefaultState());
  plan.cells().stream().sorted(Comparator.comparingInt(Blueprint.Cell::phase)).forEach(cell->{
   var state=cell.block().getDefaultState();
   if(cell.facing()!=null)state=cell.block()==Blocks.HOPPER?state.with(HopperBlock.FACING,cell.facing()):state.with(FacingBlock.FACING,cell.facing());
   world.setBlockState(cell.pos(),state);
  });
  for(var cell:plan.cells())if(cell.block()==Blocks.RAIL&&!cell.pos().equals(gap)){
   var p=cell.pos();world.spawnEntity(new HopperMinecartEntity(world,p.getX()+.5,p.getY()+.0625,p.getZ()+.5));
  }
  if(stage==1)world.removeBlock(gap,false);
  player.getInventory().clear();
  player.changeGameMode(GameMode.SURVIVAL);
  player.teleport(world,gap.getX()+.5,80,-2.5,0,0);
  player.giveItemStack(new ItemStack(Items.COBBLESTONE,12));
  player.giveItemStack(new ItemStack(Items.RAIL,2));
  player.giveItemStack(new ItemStack(Items.HOPPER_MINECART));
  player.giveItemStack(new ItemStack(Items.WHITE_STAINED_GLASS,8));
  player.giveItemStack(new ItemStack(Items.DIAMOND_PICKAXE));
  world.setTimeOfDay(1000);
 }
}
