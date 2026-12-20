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
 private record WorkFace(BlockPos target,Face face){}
 private enum CartBlocker{
  TRAFFIC("Проверяю распределение вагонеток на пути"), STOPS("Отсутствуют упоры"), SPENT("Сервер списал вагонетку, но она не закрепилась"),
  REJECTED("Сервер не подтвердил установку вагонетки");
  final String label;
  CartBlocker(String label){this.label=label;}
 }
 private final Map<BlockPos,Set<BlockPos>> waterBounds=new HashMap<>();
 private final Map<BlockPos,Long> stableBeds=new HashMap<>();
 private final Map<BlockPos,Long> cartSeen=new HashMap<>(),missingCarts=new HashMap<>();
 private final Set<BlockPos> useDirt=new HashSet<>();
 private final Map<BlockPos,Integer> placementFailures=new HashMap<>();
 private final Map<WorkFace,Long> cooldowns=new HashMap<>();
 // Reservations are derived from the world again after restart. Never close the only access to an unfinished collector.
 private final Map<BlockPos,BlockPos> windows=new LinkedHashMap<>();
 private final Set<BlockPos> shafts=new LinkedHashSet<>(),plugs=new LinkedHashSet<>();
 private Blueprint.Cell repairPlug,bumperTask;
 private final Set<BlockPos> buffered=new LinkedHashSet<>();
 private final Set<BlockPos> observedClosed=new HashSet<>();
 private final Set<BlockPos> reopened=new HashSet<>();
 private final CartRecovery recovery=new CartRecovery();
 private final Map<BlockPos,BlockPos> surplusGaps=new LinkedHashMap<>();
 private long statusLogAt,inspectAt;
 private final Map<BlockPos,Long> shortSince=new HashMap<>();
 private final Set<BlockPos> shortRails=new HashSet<>();
 private final Set<BlockPos> waterWaitLogged=new HashSet<>();
 private String lastIssue="";
 private BlockPos routeTarget;
 private BlockPos drainSource;
 private int drainStage;
 private long drainRetry;
 private final Map<BlockPos,BlockState> temporary=new LinkedHashMap<>();
 private final Deque<Blueprint.Cell> access=new ArrayDeque<>();
 private BlockPos mining;
 private BlockState miningState;
 private final Set<Item> triedTools=new HashSet<>();
 private final Map<Face,Long> blocked=new HashMap<>();
 private static final int CART_SETTLE_TICKS=20;
 private final Set<BlockPos> confirmedCartUse=new HashSet<>();
 private final Map<BlockPos,CartBlocker> deferredCarts=new LinkedHashMap<>();
 private final Map<BlockPos,Long> cartDeferredAt=new HashMap<>();
 private final Map<BlockPos,Integer> cartAttempts=new HashMap<>();
 private boolean placingCart;
 private long cartInventory;
 private final Map<BlockPos,Long> retry=new HashMap<>();
 private Blueprint.Cell target;
 private Face approach;
 private BlockHitResult aimed;
 private boolean moving,sneaking,waiting;
 private long deadline,restock;
 BlueprintBuilder(Blueprint plan,FarmAssistant farm,WarehouseWalk walk,String scope){this.water=new BuildWaterSupply(farm,walk,scope);this.plan=plan;this.farm=farm;this.walk=walk;}

 static String site(MinecraftClient c,Blueprint plan,FarmConfig config){
  String scope=StorageConfig.scope(c);
  if(c.world.getDimension().ultrawarm()&&(plan.design.machine()||plan.design==Blueprint.Design.LINE||plan.design==Blueprint.Design.CANE||plan.design.mobs()))return "Здесь вода испаряется";
  Set<BlockPos> footprint=new HashSet<>(plan.clearance());
  for(var cell:plan.cells())footprint.add(cell.pos());
  for(var step:plan.scaffold())footprint.add(step.pos());
  for(var p:footprint){
   if(!c.world.isChunkLoaded(p)&&plan.design!=Blueprint.Design.WALL||!c.world.getWorldBorder().contains(p)||p.getY()<c.world.getBottomY()||p.getY()>=c.world.getTopY())return "Вне доступной области: "+p.toShortString();
   if(config.reserved(scope,p)||CraftAssistantClient.SORTER.config().excluded(scope,p)
       ||config.zones(scope).stream().anyMatch(z->z.contains(p)||z.contains(p.down())))return "Пересечение с выбранной зоной: "+p.toShortString();
   if(!c.world.isChunkLoaded(p))continue;
   var cell=plan.at(p);
   if(plan.design==Blueprint.Design.WALL&&cell==null&&c.world.getBlockState(p).isOf(Blocks.DIRT))continue;
   var state=c.world.getBlockState(p);
   if(cell!=null&&cell.matches(state))continue;
   if(plan.design.machine()&&!state.isAir()&&!cell.adjust(state))return "Освободи площадку • "+p.toShortString();
   if(plan.design.resizable()&&!state.isReplaceable())return "Занято • "+p.toShortString();
   if(isTransientPiston(state)||canReplaceFlow(plan,state,cell))continue;
   if(cell==null&&(state.isOf(Blocks.WATER)&&(plan.design.mobs()||plan.channel(p))||plan.design.plants()&&
      (state.isOf(Blocks.BAMBOO)||state.isOf(Blocks.SUGAR_CANE))))continue;
   if(!replaceable(state,cell)&&!clearable(c,p,state))return "Защищённое препятствие "+p.toShortString()+" • "+state.getBlock().getName().getString();
  }
  return "";
 }
 private static boolean isTransientPiston(BlockState state){
  return state.isOf(Blocks.MOVING_PISTON)||state.isOf(Blocks.PISTON_HEAD);
 }
 private static boolean clearable(MinecraftClient c,BlockPos pos,BlockState state){
  return !state.hasBlockEntity()&&state.getFluidState().isEmpty()
      &&!FarmBuilder.isCrop(state)&&state.getHardness(c.world,pos)>=0;
 }
 private static boolean canReplaceFlow(Blueprint plan,BlockState state,Blueprint.Cell cell){
  return plan.design==Blueprint.Design.CANE&&state.isOf(Blocks.WATER)&&!state.getFluidState().isStill()
      &&(cell==null||cell.block() instanceof FallingBlock||cell.block()==Blocks.DIRT||cell.block()==plan.material()||cell.block()==plan.selected(BuildPalette.Role.WALL));
 }
 private boolean readyToPlace(BlockState state,Blueprint.Cell cell){
  return replaceable(state,cell)||canReplaceFlow(plan,state,cell)
      ||cell!=null&&cell.equals(repairPlug)&&state.isOf(Blocks.WATER);
 }
 private static boolean replaceable(BlockState state,Blueprint.Cell cell){
  if(cell!=null&&cell.block() instanceof FenceGateBlock&&state.isOf(cell.block()))return true;
  return state.isAir()||state.isOf(Blocks.WATER)&&cell!=null&&cell.block()==Blocks.WATER;
 }
 boolean canEat(){return !recovery.active()&&mining==null&&!water.active()&&drainSource==null&&aimed==null&&!waiting&&!sneaking;}
 void stopWalkingForMeal(MinecraftClient c){
  if(!moving)return;
  walk.stop(c);moving=false;approach=null;
 }
 private void explain(MinecraftClient c,String label,int done){
  farm.buildStatus(label,done);
  long now=c.world.getTime();
  if((!label.equals(lastIssue)&&now>=statusLogAt)||now>=statusLogAt+160){
   farm.buildLog("STATUS done="+done+"/"+plan.cells().size()+" player="+c.player.getBlockPos().toShortString()+" "+label);
   statusLogAt=now+40;lastIssue=label;
  }
 }
 boolean expectsCartMenu(MinecraftClient c){return recovery.expectsMenu(c);}
 void interrupt(MinecraftClient c){
  recovery.cancel(c);
  if(sneaking)c.options.sneakKey.setPressed(false);
  routeTarget=null;
  if(placingCart&&waiting&&target!=null&&c.player!=null&&c.world!=null
      &&c.player.getInventory().count(Items.HOPPER_MINECART)<cartInventory)confirmedCartUse.add(target.pos());
  placingCart=false;drainSource=null;drainStage=0;
  if(mining!=null&&c.interactionManager!=null)c.interactionManager.cancelBlockBreaking();
  mining=null;water.interrupt();walk.stop(c);sneaking=false;moving=false;waiting=false;aimed=null;target=null;approach=null;
 }
 static boolean enclosedRail(BlockPos rail,java.util.function.Predicate<BlockPos> wall){
  for(var direction:Direction.Type.HORIZONTAL)if(!wall.test(rail.offset(direction)))return false;
  return true;
 }
 private boolean enclosedRail(MinecraftClient c,BlockPos rail){
  var offset=plan.serviceWindow(rail).subtract(rail);
  for(var stop:plan.railStops(rail)){
   if(c.world.getBlockState(stop).isSideSolidFullSquare(c.world,stop,Direction.UP))continue;
   var serviced=stop.subtract(offset);
   if(!stop.equals(windows.get(serviced))||!(sideAccess(c,serviced)||buffered.contains(serviced)&&bufferReady(c,serviced)))return false;
  }
  return true;
 }
 /** A side hatch may open only across a straight track. Both travel ends stay closed. */
 private boolean sideAccess(MinecraftClient c,BlockPos rail){
  var state=c.world.getBlockState(rail);
  var window=plan.serviceWindow(rail);
  if(!state.isOf(Blocks.RAIL)){
   if(!state.isAir())return false;
   return plan.railSegment(rail).stream().anyMatch(neighbor->neighbor.getManhattanDistance(rail)==1
       &&c.world.getBlockState(neighbor).isOf(Blocks.RAIL)
       &&transverse(c.world.getBlockState(neighbor).get(RailBlock.SHAPE),window.getX()!=rail.getX()));
  }
  return transverse(state.get(RailBlock.SHAPE),window.getX()!=rail.getX());
 }
 static boolean transverse(net.minecraft.block.enums.RailShape shape,boolean hatchOnX){
  return shape==(hatchOnX?net.minecraft.block.enums.RailShape.NORTH_SOUTH:net.minecraft.block.enums.RailShape.EAST_WEST);
 }
 private BlockPos bumper(BlockPos rail){
  var hatch=plan.serviceWindow(rail);
  return hatch.add(hatch.subtract(rail));
 }
 private boolean solid(MinecraftClient c,BlockPos pos){
  return c.world.getBlockState(pos).isSideSolidFullSquare(c.world,pos,Direction.UP);
 }
 private boolean canBuffer(MinecraftClient c,BlockPos rail){
  var pos=bumper(rail);
  return plan.at(pos)==null&&!protectedPosition(c,pos)&&(solid(c,pos)||c.world.getBlockState(pos).isAir());
 }
 private boolean bufferReady(MinecraftClient c,BlockPos rail){
  var hatch=plan.serviceWindow(rail);
  if(!solid(c,bumper(rail))||!solid(c,hatch.down()))return false;
  for(var side:Direction.Type.HORIZONTAL){
   var p=hatch.offset(side);
   if(!p.equals(rail)&&!p.equals(bumper(rail))&&!solid(c,p))return false;
  }
  return true;
 }
 private boolean heldOpen(BlockPos pos){
  if(windows.containsValue(pos)||plugs.contains(pos))return true;
  for(var rail:buffered){
   var hatch=windows.get(rail);
   if(hatch!=null&&(pos.equals(hatch.up())||pos.equals(hatch.up(2))))return true;
  }
  for(var rail:shafts)if(plan.cartAccess(rail).contains(pos))return true;
  return false;
 }
 private boolean hasCartEntity(MinecraftClient c,BlockPos rail){
  return !c.world.getEntitiesByClass(net.minecraft.entity.vehicle.HopperMinecartEntity.class,
      new Box(rail).expand(.2,.6,.2),e->e.isAlive()&&cartOnRail(rail,e.getPos())).isEmpty();
 }
 private boolean blockedColumn(MinecraftClient c,BlockPos rail){
  return plan.cartAccess(rail).stream().anyMatch(pos->!c.world.getBlockState(pos).isAir());
 }
 private boolean roomOnTrack(MinecraftClient c,BlockPos rail){
  var segment=plan.railSegment(rail);var traffic=CartRecovery.traffic(c,segment);
  int count=traffic.values().stream().mapToInt(List::size).sum();
  boolean moving=traffic.values().stream().flatMap(List::stream).anyMatch(e->recovery.fast(e,c.world.getTime()));
  return CartRecovery.canAdd(count,segment.size(),moving)&&!traffic.containsKey(rail);
 }
 private void locateSurplus(MinecraftClient c,long now){
  surplusGaps.clear();shortRails.clear();var seen=new HashSet<BlockPos>();
  for(var cell:plan.cells()){
   var rail=cell.pos();if(cell.block()!=Blocks.RAIL||!seen.add(rail))continue;
   var segment=plan.railSegment(rail);seen.addAll(segment);if(segment.size()<2)continue;
   var traffic=CartRecovery.traffic(c,segment);
   int count=traffic.values().stream().mapToInt(List::size).sum();
   if(count<segment.size()){
    if(now-shortSince.computeIfAbsent(rail,k->now)>=40)shortRails.addAll(segment);
   }else shortSince.remove(rail);
   if(traffic.values().stream().flatMap(List::stream).anyMatch(e->recovery.fast(e,c.world.getTime())))continue;
   var gap=segment.stream().filter(p->!traffic.containsKey(p)&&c.world.getBlockState(p).isOf(Blocks.RAIL)
       &&now-missingCarts.getOrDefault(p,now)>=40).findFirst();
   if(gap.isEmpty())continue;
   for(var parked:traffic.entrySet())if(parked.getValue().size()>1&&sideAccess(c,parked.getKey())
       &&parked.getValue().stream().anyMatch(e->!e.hasCustomName())){
    surplusGaps.put(parked.getKey(),gap.get());windows.put(parked.getKey(),plan.serviceWindow(parked.getKey()));break;
   }
  }
 }
 private void updateRepairs(MinecraftClient c,long now){
  boolean trace=now>=inspectAt;if(trace)inspectAt=now+120;
  locateSurplus(c,now);
  windows.entrySet().removeIf(entry->(!shortRails.contains(entry.getKey())&&!surplusGaps.containsKey(entry.getKey())&&settledCart(c,entry.getKey(),now))
      ||!sideAccess(c,entry.getKey())&&plan.railSegment(entry.getKey()).size()==1&&!(buffered.contains(entry.getKey())&&canBuffer(c,entry.getKey())));
  buffered.retainAll(windows.keySet());
  shafts.removeIf(rail->settledCart(c,rail,now));
  for(var cell:plan.cells()){
   if(cell.block()!=Blocks.RAIL)continue;
   var rail=cell.pos();
   boolean present=hasCartEntity(c,rail);
   if(trace&&!present){
    var window=plan.serviceWindow(rail);
    farm.buildLog("TRACK_INSPECT rail="+rail.toShortString()+" shape="+c.world.getBlockState(rail)+" base="+c.world.getBlockState(rail.down())
        +" present="+present+" missingTicks="+(now-missingCarts.getOrDefault(rail,now))+" bed="+c.world.getBlockState(rail.up())
        +" side="+sideAccess(c,rail)+" window="+window+" protected="+protectedPosition(c,window)+" active="+windows.containsKey(rail)
        +" carts="+CartRecovery.traffic(c,Set.of(rail)).values().stream().flatMap(List::stream).map(e->e.getId()+"@"+e.getPos()).toList());
   }
   if(!c.world.isChunkLoaded(rail)||present){missingCarts.remove(rail);continue;}
   if((!shortRails.contains(rail)&&now-missingCarts.computeIfAbsent(rail,key->now)<40)||!c.world.getBlockState(rail.down()).isOf(Blocks.HOPPER))continue;
   boolean closed=plan.cartAccess(rail).stream().anyMatch(pos->plan.at(pos)!=null&&plan.at(pos).matches(c.world.getBlockState(pos)));
   if(!closed&&!wrongRail(c,rail,c.world.getBlockState(rail)))continue;
   if(windows.containsKey(rail)||shafts.contains(rail))continue;
   if(sideAccess(c,rail)||plan.railSegment(rail).size()>1){
    var window=plan.serviceWindow(rail);
    if(plan.at(window)==null||protectedPosition(c,window))continue;
    windows.put(rail,window);
    farm.buildLog("REPAIR_SIDE rail="+rail+" open="+window+" keep=bed,water,end-stops");
   }else if(canBuffer(c,rail)){
    buffered.add(rail);windows.put(rail,plan.serviceWindow(rail));
    farm.buildLog("REPAIR_BUFFER rail="+rail+" stop="+bumper(rail));
   }else{
    shafts.add(rail);
    farm.buildLog("REPAIR_TOP rail="+rail+" opening="+plan.cartAccess(rail));
   }
  }
  for(var rail:shafts)for(var pos:plan.irrigationBeside(rail)){
   if(!c.world.getBlockState(pos).getFluidState().isEmpty()||c.world.getBlockState(pos).isOf(plan.material()))plugs.add(pos);
  }
  // Recover a water plug left by an interrupted build. Release only after the bed and channel are watertight.
  for(var cell:plan.cells())if(cell.block()==Blocks.WATER&&plan.design==Blueprint.Design.CANE&&c.world.getBlockState(cell.pos()).isOf(plan.material()))plugs.add(cell.pos());
  plugs.removeIf(pos->shafts.stream().noneMatch(r->plan.irrigationBeside(r).contains(pos))
      &&unsafeWaterBoundary(c,plan.at(pos))==null);
 }
 private boolean serviceAccess(MinecraftClient c,long now,int completed){
  repairPlug=null;bumperTask=null;
  for(var rail:shafts){
   boolean contained=true;
   for(var waterPos:plan.irrigationBeside(rail)){
    if(!plugs.contains(waterPos)||c.world.getBlockState(waterPos).isOf(plan.material()))continue;
    contained=false;
    if(retry.getOrDefault(waterPos,0L)<=now)repairPlug=new Blueprint.Cell(waterPos,plan.material(),null,0);
   }
   if(!contained)continue;
   if(blockedColumn(c,rail))observedClosed.add(rail);else if(observedClosed.remove(rail))reopened.add(rail);
   var column=plan.cartAccess(rail);
   for(int i=column.size()-1;i>=0;i--){
    var pos=column.get(i);var state=c.world.getBlockState(pos);
    if(state.isAir()||retry.getOrDefault(pos,0L)>now)continue;
    if(clearable(c,pos,state)||serviceCrop(pos,state)){
     if(clear(c,pos,completed))return true;
    }
   }
  }
  for(var entry:windows.entrySet()){
   var pos=entry.getValue();var state=c.world.getBlockState(pos);
   if(buffered.contains(entry.getKey())){
    var rail=entry.getKey();var stop=bumper(rail);
    if(!solid(c,stop)){
     if(c.world.getBlockState(stop).isAir()&&retry.getOrDefault(stop,0L)<=now)bumperTask=new Blueprint.Cell(stop,plan.material(),null,0);
     continue;
    }
    // From a floor two levels below the top of the bumper the player cannot look
    // down into the rail bay. Build the first stair before searching for its face.
    var step=stop.add(stop.subtract(pos)).down();
    if(c.player.getBlockY()<stop.getY()&&plan.at(step)==null&&!protectedPosition(c,step)
        &&c.world.getBlockState(step).isAir()&&solid(c,step.down())&&retry.getOrDefault(step,0L)<=now){
     bumperTask=new Blueprint.Cell(step,plan.material(),null,0);continue;
    }
    if(!bufferReady(c,rail))continue;
    for(int y=2;y>=1;y--){
     var head=pos.up(y);var pane=plan.at(head);
     if(pane!=null&&pane.matches(c.world.getBlockState(head))&&retry.getOrDefault(head,0L)<=now&&clear(c,head,completed))return true;
    }
   }
   if(state.isAir()&&observedClosed.remove(pos))reopened.add(entry.getKey());
   if(!state.isAir())observedClosed.add(pos);
   if(!state.isAir()&&clearable(c,pos,state)&&retry.getOrDefault(pos,0L)<=now&&clear(c,pos,completed))return true;
   var rail=entry.getKey();var railState=c.world.getBlockState(rail);
   if(state.isAir()&&wrongRail(c,rail,railState)&&!hasCartEntity(c,rail)&&retry.getOrDefault(rail,0L)<=now){
    if(clear(c,rail,completed)){farm.buildLog("RAIL_CORRECT rail="+rail.toShortString()+" actual="+railState);return true;}
   }
  }
  for(var entry:surplusGaps.entrySet()){
   var rail=entry.getKey();
   if(recovery.cooling(rail,now)||!c.world.getBlockState(plan.serviceWindow(rail)).isAir())continue;
   var parked=CartRecovery.traffic(c,Set.of(rail)).getOrDefault(rail,List.of());
   if(parked.size()<2)continue;
   for(var entity:parked)if(recovery.begin(c,rail,entry.getValue(),entity))return true;
   // Approach the hatch at player interaction range, not normal block placement range.
   var outside=plan.serviceWindow(rail).add(plan.serviceWindow(rail).subtract(rail));
   var face=new Face(outside,null);
   if(c.player.getBlockPos().getSquaredDistance(outside)>2&&blocked.getOrDefault(face,0L)<=now&&walk.beginToward(c,outside)){
    approach=face;moving=true;return true;
   }
  }
  return false;
 }
 private boolean serviceCrop(BlockPos pos,BlockState state){
  return (state.isOf(Blocks.SUGAR_CANE)||state.isOf(Blocks.BAMBOO)||state.isOf(Blocks.BAMBOO_SAPLING))
      &&shafts.stream().anyMatch(rail->plan.cartAccess(rail).contains(pos));
 }
 private boolean dependenciesReady(MinecraftClient c,Blueprint.Cell cell){
  var pos=cell.pos();
  if(protectedPosition(c,pos)||heldOpen(pos)&&!cell.equals(repairPlug))return false;
  if(plan.tracks()&&cell.phase()>=70){
   for(int dy=1;dy<=5;dy++){
    var rail=plan.at(pos.down(dy));
    if(rail!=null&&rail.block()==Blocks.RAIL&&!done(c,rail,c.world.getBlockState(rail.pos())))return false;
   }
  }
  if(cartBed(cell)&&!done(c,plan.at(pos.down()),c.world.getBlockState(pos.down())))return false;
  if(cell.block()==Blocks.RAIL){
   if(!windows.containsKey(pos)&&!shafts.contains(pos)&&blockedColumn(c,pos))return false;
   if(!plan.at(pos.down()).matches(c.world.getBlockState(pos.down())))return false;
   if(windows.containsKey(pos)&&!c.world.getBlockState(windows.get(pos)).isAir())return false;
   if(buffered.contains(pos)&&!bufferReady(c,pos))return false;
   if(shafts.contains(pos)&&blockedColumn(c,pos))return false;
  }
  if((plan.design.machine()||plan.design==Blueprint.Design.LINE)&&cell.block()==Blocks.WATER){
   for(var side:Direction.values())if(side!=Direction.UP&&!solid(c,pos.offset(side)))return false;
  }
  return cell.block()!=Blocks.WATER||plan.design!=Blueprint.Design.CANE||unsafeWaterBoundary(c,cell)==null;
 }
 static boolean railShapeFits(Blueprint plan,BlockPos rail,net.minecraft.block.enums.RailShape shape){
  var window=plan.serviceWindow(rail);
  if(transverse(shape,window.getX()!=rail.getX()))return true;
  return plan.railSegment(rail).size()==1&&transverse(shape,window.getX()==rail.getX());
 }
 private boolean trackReady(MinecraftClient c,BlockPos rail){
  var segment=plan.railSegment(rail);
  for(var p:segment){
   var state=c.world.getBlockState(p);
   if(!state.isOf(Blocks.RAIL)||!railShapeFits(plan,p,state.get(RailBlock.SHAPE)))return false;
   for(var side:Direction.Type.HORIZONTAL)for(int dy=-1;dy<=1;dy++){
    var neighbor=p.offset(side).add(0,dy,0);
    if(!c.world.isChunkLoaded(neighbor)||!segment.contains(neighbor)&&AbstractRailBlock.isRail(c.world.getBlockState(neighbor)))return false;
   }
  }
  return true;
 }
 private boolean wrongRail(MinecraftClient c,BlockPos pos,BlockState state){
  return state.isOf(Blocks.RAIL)&&!railShapeFits(plan,pos,state.get(RailBlock.SHAPE))
      &&plan.railSegment(pos).stream().allMatch(p->c.world.getBlockState(p).isOf(Blocks.RAIL));
 }
 private boolean cart(MinecraftClient c,Blueprint.Cell cell){
  return cell.block()==Blocks.RAIL&&c.world.getBlockState(cell.pos()).isOf(Blocks.RAIL);
 }
 private boolean done(MinecraftClient c,Blueprint.Cell cell,BlockState state){
  if(!cell.matches(state))return false;
  return cell.block()!=Blocks.RAIL||trackReady(c,cell.pos())&&settledCart(c,cell.pos(),c.world.getTime());
 }
 static boolean cartOnRail(BlockPos rail,Vec3d entity){
  return (int)Math.floor(entity.x)==rail.getX()&&(int)Math.floor(entity.z)==rail.getZ()
      &&Math.abs(entity.y-rail.getY())<.65;
 }
 private final Map<BlockPos,UUID> occupant=new HashMap<>();
 private boolean settledCart(MinecraftClient c,BlockPos rail,long now){
  var parked=CartRecovery.traffic(c,Set.of(rail)).getOrDefault(rail,List.of());
  if(parked.isEmpty()){cartSeen.remove(rail);occupant.remove(rail);return false;}
  var id=parked.get(0).getUuid();
  if(!id.equals(occupant.put(rail,id)))cartSeen.put(rail,now);
  missingCarts.remove(rail);
  return now-cartSeen.get(rail)>=CART_SETTLE_TICKS;
 }
 private void deferCart(BlockPos rail,CartBlocker reason,long now){
  if(deferredCarts.putIfAbsent(rail,reason)!=null)return;
  cartDeferredAt.put(rail,now);
  farm.log("BLUEPRINT_CART_DEFER "+rail.toShortString()+" reason="+reason);
 }
 private boolean cartRetryReady(MinecraftClient c,BlockPos rail,long now){
  if(deferredCarts.get(rail)==CartBlocker.TRAFFIC)return roomOnTrack(c,rail);
  if(now-cartDeferredAt.getOrDefault(rail,now)<240||!enclosedRail(c,rail))return false;
  var segment=plan.railSegment(rail);
  var search=new Box(rail);
  for(var p:segment)search=search.union(new Box(p));
  var carts=c.world.getEntitiesByClass(net.minecraft.entity.vehicle.HopperMinecartEntity.class,
      search.expand(.35,.5,.35),entity->entity.isAlive());
  if(carts.size()>=segment.size()||carts.stream().anyMatch(entity->recovery.fast(entity,now)))return false;
  // A rejected click consumed nothing. A charged retry requires a changed repair state.
  if(confirmedCartUse.contains(rail)&&cartAttempts.getOrDefault(rail,0)>=2&&!reopened.remove(rail))return false;
  if(!confirmedCartUse.remove(rail))cartAttempts.remove(rail);
  farm.buildLog("CART_RECOVERY "+rail.toShortString()+" segmentCarts="+carts.size()+"/"+segment.size());
  return true;
 }
 private boolean dependsOnCart(Blueprint.Cell cell){
  var position=cell.pos();

  return deferredCarts.keySet().stream().anyMatch(rail->position.getX()==rail.getX()&&position.getZ()==rail.getZ()&&position.getY()>=rail.getY());
 }
 private Item needed(MinecraftClient c,Blueprint.Cell cell){
  if(cart(c,cell))return Items.HOPPER_MINECART;
  return useDirt.contains(cell.pos())?Items.DIRT:cell.item();
 }
 private boolean cartBed(Blueprint.Cell cell){
  var below=plan.at(cell.pos().down());
  return below!=null&&below.block()==Blocks.RAIL;
 }
 private BlockPos unsafeWaterBoundary(MinecraftClient c,Blueprint.Cell source){
  return waterBounds.computeIfAbsent(source.pos(),plan::waterBoundary).stream().filter(p->{
   var state=c.world.getBlockState(p);
   if(!state.isSideSolidFullSquare(c.world,p,Direction.UP))return true;
   var bed=plan.at(p);
   return bed!=null&&cartBed(bed)&&(!bed.matches(state)
        ||state.getBlock() instanceof FallingBlock&&!c.world.getBlockState(p.down()).isOf(Blocks.RAIL)
        ||c.world.getTime()-stableBeds.computeIfAbsent(p,key->c.world.getTime())<20);
  }).findFirst().orElse(null);
 }
 private boolean drainUnsafeWater(MinecraftClient c,long now){
  for(var source:plan.cells()){
   if(source.block()!=Blocks.WATER||!FarmBuilder.waterSource(c.world.getBlockState(source.pos())))continue;
   var gap=unsafeWaterBoundary(c,source);
   if(gap==null||plugs.contains(source.pos()))continue;
   // Water next to a confirmed bed that is merely settling is not a leak.
   if(c.world.getBlockState(gap).isSideSolidFullSquare(c.world,gap,Direction.UP))continue;
   return requestDrain(c,source.pos(),gap,now);
  }
  return false;
 }
 private boolean requestDrain(MinecraftClient c,BlockPos source,BlockPos gap,long now){
   if(now<drainRetry)return false;
   int slot=-1;
   for(int n=0;n<36;n++)if(c.player.getInventory().getStack(n).isOf(Items.BUCKET)){slot=n;break;}
   if(slot<0){
    drainRetry=now+120;
    farm.buildLog("DRAIN_NEEDS_BUCKET source="+source+" opening="+gap);
    return farm.fetchConstruction(c,stack->stack.isOf(Items.BUCKET)&&c.player.getInventory().count(Items.BUCKET)==0);
   }
   if(!farm.select(c,slot))return true;
   drainSource=source;drainStage=0;
   farm.buildLog("DRAIN_START source="+drainSource+" opening="+gap);
   return true;
 }
 private void drain(MinecraftClient c,long now){
  if(drainStage==2){
   if(walk.tick(c)==WarehouseWalk.Result.WALKING)return;
   drainStage=0;drainRetry=now+100;
  }
  if(drainStage==3){
   if(!FarmBuilder.waterSource(c.world.getBlockState(drainSource))||now>=deadline){
    farm.buildLog("DRAIN_END source="+drainSource+" stillWater="+FarmBuilder.waterSource(c.world.getBlockState(drainSource)));
    drainSource=null;drainRetry=now+65;
   }
   return;
  }
  var eye=c.player.getEyePos();
  var center=Vec3d.ofCenter(drainSource).add(0,.35,0);
  var end=drainStage==1?eye.add(c.player.getRotationVec(1).multiply(4.5)):center;
  var hit=c.world.raycast(new net.minecraft.world.RaycastContext(eye,end,
      net.minecraft.world.RaycastContext.ShapeType.OUTLINE,net.minecraft.world.RaycastContext.FluidHandling.SOURCE_ONLY,c.player));
  if(hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(drainSource)&&eye.squaredDistanceTo(hit.getPos())<=20.25){
   if(drainStage==1){
    if(c.player.getMainHandStack().isOf(Items.BUCKET))c.interactionManager.interactItem(c.player,Hand.MAIN_HAND);
    drainStage=3;deadline=now+30;
   }else{
    var vector=hit.getPos().subtract(eye);
    c.player.setYaw((float)Math.toDegrees(Math.atan2(-vector.x,vector.z)));
    c.player.setPitch((float)-Math.toDegrees(Math.atan2(vector.y,Math.hypot(vector.x,vector.z))));
    drainStage=1;
   }
   return;
  }
  if(drainStage==0&&now>=drainRetry&&walk.beginToward(c,drainSource.up())){drainStage=2;return;}
  farm.buildLog("DRAIN_NO_APPROACH source="+drainSource+" player="+c.player.getBlockPos());
  drainSource=null;drainRetry=now+120;
 }
 private boolean gate(MinecraftClient c,Blueprint.Cell cell){return cell.block() instanceof FenceGateBlock&&c.world.getBlockState(cell.pos()).isOf(cell.block());}
 private List<Face> faces(MinecraftClient c,Blueprint.Cell cell){
  if(gate(c,cell)||cart(c,cell))return List.of(new Face(cell.pos(),null));
  var result=new ArrayList<Face>();
  for(var side:List.of(Direction.DOWN,Direction.WEST,Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.UP)){
   if(cell.block()==Blocks.HOPPER&&side!=cell.facing())continue;
   if((cell.block()==Blocks.BAMBOO||cell.block()==Blocks.SUGAR_CANE||cell.block()==Blocks.REDSTONE_WIRE
        ||cell.block()==Blocks.REPEATER||cell.block()==Blocks.OAK_BUTTON||cell.block()==Blocks.REDSTONE_TORCH||cell.block()==Blocks.COMPARATOR||cell.block()==Blocks.DANDELION||cell.block() instanceof LanternBlock||cell.block() instanceof TorchBlock||cell.block() instanceof SlabBlock||cell.block()==Blocks.RAIL)&&side!=Direction.DOWN)continue;
   var pos=cell.pos().offset(side);var state=c.world.getBlockState(pos);
   if(state.isReplaceable()||state.getOutlineShape(c.world,pos).isEmpty())continue;
   if(cell.block()==Blocks.WATER&&state.getBlock() instanceof FluidFillable)continue;
   result.add(new Face(pos,side.getOpposite()));
  }
  return result;
 }
 private static boolean interactive(MinecraftClient c,BlockPos support){
  var state=c.world.getBlockState(support);
  return state.hasBlockEntity()||state.createScreenHandlerFactory(c.world,support)!=null;
 }
 private ItemStack standSample=ItemStack.EMPTY;
 void sampleStand(ItemStack stack){
  if(plan.design==Blueprint.Design.TURBO&&stack.isOf(Items.BREWING_STAND))standSample=stack.copy();
 }
 private int slot(MinecraftClient c,Blueprint.Cell cell){
  var inv=c.player.getInventory();
  if(plan.design==Blueprint.Design.TURBO&&cell.block()==Blocks.BREWING_STAND&&!standSample.isEmpty()){
   for(int i=0;i<36;i++)if(ItemStack.canCombine(inv.getStack(i),standSample))return i;
   return -1;
  }
  for(int n=0;n<36;n++){int i=(inv.selectedSlot+n)%36;if(inv.getStack(i).isOf(needed(c,cell)))return i;}
  return -1;
 }
 private void aim(MinecraftClient c,Blueprint.Cell cell,BlockHitResult hit){
  var delta=hit.getPos().subtract(c.player.getEyePos());
  float yaw=(float)Math.toDegrees(Math.atan2(-delta.x,delta.z));
  float pitch=(float)-Math.toDegrees(Math.atan2(delta.y,Math.hypot(delta.x,delta.z)));
  if(plan.design.machine()&&cell.facing()!=null&&cell.block()!=Blocks.HOPPER){
   c.player.setYaw(cell.facing().getOpposite().asRotation());c.player.setPitch(0);return;
  }
  if(cell.block()==Blocks.OBSERVER||cell.block()==Blocks.PISTON||cell.block() instanceof BeehiveBlock||cell.block()==Blocks.COMPARATOR||cell.block()==Blocks.DISPENSER){
   // Ask the actual item for its state at this yaw (observer and piston face opposite ways).
   pitch=cell.block()==Blocks.DISPENSER?-90:0;c.player.setPitch(pitch);
   yaw=cell.facing().asRotation();c.player.setYaw(yaw);
   var context=new ItemPlacementContext(c.player,Hand.MAIN_HAND,c.player.getMainHandStack(),hit);
   var predicted=cell.block().getPlacementState(context);
   if(predicted!=null&&!cell.matches(predicted)){if(cell.block()==Blocks.DISPENSER)pitch=-pitch;else yaw+=180;}
  }
  c.player.setYaw(yaw);c.player.setPitch(pitch);
 }
 private boolean preserved(BlockPos pos,BlockState state){
  return (
      (plan.design.mobs()||plan.channel(pos))&&state.isOf(Blocks.WATER)||plan.design.plants()&&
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
  if(protectedPosition(c,pos)||!(clearable(c,pos,state)||serviceCrop(pos,state))){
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
  if(best<0&&!dismantling&&state.getHardness(c.world,pos)>0&&triedTools.add(state.getBlock().asItem())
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
 static Map<Long,Integer> earliestColumns(List<Blueprint.Cell> pending){
  var result=new HashMap<Long,Integer>();
  for(var cell:pending)result.merge(BlockPos.asLong(cell.pos().getX(),0,cell.pos().getZ()),cell.phase(),Math::min);
  return result;
 }
 static boolean hasEarlierNearbyWork(Blueprint.Cell candidate,Map<Long,Integer> columns){
  var pos=candidate.pos();
  for(int x=pos.getX()-1;x<=pos.getX()+1;x++)for(int z=pos.getZ()-1;z<=pos.getZ()+1;z++)
   if(columns.getOrDefault(BlockPos.asLong(x,0,z),Integer.MAX_VALUE)<candidate.phase())return true;
  return false;
 }
 private boolean failedApproach(BlockPos pos,long now){
  return cooldowns.entrySet().stream().anyMatch(entry->entry.getKey().target().equals(pos)&&entry.getValue()>now);
 }
 private long routeDeadline;
 private final Map<BlockPos,Long> accessRetry=new HashMap<>();
 private boolean makeAccess(MinecraftClient c,BlockPos destination){
  int rise=destination.getY()-c.player.getBlockY();
  if(rise<1||rise>16||destination.getSquaredDistance(c.player.getBlockPos())>144)return false;
  var feet=c.player.getBlockPos();
  var best=new ArrayDeque<Blueprint.Cell>();double score=Double.MAX_VALUE;
  for(var direction:Direction.Type.HORIZONTAL)for(var bend:List.of(direction,direction.rotateYClockwise(),direction.rotateYCounterclockwise())){
   var steps=new ArrayDeque<Blueprint.Cell>();var pos=feet;
   for(int i=0;i<Math.min(5,rise);i++){
    pos=pos.offset(i<2?direction:bend).up(i==0?0:1);
    if(plan.at(pos)!=null||plan.clearance().contains(pos)||protectedPosition(c,pos)
        ||accessRetry.getOrDefault(pos,0L)>c.world.getTime()||!c.world.getBlockState(pos).isAir()
        ||!c.world.getBlockState(pos.up()).isAir()||!c.world.getBlockState(pos.up(2)).isAir()
        ||i==0&&faces(c,new Blueprint.Cell(pos,plan.material(),null,0)).isEmpty())break;
    steps.add(new Blueprint.Cell(pos,plan.material(),null,0));
    double cost=pos.up().getSquaredDistance(destination);
    if(cost<score&&cost<feet.getSquaredDistance(destination)){score=cost;best=new ArrayDeque<>(steps);}
   }
  }
  if(best.isEmpty())return false;
  access.addAll(best);farm.buildLog("ACCESS_PLAN target="+destination.toShortString()+" steps="+best);return true;
 }
 // Only work on the lowest unfinished layer. Walk on completed blocks, never
 // route to the empty space where the next floor block is going to be placed.
 private long tuningUntil;
 // Sweep only the active layer. A final audit catches placements rolled back by the server.
 private List<List<Blueprint.Cell>> courses;
 private int course,wallDone;
 private boolean dismantling;
 private final Set<BlockPos> wallOwned=new HashSet<>();
 private void wall(MinecraftClient c,long now){
  if(c.world==null||c.player==null)return;
  if(courses==null){
   var grouped=new TreeMap<Integer,List<Blueprint.Cell>>();
   for(var cell:plan.cells())grouped.computeIfAbsent(cell.phase(),k->new ArrayList<>()).add(cell);
   for(var cell:plan.scaffold())grouped.computeIfAbsent(cell.phase(),k->new ArrayList<>()).add(cell);
   courses=new ArrayList<>(grouped.values());
   if(plan.cells().stream().allMatch(v->c.world.isChunkLoaded(v.pos())&&v.matches(c.world.getBlockState(v.pos()))))dismantling=true;
  }
  if(dismantling){removeStaging(c,now);return;}
  while(course<courses.size()){
   var row=courses.get(course);
   var todo=new ArrayList<Blueprint.Cell>();
   BlockPos distant=null;
   for(var v:row){
    if(!c.world.isChunkLoaded(v.pos())){
     if(!wallConfirmed.contains(v.pos()))distant=v.pos();
    }else if(!v.matches(c.world.getBlockState(v.pos())))todo.add(v);
    else wallConfirmed.add(v.pos());
   }
   boolean staging=plan.at(row.get(0).pos())==null;
   if(!todo.isEmpty()){
    if(!staging)wallDone=row.get(0).phase()/10*plan.width()*plan.depth()+row.size()-todo.size();
    sky(c,todo,wallDone,now);return;
   }
   if(distant!=null){
    farm.buildTarget(distant,null);farm.buildStatus("К следующему участку • "+distant.toShortString(),wallDone);
    if(walk.beginToward(c,distant)){routeTarget=distant;moving=true;routeDeadline=now+180;}
    return;
   }
   course++;
  }
  for(int i=0;i<courses.size();i++)for(var v:courses.get(i)){
   if(plan.at(v.pos())!=null&&c.world.isChunkLoaded(v.pos())&&!v.matches(c.world.getBlockState(v.pos()))){
    wallConfirmed.remove(v.pos());course=i;return;
   }
  }
  dismantling=true;
 }
 private final Set<BlockPos> wallConfirmed=new HashSet<>();
 boolean planIsWall(){return plan.design==Blueprint.Design.WALL;}
 private long salvageUntil;
 private int stagingCursor=-1;
 private void removeStaging(MinecraftClient c,long now){
  if(c.world==null||c.player==null)return;
  var steps=plan.scaffold();
  if(stagingCursor<0)stagingCursor=steps.size();
  while(stagingCursor>0){
   int i=stagingCursor-1;
   var p=steps.get(i).pos();
   if(!wallOwned.contains(p)){stagingCursor--;continue;}
   if(c.world.isChunkLoaded(p)&&!steps.get(i).matches(c.world.getBlockState(p))){
    wallOwned.remove(p);stagingCursor--;
    if(c.world.getBlockState(p).isAir()){
     // Broken steps can drop dirt several storeys below the mining position.
     farm.buildDrop(new BlockPos(p.getX(),plan.origin.getY(),p.getZ()),Blocks.DIRT.getDefaultState());
     salvageUntil=now+620;
    }
    continue;
   }
   farm.buildTarget(p,null);
   farm.buildStatus("Снимаю леса • осталось "+wallOwned.size(),plan.cells().size());
   if(!c.player.isOnGround()||retry.getOrDefault(p,0L)>now)return;
   // Overhanging a block is safe if a different full block supports the feet.
   var floor=c.player.getBlockPos().down();
   if(floor.equals(p)||new Box(p.up()).intersects(c.player.getBoundingBox())&&!solid(c,floor)){
    for(int j=i-1;j>=0;j--){
     var back=steps.get(j).pos();
     if(back.getX()==p.getX()&&back.getZ()==p.getZ()||!wallOwned.contains(back))continue;
     if(back.getSquaredDistance(p)>6)break;
     if(back.equals(floor)||!solid(c,back)||!c.world.getBlockState(back.up()).isAir()
         ||retry.getOrDefault(back.up(),0L)>now)continue;
     if(walk.beginAt(c,back.up())){moving=true;routeTarget=back.up();routeDeadline=now+120;return;}
    }
    if(walk.beginStepAside(c,p.up())){moving=true;routeTarget=p;routeDeadline=now+120;}
    return;
   }
   if(c.world.isChunkLoaded(p)&&clear(c,p,plan.cells().size()))return;
   if(walk.beginToward(c,p)){moving=true;routeTarget=p;routeDeadline=now+160;}
   return;
  }
  if(now<salvageUntil){
   if(now<salvageUntil-600){farm.buildStatus("Жду выпадения земли",plan.cells().size());return;}
   if(farm.collectBuildDrops(c,plan.cells().size(),true))return;
  }
  farm.blueprintDone(c,plan);
 }
 private void sky(MinecraftClient c,List<Blueprint.Cell> pending,int completed,long now){
  boolean machine=plan.design.machine();
  boolean wall=plan.design==Blueprint.Design.WALL;
  if(now<tuningUntil)return;
  int phase=pending.stream().mapToInt(Blueprint.Cell::phase).min().orElseThrow();
  pending.removeIf(v->v.phase()!=phase);
  var feet=c.player.getBlockPos();
  pending.sort(Comparator.comparingDouble(v->v.pos().getSquaredDistance(feet)));
  Blueprint.Cell missing=null,travel=null;
  Vec3d reach=null;
  for(var v:pending){
   var p=v.pos();
   if(retry.getOrDefault(p,0L)>now||!c.world.isChunkLoaded(p))continue;
   var live=c.world.getBlockState(p);
   if(machine&&v.adjust(live)){
    var center=Vec3d.ofCenter(p);
    if(center.squaredDistanceTo(c.player.getEyePos())>17){
     if(reach==null){travel=v;reach=center;}
     continue;
    }
    if(!protectedPosition(c,p)){
     c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,new BlockHitResult(center,Direction.UP,p,false));
     tuningUntil=now+3;
    }
    return;
   }
   if(!live.isReplaceable()){farm.buildPause(c,"Препятствие • "+p.toShortString());return;}
   int index=slot(c,v);
   if(index<0){missing=v;continue;}
   if(new Box(p).intersects(c.player.getBoundingBox())&&(!machine||v.block().getDefaultState().isFullCube(c.world,p))){
    // The nearest empty square can be another target in this very course.
    // Leave the entire footprint before filling either lane.
    if(wall&&plan.at(p)!=null){
     var outside=plan.serviceFeet(p);
     if(solid(c,outside.down())&&c.world.getBlockState(outside).isAir()
         &&c.world.getBlockState(outside.up()).isAir()&&retry.getOrDefault(outside,0L)<=now
         &&walk.beginAt(c,outside)){
      moving=true;approach=null;routeTarget=outside;routeDeadline=now+120;
      farm.buildTarget(outside,null);
      farm.buildStatus("Освобождаю ряд • "+outside.toShortString(),completed);
      farm.buildLog("WALL_STEP_OUT occupied="+p+" destination="+outside);
      return;
     }
    }
    if(walk.beginStepAside(c,p)){moving=true;approach=null;return;}
    continue;
   }
   if(!c.player.isOnGround())return;
   var options=faces(c,v);
   if(options.isEmpty())continue;
   for(var f:options){
    if(cooldowns.getOrDefault(new WorkFace(p,f),0L)>now||!machine&&interactive(c,f.pos()))continue;
    if(machine){
     var support=c.world.getBlockState(f.pos());
     if(support.isOf(Blocks.REPEATER)||support.isOf(Blocks.REDSTONE_WIRE)||support.isOf(Blocks.COMPARATOR)
        ||support.isOf(Blocks.REDSTONE_TORCH)||support.isOf(Blocks.OAK_BUTTON))continue;
    }
    var point=Vec3d.ofCenter(f.pos()).add(Vec3d.of(f.side().getVector()).multiply(.5));
    if(!dependenciesReady(c,v))continue;
    if(point.squaredDistanceTo(c.player.getEyePos())>17){
     if(reach==null){travel=v;reach=point;}
     continue;
    }
    if(!farm.select(c,index))return;
    target=v;approach=f;
    var hit=new BlockHitResult(point,f.side(),f.pos(),false);
    if(machine){
     if(v.block()==Blocks.WATER){
      var view=WarehouseWalk.visible(c,c.player.getEyePos(),f.pos(),f.side());
      if(view==null){
       target=null;approach=null;
       if(walk.beginPlacement(c,f.pos(),f.side(),p,false)){
        moving=true;approach=f;routeTarget=p;routeDeadline=now+160;return;
       }
       continue;
      }
      hit=view;
     }
     sneaking=interactive(c,f.pos());
     if(sneaking)c.options.sneakKey.setPressed(true);
     aim(c,v,hit);aimed=hit;deadline=now+2;
     farm.buildTarget(p,f.pos());farm.buildStatus("Редстоун • "+v.block().getName().getString(),completed);return;
    }
    aim(c,v,hit);
    c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,hit);
    waiting=true;deadline=now+28;
    farm.buildTarget(p,f.pos());farm.buildStatus((wall?(plan.at(p)==null?"Леса • ":"Стена • "):"Коробка • ")+plan.dimensions()+" • слой "+(p.getY()-plan.origin.getY()+1),completed);
    return;
   }
   if(reach!=null&&p.getSquaredDistance(feet)>64)break;
  }
  if(wall&&reach!=null&&travel.pos().getY()>c.player.getY()+3){
   // Climb to an existing landing before attempting a high face from below.
   int level=travel.pos().getY()-plan.origin.getY();
   var landing=plan.wallLanding(level/4*4);
   if(level>=4&&solid(c,landing)&&c.player.getY()<landing.getY()&&walk.beginAt(c,landing.up())){
    moving=true;routeTarget=travel.pos();routeDeadline=now+200;return;
   }
  }
  if(reach!=null&&walk.beginInReach(c,travel.pos(),reach)){
   moving=true;approach=null;routeTarget=travel.pos();routeDeadline=now+160;
   farm.buildTarget(routeTarget,null);farm.buildStatus("Иду к блоку • "+routeTarget.toShortString(),completed);return;
  }
  if(missing!=null){
   var item=missing.item();
   int count=(int)pending.stream().filter(v->v.item()==item).count();
   if(wall)count=Math.min(512,(plan.at(missing.pos())==null?plan.scaffold().size()-wallOwned.size():plan.cells().size()-completed));
   final int requested=Math.max(1,count);
   if(now>=restock){
    restock=now+60;
    if(item==Items.BREWING_STAND&&!standSample.isEmpty()){
     if(farm.fetchConstruction(c,s->ItemStack.canCombine(s,standSample)))return;
    }else if(farm.fetchConstruction(c,s->s.isOf(item)&&c.player.getInventory().count(item)<requested))return;
   }
   farm.buildStatus("Нужно • "+item.getName().getString()+" ×"+count,completed);return;
  }
  var p=pending.get(0).pos();farm.buildTarget(p,null);
  explain(c,"Проверь соединение с платформой • "+p.toShortString(),completed);
 }
 void tick(MinecraftClient c){
  long now=c.world.getTime();
  if(recovery.active()){recovery.tick(c,plan,farm);return;}
  if(mining!=null){
   var state=c.world.getBlockState(mining);
   var hit=WarehouseWalk.visible(c,c.player.getEyePos(),mining);
   if(!state.equals(miningState)||hit==null||now>=deadline){
    c.interactionManager.cancelBlockBreaking();
    if(state.equals(miningState)){retry.put(mining,now+60);farm.log("BLUEPRINT_CLEAR_RETRY "+mining.toShortString());}
    if(state.isAir())farm.buildDrop(mining,miningState);
    mining=null;
   }else c.interactionManager.updateBlockBreakingProgress(mining,hit.getSide());
   return;
  }
  if(water.active()){water.tick(c);return;}
  if(drainSource!=null){drain(c,now);return;}
  if(moving){
   if(!dismantling&&routeTarget!=null&&plan.at(routeTarget)!=null&&done(c,plan.at(routeTarget),c.world.getBlockState(routeTarget))){
    walk.stop(c);moving=false;approach=null;routeTarget=null;return;
   }
   boolean searchExpired=routeTarget!=null&&walk.planning()&&now>=routeDeadline;
   var result=searchExpired?WarehouseWalk.Result.BLOCKED:walk.tick(c);
   if(searchExpired)walk.stop(c);
   if(result==WarehouseWalk.Result.WALKING)return;
   if(result==WarehouseWalk.Result.BLOCKED){
    if(!searchExpired&&walk.failure().contains("вмешательство")){farm.buildPause(c,"Ручное управление");return;}
    if((plan.design.resizable()||plan.design.machine())&&routeTarget!=null)retry.put(routeTarget,now+120);
    if(approach!=null&&routeTarget!=null)cooldowns.put(new WorkFace(routeTarget,approach),now+220);
    else if(approach!=null)blocked.put(approach,now+300);
    if(!access.isEmpty()&&access.peek().pos().equals(routeTarget)){
     accessRetry.put(routeTarget,now+300);access.clear();
    }
    farm.buildTarget(routeTarget,approach==null?null:approach.pos());
    farm.buildLog("ROUTE_BLOCKED target="+routeTarget+" approach="+approach+" feet="+c.player.getBlockPos()+" "+(searchExpired?"лимит поиска подхода":walk.failure()));
   }
   moving=false;routeTarget=null;approach=null;return;
  }
  if(waiting){
   var state=c.world.getBlockState(target.pos());
   if(placingCart){
    var pos=target.pos();
    if(c.player.getInventory().count(Items.HOPPER_MINECART)<cartInventory)confirmedCartUse.add(pos);
    if(trackReady(c,pos)&&enclosedRail(c,pos)&&settledCart(c,pos,now)){
     waiting=false;placingCart=false;farm.buildLog("CART_READY "+pos.toShortString());target=null;return;
    }
    if(now<deadline)return;
    placingCart=false;waiting=false;target=null;
    if(confirmedCartUse.contains(pos)||cartAttempts.getOrDefault(pos,0)>=3){
     farm.log("BLUEPRINT_CART_UNCONFIRMED "+pos.toShortString());
     deferCart(pos,confirmedCartUse.contains(pos)?CartBlocker.SPENT:CartBlocker.REJECTED,now);return;
    }
    retry.put(pos,now+100);return;
   }
   if(target.adjust(state)){waiting=false;target=null;return;}
   boolean verified=target.matches(state);
   if(verified&&cartBed(target)&&now<deadline-15)return;
   if(verified||target.block() instanceof FenceGateBlock&&state.isOf(target.block())&&!target.matches(state)&&now>=deadline-34){
    if(!access.isEmpty()&&target.equals(access.peek())&&target.matches(state)){
     temporary.put(target.pos(),state);access.remove();
    }
    if(cartBed(target))stableBeds.put(target.pos(),now-20);
    if(target.equals(bumperTask))temporary.put(target.pos(),state);
    if(plan.design==Blueprint.Design.WALL&&verified&&plan.at(target.pos())==null)wallOwned.add(target.pos());
    placementFailures.remove(target.pos());
    farm.buildLog("PLACED "+target.pos().toShortString()+" state="+state+" support="+approach);
    waiting=false;target=null;
   }else if(now>=deadline){
    cooldowns.put(new WorkFace(target.pos(),approach),now+120);
    int failures=placementFailures.merge(target.pos(),1,Integer::sum);
    if(target.block() instanceof FallingBlock&&cartBed(target)&&failures>=2&&useDirt.add(target.pos())){
     farm.buildLog("SOIL_FALLBACK "+target.pos().toShortString()+" replacement=minecraft:dirt");
    }
    farm.log("BLUEPRINT_RETRY "+target.pos().toShortString()+" wanted="+needed(c,target)+" actual="+state+" below="+c.world.getBlockState(target.pos().down())+" via="+approach+" attempts="+failures);
    if(!access.isEmpty()&&target.equals(access.peek())&&failures>=2){
     accessRetry.put(target.pos(),now+300);access.clear();
    }
    retry.put(target.pos(),now+40);waiting=false;target=null;
   }
   return;
  }
  if(aimed!=null){
   if(now<deadline)return;
   var cell=target;var hit=aimed;aimed=null;
   var check=plan.design.machine()&&cell.block()!=Blocks.WATER?hit:WarehouseWalk.visible(c,c.player.getEyePos(),approach.pos(),approach.side());
   boolean toggle=gate(c,cell);
   if(sneaking&&!c.player.isSneaking()&&now<deadline+6){aimed=hit;return;}
   if(check!=null&&dependenciesReady(c,cell)&&(!sneaking||c.player.isSneaking())&&(cart(c,cell)||readyToPlace(c.world.getBlockState(cell.pos()),cell))&&(toggle||c.player.getMainHandStack().isOf(needed(c,cell)))){
    if(cell.block()==Blocks.WATER){
     var ray=c.player.raycast(4.5,1,false);
     if(ray instanceof BlockHitResult b&&ray.getType()==HitResult.Type.BLOCK&&b.getBlockPos().offset(b.getSide()).equals(cell.pos()))
      c.interactionManager.interactItem(c.player,Hand.MAIN_HAND);
    }else{
     placingCart=cart(c,cell);
     if(placingCart){
      if(hasCartEntity(c,cell.pos())){target=null;placingCart=false;return;}
      if(!trackReady(c,cell.pos())||!enclosedRail(c,cell.pos())||confirmedCartUse.contains(cell.pos())){
       deferCart(cell.pos(),confirmedCartUse.contains(cell.pos())?CartBlocker.SPENT:CartBlocker.STOPS,now);
       if(sneaking)c.options.sneakKey.setPressed(false);
       sneaking=false;placingCart=false;target=null;return;
      }
      if(!roomOnTrack(c,cell.pos())){
       deferCart(cell.pos(),CartBlocker.TRAFFIC,now);placingCart=false;target=null;return;
      }
      cartInventory=c.player.getInventory().count(Items.HOPPER_MINECART);
      cartAttempts.merge(cell.pos(),1,Integer::sum);
      farm.log("BLUEPRINT_CART_PLACE "+cell.pos().toShortString()+" attempt="+cartAttempts.get(cell.pos()));
     }
     c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,check);
    }
    waiting=true;deadline=now+(placingCart?75:36);
   }else{
    farm.log("BLUEPRINT_PLACEMENT_REPOSITION "+cell.pos().toShortString()+" via "+approach);
    cooldowns.put(new WorkFace(cell.pos(),approach),now+80);
   }
   if(sneaking)c.options.sneakKey.setPressed(false);
   sneaking=false;return;
  }
  if(plan.design==Blueprint.Design.WALL){wall(c,now);return;}
  placingCart=false;
  if(plan.tracks())updateRepairs(c,now);
  if(plan.design==Blueprint.Design.CANE&&drainUnsafeWater(c,now))return;
  deferredCarts.entrySet().removeIf(entry->settledCart(c,entry.getKey(),now)
      ||entry.getValue()==CartBlocker.STOPS&&enclosedRail(c,entry.getKey())
      ||entry.getValue()!=CartBlocker.STOPS&&cartRetryReady(c,entry.getKey(),now));
  var remaining=new ArrayList<Blueprint.Cell>();
  var demand=new HashMap<Item,Integer>();
  for(var cell:plan.cells())if(!done(c,cell,c.world.getBlockState(cell.pos()))){
   if(stableBeds.remove(cell.pos())!=null&&cartBed(cell)&&cell.block() instanceof FallingBlock){
    useDirt.add(cell.pos());
    farm.buildLog("SOIL_LOST "+cell.pos().toShortString()+" replacingWith=minecraft:dirt");
   }

   remaining.add(cell);
   if(!gate(c,cell))demand.merge(needed(c,cell),1,Integer::sum);
   if(cell.block()==Blocks.RAIL&&!cart(c,cell)&&!hasCartEntity(c,cell.pos()))demand.merge(Items.HOPPER_MINECART,1,Integer::sum);
  }
  int completed=plan.cells().size()-remaining.size();
  if(farm.collectBuildDrops(c,completed,remaining.isEmpty()))return;
  if((plan.design.resizable()||plan.design.machine())&&!remaining.isEmpty()){sky(c,remaining,completed,now);return;}
  if(serviceAccess(c,now,completed))return;
  remaining.removeIf(cell->heldOpen(cell.pos()));
  if(repairPlug!=null){remaining.add(repairPlug);demand.merge(repairPlug.item(),1,Integer::sum);}
  if(bumperTask!=null){remaining.add(bumperTask);demand.merge(bumperTask.item(),1,Integer::sum);}
  var obstacles=new ArrayList<BlockPos>();
  for(var p:plan.clearance())if(!heldOpen(p)&&!readyToPlace(c.world.getBlockState(p),null)&&!preserved(p,c.world.getBlockState(p)))obstacles.add(p);
  for(var cell:remaining)if(!readyToPlace(c.world.getBlockState(cell.pos()),cell)&&cell.block()!=c.world.getBlockState(cell.pos()).getBlock()
      &&!isTransientPiston(c.world.getBlockState(cell.pos())))obstacles.add(cell.pos());
  obstacles.sort(Comparator.comparingDouble(p->p.getSquaredDistance(c.player.getBlockPos())));
  for(var p:obstacles)if(retry.getOrDefault(p,0L)<=now&&clear(c,p,completed))return;
  if(remaining.isEmpty()&&obstacles.isEmpty()&&access.isEmpty()&&plugs.isEmpty()&&windows.isEmpty()&&shafts.isEmpty()){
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
  if(!access.isEmpty()&&!c.world.getBlockState(access.peek().pos()).isAir())access.clear();
  if(!access.isEmpty()){
   remaining.clear();remaining.add(access.peek());demand.merge(plan.material().asItem(),access.size(),Integer::sum);
  }
  if(!deferredCarts.isEmpty()){
   remaining.removeIf(this::dependsOnCart);
   if(remaining.isEmpty()&&access.isEmpty()){
    var issue=deferredCarts.entrySet().iterator().next();
    farm.buildTarget(issue.getKey(),null);
    explain(c,issue.getValue().label+" • "+issue.getKey().toShortString()+" • остальные работы завершены",completed);
    return;
   }
  }
  if(remaining.isEmpty()){explain(c,"Ожидание восстановления доступа к коллектору",completed);return;}
  int done=completed;
  remaining.sort(Comparator.comparingInt(Blueprint.Cell::phase).thenComparingDouble(cell->cell.pos().getSquaredDistance(c.player.getBlockPos())));
  int phase=remaining.get(0).phase();
  var columns=earliestColumns(remaining);
  BlockPos waterGap=null;
  Blueprint.Cell missing=null,occupied=null;Face route=null;Blueprint.Cell routeCell=null;
  for(var cell:remaining){
   if(cell.phase()!=phase){
    if(!access.isEmpty())break;
    if((plan.design.mobs()||plan.design.blaze())&&cell.phase()>=78||hasEarlierNearbyWork(cell,columns))continue;
   }
   var p=cell.pos();
   if(!c.world.isChunkLoaded(p)){farm.buildPause(c,"Подойди ближе к "+p.toShortString());return;}
   if(isTransientPiston(c.world.getBlockState(p)))continue;
   if(!cart(c,cell)&&!readyToPlace(c.world.getBlockState(p),cell)){
    if(retry.getOrDefault(p,0L)<=now&&clear(c,p,done))return;
    continue;
   }
   if(retry.getOrDefault(p,0L)>now)continue;
   if(plan.design==Blueprint.Design.CANE&&cell.block()==Blocks.WATER){
    var gap=unsafeWaterBoundary(c,cell);
    if(gap!=null){
     waterGap=gap;
     if(waterWaitLogged.add(gap))farm.buildLog("WATER_WAIT source="+p+" boundary="+gap+" actual="+c.world.getBlockState(gap));
     continue;
    }
   }
   if(!dependenciesReady(c,cell))continue;
   if(cell.block()==Blocks.RAIL&&!cart(c,cell)&&!c.world.getBlockState(p.down()).isOf(Blocks.HOPPER))continue;
   if(cart(c,cell)){
    // A cart already on the rail may be settling after the server synced entities.
    if(!trackReady(c,p)||hasCartEntity(c,p))continue;
    if(!windows.containsKey(p)&&!shafts.contains(p)&&blockedColumn(c,p))continue;
    if(!roomOnTrack(c,p)){deferCart(p,CartBlocker.TRAFFIC,now);continue;}
    if(confirmedCartUse.contains(p)){deferCart(p,CartBlocker.SPENT,now);continue;}
    if(!enclosedRail(c,p)){deferCart(p,CartBlocker.STOPS,now);continue;}

   }
   boolean toggle=gate(c,cell);int index=slot(c,cell);
   if(!toggle&&index<0){if(missing==null)missing=cell;continue;}
   if(new Box(p).intersects(c.player.getBoundingBox())&&!toggle){occupied=cell;continue;}
   for(var face:faces(c,cell)){
    if(cooldowns.getOrDefault(new WorkFace(p,face),0L)>now)continue;
    var look=c.player.getEyePos();
    if(!toggle&&interactive(c,face.pos()))look=look.add(0,-.35,0);
    var hit=c.player.isOnGround()?WarehouseWalk.visible(c,look,face.pos(),face.side()):null;
    if(hit==null){if(route==null){route=face;routeCell=cell;}continue;}
    if(!toggle&&!farm.select(c,index))return;
    target=cell;approach=face;aimed=hit;
    // Crouching also permits attaching a hopper to a barrel without opening it.
    sneaking=!toggle&&interactive(c,face.pos());
    if(sneaking)c.options.sneakKey.setPressed(true);
    aim(c,cell,hit);deadline=now+2;
    farm.buildTarget(p,face.pos());farm.buildStatus(cell.block().getName().getString()+" • "+p.toShortString(),done);return;
   }
  }
  if(occupied!=null&&walk.beginStepAside(c,occupied.pos())){moving=true;approach=null;return;}
  if(route!=null&&access.isEmpty()&&routeCell.pos().getY()>c.player.getBlockY()+2
      &&failedApproach(routeCell.pos(),now)
      &&makeAccess(c,routeCell.pos()))return;
  if(route!=null&&walk.beginPlacement(c,route.pos(),route.side(),routeCell.pos(),!gate(c,routeCell)&&interactive(c,route.pos()))){
   moving=true;approach=route;routeTarget=routeCell.pos();routeDeadline=now+35;farm.buildLog("ROUTE_START target="+routeTarget+" from="+c.player.getBlockPos()+" approach="+route);farm.buildTarget(routeCell.pos(),route.pos());return;
  }
  if(missing!=null){
   if(missing.block()==Blocks.WATER&&water.begin(c))return;
   if(now>=restock){
    restock=now+60;
    boolean useSource=!farm.config().water(StorageConfig.scope(c)).isEmpty()&&demand.containsKey(Items.WATER_BUCKET);
    if(farm.fetchConstruction(c,s->demand.getOrDefault(s.getItem(),0)>c.player.getInventory().count(s.getItem())
        ||useSource&&s.isOf(Items.BUCKET)&&c.player.getInventory().count(Items.BUCKET)==0))return;
   }
   farm.buildTarget(missing.pos(),null);explain(c,"Нужно: "+needed(c,missing).getName().getString()+" ×"+demand.getOrDefault(needed(c,missing),1),done);
  }else if(waterGap!=null){
   farm.buildTarget(waterGap,null);explain(c,"Вода ждёт опору • "+waterGap.toShortString(),done);
  }else if(access.isEmpty()){
   for(var cell:remaining)if(dependenciesReady(c,cell)&&makeAccess(c,cell.pos()))return;
   var issue=remaining.get(0);
   farm.buildTarget(issue.pos(),null);
   explain(c,"Нет подхода к "+issue.block().getName().getString()+" • "+issue.pos().toShortString(),done);
  }
  else {
   var issue=remaining.get(0);
   farm.buildTarget(issue.pos(),null);
   explain(c,(issue.block()==Blocks.RAIL?"Проверь рельс, стыки и упоры":"Нет подхода к "+issue.block().getName().getString())
       +" • "+issue.pos().toShortString(),done);
  }
 }
}
