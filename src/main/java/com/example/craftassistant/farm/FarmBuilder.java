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
    enum Work { CLEAR, ACCESS_CLEAR, FRAME, SEAL, DIRT, SAND, SOUL_SAND, LOG, WATER, LIGHT, TILL, FENCE, ROOF }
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

    private boolean checkedMaterials, roofSneak;
    private int sneakWait;
    private final Map<BlockPos,Job> pending=new LinkedHashMap<>();
    private boolean scanned;
    private final Map<Job,Integer> retries=new HashMap<>();
    private final Map<Job,Long> cooldowns=new HashMap<>();
    private final Map<Work,Long> missingSupply=new EnumMap<>(Work.class);
    boolean canEat(){return !working()&&!roofSneak&&waterSource==null;}
    private boolean working(){return walking||checking||aimed||escapingPit;}
    private final Set<BlockPos> lavaCaps=new HashSet<>();
    private long supplyRetry;
    private BlockPos waterSource;
    private long waterDeadline,waterRetry,pitRetry;
    private boolean walkingForWater,aimingForWater,escapingPit;
    void deferSupplies(MinecraftClient c){supplyRetry=c.world.getTime()+200;}
    private final Set<BlockPos> steps;
    private final Block structuralBlock;

    FarmBuilder(FarmAssistant farm,FarmConfig.Zone zone,WarehouseWalk walk,List<BlockPos> steps) {
        this.farm=farm;this.zone=zone;this.walk=walk;this.steps=Set.copyOf(steps);this.structuralBlock=farm.config().structuralBlock();
    }

    static boolean canBuildWith(MinecraftClient c,Block block){
        var state=block.getDefaultState();
        return block.asItem() instanceof BlockItem && !state.hasBlockEntity() && !(block instanceof FallingBlock)
                && state.getFluidState().isEmpty() && state.isFullCube(c.world,c.player.getBlockPos());
    }

    static String checkSite(MinecraftClient c,FarmConfig.Zone z,FarmConfig config,FarmConfig.Zone replaced) {
        if (!FarmLayout.fits(z)) return "Нужна площадка на одной высоте в допустимых границах";
        if (z.minY()-1<c.world.getBottomY() || z.minY()+3>=c.world.getTopY()) return "За пределами высоты мира";
        if ((z.crop().hoe() || z.crop()==FarmRules.Crop.CANE) && c.world.getDimension().ultrawarm())
            return "В этом измерении вода испаряется";
        var area=new FarmConfig.Zone(z.scope(),z.minX()-1,z.minY()-1,z.minZ()-1,z.maxX()+1,z.minY()+3,z.maxZ()+1,z.crop());
        for (var other:config.zones(z.scope()))
            if (!other.equals(replaced) && other.overlaps(area)) return "Нужен проход в один блок до другой фермы";
        for(int i=0;i<z.floorSize();i++) {
            var p=z.cell(i);
            var cell=FarmLayout.cell(z,p);
            boolean supported=irrigation(cell)||groundWork(z,cell)==Work.SAND;
            for(int h=supported?-1:0;h<=headroom(z,p);h++){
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
        walk.stop(c);releaseSneak(c);
        if (c.interactionManager!=null && job!=null && job.work()==Work.CLEAR) c.interactionManager.cancelBlockBreaking();
        walking=checking=aimed=walkingForWater=aimingForWater=escapingPit=false;waterSource=null;job=null;unreachable.clear();checkedMaterials=false;pending.clear();missingSupply.clear();scanned=false;
    }

    private FarmLayout.Cell role(BlockPos p) {return FarmLayout.cell(zone,p);}
    private static boolean waterSource(BlockState s) {return s.isOf(Blocks.WATER) && s.getFluidState().isStill();}
    private static boolean baseSoil(BlockState s) {return s.isOf(Blocks.DIRT) || s.isOf(Blocks.GRASS_BLOCK);}
    private static boolean replaceableFluid(BlockState s) {return s.isAir() || s.isOf(Blocks.WATER)||s.isOf(Blocks.LAVA);}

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

    private static boolean roof(FarmConfig.Zone z,FarmLayout.Cell cell) {
        return z.adaptive()&&z.crop()==FarmRules.Crop.BERRY&&cell==FarmLayout.Cell.BED;
    }

    private static boolean fence(BlockState s){return s.getBlock() instanceof FenceBlock && !s.isOf(Blocks.NETHER_BRICK_FENCE);}
    private static boolean woodenRoof(BlockState s){return s.getBlock() instanceof TrapdoorBlock && !s.isOf(Blocks.IRON_TRAPDOOR);}
    private static Item family(ItemStack s){
        if(s.getItem() instanceof BlockItem item){
            var state=item.getBlock().getDefaultState();
            if(fence(state))return Items.OAK_FENCE;
            if(woodenRoof(state))return Items.OAK_TRAPDOOR;
        }
        return s.getItem();
    }
    private static boolean closedRoof(BlockState state) {
        return woodenRoof(state)&&!state.get(TrapdoorBlock.OPEN)
                &&state.get(TrapdoorBlock.HALF)==net.minecraft.block.enums.BlockHalf.BOTTOM;
    }

    private static boolean irrigation(FarmLayout.Cell cell) {
        return cell==FarmLayout.Cell.WATER||cell==FarmLayout.Cell.CHANNEL;
    }

    private static int headroom(FarmConfig.Zone z,BlockPos ground) {
        var cell=FarmLayout.cell(z,ground);
        return cell==FarmLayout.Cell.POST||z.adaptive()&&cell==FarmLayout.Cell.BED&&z.crop().kind==FarmRules.Kind.COLUMN?3:2;
    }

    static Job nextFor(FarmConfig.Zone zone,BlockPos ground,java.util.function.Function<BlockPos,BlockState> block) {
        var crop=zone.crop();var cell=FarmLayout.cell(zone,ground);var soil=block.apply(ground);
        boolean ready=groundReady(zone,cell,soil);
        boolean column=cell==FarmLayout.Cell.BED&&crop.kind==FarmRules.Kind.COLUMN&&ready;
        for (int h=headroom(zone,ground);h>=1;h--) {
            var p=ground.up(h);var s=block.apply(p);var id=FarmPlanner.id(s);
            if(s.isOf(Blocks.LAVA))return new Job(Work.SEAL,p);
            if (s.isAir() || existingCrop(zone,p,s,block)) continue;
            if (cell==FarmLayout.Cell.POST && h<=2 && fence(s))continue;
            if (h==2 && roof(zone,cell) && closedRoof(s))continue;
            if (h==1 && cell==FarmLayout.Cell.LIGHT && s.isOf(Blocks.TORCH) && ready) continue;
            if (h==1 && cell==FarmLayout.Cell.BED && ready && (id.equals(crop.plant)
                    || id.equals("attached_"+crop.plant) || crop==FarmRules.Crop.BAMBOO&&s.isOf(Blocks.BAMBOO_SAPLING)
                    || crop==FarmRules.Crop.COCOA&&FarmRules.soil(crop,id))) continue;
            if (h==1 && crop.kind==FarmRules.Kind.FRUIT && cell==(zone.adaptive()?FarmLayout.Cell.FRUIT:FarmLayout.Cell.AISLE) && ready && id.equals(crop.fruit()))continue;
            if (h>=2 && column && id.equals(crop.plant))continue;
            return new Job(Work.CLEAR,p);
        }
        if(soil.isOf(Blocks.LAVA))return new Job(Work.SEAL,ground);
        if (irrigation(cell)) {
            var under=ground.down();
            if (!replaceableFluid(soil)) return new Job(Work.CLEAR,ground);
            if (replaceableFluid(block.apply(under))) return new Job(Work.DIRT,under);
            return cell==FarmLayout.Cell.CHANNEL||waterSource(soil)?null:new Job(Work.WATER,ground);
        }
        if (groundWork(zone,cell)==Work.SAND && replaceableFluid(block.apply(ground.down())))return new Job(Work.DIRT,ground.down());
        if (!ready) return new Job(replaceableFluid(soil)?groundWork(zone,cell):Work.CLEAR,ground);
        if (cell==FarmLayout.Cell.POST) {
            for(int h=1;h<=2;h++)if(!fence(block.apply(ground.up(h))))return new Job(Work.FENCE,ground.up(h));
            return null;
        }
        if (roof(zone,cell))return closedRoof(block.apply(ground.up(2)))?null:new Job(Work.ROOF,ground.up(2));
        if (cell==FarmLayout.Cell.LIGHT) return block.apply(ground.up()).isOf(Blocks.TORCH)?null:new Job(Work.LIGHT,ground.up());
        if (cell!=FarmLayout.Cell.BED)return null;
        if(crop==FarmRules.Crop.COCOA && !FarmRules.soil(crop,FarmPlanner.id(block.apply(ground.up()))))
            return new Job(Work.LOG,ground.up());
        return crop.hoe()&&!soil.isOf(Blocks.FARMLAND)?new Job(Work.TILL,ground):null;
    }

    static boolean isCrop(BlockState state){
        String id=FarmPlanner.id(state);
        for(var crop:FarmRules.Crop.values()){
            if(id.equals(crop.plant)||id.equals("attached_"+crop.plant)||id.equals(crop.fruit()))return true;
        }
        return state.isOf(Blocks.BAMBOO_SAPLING);
    }

    static String siteError(MinecraftClient c,FarmConfig config,FarmConfig.Zone zone,BlockPos p) {
        if (!c.world.isChunkLoaded(p)) return "Подойди ближе: участок не загружен";
        if (!c.world.getWorldBorder().contains(p)) return "Участок выходит за границу мира";
        var s=c.world.getBlockState(p);
        String id=FarmPlanner.id(s);
        for(var crop:FarmRules.Crop.values()){
            boolean plant=id.equals(crop.plant)||id.equals("attached_"+crop.plant)||id.equals(crop.fruit())
                    ||crop==FarmRules.Crop.BAMBOO&&s.isOf(Blocks.BAMBOO_SAPLING);
            if(plant&&(crop!=zone.crop()||p.getX()<zone.minX()||p.getX()>zone.maxX()||p.getZ()<zone.minZ()||p.getZ()>zone.maxZ()))
                return "Посадки рядом: "+p.toShortString();
        }
        if (s.hasBlockEntity() || config.reserved(zone.scope(),p)
                || CraftAssistantClient.SORTER.config().excluded(zone.scope(),p)) return "Защищённый блок: "+p.toShortString();
        if (!s.getFluidState().isEmpty() && !s.getFluidState().isIn(FluidTags.WATER) && !s.isOf(Blocks.LAVA)) return "Опасная жидкость: "+p.toShortString();
        return "";
    }

    private List<Approach> approaches(MinecraftClient c,Job j) {
        if (breaking(j)) return List.of(new Approach(j.pos(),null));
        if (j.work()==Work.TILL) return List.of(new Approach(j.pos(),Direction.UP));
        if (j.work()==Work.LIGHT||j.work()==Work.FENCE) return List.of(new Approach(j.pos().down(),Direction.UP));
        if (j.work()==Work.ROOF) {
            var direction=FarmLayout.rowDirection(zone);
            var support=j.pos().offset(direction.getOpposite());
            var state=c.world.getBlockState(support);
            return fence(state)||closedRoof(state)?List.of(new Approach(support,direction)):List.of();
        }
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
            case CLEAR,ACCESS_CLEAR -> s.isAir() || (j.pos().getY()<=zone.minY() && s.isOf(Blocks.WATER));
            case DIRT -> s.isOf(Blocks.DIRT);
            case FRAME, SEAL -> s.isOf(structuralBlock);
            case SAND -> s.isOf(Blocks.SAND);
            case SOUL_SAND -> s.isOf(Blocks.SOUL_SAND);
            case LOG -> s.isOf(Blocks.JUNGLE_LOG);
            case TILL -> s.isOf(Blocks.FARMLAND);
            case WATER -> waterSource(s);
            case LIGHT -> s.isOf(Blocks.TORCH);
            case FENCE -> fence(s);
            case ROOF -> closedRoof(s);
        };
    }

    private static boolean ordinary(ItemStack s) {
        return !s.hasNbt() || s.isDamageable() && s.getNbt().getKeys().stream()
                .allMatch(k->Set.of("Damage","Enchantments","RepairCost").contains(k));
    }

    private static boolean breaking(Job job){return job.work()==Work.CLEAR||job.work()==Work.ACCESS_CLEAR;}

    private boolean usable(Job j,BlockState state,ItemStack s,boolean hand){
        if(FarmAssistant.worn(s))return false;
        if(!ordinary(s)&&!(breaking(j)&&s.getItem() instanceof MiningToolItem)&&!(j.work()==Work.TILL&&s.getItem() instanceof HoeItem))return false;
        return switch(j.work()){
            case CLEAR,ACCESS_CLEAR -> s.isEmpty()?hand:(s.isSuitableFor(state)||s.getItem() instanceof MiningToolItem&&s.getMiningSpeedMultiplier(state)>1);
            case TILL -> s.getItem() instanceof HoeItem;
            case WATER -> s.isOf(Items.WATER_BUCKET);
            case DIRT -> s.isOf(Items.DIRT);
            case FRAME,SEAL -> s.isOf(structuralBlock.asItem());
            case SAND -> s.isOf(Items.SAND);
            case SOUL_SAND -> s.isOf(Items.SOUL_SAND);
            case LOG -> s.isOf(Items.JUNGLE_LOG);
            case LIGHT -> s.isOf(Items.TORCH);
            case FENCE -> family(s)==Items.OAK_FENCE;
            case ROOF -> family(s)==Items.OAK_TRAPDOOR;
        };
    }

    private int slot(MinecraftClient c,Job j,boolean hand){
        var inv=c.player.getInventory();var state=c.world.getBlockState(j.pos());
        int best=-1;float speed=-1;
        for(int n=0;n<36;n++){
            int i=(inv.selectedSlot+n)%36;var s=inv.getStack(i);
            if(!usable(j,state,s,hand))continue;
            float score=breaking(j)?s.getMiningSpeedMultiplier(state):1;
            if(score>speed){speed=score;best=i;}
        }
        return best;
    }

    static final class Materials {
        private final Map<Item,Integer> counts=new LinkedHashMap<>();
        void add(Item item) {counts.merge(item,1,Integer::sum);}
        String shortage(Map<Item,Integer> stock) {
            return counts.entrySet().stream().filter(e->e.getValue()>stock.getOrDefault(e.getKey(),0))
                    .map(e->(e.getKey()==Items.OAK_FENCE?"Деревянный забор":e.getKey()==Items.OAK_TRAPDOOR?"Деревянный люк":e.getKey().getName().getString())+" ×"+(e.getValue()-stock.getOrDefault(e.getKey(),0)))
                    .collect(java.util.stream.Collectors.joining(", "));
        }
    }

    static Map<Item,Integer> stock(MinecraftClient c) {
        var goods=new HashMap<Item,Integer>();
        for (int i=0;i<36;i++) {
            var s=c.player.getInventory().getStack(i);
            if (!s.isEmpty()&&!s.hasNbt())goods.merge(family(s),s.getCount(),Integer::sum);
        }
        return goods;
    }

    static Materials materials(MinecraftClient c,FarmConfig.Zone zone) {
        var needs=new Materials();
        for(int i=0;i<zone.floorSize();i++) {
            var p=zone.cell(i);var role=FarmLayout.cell(zone,p);var ground=c.world.getBlockState(p);
            if(irrigation(role)) {
                if(role==FarmLayout.Cell.WATER&&!waterSource(ground))needs.add(Items.WATER_BUCKET);
                if(replaceableFluid(c.world.getBlockState(p.down())))needs.add(Items.DIRT);
                continue;
            }
            var foundation=groundWork(zone,role);
            if(!groundReady(zone,role,ground))needs.add(switch(foundation) {
                case SAND -> Items.SAND;case SOUL_SAND -> Items.SOUL_SAND;default -> Items.DIRT;
            });
            if(foundation==Work.SAND&&replaceableFluid(c.world.getBlockState(p.down())))needs.add(Items.DIRT);
            var above=c.world.getBlockState(p.up());
            if(role==FarmLayout.Cell.POST){
                for(int h=1;h<=2;h++)if(!fence(c.world.getBlockState(p.up(h))))needs.add(Items.OAK_FENCE);
            }
            if(roof(zone,role)&&!closedRoof(c.world.getBlockState(p.up(2))))needs.add(Items.OAK_TRAPDOOR);
            if(role==FarmLayout.Cell.LIGHT&&(!groundReady(zone,role,ground)||!above.isOf(Blocks.TORCH)))needs.add(Items.TORCH);
            if(role==FarmLayout.Cell.BED&&zone.crop()==FarmRules.Crop.COCOA
                    &&(!groundReady(zone,role,ground)||!FarmRules.soil(zone.crop(),FarmPlanner.id(above))))needs.add(Items.JUNGLE_LOG);
        }
        return needs;
    }

    private boolean scanSite(MinecraftClient c) {
        pending.clear();
        for (int i=0;i<zone.floorSize();i++) {
            var p=zone.cell(i);
            refresh(c,p);
        }
        for(int x=zone.minX()-1;x<=zone.maxX()+1;x++)for(int z=zone.minZ()-1;z<=zone.maxZ()+1;z++){
            if(x>=zone.minX()&&x<=zone.maxX()&&z>=zone.minZ()&&z<=zone.maxZ())continue;
            var ground=new BlockPos(x,zone.minY(),z);
            for(int h=1;h<=2;h++){
                String error=siteError(c,farm.config(),zone,ground.up(h));
                if(!error.isEmpty()){farm.buildPause(c,error);return false;}
            }
            refresh(c,ground);
        }
        for(var step:steps)refresh(c,step);
        scanned=true;
        return true;
    }

    private void refresh(MinecraftClient c,BlockPos ground){
        Job next=null;
        if(steps.contains(ground)){
            for(int h=2;h>=1;h--){
                var p=ground.up(h);
                if(!c.world.getBlockState(p).isAir()&&!steps.contains(p)){next=new Job(Work.ACCESS_CLEAR,p);break;}
            }
            if(next==null&&c.world.getBlockState(ground).isAir())next=foundation(c,ground);
        }else if(zone.contains(ground)){
            var below=ground.down();
            if(!steps.isEmpty()&&c.world.getBlockState(below).isAir()){
                next=foundation(c,below);
            }else next=nextFor(zone,ground,pos->lavaCaps.contains(pos)&&pos.getY()>zone.minY()
                    &&c.world.getBlockState(pos).isOf(structuralBlock)?Blocks.AIR.getDefaultState():c.world.getBlockState(pos));
            if(next!=null&&next.work()==Work.DIRT&&next.pos().getY()<ground.getY())next=foundation(c,next.pos());
        }else for(int h=2;h>=0;h--){
            var pos=ground.up(h);var state=c.world.getBlockState(pos);
            if(state.isOf(Blocks.LAVA)){next=new Job(Work.SEAL,pos);break;}
            if(h>0&&!steps.contains(pos)&&!lavaCaps.contains(pos)&&!state.isAir()&&state.getFluidState().isEmpty()){next=new Job(Work.CLEAR,pos);break;}
        }
        if((next!=null&&(next.work()==Work.DIRT||next.work()==Work.SAND||next.work()==Work.SOUL_SAND)
                ||next==null&&!zone.contains(ground)&&!steps.contains(ground)&&c.world.getBlockState(ground).isAir())){
            var top=next==null?ground:next.pos();
            var foot=top.down();int depth=1;
            while(depth<=4&&c.world.isChunkLoaded(foot)&&replaceableFluid(c.world.getBlockState(foot))){foot=foot.down();depth++;}
            if(depth<=5&&c.world.isChunkLoaded(foot)&&c.world.getBlockState(foot).isSideSolidFullSquare(c.world,foot,Direction.UP)){
                if(depth>1||next==null)next=new Job(Work.FRAME,foot.up());
            }
        }
        if(next==null)pending.remove(ground);
        else pending.put(ground,next);
    }

    private Job foundation(MinecraftClient c,BlockPos top){
        var pos=top;
        for(int i=0;i<6&&c.world.isChunkLoaded(pos.down())&&c.world.getBlockState(pos.down()).isAir();i++)pos=pos.down();
        if(c.world.getBlockState(pos.down()).isSideSolidFullSquare(c.world,pos.down(),Direction.UP))return new Job(Work.FRAME,pos);
        return new Job(Work.FRAME,top);
    }

    private BlockPos ground(Job j){
        for(var step:steps)if(step.getX()==j.pos().getX()&&step.getZ()==j.pos().getZ())return step;
        return new BlockPos(j.pos().getX(),zone.minY(),j.pos().getZ());
    }

    private void plan(MinecraftClient c) {
        if((!scanned||pending.isEmpty())&&!scanSite(c))return;
        if(pending.isEmpty()){farm.buildDone(c,zone);return;}
        var jobs=new ArrayList<>(pending.values());
        int completed=Math.max(0,(int)zone.floorSize()-pending.size());
        if(!checkedMaterials){
            String missing=materials(c,zone).shortage(stock(c));
            if(!missing.isEmpty())c.player.sendMessage(net.minecraft.text.Text.literal("[Ферма] Для завершения нужно добавить: "+missing),false);
            checkedMaterials=true;
        }

        jobs.sort(Comparator.comparingInt(this::floorPhase).thenComparingInt(j->phase(j.work()))
                .thenComparingDouble(j->c.player.squaredDistanceTo(Vec3d.ofCenter(j.pos()))));
        // Exhaust work supported by the current inventory before leaving the site for supplies.
        var stocked=new HashSet<Job>();
        for(var candidate:jobs)if(slot(c,candidate,false)>=0)stocked.add(candidate);
        jobs.sort(Comparator.comparing(j->!stocked.contains(j)));
        Job routeJob=null,occupied=null;Approach routeApproach=null;
        for (var candidate:jobs) {
            if(routeJob!=null&&stocked.contains(routeJob)&&!stocked.contains(candidate))break;
            if(waitingForSupply(c,candidate)||cooldowns.getOrDefault(candidate,0L)>c.world.getTime())continue;
            var options=approaches(c,candidate);
            if (options.isEmpty()) continue;
            if (!breaking(candidate)&&candidate.work()!=Work.LIGHT&&candidate.work()!=Work.TILL &&
                    new Box(candidate.pos()).expand(0,.08,0).intersects(c.player.getBoundingBox())) {occupied=candidate;continue;}
            for (var a:options) {
                var hit=candidate.work()==Work.ROOF
                        ?WarehouseWalk.visibleLowerSide(c,c.player.getEyePos().add(0,-.35,0),a.support(),a.face())
                        :WarehouseWalk.visible(c,c.player.getEyePos(),a.support(),a.face());
                if (hit!=null && !unreachable.contains(new RouteAttempt(candidate,a))) {
                    job=candidate;farm.buildTarget(job.pos(),a.support());farm.buildStatus(describe(job.work()),completed);perform(c,hit);return;
                }
                if (routeJob==null && !unreachable.contains(new RouteAttempt(candidate,a))) {routeJob=candidate;routeApproach=a;}
            }
        }
        if (occupied!=null && !unreachable.contains(new RouteAttempt(occupied,null)) && walk.beginStepAside(c,occupied.pos())) {
            job=occupied;farm.buildTarget(job.pos(),null);attempt=new RouteAttempt(job,null);walking=true;farm.buildStatus("Освобождаю место для работы",completed);return;
        }
        if (routeJob!=null) {
            if(!stocked.contains(routeJob)&&routeJob.work()!=Work.WATER&&!breaking(routeJob)){
                if(restock(c,routeJob))return;
                missingSupply.put(routeJob.work(),c.world.getTime()+100);
                farm.buildStatus("Жду материалы • "+describe(routeJob.work()),completed);return;
            }
            job=routeJob;farm.buildTarget(job.pos(),routeApproach.support());attempt=new RouteAttempt(job,routeApproach);
            boolean routed=job.work()==Work.ROOF
                    ?walk.beginLowerSide(c,routeApproach.support(),routeApproach.face())
                    :walk.begin(c,List.of(routeApproach.support()),routeApproach.face());
            if (routed) {
                walking=true;farm.buildStatus("Иду к "+job.pos().toShortString(),completed);return;
            }
        }
        if(jobs.stream().anyMatch(j->waitingForSupply(c,j)||cooldowns.getOrDefault(j,0L)>c.world.getTime())){
            farm.buildStatus("Жду материалы или ответ сервера • осталось "+pending.size()+" работ",completed);return;
        }
        Job blocked=jobs.get(0);
        farm.buildTarget(blocked.pos(),null);
        if(c.world.getTime()>=pitRetry&&walk.beginPitEscape(c)){escapingPit=true;farm.buildStatus("Выхожу из ямы",completed);return;}
        farm.buildPause(c,"Нет подхода: "+describe(blocked.work())+" "+blocked.pos().toShortString());
    }

    private boolean waitingForSupply(MinecraftClient c,Job job){
        return missingSupply.getOrDefault(job.work(),0L)>c.world.getTime()&&slot(c,job,false)<0;
    }
    private int floorPhase(Job j){
        if(steps.contains(ground(j)))return 0;
        return breaking(j)||j.work()==Work.SEAL||j.work()==Work.FRAME||j.work()==Work.LIGHT?1:2;
    }
    private static int phase(Work w) {
        return switch(w) {case SEAL->-2;case CLEAR,ACCESS_CLEAR->0;case FRAME->1;case DIRT,SAND,SOUL_SAND->1;case WATER->2;case LIGHT->0;case LOG,FENCE->3;case TILL->4;case ROOF->5;};
    }

    private static String describe(Work w) {
        return switch(w) {case SEAL->"Закрываю лаву";case CLEAR->"Расчищаю участок";case ACCESS_CLEAR->"Готовлю проход к этажу";case FRAME->"Строю опору и настил";case DIRT,SAND,SOUL_SAND->"Укладываю грунт";case LOG->"Ставлю опору для какао";case WATER->"Ставлю источник воды";
            case LIGHT->"Устанавливаю факел";case TILL->"Вспахиваю грядку";
            case FENCE->"Ставлю опору над ягодами";case ROOF->"Закрываю ягодный ряд люками";};
    }

    private boolean restock(MinecraftClient c,Job job){
        if(job.work()==Work.TILL&&c.world.getTime()>=supplyRetry&&farm.fetchBuildHoe(c))return true;
        if(c.world.getTime()>=supplyRetry){
            var needed=job;var state=c.world.getBlockState(job.pos());
            var demand=materials(c,zone).counts;
            long frames=pending.values().stream().filter(j->j.work()==Work.FRAME||j.work()==Work.SEAL).count();
            if(frames>0)demand.merge(structuralBlock.asItem(),(int)frames,Integer::sum);
            if(farm.fetchConstruction(c,stack->(!stack.hasNbt()&&demand.getOrDefault(family(stack),0)>stock(c).getOrDefault(family(stack),0))
                    ||usable(needed,state,stack,false)&&slot(c,needed,false)<0
                    ||needed.work()==Work.WATER&&stack.isOf(Items.BUCKET)&&!farm.config().water(zone.scope()).isEmpty()
                    &&c.player.getInventory().count(Items.BUCKET)==0))return true;
        }
        return false;
    }

    private void perform(MinecraftClient c,BlockHitResult hit) {
        var ground=ground(job);
        refresh(c,ground);
        if(!job.equals(pending.get(ground))){job=null;return;}
        if(breaking(job)){
            var state=c.world.getBlockState(job.pos());
            if(state.getHardness(c.world,job.pos())<0||state.isOf(Blocks.WATER)){
                farm.buildPause(c,"Нельзя расчистить "+job.pos().toShortString());return;
            }
        }
        String error=siteError(c,farm.config(),zone,job.pos());
        if((job.work()==Work.FRAME||job.work()==Work.ACCESS_CLEAR)&&!zone.contains(job.pos())
                &&farm.config().zones(zone.scope()).stream().anyMatch(other->other.contains(job.pos())))
            error="Работа пересекает соседнее поле";
        if(job.work()==Work.FRAME&&steps.contains(job.pos())&&(!c.world.getBlockState(job.pos().up()).isAir()
                ||!c.world.getBlockState(job.pos().up(2)).isAir()))error="Проход над ступенью перекрыт";
        if(!error.isEmpty()){farm.buildPause(c,error);return;}
        int index=slot(c,job,false);
        if(index<0&&job.work()==Work.WATER&&beginWaterRefill(c))return;
        if(index<0&&restock(c,job))return;
        if(index<0&&breaking(job))index=slot(c,job,true);
        if(index<0&&breaking(job)){
            for(int i=0;i<36;i++){var stack=c.player.getInventory().getStack(i);if(!stack.isDamageable()&&ordinary(stack)){index=i;break;}}
        }
        if(index<0){
            String missing=materials(c,zone).shortage(stock(c));
            farm.log("BUILD_MATERIAL_WAIT "+job+" missing="+missing);
            if(!missing.isEmpty())farm.buildStatus("Нужно пополнить: "+missing,0);
            missingSupply.put(job.work(),c.world.getTime()+100);
            job=null;return;
        }
        if (!farm.select(c,index)) {job=null;return;}
        if(job.work()==Work.SEAL)lavaCaps.add(job.pos());
        before=c.world.getBlockState(job.pos());stable=0;began=c.world.getTime();
        if (job.work()==Work.WATER) {
            var d=hit.getPos().subtract(c.player.getEyePos());
            c.player.setYaw((float)Math.toDegrees(Math.atan2(-d.x,d.z)));
            c.player.setPitch((float)-Math.toDegrees(Math.atan2(d.y,Math.hypot(d.x,d.z))));
            aimed=true;return;
        }
        if(job.work()==Work.ROOF){
            roofSneak=true;sneakWait=0;c.options.sneakKey.setPressed(true);
            return;
        }
        if (breaking(job)) {
            float progress=before.calcBlockBreakingDelta(c.player,c.world,job.pos());
            deadline=progress>0?Math.max(80,(int)Math.min(12_000,Math.ceil(1.0/progress)+60)):400;
            c.interactionManager.attackBlock(job.pos(),hit.getSide());
        } else {
            c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,hit);deadline=50;
        }
        c.player.swingHand(Hand.MAIN_HAND);checking=true;
    }

    private void releaseSneak(MinecraftClient c){
        if(roofSneak)c.options.sneakKey.setPressed(false);
        roofSneak=false;
    }

    private void placeRoof(MinecraftClient c){
        if(++sneakWait<2||!c.player.isSneaking()&&sneakWait<8)return;
        var options=approaches(c,job);
        var hit=options.isEmpty()?null:WarehouseWalk.visibleLowerSide(c,c.player.getEyePos(),options.get(0).support(),options.get(0).face());
        if(hit==null||!c.player.isSneaking()||family(c.player.getMainHandStack())!=Items.OAK_TRAPDOOR
                ||!c.world.getBlockState(job.pos()).equals(before)||!siteError(c,farm.config(),zone,job.pos()).isEmpty()){
            releaseSneak(c);
            if(!options.isEmpty())unreachable.add(new RouteAttempt(job,options.get(0)));
            farm.log("BUILD_ROOF_MISS "+job+" feet="+c.player.getPos());
            job=null;return;
        }
        c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,hit);
        c.player.swingHand(Hand.MAIN_HAND);
        releaseSneak(c);deadline=50;checking=true;
    }

    private static boolean renewable(MinecraftClient c,BlockPos p){
        if(!c.world.isChunkLoaded(p)||!waterSource(c.world.getBlockState(p)))return false;
        var below=p.down();
        if(!c.world.getBlockState(below).isSideSolidFullSquare(c.world,below,Direction.UP)
                &&!waterSource(c.world.getBlockState(below)))return false;
        int neighbors=0;
        for(var d:Direction.Type.HORIZONTAL)if(waterSource(c.world.getBlockState(p.offset(d))))neighbors++;
        return neighbors>=2;
    }

    private boolean beginWaterRefill(MinecraftClient c){
        if(c.world.getTime()<waterRetry)return false;
        int index=-1;
        for(int i=0;i<36;i++)if(c.player.getInventory().getStack(i).isOf(Items.BUCKET)){index=i;break;}
        if(index<0)return false;
        var candidates=new ArrayList<BlockPos>();
        for(var area:farm.config().water(zone.scope()))for(int i=0;i<area.size();i++){
            var p=area.cell(i);if(renewable(c,p))candidates.add(p);
        }
        if(candidates.isEmpty())return false;
        candidates.sort(Comparator.comparingDouble(p->c.player.squaredDistanceTo(Vec3d.ofCenter(p))));
        waterSource=candidates.get(0);
        if(!farm.select(c,index)){waterSource=null;return true;}
        if(c.player.squaredDistanceTo(Vec3d.ofCenter(waterSource))>16){
            if(!walk.beginToward(c,waterSource)){waterSource=null;return false;}
            walkingForWater=true;
        }else aimingForWater=true;
        farm.buildStatus("Набираю воду",0);
        return true;
    }

    private void refill(MinecraftClient c){
        if(walkingForWater){
            var result=walk.tick(c);
            if(result==WarehouseWalk.Result.WALKING)return;
            walkingForWater=false;
            if(result==WarehouseWalk.Result.ARRIVED)aimingForWater=true;
            else{waterSource=null;waterRetry=c.world.getTime()+100;}
            return;
        }
        if(aimingForWater){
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
                c.interactionManager.interactItem(c.player,Hand.MAIN_HAND);
                waterDeadline=c.world.getTime()+45;
            }else{waterSource=null;waterRetry=c.world.getTime()+100;}
            return;
        }
        if(c.player.getMainHandStack().isOf(Items.WATER_BUCKET)){waterSource=null;return;}
        if(c.world.getTime()>=waterDeadline){farm.log("BUILD_WATER_RETRY "+waterSource);waterSource=null;waterRetry=c.world.getTime()+100;}
    }

    void tick(MinecraftClient c) {
        if(waterSource!=null){refill(c);return;}
        if(escapingPit){
            var result=walk.tick(c);
            if(result!=WarehouseWalk.Result.WALKING){
                escapingPit=false;pitRetry=c.world.getTime()+100;
                if(result==WarehouseWalk.Result.ARRIVED)unreachable.clear();
            }
            return;
        }
        if(roofSneak){placeRoof(c);return;}
        if (walking) {
            var result=walk.tick(c);
            if (result==WarehouseWalk.Result.WALKING) return;
            if (result==WarehouseWalk.Result.BLOCKED) {
                if (walk.failure().contains("вмешательство")) {farm.buildPause(c,"Ручное управление");return;}
                farm.log("BUILD_ROUTE_BLOCKED "+job+" approach="+attempt.approach()+" reason="+walk.failure());
                unreachable.add(attempt);
                if(c.world.getTime()>=pitRetry&&walk.beginPitEscape(c)){escapingPit=true;farm.buildStatus("Выхожу из ямы",0);}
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
                if (breaking(job)) c.interactionManager.cancelBlockBreaking();
                retries.remove(job);cooldowns.remove(job);
                refresh(c,ground(job));checking=false;job=null;unreachable.clear();
            }
            return;
        }
        stable=0;
        if (--deadline<=0) {
            int attempt=retries.merge(job,1,Integer::sum);
            int wait=Math.min(200,20*attempt);
            farm.log("BUILD_RETRY "+job+" attempt="+attempt+" cooldown="+wait);
            if(breaking(job))c.interactionManager.cancelBlockBreaking();
            cooldowns.put(job,c.world.getTime()+wait);
            unreachable.clear();checking=false;job=null;return;
        }
        if (!breaking(job)) return;
        var state=c.world.getBlockState(job.pos());
        var hit=WarehouseWalk.visible(c,c.player.getEyePos(),job.pos());
        if (!state.equals(before) || hit==null || !siteError(c,farm.config(),zone,job.pos()).isEmpty()) {interrupt(c);return;}
        c.interactionManager.updateBlockBreakingProgress(job.pos(),hit.getSide());
    }
}
