package com.example.craftassistant.storage;

import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import java.util.List;

/** Optional flat-floor navigation. Does not interact with unverified containers or alter blocks. */
public final class WarehouseWalk {
    public enum Result { WALKING, ARRIVED, BLOCKED }
    private List<FlatRoute.Point> route=List.of();
    private int index,y,budget,stalled;
    private double lastDistance=Double.MAX_VALUE;
    private boolean ownsForward;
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
    private boolean safe(MinecraftClient c,FlatRoute.Point point){
        BlockPos feet=new BlockPos(point.x(),y,point.z()),floor=feet.down();
        if(!c.world.isChunkLoaded(feet))return false;
        for(BlockPos p:List.of(feet,feet.up())){
            var s=c.world.getBlockState(p);
            if(!s.getCollisionShape(c.world,p).isEmpty()||!s.getFluidState().isEmpty()||s.isOf(Blocks.FIRE)||s.isOf(Blocks.SOUL_FIRE)||s.isOf(Blocks.SWEET_BERRY_BUSH)||s.isOf(Blocks.POWDER_SNOW))return false;
        }
        var state=c.world.getBlockState(floor);
        var block=state.getBlock();
        return state.getFluidState().isEmpty() && state.isSideSolidFullSquare(c.world,floor,Direction.UP)
            && block!=Blocks.MAGMA_BLOCK && block!=Blocks.CACTUS && block!=Blocks.CAMPFIRE
            && block!=Blocks.SOUL_CAMPFIRE && block!=Blocks.ICE && block!=Blocks.PACKED_ICE
            && block!=Blocks.BLUE_ICE && block!=Blocks.FROSTED_ICE && block!=Blocks.SLIME_BLOCK;
    }
    public boolean begin(MinecraftClient c,List<BlockPos> targets){
        stop(c);
        if(targets.isEmpty()||c.currentScreen!=null||!c.player.isOnGround()||c.player.isSneaking()
            ||c.player.isSprinting()||c.options.forwardKey.isPressed()||manualInput(c))return false;
        BlockPos origin=c.player.getBlockPos();y=origin.getY();
        route=FlatRoute.find(new FlatRoute.Point(origin.getX(),origin.getZ()),p->safe(c,p),p->{
            Vec3d eye=new Vec3d(p.x()+0.5,y+1.62,p.z()+0.5);
            return targets.stream().anyMatch(target->visible(c,eye,target)!=null);
        },64,p->targets.stream().mapToDouble(target->Math.hypot(p.x()-target.getX(),p.z()-target.getZ())).min().orElse(0));
        if(route.isEmpty()){route=List.of();return false;}
        index=0;budget=route.size()*25+40;stalled=0;lastDistance=Double.MAX_VALUE;return true;
    }
    public boolean beginToward(MinecraftClient c,BlockPos target){
        stop(c);
        if(c.currentScreen!=null||!c.player.isOnGround()||c.player.isSneaking()||c.options.forwardKey.isPressed()||manualInput(c))return false;
        BlockPos origin=c.player.getBlockPos();y=origin.getY();
        java.util.function.ToDoubleFunction<FlatRoute.Point> distance=p->Math.hypot(p.x()-target.getX(),p.z()-target.getZ());
        route=FlatRoute.find(new FlatRoute.Point(origin.getX(),origin.getZ()),p->safe(c,p),p->distance.applyAsDouble(p)<2,64,distance);
        if(route.size()<2){route=List.of();return false;}
        index=0;budget=route.size()*25+40;stalled=0;lastDistance=Double.MAX_VALUE;return true;
    }
    private boolean manualInput(MinecraftClient c){
        return c.options.backKey.isPressed()||c.options.leftKey.isPressed()||c.options.rightKey.isPressed()
            ||c.options.jumpKey.isPressed()||c.options.sneakKey.isPressed()||c.options.sprintKey.isPressed();
    }
    public Result tick(MinecraftClient c){
        if(route.isEmpty()||c.player==null||c.world==null||c.currentScreen!=null||manualInput(c)
            ||!c.player.isOnGround()||c.player.getBlockPos().getY()!=y||--budget<0){stop(c);return Result.BLOCKED;}
        FlatRoute.Point next=route.get(index);
        if(!safe(c,next)){stop(c);return Result.BLOCKED;}
        double dx=next.x()+0.5-c.player.getX(),dz=next.z()+0.5-c.player.getZ(),distance=Math.hypot(dx,dz);
        if(distance<0.28){
            release(c);index++;stalled=0;lastDistance=Double.MAX_VALUE;
            if(index>=route.size()){stop(c);return Result.ARRIVED;}
            return Result.WALKING;
        }
        if(distance+0.015<lastDistance){lastDistance=distance;stalled=0;}
        else if(++stalled>20){stop(c);return Result.BLOCKED;}
        c.player.setYaw((float)Math.toDegrees(Math.atan2(-dx,dz)));
        c.player.setSprinting(false);
        c.options.forwardKey.setPressed(true);ownsForward=true;
        return Result.WALKING;
    }
    private void release(MinecraftClient c){if(ownsForward)c.options.forwardKey.setPressed(false);ownsForward=false;}
    public void stop(MinecraftClient c){release(c);route=List.of();}
}
