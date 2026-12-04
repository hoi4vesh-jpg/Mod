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
 private int index,budget,stalled;
 private double lastDistance=Double.MAX_VALUE;
 private boolean ownsForward,ownsJump,ownsSprint;
    public static BlockHitResult visible(MinecraftClient c,Vec3d eye,BlockPos target){
        if(!c.world.isChunkLoaded(target))return null;
        Vec3d center=Vec3d.ofCenter(target);
        if(eye.squaredDistanceTo(center)>25)return null;
        Vec3d[] offsets={Vec3d.ZERO,new Vec3d(.45,0,0),new Vec3d(-.45,0,0),new Vec3d(0,.45,0),new Vec3d(0,-.45,0),new Vec3d(0,0,.45),new Vec3d(0,0,-.45)};
        for(var offset:offsets){
            Vec3d aim=center.add(offset);
            if(eye.squaredDistanceTo(aim)>20.25)continue;
            BlockHitResult hit=c.world.raycast(new RaycastContext(eye,aim,RaycastContext.ShapeType.OUTLINE,RaycastContext.FluidHandling.NONE,c.player));
            if(hit.getType()==HitResult.Type.BLOCK&&hit.getBlockPos().equals(target))return hit;
        }
        return null;
    }

 // Route3D y is now expressed in half blocks (actual height = y / 2).
 private double height(Route3D.Point p){return p.y()*.5;}
 private BlockPos pos(Route3D.Point p){return BlockPos.ofFloored(p.x()+.5,height(p),p.z()+.5);}
 private boolean hazardous(MinecraftClient c,BlockPos p){
  if(!c.world.isChunkLoaded(p))return true;
  var s=c.world.getBlockState(p);var b=s.getBlock();
  return !s.getFluidState().isEmpty()||b==Blocks.FIRE||b==Blocks.SOUL_FIRE||b==Blocks.SWEET_BERRY_BUSH||b==Blocks.POWDER_SNOW
    ||b==Blocks.MAGMA_BLOCK||b==Blocks.CACTUS||b==Blocks.CAMPFIRE||b==Blocks.SOUL_CAMPFIRE||b==Blocks.ICE||b==Blocks.PACKED_ICE||b==Blocks.BLUE_ICE||b==Blocks.FROSTED_ICE||b==Blocks.SLIME_BLOCK;
 }
 private net.minecraft.util.math.Box body(double x,double y,double z){
  return new net.minecraft.util.math.Box(x-.299,y+.002,z-.299,x+.299,y+1.79,z+.299);
 }
 private boolean clear(MinecraftClient c,double x,double y,double z){
  return !hazardous(c,BlockPos.ofFloored(x,y,z))&&!hazardous(c,BlockPos.ofFloored(x,y+1,z))
    &&c.world.isSpaceEmpty(c.player,body(x,y,z));
 }
 private boolean safe(MinecraftClient c,Route3D.Point p){
  double x=p.x()+.5,y=height(p),z=p.z()+.5;
  if(!clear(c,x,y,z)||hazardous(c,BlockPos.ofFloored(x,y-.05,z)))return false;
  // A thin support probe under the actual footprint detects slab/stair surfaces.
  return !c.world.isSpaceEmpty(c.player,new net.minecraft.util.math.Box(x-.20,y-.06,z-.20,x+.20,y-.001,z+.20));
 }
 private boolean transition(MinecraftClient c,Route3D.Point from,Route3D.Point to){
  double y=Math.max(height(from),height(to));
  if(to.y()-from.y()>1)y+=.25;
  for(double f:new double[]{0,.25,.5,.75,1}){
   double x=from.x()+.5+(to.x()-from.x())*f,z=from.z()+.5+(to.z()-from.z())*f;
   if(!clear(c,x,y,z))return false;
  }
  return true;
 }
 private Map<Route3D.Point,Boolean> safeCache=new HashMap<>();
 private List<Route3D.Edge> edges(MinecraftClient c,Route3D.Point p){
  var out=new ArrayList<Route3D.Edge>();int[][] dirs={{1,0},{-1,0},{0,1},{0,-1},{1,1},{1,-1},{-1,1},{-1,-1}};
  for(var d:dirs)for(int dy:new int[]{0,1,-1,2,-2}){
   boolean diagonal=d[0]!=0&&d[1]!=0;if(diagonal&&dy!=0)continue;
   var next=new Route3D.Point(p.x()+d[0],p.y()+dy,p.z()+d[1]);
   if(safeCache.computeIfAbsent(next,k->safe(c,k))&&transition(c,p,next))
    out.add(new Route3D.Edge(next,(diagonal?1.42:1)+Math.abs(dy)*.45+(dy==2?.6:0)));
  }
  return out;
 }
 private Route3D.Point origin(MinecraftClient c){return new Route3D.Point(c.player.getBlockX(),(int)Math.round(c.player.getY()*2),c.player.getBlockZ());}
 private double dist(Route3D.Point p,BlockPos target){return Math.sqrt(Math.pow(p.x()-target.getX(),2)+Math.pow(height(p)-target.getY(),2)+Math.pow(p.z()-target.getZ(),2));}
 private boolean ready(MinecraftClient c){return c.currentScreen==null&&c.player.isOnGround()&&!c.player.isSneaking()&&!c.options.forwardKey.isPressed()&&!manualInput(c);}
 public boolean begin(MinecraftClient c,List<BlockPos> targets){
  stop(c);if(targets.isEmpty()||!ready(c))return false;
  var start=origin(c);safeCache.clear();
  route=Route3D.find(start,p->edges(c,p),p->{var eye=new Vec3d(p.x()+.5,height(p)+1.62,p.z()+.5);return targets.stream().anyMatch(t->visible(c,eye,t)!=null);},
    p->Math.max(0,targets.stream().mapToDouble(t->dist(p,t)).min().orElse(0)-3),6000);
  return prepare();
 }
 public boolean beginToward(MinecraftClient c,BlockPos target){
  stop(c);if(!ready(c))return false;
  safeCache.clear();route=Route3D.find(origin(c),p->edges(c,p),p->dist(p,target)<2,p->dist(p,target),6000);return prepare();
 }
 private boolean prepare(){if(route.size()<2){route=List.of();return false;}index=1;budget=route.size()*40+40;stalled=0;lastDistance=Double.MAX_VALUE;return true;}
 private boolean manualInput(MinecraftClient c){return c.options.backKey.isPressed()||c.options.leftKey.isPressed()||c.options.rightKey.isPressed()||(!ownsJump&&c.options.jumpKey.isPressed())||c.options.sneakKey.isPressed()||(!ownsSprint&&c.options.sprintKey.isPressed());}
 public Result tick(MinecraftClient c){
  if(route.isEmpty()||c.player==null||c.world==null||c.currentScreen!=null||manualInput(c)||--budget<0){stop(c);return Result.BLOCKED;}
  var next=route.get(index);var prev=route.get(index-1);
  if(!safe(c,next)||!transition(c,prev,next)){stop(c);return Result.BLOCKED;}
  double dx=next.x()+.5-c.player.getX(),dz=next.z()+.5-c.player.getZ(),distance=Math.hypot(dx,dz);
  if(distance<.32&&Math.abs(c.player.getY()-height(next))<.22&&c.player.isOnGround()){
   index++;stalled=0;lastDistance=Double.MAX_VALUE;
   if(index>=route.size()){stop(c);return Result.ARRIVED;}
   var following=route.get(index);
   boolean straight=next.y()==prev.y()&&following.y()==next.y()&&following.x()-next.x()==next.x()-prev.x()&&following.z()-next.z()==next.z()-prev.z();
   if(!straight)release(c);return Result.WALKING;
  }
  double progress=distance+Math.abs(height(next)-c.player.getY())*.35;
  if(progress+.012<lastDistance){lastDistance=progress;stalled=0;}else if(++stalled>35){stop(c);return Result.BLOCKED;}
  c.player.setYaw((float)Math.toDegrees(Math.atan2(-dx,dz)));
  boolean ascend=next.y()>prev.y();
  boolean jump=next.y()-prev.y()>1&&c.player.isOnGround()&&c.player.getY()<height(next)-.2&&distance<1.3;
  c.options.jumpKey.setPressed(jump);ownsJump=jump;
  boolean sprint=false;
  if(!ascend&&next.y()==prev.y()&&index+2<route.size()&&distance>.45&&c.player.getHungerManager().getFoodLevel()>6){
   var a=route.get(index+1);var b=route.get(index+2);
   sprint=a.y()==next.y()&&b.y()==next.y()&&a.x()-next.x()==next.x()-prev.x()&&a.z()-next.z()==next.z()-prev.z()&&b.x()-a.x()==a.x()-next.x()&&b.z()-a.z()==a.z()-next.z();
  }
  c.options.sprintKey.setPressed(sprint);ownsSprint=sprint;
  if(!sprint)c.player.setSprinting(false);
  c.options.forwardKey.setPressed(true);ownsForward=true;return Result.WALKING;
 }
 private void release(MinecraftClient c){if(ownsForward)c.options.forwardKey.setPressed(false);if(ownsJump)c.options.jumpKey.setPressed(false);if(ownsSprint){c.options.sprintKey.setPressed(false);if(c.player!=null)c.player.setSprinting(false);}ownsForward=ownsJump=ownsSprint=false;}
 public void stop(MinecraftClient c){release(c);route=List.of();}
}