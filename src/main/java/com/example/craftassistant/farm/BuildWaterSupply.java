package com.example.craftassistant.farm;
import com.example.craftassistant.storage.WarehouseWalk;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;
import net.minecraft.util.math.*;
import java.util.*;

final class BuildWaterSupply {
    private final FarmAssistant farm;
    private final WarehouseWalk walk;
    private final String scope;
    private BlockPos waterSource;
    private long waterDeadline,waterRetry,nextFill;
    private int beforeFill;
    private boolean walkingForWater,aimingForWater;
    BuildWaterSupply(FarmAssistant farm,WarehouseWalk walk,String scope){
        this.farm=farm;this.walk=walk;this.scope=scope;
    }
    boolean active(){return waterSource!=null;}
    void interrupt(){waterSource=null;walkingForWater=aimingForWater=false;}
    private static boolean renewable(MinecraftClient c,BlockPos p){
        if(!c.world.isChunkLoaded(p)||!FarmBuilder.waterSource(c.world.getBlockState(p)))return false;
        var below=p.down();
        if(!c.world.getBlockState(below).isSideSolidFullSquare(c.world,below,Direction.UP)
                &&!FarmBuilder.waterSource(c.world.getBlockState(below)))return false;
        int neighbors=0;
        for(var d:Direction.Type.HORIZONTAL)if(FarmBuilder.waterSource(c.world.getBlockState(p.offset(d))))neighbors++;
        return neighbors>=2;
    }

    private int bucketSlot(MinecraftClient c){
        var inv=c.player.getInventory();
        boolean space=false;
        for(int i=0;i<36;i++)if(inv.getStack(i).isEmpty())space=true;
        for(int i=0;i<36;i++)if(inv.getStack(i).isOf(Items.BUCKET)&&(space||inv.getStack(i).getCount()==1))return i;
        return -1;
    }

    boolean begin(MinecraftClient c){
        if(c.world.getTime()<waterRetry)return false;
        int index=bucketSlot(c);
        if(index<0)return false;
        var candidates=new ArrayList<BlockPos>();
        for(var area:farm.config().water(scope))for(int i=0;i<area.size();i++){
            var p=area.cell(i);if(renewable(c,p))candidates.add(p);
        }
        if(candidates.isEmpty())return false;
        candidates.sort(Comparator.comparingDouble(p->c.player.squaredDistanceTo(Vec3d.ofCenter(p))));
        waterSource=candidates.get(0);nextFill=0;
        if(!farm.select(c,index)){waterSource=null;return true;}
        if(c.player.squaredDistanceTo(Vec3d.ofCenter(waterSource))>16){
            if(!walk.beginToward(c,waterSource)){waterSource=null;return false;}
            walkingForWater=true;
        }else aimingForWater=true;
        farm.buildStatus("Набираю воду",0);
        return true;
    }

    void tick(MinecraftClient c){
        if(walkingForWater){
            var result=walk.tick(c);
            if(result==WarehouseWalk.Result.WALKING)return;
            walkingForWater=false;
            if(result==WarehouseWalk.Result.ARRIVED)aimingForWater=true;
            else{waterSource=null;waterRetry=c.world.getTime()+100;}
            return;
        }
        if(aimingForWater){
            if(c.world.getTime()<nextFill)return;
            int slot=bucketSlot(c);
            if(slot<0){interrupt();return;}
            if(!farm.select(c,slot))return;
            var eye=c.player.getEyePos();
            var point=Vec3d.ofCenter(waterSource).add(0,.35,0);
            var ray=c.world.raycast(new net.minecraft.world.RaycastContext(eye,point,net.minecraft.world.RaycastContext.ShapeType.OUTLINE,
                    net.minecraft.world.RaycastContext.FluidHandling.SOURCE_ONLY,c.player));
            if(ray.getBlockPos().equals(waterSource)&&renewable(c,waterSource)&&c.player.getMainHandStack().isOf(Items.BUCKET)){
                var d=point.subtract(eye);
                c.player.setYaw((float)Math.toDegrees(Math.atan2(-d.x,d.z)));
                c.player.setPitch((float)-Math.toDegrees(Math.atan2(d.y,Math.hypot(d.x,d.z))));
                waterDeadline=-1;
            }else{waterSource=null;waterRetry=c.world.getTime()+100;}
            aimingForWater=false;return;
        }
        if(waterDeadline==-1){
            var eye=c.player.getEyePos();
            var ray=c.world.raycast(new net.minecraft.world.RaycastContext(eye,eye.add(c.player.getRotationVec(1).multiply(4.5)),
                    net.minecraft.world.RaycastContext.ShapeType.OUTLINE,net.minecraft.world.RaycastContext.FluidHandling.SOURCE_ONLY,c.player));
            if(ray.getBlockPos().equals(waterSource)&&renewable(c,waterSource)&&c.player.getMainHandStack().isOf(Items.BUCKET)){
                beforeFill=c.player.getInventory().count(Items.WATER_BUCKET);
                c.interactionManager.interactItem(c.player,Hand.MAIN_HAND);
                waterDeadline=c.world.getTime()+45;
            }else{waterSource=null;waterRetry=c.world.getTime()+100;}
            return;
        }
        if(c.player.getInventory().count(Items.WATER_BUCKET)>beforeFill){
            farm.log("BUILD_WATER_FILL source="+waterSource+" full="+c.player.getInventory().count(Items.WATER_BUCKET));
            if(bucketSlot(c)<0){interrupt();return;}
            aimingForWater=true;nextFill=c.world.getTime()+8;return;
        }
        if(c.world.getTime()>=waterDeadline){farm.log("BUILD_WATER_RETRY "+waterSource);waterSource=null;waterRetry=c.world.getTime()+100;}
    }

}
