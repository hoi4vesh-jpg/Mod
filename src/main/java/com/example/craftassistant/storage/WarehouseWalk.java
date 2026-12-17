package com.example.craftassistant.storage;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import java.util.*;
public final class WarehouseWalk {
 public enum Result { WALKING, ARRIVED, BLOCKED }
 private List<Route3D.Point> route=List.of();
 private Route3D.Search search;
 private BlockPos placement;
 private boolean crouchEye;
 private boolean frontierSearch,pickupSearch,farmSafe,lowerSide,exactStand,lowerLanding;
 private Direction requiredFace;
 public WarehouseWalk farmSafe(){farmSafe=true;return this;}
 private List<BlockPos> goals=List.of(),lowerWork=List.of();
 private int replans,settleTicks;
 private Route3D.Point searchOrigin;
 private boolean awaitingGround;
 private String lastPlan="";
 public String lastPlan(){return lastPlan;}
 public boolean planning(){return search!=null||awaitingGround;}
 public int expanded(){return search==null?0:search.expanded();}
 public boolean canStart(MinecraftClient c){return ready(c);}
 private int index,budget,stalled;
 private double lastDistance=Double.MAX_VALUE;
 private boolean ownsForward,ownsJump,ownsSprint;
 private String failure="";
 private record FailedEdge(Route3D.Point from,Route3D.Point to){}
 private final Map<FailedEdge,Long> blockedEdges=new HashMap<>();
 private Object routeWorld;
 public String failure(){return failure;}
 public List<Vec3d> preview(){var out=new ArrayList<Vec3d>();for(int i=Math.max(0,index-1);i<route.size();i++){var p=route.get(i);out.add(new Vec3d(p.x()+.5,height(p)+.08,p.z()+.5));}return out;}
 private Result blocked(MinecraftClient c,String why){failure=why;if(index>0&&index<route.size()&&!why.contains("вмешательство"))blockedEdges.put(new FailedEdge(route.get(index-1),route.get(index)),System.currentTimeMillis()+15000);stop(c);return Result.BLOCKED;}
 public void worldChanged(){blockedEdges.clear();}
 private void resetSearch(MinecraftClient c){if(routeWorld!=c.world){routeWorld=c.world;blockedEdges.clear();}blockedEdges.entrySet().removeIf(e->e.getValue()<System.currentTimeMillis());safeCache.clear();surfaces.clear();}
    public static BlockHitResult visible(MinecraftClient c,Vec3d eye,BlockPos target){return visible(c,eye,target,null);}
    public static BlockHitResult visible(MinecraftClient c,Vec3d eye,BlockPos target,Direction face){
        return visible(c,eye,target,face,false);
    }

    public static BlockHitResult visibleLowerSide(MinecraftClient c,Vec3d eye,BlockPos target,Direction face){
        return visible(c,eye,target,face,true);
    }

    private static BlockHitResult visible(MinecraftClient c,Vec3d eye,BlockPos target,Direction face,boolean lowerSide){
        if(!c.world.isChunkLoaded(target))return null;
        Vec3d center=Vec3d.ofCenter(target);
        if(eye.squaredDistanceTo(center)>25)return null;
        Vec3d[] offsets;
        if(lowerSide){
            var side=face.rotateYClockwise();
            var nearEdge=new Vec3d(face.getOffsetX()*.13,-.41,face.getOffsetZ()*.13);
            offsets=new Vec3d[]{nearEdge,nearEdge.add(side.getOffsetX()*.1,0,side.getOffsetZ()*.1),
                nearEdge.add(-side.getOffsetX()*.1,0,-side.getOffsetZ()*.1),new Vec3d(0,-.41,0)};
        }else offsets=new Vec3d[]{Vec3d.ZERO,new Vec3d(.45,0,0),new Vec3d(-.45,0,0),new Vec3d(0,.45,0),
            new Vec3d(0,-.45,0),new Vec3d(0,0,.45),new Vec3d(0,0,-.45),
            // Hopper rims and covered rails expose only their corners from a side hatch.
            new Vec3d(.4,.45,.4),new Vec3d(-.4,.45,.4),new Vec3d(.4,.45,-.4),new Vec3d(-.4,.45,-.4),
            new Vec3d(.4,-.44,.4),new Vec3d(-.4,-.44,.4),new Vec3d(.4,-.44,-.4),new Vec3d(-.4,-.44,-.4)};
        for(var offset:offsets){
            Vec3d aim=center.add(offset);
            if(eye.squaredDistanceTo(aim)>20.25)continue;
            BlockHitResult hit=c.world.raycast(new RaycastContext(eye,aim,RaycastContext.ShapeType.OUTLINE,RaycastContext.FluidHandling.NONE,c.player));
            if(hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(target)&&(face==null||hit.getSide()==face)
                    &&(!lowerSide||hit.getPos().y-target.getY()<.5))return hit;
        }
        return null;
    }

 // Route3D y is expressed in sixteenths of a block.
 private double height(Route3D.Point p){return p.y()/16.0;}
 private BlockPos pos(Route3D.Point p){return BlockPos.ofFloored(p.x()+.5,height(p),p.z()+.5);}
 private boolean hazardous(MinecraftClient c,BlockPos p){
  if(!c.world.isChunkLoaded(p))return true;
  var s=c.world.getBlockState(p);var b=s.getBlock();
  return !s.getFluidState().isEmpty()||b==Blocks.FIRE||b==Blocks.SOUL_FIRE||b==Blocks.SWEET_BERRY_BUSH||b==Blocks.POWDER_SNOW
    ||b==Blocks.MAGMA_BLOCK||b==Blocks.CACTUS||b==Blocks.CAMPFIRE||b==Blocks.SOUL_CAMPFIRE;
 }
 private net.minecraft.util.math.Box body(double x,double y,double z){
  return new net.minecraft.util.math.Box(x-.299,y+.002,z-.299,x+.299,y+1.79,z+.299);
 }
 private boolean berryAt(MinecraftClient c,double x,double y,double z){
  return c.world.getBlockState(BlockPos.ofFloored(x,y,z)).isOf(Blocks.SWEET_BERRY_BUSH);
 }
 private boolean berryFootprint(MinecraftClient c,double x,double y,double z){
  return berryAt(c,x-.28,y,z-.28)||berryAt(c,x+.28,y,z-.28)
      ||berryAt(c,x-.28,y,z+.28)||berryAt(c,x+.28,y,z+.28);
 }
 private boolean clear(MinecraftClient c,double x,double y,double z){
  return !hazardous(c,BlockPos.ofFloored(x,y,z))&&!hazardous(c,BlockPos.ofFloored(x,y+1,z))
    &&(!farmSafe||!berryFootprint(c,x,y,z))&&c.world.isSpaceEmpty(c.player,body(x,y,z));
 }
 private boolean safe(MinecraftClient c,Route3D.Point p){
  double x=p.x()+.5,y=height(p),z=p.z()+.5;
  if(!clear(c,x,y,z)||hazardous(c,BlockPos.ofFloored(x,y-.05,z)))return false;
  if(climbable(c,p))return true;
  // A thin support probe under the actual footprint detects slab/stair surfaces.
  return c.world.getBlockCollisions(c.player,new net.minecraft.util.math.Box(x-.24,y-.07,z-.24,x+.24,y-.001,z+.24)).iterator().hasNext();
 }
 private boolean climbable(MinecraftClient c,Route3D.Point p){
  return c.world.getBlockState(pos(p)).isIn(net.minecraft.registry.tag.BlockTags.CLIMBABLE);
 }
 private boolean flatShortcut(MinecraftClient c,Route3D.Point to){
  double ax=c.player.getX(),az=c.player.getZ(),y=c.player.getY(),bx=to.x()+.5,bz=to.z()+.5;
  if(Math.abs(y-height(to))>.06)return false;
  double distance=Math.hypot(bx-ax,bz-az);if(distance>3.1)return false;
  int samples=Math.max(1,(int)Math.ceil(distance*8));
  for(int i=0;i<=samples;i++){
   double f=i/(double)samples,x=ax+(bx-ax)*f,z=az+(bz-az)*f;
   if(!clear(c,x,y,z)||hazardous(c,BlockPos.ofFloored(x,y-.05,z)))return false;
   if(!c.world.getBlockCollisions(c.player,new net.minecraft.util.math.Box(x-.20,y-.07,z-.20,x+.20,y-.001,z+.20)).iterator().hasNext())return false;
  }
  return true;
 }
 private boolean slippery(MinecraftClient c,Route3D.Point p){
  var b=c.world.getBlockState(BlockPos.ofFloored(p.x()+.5,height(p)-.08,p.z()+.5)).getBlock();
  return b==Blocks.ICE||b==Blocks.PACKED_ICE||b==Blocks.BLUE_ICE||b==Blocks.FROSTED_ICE||b==Blocks.SLIME_BLOCK;
 }
 private boolean onFarmland(MinecraftClient c,Route3D.Point p){return c.world.getBlockState(BlockPos.ofFloored(p.x()+.5,height(p)-.08,p.z()+.5)).isOf(Blocks.FARMLAND);}
 // A single open irrigation channel can be crossed by wading between two safe banks.
 private boolean waterChannel(MinecraftClient c,Route3D.Point from,Route3D.Point to){
  int dx=to.x()-from.x(),dz=to.z()-from.z();
  if(!farmSafe||Math.abs(dx)+Math.abs(dz)!=2||dx!=0&&dz!=0||Math.abs(to.y()-from.y())>2)return false;
  var middle=BlockPos.ofFloored(from.x()+dx*.5+.5,Math.min(height(from),height(to))-.1,from.z()+dz*.5+.5);
  var state=c.world.getBlockState(middle);
  return state.isOf(Blocks.WATER)&&c.world.getBlockState(middle.up()).getCollisionShape(c.world,middle.up()).isEmpty();
 }
 public BlockPos intendedBank(MinecraftClient c){
  if(index<=0||index>=route.size())return null;
  var next=route.get(index);
  return waterChannel(c,route.get(index-1),next)?pos(next):null;
 }
 private boolean transition(MinecraftClient c,Route3D.Point from,Route3D.Point to){
  double rise=height(to)-height(from),dx=to.x()-from.x(),dz=to.z()-from.z();
  boolean gap=Math.abs(dx)+Math.abs(dz)==2&&(dx==0||dz==0);
  boolean channel=waterChannel(c,from,to);
  if(farmSafe&&!escapingPit&&!channel&&(gap||rise>.6||rise<-.6&&onFarmland(c,to))&&(onFarmland(c,from)||onFarmland(c,to)))return false;
  if(dx==0&&dz==0)return climbable(c,from)||climbable(c,to);
  // A new planting or manual move can leave the player inside a bush. Only step onto a safe adjacent aisle.
  boolean berryExit=farmSafe&&Math.abs(dx)+Math.abs(dz)==1&&Math.abs(rise)<=.125
      &&berryAt(c,from.x()+.5,height(from),from.z()+.5);
  boolean first=from.equals(searchOrigin)&&from.equals(origin(c));
  double startX=first?c.player.getX():from.x()+.5,startZ=first?c.player.getZ():from.z()+.5;
  double fallY=height(from),stepY=height(from);
  for(double f:new double[]{0,.125,.25,.375,.5,.625,.75,.875,1}){
   double x=startX+(to.x()+.5-startX)*f,z=startZ+(to.z()+.5-startZ)*f;
   double y=Math.max(height(from),height(to));
   if(channel)y=Math.ceil(y);
   if(gap||rise>.6)y+=Math.sin(Math.PI*f)*.24;
   if(gap&&!channel&&f>0&&f<1&&hazardous(c,BlockPos.ofFloored(x,height(from)-.05,z)))return false;
   if(rise<-.01&&!channel&&!gap){
    // Stay on the upper tread until the complete footprint crosses its edge.
    // Once unsupported, test intermediate fall heights before moving into a low ceiling.
    if(!c.world.isSpaceEmpty(c.player,body(x,fallY-.07,z)))y=fallY;
    else{
     for(double lower=fallY-.125;lower>=height(to);lower-=.125){
      if(!clear(c,x,lower,z))break;
      fallY=lower;
     }
     if(fallY-height(to)<.125&&clear(c,x,height(to),z))fallY=height(to);
     y=fallY;
    }
   }
   if(rise>0&&rise<=.6&&!channel&&!gap){
    // Vanilla starts the low step at the old foot height before raising the body.
    if(stepY<height(to)&&!clear(c,x,stepY,z))stepY=height(to);
    y=stepY;
   }
   if(berryExit&&f<1&&berryFootprint(c,x,y,z)){
    if(!c.world.isSpaceEmpty(c.player,body(x,y,z)))return false;
   }else if(!clear(c,x,y,z))return false;
  }
  if(rise<-.01&&!channel&&!gap&&fallY-height(to)>.125)return false;
  return true;
 }
 static boolean atWorkLevel(double feet,int entryY){
  return feet>=entryY-.25&&feet<=entryY+.625;
 }
 static boolean heightAllowed(int delta,boolean diagonal){
  return delta<=16&&delta>=-48&&(!diagonal||Math.abs(delta)<=8);
 }
 private Map<Route3D.Point,Boolean> safeCache=new HashMap<>();
 private Map<Long,List<Integer>> surfaces=new HashMap<>();
 private List<Integer> levels(MinecraftClient c,int x,int z,int around){
  // Use actual collision boxes, including carpets, snow, paths, slabs and stair treads.
  long key=BlockPos.asLong(x,Math.floorDiv(around,16),z);
  return surfaces.computeIfAbsent(key,k->{
   var heights=new TreeSet<Integer>();
   for(int y=Math.floorDiv(around,16)-4;y<=Math.floorDiv(around,16)+1;y++){
    BlockPos block=new BlockPos(x,y,z);
    if(!c.world.isChunkLoaded(block))continue;
    var state=c.world.getBlockState(block);
    for(var box:state.getCollisionShape(c.world,block).getBoundingBoxes())
     heights.add(y*16+(int)Math.round(box.maxY*16));
    if(state.isIn(net.minecraft.registry.tag.BlockTags.CLIMBABLE))heights.add(y*16);
   }
   return List.copyOf(heights);
  });
 }
 private List<Route3D.Edge> edges(MinecraftClient c,Route3D.Point p){
  var out=new ArrayList<Route3D.Edge>();int[][] dirs={{1,0},{-1,0},{0,1},{0,-1},{1,1},{1,-1},{-1,1},{-1,-1},{2,0},{-2,0},{0,2},{0,-2}};
  for(var d:dirs){
   boolean diagonal=d[0]!=0&&d[1]!=0,gap=Math.abs(d[0])+Math.abs(d[1])==2&&!diagonal;
   for(int y:levels(c,p.x()+d[0],p.z()+d[1],p.y())){
    int dy=y-p.y();if(lowerLanding&&dy< -16||!heightAllowed(dy,diagonal)||gap&&dy!=0&&(!farmSafe||Math.abs(dy)>2))continue;
    var next=new Route3D.Point(p.x()+d[0],y,p.z()+d[1]);
    if(gap&&dy!=0&&!waterChannel(c,p,next))continue;
    if(gap&&safeCache.computeIfAbsent(new Route3D.Point(p.x()+d[0]/2,p.y(),p.z()+d[1]/2),k->safe(c,k)))continue;
    if(safeCache.computeIfAbsent(next,k->safe(c,k))&&transition(c,p,next)){
      var ground=BlockPos.ofFloored(next.x()+.5,height(next)-.08,next.z()+.5);
      double slow=farmSafe&&c.world.getBlockState(ground).isOf(Blocks.SOUL_SAND)?.9:0;
      out.add(new Route3D.Edge(next,(gap?4.5:diagonal?1.42:1)+Math.abs(dy)*.10+(dy>9?.6:0)+(slippery(c,next)?1:0)+slow));
    }
   }
  }
  if(climbable(c,p))for(int dy:new int[]{16,-16}){
   var next=new Route3D.Point(p.x(),p.y()+dy,p.z());
   if(safeCache.computeIfAbsent(next,k->safe(c,k))&&(climbable(c,next)||dy>0))out.add(new Route3D.Edge(next,3.0));
  }
  out.removeIf(edge->blockedEdges.containsKey(new FailedEdge(p,edge.to())));return out;
 }
 private Route3D.Point origin(MinecraftClient c){return new Route3D.Point(c.player.getBlockX(),(int)Math.round(c.player.getY()*16),c.player.getBlockZ());}
 private double dist(Route3D.Point p,BlockPos target){return Math.sqrt(Math.pow(p.x()-target.getX(),2)+Math.pow(height(p)-target.getY(),2)+Math.pow(p.z()-target.getZ(),2));}
 private boolean ready(MinecraftClient c){return c.player!=null&&c.world!=null&&c.currentScreen==null&&(c.player.isOnGround()||c.player.isClimbing())&&!c.player.isSneaking()&&(!c.options.forwardKey.isPressed()||ownsForward)&&!manualInput(c);}
 public boolean begin(MinecraftClient c,List<BlockPos> targets){return begin(c,targets,null);}
 public boolean begin(MinecraftClient c,List<BlockPos> targets,Direction face){
  return begin(c,targets,face,false);
 }
 public boolean beginPlacement(MinecraftClient c,BlockPos support,Direction face,BlockPos placed,boolean crouch){
  stop(c);
  if(!ready(c))return false;
  goals=List.of(support);requiredFace=face;lowerSide=false;frontierSearch=false;pickupSearch=false;
  placement=placed;crouchEye=crouch;replans=0;startSearch(c);return true;
 }
 public boolean beginLowerSide(MinecraftClient c,BlockPos target,Direction face){
  return begin(c,List.of(target),face,true);
 }
 private boolean begin(MinecraftClient c,List<BlockPos> targets,Direction face,boolean lower){
  stop(c);if(targets.isEmpty()||!ready(c)){failure="ожидание свободного управления или опоры";return false;}
  goals=List.copyOf(new LinkedHashSet<>(targets));frontierSearch=false;pickupSearch=false;requiredFace=face;lowerSide=lower;replans=0;
  startSearch(c);return true;
 }
 public boolean beginToward(MinecraftClient c,BlockPos target){
  stop(c);if(!ready(c)){failure="ожидание свободного управления или опоры";return false;}
  goals=List.of(target);frontierSearch=true;pickupSearch=false;requiredFace=null;replans=0;startSearch(c);return true;
 }
 public boolean beginLowerLanding(MinecraftClient c,BlockPos goal,List<BlockPos> work){
  if(work.isEmpty()||!beginToward(c,goal))return false;
  lowerWork=List.copyOf(work);lowerLanding=true;return true;
 }
 private Vec3d buildPoint;
 public boolean beginInReach(MinecraftClient c,BlockPos block,Vec3d point){
  if(!beginToward(c,block))return false;
  buildPoint=point;return true;
 }
 public boolean beginAt(MinecraftClient c,BlockPos feet){
  if(!beginToward(c,feet))return false;
  exactStand=true;return true;
 }
 private boolean steppingAside,escapingPit;
 public boolean beginPitEscape(MinecraftClient c){
  if(!farmSafe||!ready(c))return false;
  var start=origin(c);
  resetSearch(c);
  int banks=0,open=0;
  for(var direction:Direction.Type.HORIZONTAL){
   int x=start.x()+direction.getOffsetX(),z=start.z()+direction.getOffsetZ();
   for(int y:levels(c,x,z,start.y())){
    var point=new Route3D.Point(x,y,z);
    if(!safe(c,point))continue;
    int rise=y-start.y();
    if(Math.abs(rise)<=2)open++;
    if(rise>=12&&rise<=16)banks++;
   }
  }
  if(banks==0||open>1)return false;
  stop(c);escapingPit=true;frontierSearch=true;pickupSearch=false;
  goals=List.of(pos(start));requiredFace=null;replans=0;startSearch(c);return true;
 }
 public boolean beginStepAside(MinecraftClient c,BlockPos occupied){
  stop(c);if(!ready(c))return false;
  goals=List.of(occupied);frontierSearch=true;pickupSearch=false;steppingAside=true;requiredFace=null;replans=0;
  startSearch(c);return true;
 }
 private Vec3d pickupPoint;
 private int pickupSearchBudget;
 public boolean beginPickup(MinecraftClient c,Vec3d point){
  return beginPickup(c,point,false);
 }
 public boolean beginPickup(MinecraftClient c,Vec3d point,boolean finalSweep){
  stop(c);if(!ready(c)||point.squaredDistanceTo(c.player.getPos())>2304)return false;
  var item=BlockPos.ofFloored(point);
  if(farmSafe){
   surfaces.clear();
   boolean approach=false;
   for(int x=-1;x<=1&&!approach;x++)for(int z=-1;z<=1&&!approach;z++){
    int px=item.getX()+x,pz=item.getZ()+z;
    for(int y:levels(c,px,pz,item.getY()*16)){
     var stand=new Route3D.Point(px,y,pz);
     if(PickupReach.overlaps(px+.5,height(stand),pz+.5,point.x,point.y,point.z)&&safe(c,stand)){approach=true;break;}
    }
   }
   if(!approach)return false;
  }
  pickupSearchBudget=finalSweep?1500:point.squaredDistanceTo(c.player.getPos())<=49?96:320;
  pickupPoint=point;goals=List.of(item);frontierSearch=true;pickupSearch=true;
  requiredFace=null;replans=0;startSearch(c);return true;
 }
 private BlockPos resolvedGoal;
 public BlockPos resolvedGoal(){return resolvedGoal;}
 private void startSearch(MinecraftClient c){
  resolvedGoal=null;
  resetSearch(c);release(c);route=List.of();
  var start=origin(c);searchOrigin=start;settleTicks=0;awaitingGround=false;
  search=new Route3D.Search(start,p->edges(c,p),p->{
   if(p.equals(start))return false;
   if(escapingPit)return p.y()-start.y()>=12;
   if(steppingAside){var t=goals.get(0);int dx=p.x()-t.getX(),dz=p.z()-t.getZ();
    return dx*dx+dz*dz>=2&&dx*dx+dz*dz<=9&&Math.abs(height(p)-t.getY())<=2;}
   if(frontierSearch){var target=goals.get(0);
    if(lowerLanding){
     if(!atWorkLevel(height(p),target.getY()))return false;
     var eye=new Vec3d(p.x()+.5,height(p)+1.62,p.z()+.5);
     return lowerWork.stream().anyMatch(work->visible(c,eye,work)!=null);
    }
    if(buildPoint!=null){
     if(new net.minecraft.util.math.Box(target).intersects(body(p.x()+.5,height(p),p.z()+.5)))return false;
     return buildPoint.squaredDistanceTo(p.x()+.5,height(p)+1.62,p.z()+.5)<11.56;
    }
    if(exactStand)return pos(p).equals(target);return pickupSearch?PickupReach.overlaps(p.x()+.5,height(p),p.z()+.5,pickupPoint.x,pickupPoint.y,pickupPoint.z):dist(p,target)<2;}
   if(placement!=null&&new net.minecraft.util.math.Box(placement).intersects(body(p.x()+.5,height(p),p.z()+.5)))return false;
   var eye=new Vec3d(p.x()+.5,height(p)+((lowerSide||crouchEye)?1.27:1.62),p.z()+.5);
   for(var t:goals)if(eye.squaredDistanceTo(Vec3d.ofCenter(t))<=25&&visible(c,eye,t,requiredFace,lowerSide)!=null){
    resolvedGoal=t;return true;
   }
   return false;
  },p->goals.stream().mapToDouble(t->dist(p,t)).min().orElse(0),pickupSearch?pickupSearchBudget:steppingAside||escapingPit?72:10000);
 }
 private Result recover(MinecraftClient c,String why){
  failure=why;
  if(index>0&&index<route.size())blockedEdges.put(new FailedEdge(route.get(index-1),route.get(index)),System.currentTimeMillis()+30000);
  if(++replans<=(pickupSearch?0:4)){release(c);route=List.of();if(ready(c))startSearch(c);else{search=null;awaitingGround=true;settleTicks=0;}return Result.WALKING;}
  return blocked(c,why);
 }
 private boolean prepare(){if(route.size()<2){route=List.of();return false;}index=1;budget=route.size()*40+40;stalled=0;lastDistance=Double.MAX_VALUE;return true;}
 public boolean manualInput(MinecraftClient c){return c.options.backKey.isPressed()||c.options.leftKey.isPressed()||c.options.rightKey.isPressed()||(!ownsJump&&c.options.jumpKey.isPressed())||c.options.sneakKey.isPressed();}
 public Result tick(MinecraftClient c){
  if(c.player==null||c.world==null)return blocked(c,"нет мира");
  if(awaitingGround){
   if(c.currentScreen!=null||manualInput(c)||c.options.forwardKey.isPressed())return blocked(c,"вмешательство игрока или меню");
   if(ready(c)){startSearch(c);return Result.WALKING;}
   if(++settleTicks>40)return blocked(c,"нет устойчивой опоры для перестроения");
   return Result.WALKING;
  }
  if(search!=null){
   if(c.currentScreen!=null||manualInput(c)||c.options.forwardKey.isPressed())return blocked(c,"вмешательство игрока или меню");
   if(!ready(c)){if(++settleTicks>40)return blocked(c,"нет устойчивой опоры для поиска");return Result.WALKING;}
   settleTicks=0;
   var here=origin(c);
   if(Math.abs(here.x()-searchOrigin.x())+Math.abs(here.z()-searchOrigin.z())>0||Math.abs(here.y()-searchOrigin.y())>4){if(++replans>4)return blocked(c,"позиция меняется во время расчёта");startSearch(c);return Result.WALKING;}
   var result=search.advance(96,4_000_000);
   if(result==Route3D.State.SEARCHING)return Result.WALKING;
   int examined=search.expanded();route=search.result();search=null;
   lastPlan="result="+result+" nodes="+examined+" targets="+goals.size()+" steps="+route.size()+" start="+searchOrigin;
   if(result!=Route3D.State.FOUND&&(!frontierSearch||exactStand||lowerLanding||pickupSearch||steppingAside||escapingPit)){route=List.of();}
   if(!prepare())return blocked(c,"поиск "+result+" узлов="+examined+" целей="+goals.size());
   return Result.WALKING;
  }
  if(route.isEmpty())return blocked(c,"нет маршрута");
  if(c.currentScreen!=null||manualInput(c))return blocked(c,"вмешательство игрока или меню");
  if(--budget<0)return recover(c,"истёк лимит маршрута");
  if(buildPoint!=null&&c.player.isOnGround()&&c.player.getEyePos().squaredDistanceTo(buildPoint)<14.44
      &&!new net.minecraft.util.math.Box(goals.get(0)).expand(.15).intersects(c.player.getBoundingBox())){
   stop(c);return Result.ARRIVED;
  }
  if(!frontierSearch&&c.player.isOnGround()&&(placement==null||!new net.minecraft.util.math.Box(placement).intersects(c.player.getBoundingBox()))&&goals.stream().anyMatch(t->visible(c,c.player.getEyePos().add(0,(lowerSide||crouchEye)?-.35:0,0),t,requiredFace,lowerSide)!=null)){stop(c);return Result.ARRIVED;}
  if(c.player.isOnGround()&&index+1<route.size()){
   int y=route.get(index-1).y();
   for(int k=index+1;k<Math.min(route.size(),index+3);k++){
    if(route.get(k-1).y()!=y||route.get(k).y()!=y||slippery(c,route.get(k)))break;
    if(flatShortcut(c,route.get(k))){index=k;stalled=0;lastDistance=Double.MAX_VALUE;}else break;
   }
  }
  var next=route.get(index);var prev=route.get(index-1);
  if(!safe(c,next)||!transition(c,prev,next))return recover(c,"препятствие у "+pos(next).toShortString());
  double dx=next.x()+.5-c.player.getX(),dz=next.z()+.5-c.player.getZ(),distance=Math.hypot(dx,dz);
  if(next.y()-prev.y()<-9&&!c.player.isOnGround()&&distance<.28){
   release(c);stalled=0;return Result.WALKING;
  }
  boolean vertical=next.x()==prev.x()&&next.z()==prev.z();
  boolean passed=next.y()==prev.y()&&MotionSteering.passed(c.player.getX(),c.player.getZ(),prev.x()+.5,prev.z()+.5,next.x()+.5,next.z()+.5);
  if((distance<.44||passed)&&Math.abs(c.player.getY()-height(next))<.24&&(c.player.isOnGround()||vertical&&c.player.isClimbing())){
   index++;stalled=0;lastDistance=Double.MAX_VALUE;
   if(index>=route.size()){stop(c);return Result.ARRIVED;}
   var following=route.get(index);
   boolean straight=next.y()==prev.y()&&following.y()==next.y()&&following.x()-next.x()==next.x()-prev.x()&&following.z()-next.z()==next.z()-prev.z();
   if(!farmSafe){
    if(!straight)release(c);
    return Result.WALKING;
   }
   prev=next;next=following;
   if(!safe(c,next)||!transition(c,prev,next))return recover(c,"препятствие у "+pos(next).toShortString());
   dx=next.x()+.5-c.player.getX();dz=next.z()+.5-c.player.getZ();distance=Math.hypot(dx,dz);
   vertical=next.x()==prev.x()&&next.z()==prev.z();
  }
  double progress=distance+Math.abs(height(next)-c.player.getY())*.35;
  if(progress+.012<lastDistance){lastDistance=progress;stalled=0;}else if(++stalled>45)return recover(c,"нет движения к "+pos(next).toShortString());
  if(vertical){
   if(ownsForward)c.options.forwardKey.setPressed(false);ownsForward=false;
   if(ownsSprint)c.options.sprintKey.setPressed(false);ownsSprint=false;
   boolean climb=next.y()>prev.y();c.options.jumpKey.setPressed(climb);ownsJump=climb;
   if(climb){var state=c.world.getBlockState(c.player.getBlockPos());if(state.getBlock() instanceof net.minecraft.block.LadderBlock){var direction=state.get(net.minecraft.block.LadderBlock.FACING).getOpposite();c.player.setYaw(MotionSteering.turn(c.player.getYaw(),direction.asRotation(),16));c.options.forwardKey.setPressed(true);ownsForward=true;}}
   return Result.WALKING;
  }
  if(index+1<route.size()&&distance<.8&&next.y()==prev.y()){
   var following=route.get(index+1);
   if(following.y()==next.y()&&following.x()-next.x()==next.x()-prev.x()&&following.z()-next.z()==next.z()-prev.z()){
    dx+=.5*(following.x()-next.x());dz+=.5*(following.z()-next.z());
   }
  }
  float targetYaw=(float)Math.toDegrees(Math.atan2(-dx,dz));
  float delta=net.minecraft.util.math.MathHelper.wrapDegrees(targetYaw-c.player.getYaw());
  c.player.setYaw(MotionSteering.turn(c.player.getYaw(),targetYaw,farmSafe?22:16));
  if(Math.abs(delta)>(farmSafe?39:32)){release(c);return Result.WALKING;}
  boolean ascend=next.y()>prev.y();
  boolean gap=Math.abs(next.x()-prev.x())+Math.abs(next.z()-prev.z())==2&&(next.x()==prev.x()||next.z()==prev.z());
  boolean jump=(gap&&distance<1.9||next.y()-prev.y()>9&&c.player.getY()<height(next)-.2&&distance<1.55)&&c.player.isOnGround();
  jump=jump&&Math.abs(delta)<20&&!waterChannel(c,prev,next);
  c.options.jumpKey.setPressed(jump);ownsJump=jump;
  boolean sprint=false;
  if(farmSafe){
   sprint=!ascend&&!gap&&!pickupSearch&&!steppingAside&&!escapingPit&&next.y()==prev.y()
       &&!slippery(c,next)&&!slippery(c,prev)&&Math.abs(delta)<35
       &&c.player.getHungerManager().getFoodLevel()>6&&(index+1<route.size()||distance>.75);
  }else if(!ascend&&!slippery(c,next)&&!slippery(c,prev)&&next.y()==prev.y()&&index+2<route.size()&&distance>.45&&c.player.getHungerManager().getFoodLevel()>6){
   var a=route.get(index+1);var b=route.get(index+2);
   sprint=a.y()==next.y()&&b.y()==next.y()&&a.x()-next.x()==next.x()-prev.x()&&a.z()-next.z()==next.z()-prev.z()&&b.x()-a.x()==a.x()-next.x()&&b.z()-a.z()==a.z()-next.z();
  }
  if(sprint){c.options.sprintKey.setPressed(true);ownsSprint=true;}
  else if(ownsSprint){c.options.sprintKey.setPressed(false);ownsSprint=false;c.player.setSprinting(false);}
  c.options.forwardKey.setPressed(true);ownsForward=true;return Result.WALKING;
 }
 private void release(MinecraftClient c){if(ownsForward)c.options.forwardKey.setPressed(false);if(ownsJump)c.options.jumpKey.setPressed(false);if(ownsSprint){c.options.sprintKey.setPressed(false);if(c.player!=null)c.player.setSprinting(false);}ownsForward=ownsJump=ownsSprint=false;}
 public void stop(MinecraftClient c){buildPoint=null;release(c);placement=null;crouchEye=false;exactStand=lowerLanding=false;lowerWork=List.of();steppingAside=escapingPit=false;route=List.of();search=null;awaitingGround=false;}
}