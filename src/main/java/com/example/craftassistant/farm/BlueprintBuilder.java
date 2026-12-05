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
 private final Map<BlockPos,BlockState> temporary=new LinkedHashMap<>();
 private final Deque<Blueprint.Cell> access=new ArrayDeque<>();
 private BlockPos mining;
 private BlockState miningState;
 private final Set<Item> triedTools=new HashSet<>();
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
   if(!replaceable(state,cell)&&!clearable(c,p,state))return "Защищённое препятствие "+p.toShortString()+" • "+state.getBlock().getName().getString();
  }
  return "";
 }
 private static boolean clearable(MinecraftClient c,BlockPos pos,BlockState state){
  return !state.hasBlockEntity()&&state.getFluidState().isEmpty()
      &&!FarmBuilder.isCrop(state)&&state.getHardness(c.world,pos)>=0;
 }
 private static boolean replaceable(BlockState state,Blueprint.Cell cell){
  if(cell!=null&&cell.block()==Blocks.OAK_FENCE_GATE&&state.isOf(cell.block()))return true;
  return state.isAir()||state.isOf(Blocks.WATER)&&cell!=null&&cell.block()==Blocks.WATER;
 }
 void interrupt(MinecraftClient c){
  if(sneaking)c.options.sneakKey.setPressed(false);
  if(mining!=null&&c.interactionManager!=null)c.interactionManager.cancelBlockBreaking();
  mining=null;water.interrupt();walk.stop(c);sneaking=false;moving=false;waiting=false;aimed=null;target=null;approach=null;
 }
 private boolean cart(MinecraftClient c,Blueprint.Cell cell){
  return cell.block()==Blocks.RAIL&&c.world.getBlockState(cell.pos()).isOf(Blocks.RAIL);
 }
 private boolean done(MinecraftClient c,Blueprint.Cell cell,BlockState state){
  if(!cell.matches(state))return false;
  return cell.block()!=Blocks.RAIL||!c.world.getEntitiesByClass(net.minecraft.entity.vehicle.HopperMinecartEntity.class,
      new Box(cell.pos()).contract(.2),entity->entity.isAlive()&&entity.getBlockPos().equals(cell.pos())).isEmpty();
 }
 private Item needed(MinecraftClient c,Blueprint.Cell cell){return cart(c,cell)?Items.HOPPER_MINECART:cell.item();}
 private boolean gate(MinecraftClient c,Blueprint.Cell cell){return cell.block()==Blocks.OAK_FENCE_GATE&&c.world.getBlockState(cell.pos()).isOf(cell.block());}
 private List<Face> faces(MinecraftClient c,Blueprint.Cell cell){
  if(gate(c,cell)||cart(c,cell))return List.of(new Face(cell.pos(),null));
  var result=new ArrayList<Face>();
  for(var side:List.of(Direction.DOWN,Direction.WEST,Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.UP)){
   if(cell.block()==Blocks.HOPPER&&side!=cell.facing())continue;
   if((cell.block()==Blocks.BAMBOO||cell.block()==Blocks.SUGAR_CANE||cell.block()==Blocks.REDSTONE_WIRE
        ||cell.block()==Blocks.TORCH||cell.block()==Blocks.STONE_SLAB)&&side!=Direction.DOWN)continue;
   var pos=cell.pos().offset(side);var state=c.world.getBlockState(pos);
   if(state.isReplaceable()||state.getOutlineShape(c.world,pos).isEmpty())continue;
   if(cell.block()==Blocks.WATER&&state.getBlock() instanceof FluidFillable)continue;
   result.add(new Face(pos,side.getOpposite()));
  }
  return result;
 }
 private int slot(MinecraftClient c,Blueprint.Cell cell){
  var inv=c.player.getInventory();
  for(int n=0;n<36;n++){int i=(inv.selectedSlot+n)%36;if(inv.getStack(i).isOf(needed(c,cell)))return i;}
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
 private boolean preserved(Blueprint.Cell cell,BlockState state){
  return cell!=null&&cell.matches(state)||cell==null&&(
      plan.design.mobs()&&state.isOf(Blocks.WATER)||plan.design.plants()&&
      (state.isOf(Blocks.BAMBOO)||state.isOf(Blocks.SUGAR_CANE)||state.isOf(Blocks.PISTON_HEAD)));
 }
 private boolean protectedPosition(MinecraftClient c,BlockPos pos){
  var scope=StorageConfig.scope(c);
  return !c.world.isChunkLoaded(pos)||!c.world.getWorldBorder().contains(pos)
      ||pos.getY()<c.world.getBottomY()||pos.getY()>=c.world.getTopY()
      ||farm.config().reserved(scope,pos)||CraftAssistantClient.SORTER.config().excluded(scope,pos)
      ||farm.config().zones(scope).stream().anyMatch(z->z.contains(pos)||z.contains(pos.down()));
 }
 private boolean clear(MinecraftClient c,BlockPos pos,int done){
  var state=c.world.getBlockState(pos);
  if(protectedPosition(c,pos)||!clearable(c,pos,state)){
   farm.buildPause(c,"Нельзя расчистить "+pos.toShortString());return true;
  }
  var hit=WarehouseWalk.visible(c,c.player.getEyePos(),pos);
  if(hit==null){
   var face=new Face(pos,null);
   if(blocked.getOrDefault(face,0L)>c.world.getTime()||!walk.begin(c,List.of(pos)))return false;
   approach=face;moving=true;return true;
  }
  int best=-1;float speed=1;
  for(int n=0;n<36;n++){
   var stack=c.player.getInventory().getStack(n);
   float value=stack.getMiningSpeedMultiplier(state);
   if(value>speed&&!FarmAssistant.worn(stack)){best=n;speed=value;}
  }
  if(best<0&&state.getHardness(c.world,pos)>0&&triedTools.add(state.getBlock().asItem())
      &&farm.fetchConstruction(c,stack->!FarmAssistant.worn(stack)&&stack.getMiningSpeedMultiplier(state)>1))return true;
  if(best<0)for(int n=0;n<36;n++)if(c.player.getInventory().getStack(n).isEmpty()){best=n;break;}
  if(best>=0&&!farm.select(c,best))return true;
  if(FarmAssistant.worn(c.player.getMainHandStack())){
   farm.buildPause(c,"Нужен свободный слот для расчистки рукой");return true;
  }
  mining=pos;miningState=state;
  float delta=state.calcBlockBreakingDelta(c.player,c.world,pos);
  deadline=c.world.getTime()+Math.max(60,delta>0?(long)Math.ceil(1/delta)+40:120);
  c.interactionManager.attackBlock(pos,hit.getSide());c.player.swingHand(Hand.MAIN_HAND);
  farm.buildTarget(pos,null);farm.buildStatus("Расчищаю • "+pos.toShortString(),done);return true;
 }
 private boolean makeAccess(MinecraftClient c,BlockPos destination){
  int rise=destination.getY()-c.player.getBlockY()-1;
  if(rise<1||rise>12)return false;
  var feet=c.player.getBlockPos();
  for(var direction:Direction.Type.HORIZONTAL){
   var steps=new ArrayDeque<Blueprint.Cell>();
   for(int i=1;i<=rise;i++){
    var pos=feet.offset(direction,i).up(i-1);
    if(plan.at(pos)!=null||plan.clearance().contains(pos)||protectedPosition(c,pos)
        ||!c.world.getBlockState(pos).isAir()||!c.world.getBlockState(pos.up()).isAir()
        ||!c.world.getBlockState(pos.up(2)).isAir())break;
    steps.add(new Blueprint.Cell(pos,plan.material(),null,0));
   }
   if(steps.size()==rise&&steps.getLast().pos().getSquaredDistance(destination)<feet.getSquaredDistance(destination)){
    access.addAll(steps);farm.log("BLUEPRINT_ACCESS "+destination.toShortString()+" steps="+rise);return true;
   }
  }
  return false;
 }
 void tick(MinecraftClient c){
  long now=c.world.getTime();
  if(mining!=null){
   var state=c.world.getBlockState(mining);
   var hit=WarehouseWalk.visible(c,c.player.getEyePos(),mining);
   if(!state.equals(miningState)||hit==null||now>=deadline){
    c.interactionManager.cancelBlockBreaking();
    if(state.equals(miningState)){retry.put(mining,now+60);farm.log("BLUEPRINT_CLEAR_RETRY "+mining.toShortString());}
    mining=null;
   }else c.interactionManager.updateBlockBreakingProgress(mining,hit.getSide());
   return;
  }
  if(water.active()){water.tick(c);return;}
  if(moving){
   var result=walk.tick(c);
   if(result==WarehouseWalk.Result.WALKING)return;
   if(result==WarehouseWalk.Result.BLOCKED){
    if(walk.failure().contains("вмешательство")){farm.buildPause(c,"Ручное управление");return;}
    if(approach!=null)blocked.put(approach,now+300);
   }
   moving=false;approach=null;return;
  }
  if(waiting){
   var state=c.world.getBlockState(target.pos());
   if(done(c,target,state)||target.block()==Blocks.OAK_FENCE_GATE&&state.isOf(target.block())&&!target.matches(state)&&now>=deadline-34){
    if(!access.isEmpty()&&target.equals(access.peek())&&target.matches(state)){
     temporary.put(target.pos(),state);access.remove();
    }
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
   if(check!=null&&(cart(c,cell)||replaceable(c.world.getBlockState(cell.pos()),cell))&&(toggle||c.player.getMainHandStack().isOf(needed(c,cell)))){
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
  for(var cell:plan.cells())if(!done(c,cell,c.world.getBlockState(cell.pos()))){
   remaining.add(cell);
   if(!gate(c,cell))demand.merge(needed(c,cell),1,Integer::sum);
   if(cell.block()==Blocks.RAIL&&!cart(c,cell))demand.merge(Items.HOPPER_MINECART,1,Integer::sum);
  }
  int completed=plan.cells().size()-remaining.size();
  var obstacles=new ArrayList<BlockPos>();
  for(var p:plan.clearance())if(!replaceable(c.world.getBlockState(p),null)&&!preserved(null,c.world.getBlockState(p)))obstacles.add(p);
  for(var cell:remaining)if(!replaceable(c.world.getBlockState(cell.pos()),cell)&&cell.block()!=c.world.getBlockState(cell.pos()).getBlock())obstacles.add(cell.pos());
  obstacles.sort(Comparator.comparingDouble(p->p.getSquaredDistance(c.player.getBlockPos())));
  for(var p:obstacles)if(retry.getOrDefault(p,0L)<=now&&clear(c,p,completed))return;
  if(remaining.isEmpty()&&obstacles.isEmpty()&&access.isEmpty()){
   var stairs=new ArrayList<>(temporary.keySet());Collections.reverse(stairs);
   for(var p:stairs){
    if(!temporary.get(p).equals(c.world.getBlockState(p))){temporary.remove(p);continue;}
    if(new Box(p.up()).intersects(c.player.getBoundingBox())){
     if(walk.beginStepAside(c,p.up())){moving=true;return;}
     continue;
    }
    if(retry.getOrDefault(p,0L)<=now&&clear(c,p,completed))return;
   }
   if(temporary.isEmpty())farm.blueprintDone(c,plan);
   return;
  }
  if(!access.isEmpty()){
   remaining.clear();remaining.add(access.peek());demand.merge(plan.material().asItem(),access.size(),Integer::sum);
  }
  if(remaining.isEmpty())return;
  int done=completed;
  remaining.sort(Comparator.comparingInt(Blueprint.Cell::phase).thenComparingDouble(cell->cell.pos().getSquaredDistance(c.player.getBlockPos())));
  int phase=remaining.get(0).phase();
  Blueprint.Cell missing=null,occupied=null;Face route=null;Blueprint.Cell routeCell=null;
  for(var cell:remaining){
   if(cell.phase()!=phase)break;
   var p=cell.pos();
   if(!c.world.isChunkLoaded(p)){farm.buildPause(c,"Подойди ближе к "+p.toShortString());return;}
   if(!cart(c,cell)&&!replaceable(c.world.getBlockState(p),cell)){
    if(retry.getOrDefault(p,0L)<=now&&clear(c,p,done))return;
    continue;
   }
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
   farm.buildTarget(missing.pos(),null);farm.buildStatus("Нужно: "+needed(c,missing).getName().getString()+" ×"+demand.getOrDefault(needed(c,missing),1),done);
  }else if(access.isEmpty()&&makeAccess(c,remaining.get(0).pos()))return;
  else farm.buildStatus("Ищу подход • "+remaining.get(0).pos().toShortString(),done);
 }
}
