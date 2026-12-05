package com.example.craftassistant.farm;

import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.storage.*;
import net.minecraft.block.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.*;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.*;
import net.minecraft.util.math.*;
import java.util.*;

/** Builds a confirmed layout through ordinary survival interactions. No direct world writes. */
final class BlueprintBuilder {
 private final Blueprint plan;
 private final FarmAssistant farm;
 private final BuildWaterSupply water;
 private final WarehouseWalk walk;
 private record Face(BlockPos pos,Direction side){}
 private final Map<Face,Long> blocked=new HashMap<>();
 private final Map<BlockPos,Long> retry=new HashMap<>();
 private Blueprint.Cell target;
 private Face approach;
 private BlockHitResult aimed;
 private boolean moving,sneaking,waiting;
 private long deadline,restock;
 BlueprintBuilder(Blueprint plan,FarmAssistant farm,WarehouseWalk walk,String scope){this.water=new BuildWaterSupply(farm,walk,scope);this.plan=plan;this.farm=farm;this.walk=walk;}

 static String site(MinecraftClient c,Blueprint plan,FarmConfig config){
  String scope=StorageConfig.scope(c);
  if(c.world.getDimension().ultrawarm()&&(plan.design==Blueprint.Design.CANE||plan.design.mobs()))return "Здесь вода испаряется";
  Set<BlockPos> footprint=new HashSet<>(plan.clearance());
  for(var cell:plan.cells())footprint.add(cell.pos());
  for(var p:footprint){
   if(!c.world.isChunkLoaded(p)||!c.world.getWorldBorder().contains(p)||p.getY()<c.world.getBottomY()||p.getY()>=c.world.getTopY())return "Вне доступной области: "+p.toShortString();
   if(config.reserved(scope,p)||CraftAssistantClient.SORTER.config().excluded(scope,p)
       ||config.zones(scope).stream().anyMatch(z->z.contains(p)||z.contains(p.down())))return "Пересечение с выбранной зоной: "+p.toShortString();
   var cell=plan.at(p);var state=c.world.getBlockState(p);
   if(cell!=null&&cell.matches(state))continue;
   if(cell==null&&(state.isOf(Blocks.WATER)&&plan.design.mobs()||plan.design.plants()&&
      (state.isOf(Blocks.BAMBOO)||state.isOf(Blocks.SUGAR_CANE))))continue;
   if(!replaceable(state,cell))return "Освободи место "+p.toShortString()+" • "+state.getBlock().getName().getString();
  }
  return "";
 }
 private static boolean replaceable(BlockState state,Blueprint.Cell cell){
  if(cell!=null&&cell.block()==Blocks.OAK_FENCE_GATE&&state.isOf(cell.block()))return true;
  return state.isAir()||state.isOf(Blocks.WATER)&&cell!=null&&cell.block()==Blocks.WATER;
 }
 void interrupt(MinecraftClient c){
  if(sneaking)c.options.sneakKey.setPressed(false);
  water.interrupt();walk.stop(c);sneaking=false;moving=false;waiting=false;aimed=null;target=null;approach=null;
 }
 private boolean gate(MinecraftClient c,Blueprint.Cell cell){return cell.block()==Blocks.OAK_FENCE_GATE&&c.world.getBlockState(cell.pos()).isOf(cell.block());}
 private List<Face> faces(MinecraftClient c,Blueprint.Cell cell){
  if(gate(c,cell))return List.of(new Face(cell.pos(),null));
  var result=new ArrayList<Face>();
  for(var side:List.of(Direction.DOWN,Direction.WEST,Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.UP)){
   if(cell.block()==Blocks.HOPPER&&side!=cell.facing())continue;
   if((cell.block()==Blocks.BAMBOO||cell.block()==Blocks.SUGAR_CANE||cell.block()==Blocks.REDSTONE_WIRE
        ||cell.block()==Blocks.TORCH||cell.block()==Blocks.STONE_SLAB)&&side!=Direction.DOWN)continue;
   var pos=cell.pos().offset(side);var state=c.world.getBlockState(pos);
   if(state.isReplaceable()||state.getCollisionShape(c.world,pos).isEmpty())continue;
   if(cell.block()==Blocks.WATER&&state.getBlock() instanceof FluidFillable)continue;
   result.add(new Face(pos,side.getOpposite()));
  }
  return result;
 }
 private int slot(MinecraftClient c,Blueprint.Cell cell){
  var inv=c.player.getInventory();
  for(int n=0;n<36;n++){int i=(inv.selectedSlot+n)%36;if(inv.getStack(i).isOf(cell.item()))return i;}
  return -1;
 }
 private void aim(MinecraftClient c,Blueprint.Cell cell,BlockHitResult hit){
  var delta=hit.getPos().subtract(c.player.getEyePos());
  float yaw=(float)Math.toDegrees(Math.atan2(-delta.x,delta.z));
  float pitch=(float)-Math.toDegrees(Math.atan2(delta.y,Math.hypot(delta.x,delta.z)));
  if(cell.block()==Blocks.OBSERVER||cell.block()==Blocks.PISTON){
   // Ask the actual item for its state at this yaw (observer and piston face opposite ways).
   pitch=0;c.player.setPitch(pitch);
   yaw=cell.facing().asRotation();c.player.setYaw(yaw);
   var context=new ItemPlacementContext(c.player,Hand.MAIN_HAND,c.player.getMainHandStack(),hit);
   var predicted=cell.block().getPlacementState(context);
   if(predicted!=null&&!cell.matches(predicted))yaw+=180;
  }
  c.player.setYaw(yaw);c.player.setPitch(pitch);
 }
 void tick(MinecraftClient c){
  long now=c.world.getTime();
  if(water.active()){water.tick(c);return;}
  if(moving){
   var result=walk.tick(c);
   if(result==WarehouseWalk.Result.WALKING)return;
   if(result==WarehouseWalk.Result.BLOCKED&&approach!=null)blocked.put(approach,now+120);
   moving=false;approach=null;return;
  }
  if(waiting){
   var state=c.world.getBlockState(target.pos());
   if(target.matches(state)||target.block()==Blocks.OAK_FENCE_GATE&&state.isOf(target.block())&&!target.matches(state)&&now>=deadline-34){
    waiting=false;blocked.clear();target=null;
   }else if(now>=deadline){
    farm.log("BLUEPRINT_RETRY "+target.pos().toShortString()+" "+target.block());
    retry.put(target.pos(),now+40);waiting=false;target=null;
   }
   return;
  }
  if(aimed!=null){
   if(now<deadline)return;
   var cell=target;var hit=aimed;aimed=null;
   var check=WarehouseWalk.visible(c,c.player.getEyePos(),approach.pos(),approach.side());
   boolean toggle=gate(c,cell);
   if(check!=null&&replaceable(c.world.getBlockState(cell.pos()),cell)&&(toggle||c.player.getMainHandStack().isOf(cell.item()))){
    if(cell.block()==Blocks.WATER){
     var ray=c.player.raycast(4.5,1,false);
     if(ray instanceof BlockHitResult b&&ray.getType()==HitResult.Type.BLOCK&&b.getBlockPos().offset(b.getSide()).equals(cell.pos()))
      c.interactionManager.interactItem(c.player,Hand.MAIN_HAND);
    }else c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,check);
    waiting=true;deadline=now+36;
   }
   if(sneaking)c.options.sneakKey.setPressed(false);
   sneaking=false;return;
  }
  var remaining=new ArrayList<Blueprint.Cell>();
  var demand=new HashMap<Item,Integer>();
  for(var cell:plan.cells())if(!cell.matches(c.world.getBlockState(cell.pos()))){
   remaining.add(cell);
   if(!gate(c,cell))demand.merge(cell.item(),1,Integer::sum);
  }
  if(remaining.isEmpty()){farm.blueprintDone(c,plan);return;}
  int done=plan.cells().size()-remaining.size();
  remaining.sort(Comparator.comparingInt(Blueprint.Cell::phase).thenComparingDouble(cell->cell.pos().getSquaredDistance(c.player.getBlockPos())));
  int phase=remaining.get(0).phase();
  Blueprint.Cell missing=null,occupied=null;Face route=null;Blueprint.Cell routeCell=null;
  for(var cell:remaining){
   if(cell.phase()!=phase)break;
   var p=cell.pos();
   if(!c.world.isChunkLoaded(p)){farm.buildPause(c,"Подойди ближе к "+p.toShortString());return;}
   if(!replaceable(c.world.getBlockState(p),cell)){farm.buildPause(c,"Проверь блок в "+p.toShortString());return;}
   if(retry.getOrDefault(p,0L)>now)continue;
   boolean toggle=gate(c,cell);int index=slot(c,cell);
   if(!toggle&&index<0){if(missing==null)missing=cell;continue;}
   if(new Box(p).intersects(c.player.getBoundingBox())&&!toggle){occupied=cell;continue;}
   for(var face:faces(c,cell)){
    if(blocked.getOrDefault(face,0L)>now)continue;
    var hit=WarehouseWalk.visible(c,c.player.getEyePos(),face.pos(),face.side());
    if(hit==null){if(route==null){route=face;routeCell=cell;}continue;}
    if(!toggle&&!farm.select(c,index))return;
    target=cell;approach=face;aimed=hit;
    // Crouching also permits attaching a hopper to a barrel without opening it.
    sneaking=!toggle&&c.world.getBlockState(face.pos()).hasBlockEntity();
    if(sneaking)c.options.sneakKey.setPressed(true);
    aim(c,cell,hit);deadline=now+2;
    farm.buildTarget(p,face.pos());farm.buildStatus(cell.block().getName().getString()+" • "+p.toShortString(),done);return;
   }
  }
  if(occupied!=null&&walk.beginStepAside(c,occupied.pos())){moving=true;approach=null;return;}
  if(route!=null&&walk.begin(c,List.of(route.pos()),route.side())){
   moving=true;approach=route;farm.buildTarget(routeCell.pos(),route.pos());return;
  }
  if(missing!=null){
   if(missing.block()==Blocks.WATER&&water.begin(c))return;
   if(now>=restock){
    restock=now+60;
    boolean useSource=!farm.config().water(StorageConfig.scope(c)).isEmpty()&&demand.containsKey(Items.WATER_BUCKET);
    if(farm.fetchConstruction(c,s->demand.getOrDefault(s.getItem(),0)>c.player.getInventory().count(s.getItem())
        ||useSource&&s.isOf(Items.BUCKET)&&c.player.getInventory().count(Items.BUCKET)==0))return;
   }
   farm.buildTarget(missing.pos(),null);farm.buildStatus("Нужно: "+missing.item().getName().getString()+" ×"+demand.getOrDefault(missing.item(),1),done);
  }else farm.buildStatus("Ищу подход • "+remaining.get(0).pos().toShortString(),done);
 }
}
