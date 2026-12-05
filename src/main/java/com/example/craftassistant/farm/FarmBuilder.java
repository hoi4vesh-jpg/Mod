package com.example.craftassistant.farm;

import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.storage.WarehouseWalk;
import net.minecraft.block.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.*;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.*;
import java.util.*;

/** One player interaction at a time; each planning pass reads the actual construction site. */
final class FarmBuilder {
    enum Work { CLEAR, DIRT, WATER, LIGHT, TILL }
    record Job(Work work, BlockPos pos) {}
    private record Approach(BlockPos support, Direction face) {}
    private final FarmAssistant farm;
    private final FarmConfig.Zone zone;
    private final WarehouseWalk walk;
    private record RouteAttempt(Job job,Approach approach) {}
    private RouteAttempt attempt;
    private final Set<RouteAttempt> unreachable = new HashSet<>();
    private boolean walking, checking, aimed;
    private Job job;
    private BlockState before;
    private int deadline, stable;

    FarmBuilder(FarmAssistant farm,FarmConfig.Zone zone,WarehouseWalk walk) {
        this.farm=farm;this.zone=zone;this.walk=walk;
    }

    static String checkSite(MinecraftClient c,FarmConfig.Zone z,FarmConfig config) {
        if (!FarmLayout.fits(z)) return "Нужны два угла 9×9 на одной высоте и полевая культура";
        if (z.minY()-1<c.world.getBottomY() || z.minY()+2>=c.world.getTopY()) return "За пределами высоты мира";
        if (c.world.getDimension().ultrawarm()) return "В этом измерении вода испаряется";
        var area=new FarmConfig.Zone(z.scope(),z.minX(),z.minY(),z.minZ(),z.maxX(),z.maxY()+2,z.maxZ(),z.crop());
        var plug=new BlockPos(z.minX()+4,z.minY()-1,z.minZ()+4);
        for (var other:config.zones(z.scope()))
            if (!other.equals(z) && (other.overlaps(area)||other.contains(plug))) return "Стройплощадка пересекает другую ферму";
        return "";
    }

    void interrupt(MinecraftClient c) {
        walk.stop(c);
        if (c.interactionManager!=null && job!=null && job.work()==Work.CLEAR) c.interactionManager.cancelBlockBreaking();
        walking=checking=aimed=false;job=null;unreachable.clear();
    }

    private FarmLayout.Cell role(BlockPos p) {return FarmLayout.cell(p.getX()-zone.minX(),p.getZ()-zone.minZ());}
    private static boolean waterSource(BlockState s) {return s.isOf(Blocks.WATER) && s.getFluidState().isStill();}
    private static boolean baseSoil(BlockState s) {return s.isOf(Blocks.DIRT) || s.isOf(Blocks.GRASS_BLOCK);}
    private static boolean replaceableFluid(BlockState s) {return s.isAir() || s.isOf(Blocks.WATER);}

    static Job nextFor(FarmConfig.Zone zone,BlockPos ground,java.util.function.Function<BlockPos,BlockState> block) {
        var cell=FarmLayout.cell(ground.getX()-zone.minX(),ground.getZ()-zone.minZ());
        var soil=block.apply(ground);
        for (int h=2;h>=1;h--) {
            var p=ground.up(h);var s=block.apply(p);
            if (s.isAir()) continue;
            if (h==1 && cell==FarmLayout.Cell.LIGHT && s.isOf(Blocks.TORCH) && baseSoil(soil)) continue;
            if (h==1 && cell==FarmLayout.Cell.BED && soil.isOf(Blocks.FARMLAND) && FarmPlanner.id(s).equals(zone.crop().plant)) continue;
            return new Job(Work.CLEAR,p);
        }
        if (cell==FarmLayout.Cell.WATER) {
            var under=ground.down();var bottom=block.apply(under);
            if (!replaceableFluid(soil)) return new Job(Work.CLEAR,ground);
            if (replaceableFluid(bottom)) return new Job(Work.DIRT,under);
            if (waterSource(soil)) return null;
            return new Job(Work.WATER,ground);
        }
        if (cell==FarmLayout.Cell.BED && soil.isOf(Blocks.FARMLAND)) return null;
        if (!baseSoil(soil)) return new Job(replaceableFluid(soil)?Work.DIRT:Work.CLEAR,ground);
        if (cell==FarmLayout.Cell.LIGHT) return block.apply(ground.up()).isOf(Blocks.TORCH)?null:new Job(Work.LIGHT,ground.up());
        return new Job(Work.TILL,ground);
    }

    private String siteError(MinecraftClient c,BlockPos p) {
        if (!c.world.isChunkLoaded(p)) return "Подойди ближе: участок не загружен";
        if (!c.world.getWorldBorder().contains(p)) return "Участок выходит за границу мира";
        var s=c.world.getBlockState(p);
        if (s.hasBlockEntity() || farm.config().reserved(zone.scope(),p)
                || CraftAssistantClient.SORTER.config().excluded(zone.scope(),p)) return "Защищённый блок: "+p.toShortString();
        if (!s.getFluidState().isEmpty() && !s.getFluidState().isIn(FluidTags.WATER)) return "Опасная жидкость: "+p.toShortString();
        return "";
    }

    private List<Approach> approaches(MinecraftClient c,Job j) {
        if (j.work()==Work.CLEAR) return List.of(new Approach(j.pos(),null));
        if (j.work()==Work.TILL) return List.of(new Approach(j.pos(),Direction.UP));
        if (j.work()==Work.LIGHT) return List.of(new Approach(j.pos().down(),Direction.UP));
        var result=new ArrayList<Approach>();
        for (var side:List.of(Direction.DOWN,Direction.NORTH,Direction.SOUTH,Direction.WEST,Direction.EAST,Direction.UP)) {
            var anchor=j.pos().offset(side);
            var s=c.world.getBlockState(anchor);
            if (s.isReplaceable() || s.hasBlockEntity() || s.getCollisionShape(c.world,anchor).isEmpty()) continue;
            if (j.work()==Work.WATER && s.getBlock() instanceof FluidFillable) continue;
            result.add(new Approach(anchor,side.getOpposite()));
        }
        return result;
    }

    private boolean done(MinecraftClient c,Job j) {
        var s=c.world.getBlockState(j.pos());
        return switch(j.work()) {
            case CLEAR -> s.isAir() || (j.pos().getY()<=zone.minY() && s.isOf(Blocks.WATER));
            case DIRT -> s.isOf(Blocks.DIRT);
            case TILL -> s.isOf(Blocks.FARMLAND);
            case WATER -> waterSource(s);
            case LIGHT -> s.isOf(Blocks.TORCH);
        };
    }

    private static boolean ordinary(ItemStack s) {
        return !s.hasNbt() || s.isDamageable() && s.getNbt().getKeys().stream()
                .allMatch(k->Set.of("Damage","Enchantments","RepairCost").contains(k));
    }

    private int slot(MinecraftClient c,Job j) {
        var inv=c.player.getInventory();var state=c.world.getBlockState(j.pos());
        int best=-1;float speed=-1;
        for (int n=0;n<36;n++) {
            int i=(inv.selectedSlot+n)%36;var s=inv.getStack(i);
            if (!ordinary(s) || s.isDamageable() && s.getMaxDamage()-s.getDamage()<2) continue;
            boolean usable=switch(j.work()) {
                case CLEAR -> !state.isToolRequired() || s.isSuitableFor(state);
                case TILL -> s.getItem() instanceof HoeItem;
                case WATER -> s.isOf(Items.WATER_BUCKET);
                case DIRT -> s.isOf(Items.DIRT);
                case LIGHT -> s.isOf(Items.TORCH);
            };
            if (!usable) continue;
            float score=j.work()==Work.CLEAR?s.getMiningSpeedMultiplier(state):1;
            if (score>speed) {speed=score;best=i;}
        }
        return best;
    }

    private int count(MinecraftClient c,Item item) {
        int count=0;
        for (int i=0;i<36;i++) {
            var s=c.player.getInventory().getStack(i);
            if (s.isOf(item) && !s.hasNbt()) count+=s.getCount();
        }
        return count;
    }

    private void plan(MinecraftClient c) {
        var jobs=new ArrayList<Job>();int dirt=0,lights=0,water=0,completed=0;
        for (int i=0;i<81;i++) {
            var p=zone.cell(i);var role=role(p);
            for (int h=role==FarmLayout.Cell.WATER?-1:0;h<=2;h++) {
                String err=siteError(c,p.up(h));
                if (!err.isEmpty()) {farm.buildPause(c,err);return;}
            }
            var soil=c.world.getBlockState(p);
            if (role==FarmLayout.Cell.WATER) {
                if (!waterSource(soil)) water++;
                var bottom=c.world.getBlockState(p.down());
                if (replaceableFluid(bottom)) dirt++;
                else if (!bottom.isSideSolidFullSquare(c.world,p.down(),Direction.UP)) {
                    farm.buildPause(c,"Нужна сплошная опора под центром: "+p.down().toShortString());return;
                }
            } else {
                if (!baseSoil(soil) && !(role==FarmLayout.Cell.BED && soil.isOf(Blocks.FARMLAND))) dirt++;
                if (role==FarmLayout.Cell.LIGHT && !(baseSoil(soil) && c.world.getBlockState(p.up()).isOf(Blocks.TORCH))) lights++;
            }
            var j=nextFor(zone,p,c.world::getBlockState);
            if (j==null) {completed++;continue;}
            if (j.work()==Work.CLEAR) {
                var s=c.world.getBlockState(j.pos());
                if (s.getHardness(c.world,j.pos())<0 || s.isOf(Blocks.WATER)) {
                    farm.buildPause(c,"Нельзя расчистить "+j.pos().toShortString());return;
                }
            }
            jobs.add(j);
        }
        if (jobs.isEmpty()) {farm.buildDone(c,zone);return;}
        if (dirt>count(c,Items.DIRT) || lights>count(c,Items.TORCH) || water>count(c,Items.WATER_BUCKET)) {
            farm.buildPause(c,"Нужно в инвентаре: земля ×"+dirt+", факелы ×"+lights+", вёдра воды ×"+water);return;
        }
        // Finish the supporting surface before pouring water or tilling the field.
        int phase=jobs.stream().mapToInt(j->phase(j.work())).min().orElseThrow();
        jobs.removeIf(j->phase(j.work())!=phase);
        jobs.sort(Comparator.comparingDouble(j->c.player.squaredDistanceTo(Vec3d.ofCenter(j.pos()))));
        Job routeJob=null,occupied=null;Approach routeApproach=null;
        for (var candidate:jobs) {
            var options=approaches(c,candidate);
            if (options.isEmpty()) continue;
            if ((candidate.work()==Work.CLEAR || candidate.work()==Work.DIRT) &&
                    new Box(candidate.pos()).expand(0,.08,0).intersects(c.player.getBoundingBox())) {occupied=candidate;continue;}
            for (var a:options) {
                var hit=WarehouseWalk.visible(c,c.player.getEyePos(),a.support(),a.face());
                if (hit!=null) {
                    job=candidate;farm.buildStatus(describe(job.work()),completed);perform(c,hit);return;
                }
                if (routeJob==null && !unreachable.contains(new RouteAttempt(candidate,a))) {routeJob=candidate;routeApproach=a;}
            }
        }
        if (routeJob!=null) {
            job=routeJob;attempt=new RouteAttempt(job,routeApproach);
            if (walk.begin(c,List.of(routeApproach.support()),routeApproach.face())) {
                walking=true;farm.buildStatus("Иду к "+job.pos().toShortString(),completed);return;
            }
        } else if (occupied!=null && !unreachable.contains(new RouteAttempt(occupied,null)) && walk.beginStepAside(c,occupied.pos())) {
            job=occupied;attempt=new RouteAttempt(job,null);walking=true;farm.buildStatus("Освобождаю место для работы",completed);return;
        }
        farm.buildPause(c,"Нет доступного подхода или опоры. Освободи проход и нажми «Продолжить»");
    }

    private static int phase(Work w) {
        return switch(w) {case CLEAR,DIRT->0;case WATER->1;case LIGHT->2;case TILL->3;};
    }

    private static String describe(Work w) {
        return switch(w) {case CLEAR->"Расчищаю участок";case DIRT->"Укладываю землю";case WATER->"Ставлю источник воды";
            case LIGHT->"Устанавливаю факел";case TILL->"Вспахиваю грядку";};
    }

    private void perform(MinecraftClient c,BlockHitResult hit) {
        int index=slot(c,job);
        if (index<0) {farm.buildPause(c,"Нужен инструмент: "+(job.work()==Work.TILL?"мотыга":c.world.getBlockState(job.pos()).getBlock().getName().getString()));return;}
        if (!farm.select(c,index)) {job=null;return;}
        before=c.world.getBlockState(job.pos());stable=0;
        if (job.work()==Work.WATER) {
            var d=hit.getPos().subtract(c.player.getEyePos());
            c.player.setYaw((float)Math.toDegrees(Math.atan2(-d.x,d.z)));
            c.player.setPitch((float)-Math.toDegrees(Math.atan2(d.y,Math.hypot(d.x,d.z))));
            aimed=true;return;
        }
        if (job.work()==Work.CLEAR) {
            c.interactionManager.attackBlock(job.pos(),hit.getSide());deadline=400;
        } else {
            c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,hit);deadline=50;
        }
        c.player.swingHand(Hand.MAIN_HAND);checking=true;
    }

    void tick(MinecraftClient c) {
        if (walking) {
            var result=walk.tick(c);
            if (result==WarehouseWalk.Result.WALKING) return;
            if (result==WarehouseWalk.Result.BLOCKED) {
                if (walk.failure().contains("вмешательство")) {farm.buildPause(c,"Ручное управление");return;}
                unreachable.add(attempt);
            }
            walking=false;job=null;return;
        }
        if (walk.manualInput(c) || c.options.forwardKey.isPressed()) {farm.buildPause(c,"Ручное управление");return;}
        if (aimed) {
            aimed=false;
            var ray=c.player.raycast(4.5,1,false);
            if (!(ray instanceof BlockHitResult hit) || ray.getType()!=net.minecraft.util.hit.HitResult.Type.BLOCK
                    || !hit.getBlockPos().offset(hit.getSide()).equals(job.pos()) || !c.player.getMainHandStack().isOf(Items.WATER_BUCKET)
                    || !c.world.getBlockState(job.pos()).equals(before)) {
                farm.buildPause(c,"Не видно места для источника воды");return;
            }
            c.interactionManager.interactItem(c.player,Hand.MAIN_HAND);
            c.player.swingHand(Hand.MAIN_HAND);deadline=50;checking=true;return;
        }
        if (!checking) {plan(c);return;}
        if (done(c,job)) {
            if (++stable>=4) {
                if (job.work()==Work.CLEAR) c.interactionManager.cancelBlockBreaking();
                checking=false;job=null;unreachable.clear();
            }
            return;
        }
        stable=0;
        if (--deadline<=0) {farm.buildPause(c,"Сервер не подтвердил действие: "+job.pos().toShortString());return;}
        if (job.work()!=Work.CLEAR) return;
        var state=c.world.getBlockState(job.pos());
        var hit=WarehouseWalk.visible(c,c.player.getEyePos(),job.pos());
        if (!state.equals(before) || hit==null || !siteError(c,job.pos()).isEmpty()) {interrupt(c);return;}
        c.interactionManager.updateBlockBreakingProgress(job.pos(),hit.getSide());
    }
}
