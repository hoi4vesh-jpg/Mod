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
    enum Work { CLEAR, DIRT, SAND, SOUL_SAND, LOG, WATER, LIGHT, TILL }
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
    private long began;
    private int patch=-1;

    FarmBuilder(FarmAssistant farm,FarmConfig.Zone zone,WarehouseWalk walk) {
        this.farm=farm;this.zone=zone;this.walk=walk;
    }

    static String checkSite(MinecraftClient c,FarmConfig.Zone z,FarmConfig config) {
        if (!FarmLayout.fits(z)) return "Нужна площадка от 9×9 на одной высоте";
        if (z.minY()-1<c.world.getBottomY() || z.minY()+2>=c.world.getTopY()) return "За пределами высоты мира";
        if ((z.crop().hoe() || z.crop()==FarmRules.Crop.CANE) && c.world.getDimension().ultrawarm())
            return "В этом измерении вода испаряется";
        var area=new FarmConfig.Zone(z.scope(),z.minX()-1,z.minY()-1,z.minZ()-1,z.maxX()+1,z.minY()+2,z.maxZ()+1,z.crop());
        for (var other:config.zones(z.scope()))
            if (!other.equals(z) && other.overlaps(area)) return "Нужен проход в один блок до другой фермы";
        for(int i=0;i<81;i++) {
            var p=z.cell(i);
            boolean supported=FarmLayout.cell(z,p)==FarmLayout.Cell.WATER||groundWork(z,FarmLayout.cell(z,p))==Work.SAND;
            for(int h=supported?-1:0;h<=2;h++){
                String error=siteError(c,config,z,p.up(h));
                if(!error.isEmpty())return error;
            }
            var pending=nextFor(z,p,c.world::getBlockState);
            if(pending!=null&&pending.work()==Work.CLEAR&&c.world.getBlockState(pending.pos()).getHardness(c.world,pending.pos())<0)
                return "Неразрушаемый блок: "+pending.pos().toShortString();
        }
        return "";
    }

    void interrupt(MinecraftClient c) {
        walk.stop(c);
        if (c.interactionManager!=null && job!=null && job.work()==Work.CLEAR) c.interactionManager.cancelBlockBreaking();
        walking=checking=aimed=false;job=null;unreachable.clear();
    }

    private FarmLayout.Cell role(BlockPos p) {return FarmLayout.cell(zone,p);}
    private static boolean waterSource(BlockState s) {return s.isOf(Blocks.WATER) && s.getFluidState().isStill();}
    private static boolean baseSoil(BlockState s) {return s.isOf(Blocks.DIRT) || s.isOf(Blocks.GRASS_BLOCK);}
    private static boolean replaceableFluid(BlockState s) {return s.isAir() || s.isOf(Blocks.WATER);}

    private static Work groundWork(FarmConfig.Zone z,FarmLayout.Cell cell) {
        if(cell==FarmLayout.Cell.BED && z.crop()==FarmRules.Crop.CACTUS)return Work.SAND;
        if(cell==FarmLayout.Cell.BED && z.crop()==FarmRules.Crop.WART)return Work.SOUL_SAND;
        return Work.DIRT;
    }

    private static boolean groundReady(FarmConfig.Zone z,FarmLayout.Cell cell,BlockState s) {
        return switch(groundWork(z,cell)) {
            case SAND -> s.isOf(Blocks.SAND)||s.isOf(Blocks.RED_SAND);
            case SOUL_SAND -> s.isOf(Blocks.SOUL_SAND);
            default -> baseSoil(s)||cell==FarmLayout.Cell.BED&&z.crop().hoe()&&s.isOf(Blocks.FARMLAND);
        };
    }

    private static boolean existingCrop(FarmConfig.Zone z,BlockPos p,BlockState s,java.util.function.Function<BlockPos,BlockState> block) {
        if(z.crop()!=FarmRules.Crop.COCOA || !s.isOf(Blocks.COCOA) || p.getY()!=z.maxY())return false;
        var support=p.offset(s.get(CocoaBlock.FACING));
        return z.contains(support)&&FarmLayout.cell(z,support)==FarmLayout.Cell.BED
                && FarmRules.soil(z.crop(),FarmPlanner.id(block.apply(support)));
    }

    static Job nextFor(FarmConfig.Zone zone,BlockPos ground,java.util.function.Function<BlockPos,BlockState> block) {
        var crop=zone.crop();var cell=FarmLayout.cell(zone,ground);var soil=block.apply(ground);
        boolean ready=groundReady(zone,cell,soil);
        boolean column=cell==FarmLayout.Cell.BED&&crop.kind==FarmRules.Kind.COLUMN&&ready;
        for (int h=2;h>=1;h--) {
            var p=ground.up(h);var s=block.apply(p);var id=FarmPlanner.id(s);
            if (s.isAir() || existingCrop(zone,p,s,block)) continue;
            if (h==1 && cell==FarmLayout.Cell.LIGHT && s.isOf(Blocks.TORCH) && ready) continue;
            if (h==1 && cell==FarmLayout.Cell.BED && ready && (id.equals(crop.plant)
                    || id.equals("attached_"+crop.plant) || crop==FarmRules.Crop.BAMBOO&&s.isOf(Blocks.BAMBOO_SAPLING)
                    || crop==FarmRules.Crop.COCOA&&FarmRules.soil(crop,id))) continue;
            if (h==1 && crop.kind==FarmRules.Kind.FRUIT && cell==FarmLayout.Cell.AISLE && ready && id.equals(crop.fruit()))continue;
            if (h==2 && column && id.equals(crop.plant))continue;
            return new Job(Work.CLEAR,p);
        }
        if (cell==FarmLayout.Cell.WATER) {
            var under=ground.down();
            if (!replaceableFluid(soil)) return new Job(Work.CLEAR,ground);
            if (replaceableFluid(block.apply(under))) return new Job(Work.DIRT,under);
            return waterSource(soil)?null:new Job(Work.WATER,ground);
        }
        if (groundWork(zone,cell)==Work.SAND && replaceableFluid(block.apply(ground.down())))return new Job(Work.DIRT,ground.down());
        if (!ready) return new Job(replaceableFluid(soil)?groundWork(zone,cell):Work.CLEAR,ground);
        if (cell==FarmLayout.Cell.LIGHT) return block.apply(ground.up()).isOf(Blocks.TORCH)?null:new Job(Work.LIGHT,ground.up());
        if (cell!=FarmLayout.Cell.BED)return null;
        if(crop==FarmRules.Crop.COCOA && !FarmRules.soil(crop,FarmPlanner.id(block.apply(ground.up()))))
            return new Job(Work.LOG,ground.up());
        return crop.hoe()&&!soil.isOf(Blocks.FARMLAND)?new Job(Work.TILL,ground):null;
    }

    private static String siteError(MinecraftClient c,FarmConfig config,FarmConfig.Zone zone,BlockPos p) {
        if (!c.world.isChunkLoaded(p)) return "Подойди ближе: участок не загружен";
        if (!c.world.getWorldBorder().contains(p)) return "Участок выходит за границу мира";
        var s=c.world.getBlockState(p);
        if (s.hasBlockEntity() || config.reserved(zone.scope(),p)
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
            case SAND -> s.isOf(Blocks.SAND);
            case SOUL_SAND -> s.isOf(Blocks.SOUL_SAND);
            case LOG -> s.isOf(Blocks.JUNGLE_LOG);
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
                case SAND -> s.isOf(Items.SAND);
                case SOUL_SAND -> s.isOf(Items.SOUL_SAND);
                case LOG -> s.isOf(Items.JUNGLE_LOG);
                case LIGHT -> s.isOf(Items.TORCH);
            };
            if (!usable) continue;
            float score=j.work()==Work.CLEAR?s.getMiningSpeedMultiplier(state):1;
            if (score>speed) {speed=score;best=i;}
        }
        return best;
    }

    static final class Materials {
        private final Map<Item,Integer> counts=new LinkedHashMap<>();
        void add(Item item) {counts.merge(item,1,Integer::sum);}
        boolean reserve(Map<Item,Integer> stock) {
            if(counts.entrySet().stream().anyMatch(e->stock.getOrDefault(e.getKey(),0)<e.getValue()))return false;
            counts.forEach((item,n)->stock.merge(item,-n,Integer::sum));
            return true;
        }
        String describe() {
            return counts.entrySet().stream().map(e->e.getKey().getName().getString()+" ×"+e.getValue())
                    .collect(java.util.stream.Collectors.joining(", "));
        }
    }

    static Map<Item,Integer> stock(MinecraftClient c) {
        var goods=new HashMap<Item,Integer>();
        for (int i=0;i<36;i++) {
            var s=c.player.getInventory().getStack(i);
            if (!s.isEmpty()&&!s.hasNbt())goods.merge(s.getItem(),s.getCount(),Integer::sum);
        }
        return goods;
    }

    static Materials materials(MinecraftClient c,FarmConfig.Zone zone) {
        var needs=new Materials();
        for(int i=0;i<81;i++) {
            var p=zone.cell(i);var role=FarmLayout.cell(zone,p);var ground=c.world.getBlockState(p);
            if(role==FarmLayout.Cell.WATER) {
                if(!waterSource(ground))needs.add(Items.WATER_BUCKET);
                if(replaceableFluid(c.world.getBlockState(p.down())))needs.add(Items.DIRT);
                continue;
            }
            var foundation=groundWork(zone,role);
            if(!groundReady(zone,role,ground))needs.add(switch(foundation) {
                case SAND -> Items.SAND;case SOUL_SAND -> Items.SOUL_SAND;default -> Items.DIRT;
            });
            if(foundation==Work.SAND&&replaceableFluid(c.world.getBlockState(p.down())))needs.add(Items.DIRT);
            var above=c.world.getBlockState(p.up());
            if(role==FarmLayout.Cell.LIGHT&&(!groundReady(zone,role,ground)||!above.isOf(Blocks.TORCH)))needs.add(Items.TORCH);
            if(role==FarmLayout.Cell.BED&&zone.crop()==FarmRules.Crop.COCOA
                    &&(!groundReady(zone,role,ground)||!FarmRules.soil(zone.crop(),FarmPlanner.id(above))))needs.add(Items.JUNGLE_LOG);
        }
        return needs;
    }

    private int patch(BlockPos p) {
        return ((p.getX()-zone.minX())/3)*3+(p.getZ()-zone.minZ())/3;
    }

    private void plan(MinecraftClient c) {
        var jobs=new ArrayList<Job>();int completed=0;
        for (int i=0;i<81;i++) {
            var p=zone.cell(i);var role=role(p);
            boolean supported=role==FarmLayout.Cell.WATER||groundWork(zone,role)==Work.SAND;
            if(supported) {
                var bottom=c.world.getBlockState(p.down());
                if(!replaceableFluid(bottom)&&!bottom.isSideSolidFullSquare(c.world,p.down(),Direction.UP)) {
                    farm.buildPause(c,"Нужна сплошная опора под "+p.toShortString());return;
                }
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
        var needs=materials(c,zone);
        if (!needs.reserve(stock(c))) {farm.buildPause(c,"Нужно в инвентаре: "+needs.describe());return;}

        // Keep a small patch open, finish its floor, then move to the next patch.
        var earth=jobs.stream().filter(j->phase(j.work())<=1).toList();
        if(!earth.isEmpty()) {
            int current=patch;
            if(earth.stream().noneMatch(j->patch(j.pos())==current))
                patch=patch(earth.stream().min(Comparator.comparingDouble(j->c.player.squaredDistanceTo(Vec3d.ofCenter(j.pos())))).orElseThrow().pos());
            jobs.removeIf(j->phase(j.work())>1||patch(j.pos())!=patch);
        }
        int phase=jobs.stream().mapToInt(j->phase(j.work())).min().orElseThrow();
        jobs.removeIf(j->phase(j.work())!=phase);
        jobs.sort(Comparator.comparingDouble(j->c.player.squaredDistanceTo(Vec3d.ofCenter(j.pos()))));
        Job routeJob=null,occupied=null;Approach routeApproach=null;
        for (var candidate:jobs) {
            var options=approaches(c,candidate);
            if (options.isEmpty()) continue;
            if ((phase(candidate.work())<=1 || candidate.work()==Work.LOG) &&
                    new Box(candidate.pos()).expand(0,.08,0).intersects(c.player.getBoundingBox())) {occupied=candidate;continue;}
            for (var a:options) {
                var hit=WarehouseWalk.visible(c,c.player.getEyePos(),a.support(),a.face());
                if (hit!=null) {
                    job=candidate;farm.buildStatus(describe(job.work()),completed);perform(c,hit);return;
                }
                if (routeJob==null && !unreachable.contains(new RouteAttempt(candidate,a))) {routeJob=candidate;routeApproach=a;}
            }
        }
        if (occupied!=null && !unreachable.contains(new RouteAttempt(occupied,null)) && walk.beginStepAside(c,occupied.pos())) {
            job=occupied;attempt=new RouteAttempt(job,null);walking=true;farm.buildStatus("Освобождаю место для работы",completed);return;
        }
        if (routeJob!=null) {
            job=routeJob;attempt=new RouteAttempt(job,routeApproach);
            if (walk.begin(c,List.of(routeApproach.support()),routeApproach.face())) {
                walking=true;farm.buildStatus("Иду к "+job.pos().toShortString(),completed);return;
            }
        }
        farm.buildPause(c,"Нет доступного подхода или опоры. Освободи проход и нажми «Продолжить»");
    }

    private static int phase(Work w) {
        return switch(w) {case CLEAR->0;case DIRT,SAND,SOUL_SAND->1;case WATER->2;case LIGHT,LOG->3;case TILL->4;};
    }

    private static String describe(Work w) {
        return switch(w) {case CLEAR->"Расчищаю участок";case DIRT,SAND,SOUL_SAND->"Укладываю грунт";case LOG->"Ставлю опору для какао";case WATER->"Ставлю источник воды";
            case LIGHT->"Устанавливаю факел";case TILL->"Вспахиваю грядку";};
    }

    private void perform(MinecraftClient c,BlockHitResult hit) {
        String error=siteError(c,farm.config(),zone,job.pos());
        if(!error.isEmpty()){farm.buildPause(c,error);return;}
        int index=slot(c,job);
        if (index<0) {farm.buildPause(c,"Нужен инструмент: "+(job.work()==Work.TILL?"мотыга":c.world.getBlockState(job.pos()).getBlock().getName().getString()));return;}
        if (!farm.select(c,index)) {job=null;return;}
        before=c.world.getBlockState(job.pos());stable=0;began=c.world.getTime();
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
            if (++stable>=2) {
                farm.log("BUILD_ACTION "+job.work()+" "+job.pos().toShortString()+" ticks="+(c.world.getTime()-began));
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
        if (!state.equals(before) || hit==null || !siteError(c,farm.config(),zone,job.pos()).isEmpty()) {interrupt(c);return;}
        c.interactionManager.updateBlockBreakingProgress(job.pos(),hit.getSide());
    }
}
