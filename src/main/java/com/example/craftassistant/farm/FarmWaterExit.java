package com.example.craftassistant.farm;

import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.*;
import java.util.*;

/** Surface first, then swim through connected open water to a bank with standing room. */
final class FarmWaterExit {
    enum Result { SWIMMING, DRY, BLOCKED, MANUAL }
    private final ArrayDeque<BlockPos> path = new ArrayDeque<>();
    private boolean forward, jump;
    private int ticks, stagnant;
    private Vec3d last;
    private BlockPos bank, failedBank, preferred;
    void prefer(BlockPos target) {preferred=target;}

    boolean active() {return ticks>0;}
    void stop(MinecraftClient c) {
        if (forward) c.options.forwardKey.setPressed(false);
        if (jump) c.options.jumpKey.setPressed(false);
        forward=jump=false;
        ticks=stagnant=0;
        path.clear();bank=failedBank=preferred=null;last=null;
    }

    private static boolean water(MinecraftClient c,BlockPos p) {
        return c.world.isChunkLoaded(p) && c.world.getFluidState(p).isIn(FluidTags.WATER);
    }

    private static boolean swimCell(MinecraftClient c,BlockPos p) {
        return water(c,p) && c.world.getBlockState(p).getCollisionShape(c.world,p).isEmpty()
                && c.world.getBlockState(p.up()).isAir();
    }

    private static boolean bank(MinecraftClient c,BlockPos ground) {
        if (!c.world.isChunkLoaded(ground)) return false;
        var state=c.world.getBlockState(ground);
        if (!state.getFluidState().isEmpty() || state.isOf(Blocks.CACTUS) || state.isOf(Blocks.MAGMA_BLOCK)
                || state.isOf(Blocks.CAMPFIRE) || state.isOf(Blocks.SOUL_CAMPFIRE)) return false;
        var shape=state.getCollisionShape(c.world,ground);
        if (shape.isEmpty() || shape.getMax(Direction.Axis.Y)<.5 || shape.getMax(Direction.Axis.Y)>1) return false;
        for (var p:List.of(ground.up(),ground.up(2))) {
            var s=c.world.getBlockState(p);
            if (!s.getCollisionShape(c.world,p).isEmpty() || !s.getFluidState().isEmpty()
                    || s.isOf(Blocks.FIRE) || s.isOf(Blocks.SOUL_FIRE) || s.isOf(Blocks.SWEET_BERRY_BUSH)
                    || s.isOf(Blocks.POWDER_SNOW)) return false;
        }
        return true;
    }

    static List<BlockPos> findExit(BlockPos start,BlockPos preferred, java.util.function.Predicate<BlockPos> water,
                                   java.util.function.Predicate<BlockPos> dryBank) {
        var queue=new ArrayDeque<BlockPos>();
        var parent=new HashMap<BlockPos,BlockPos>();
        queue.add(start);parent.put(start,null);
        while (!queue.isEmpty() && parent.size()<=192) {
            var p=queue.remove();
            var sides=new ArrayList<Direction>();
            for (var side:Direction.Type.HORIZONTAL) sides.add(side);
            if (preferred!=null) sides.sort(Comparator.comparingDouble(side->p.offset(side).getSquaredDistance(preferred)));
            for (var side:sides) {
                var next=p.offset(side);
                if (dryBank.test(next)) {
                    var path=new ArrayDeque<BlockPos>();
                    path.addFirst(next);
                    for (var step=p;!step.equals(start);step=parent.get(step)) path.addFirst(step);
                    return List.copyOf(path);
                }
                if (!parent.containsKey(next) && water.test(next)) {parent.put(next,p);queue.add(next);}
            }
        }
        return List.of();
    }

    Result tick(MinecraftClient c) {
        var player=c.player;
        if (!player.isTouchingWater() && (!active() || player.isOnGround())) {stop(c);return Result.DRY;}
        if (c.options.leftKey.isPressed() || c.options.rightKey.isPressed() || c.options.backKey.isPressed()
                || c.options.sneakKey.isPressed() || c.options.sprintKey.isPressed()
                || (!forward && c.options.forwardKey.isPressed()) || (!jump && c.options.jumpKey.isPressed())) {
            stop(c);return Result.MANUAL;
        }
        if (++ticks>220) {stop(c);return Result.BLOCKED;}
        if (last==null || last.squaredDistanceTo(player.getPos())>.08) {last=player.getPos();stagnant=0;}
        else if (++stagnant>=30) {failedBank=bank;path.clear();bank=null;stagnant=0;}
        var p=player.getBlockPos();
        if (!water(c,p) && water(c,p.down())) p=p.down();
        if (path.isEmpty() && water(c,p) && !water(c,p.up())) {
            path.addAll(findExit(p,preferred,n->swimCell(c,n),n->!n.equals(failedBank)&&bank(c,n)));
            if (path.isEmpty()) {stop(c);return Result.BLOCKED;}
            bank=path.getLast();
        }
        jump=true;c.options.jumpKey.setPressed(true);
        var next=path.peekFirst();
        if (next!=null) {
            double dx=next.getX()+.5-player.getX(),dz=next.getZ()+.5-player.getZ();
            if (dx*dx+dz*dz<.12 && path.size()>1) {path.removeFirst();return Result.SWIMMING;}
            float yaw=(float)Math.toDegrees(Math.atan2(-dx,dz));
            float turn=MathHelper.wrapDegrees(yaw-player.getYaw());
            player.setYaw(player.getYaw()+MathHelper.clamp(turn,-24,24));forward=Math.abs(turn)<40;
        } else forward=false;
        c.options.forwardKey.setPressed(forward);
        return Result.SWIMMING;
    }
}
