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
    enum Work { PATH, CLEAR, ACCESS_CLEAR, FRAME, SEAL, DIRT, SAND, SOUL_SAND, LOG, WATER, LIGHT, TILL, FENCE, ROOF }
    record Job(Work work, BlockPos pos) {}
    private record Approach(BlockPos support, Direction face) {}
    private final FarmAssistant farm;
    private final FarmConfig.Zone zone,replaced;
    private boolean validatedSite;
    private final Map<BlockPos,Long> landingRetry=new HashMap<>();
    private final WarehouseWalk walk;
    private record RouteAttempt(Job job,Approach approach) {}
    private RouteAttempt attempt;
    private List<RouteAttempt> clearingRoute=List.of();
    private BlockPos accessStep,approachOrigin;
    private boolean travelingToSite,descending,approachBlocked,accessMining,existingDescent;
    private long nextApproach,nextPlan,routeStarted,nextExistingDescent,manualUntil;
    private final Map<Item,Long> toolRetry=new HashMap<>();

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
    boolean canEat(){return !working()&&!roofSneak&&!water.active();}
    private boolean working(){return walking||checking||aimed||escapingPit||descending||travelingToSite;}
    private final Set<BlockPos> lavaCaps=new HashSet<>();
    private long supplyRetry;
    private final BuildWaterSupply water;
    private long pitRetry;
    private boolean escapingPit;
    void deferSupplies(MinecraftClient c){supplyRetry=c.world.getTime()+200;}
    private final Set<BlockPos> steps;
    private final Block structuralBlock,pathBlock;

    FarmBuilder(FarmAssistant farm,FarmConfig.Zone zone,WarehouseWalk walk,List<BlockPos> steps,FarmConfig.Zone replaced) {
        this.farm=farm;this.zone=zone;this.replaced=replaced;this.walk=walk;this.water=new BuildWaterSupply(farm,walk,zone.scope());this.steps=Set.copyOf(steps);this.structuralBlock=farm.config().structuralBlock();this.pathBlock=farm.config().pathBlock();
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
        for(var p:BlockPos.iterate(new BlockPos(area.minX(),z.minY(),area.minZ()),new BlockPos(area.maxX(),z.minY(),area.maxZ()))){
            if(z.contains(p))continue;
            for(int dy=0;dy<=2;dy++){
                var pos=p.up(dy);String error=siteError(c,config,z,pos);
                if(!error.isEmpty())return error;
                if(dy==0&&config.pathBlock()!=null&&c.world.getBlockState(pos).getHardness(c.world,pos)<0)return "Нельзя заменить основание дорожки: "+pos.toShortString();
            }
        }
        return "";
    }

    void interrupt(MinecraftClient c) {
        walk.stop(c);releaseSneak(c);
        if (c.interactionManager!=null && job!=null && breaking(job)) c.interactionManager.cancelBlockBreaking();
        walking=checking=aimed=escapingPit=travelingToSite=descending=accessMining=existingDescent=false;accessStep=null;clearingRoute=List.of();water.interrupt();job=null;unreachable.clear();checkedMaterials=false;pending.clear();missingSupply.clear();scanned=false;
    }

    private FarmLayout.Cell role(BlockPos p) {return FarmLayout.cell(zone,p);}
    static boolean waterSource(BlockState s) {return s.isOf(Blocks.WATER) && s.getFluidState().isStill();}
    private static boolean baseSoil(BlockState s) {return s.isOf(Blocks.DIRT) || s.isOf(Blocks.GRASS_BLOCK);}
    private static boolean replaceableFluid(BlockState s) {return s.isAir() || s.isOf(Blocks.WATER)||s.isOf(Blocks.LAVA);}

    private static Work groundWork(FarmConfig.Zone z,FarmLayout.Cell cell) {
        if(cell==FarmLayout.Cell.BED && z.crop()==FarmRules.Crop.CACTUS)return Work.SAND;
        if(cell==FarmLayout.Cell.BED && z.crop()==FarmRules.Crop.WART)return Work.SOUL_SAND;
        return Work.DIRT;
    }

    private static boolean groundReady(FarmConfig.Zone z,FarmLayout.Cell cell,BlockState s) {
        if((cell==FarmLayout.Cell.AISLE||cell==FarmLayout.Cell.LIGHT||cell==FarmLayout.Cell.POST)
                &&!s.hasBlockEntity()&&!(s.getBlock() instanceof FallingBlock)&&s.getFluidState().isEmpty()
                &&s.getBlock().getVelocityMultiplier()>=1&&!s.isOf(Blocks.MAGMA_BLOCK)&&!s.isOf(Blocks.SLIME_BLOCK)
                &&!s.isOf(Blocks.ICE)&&!s.isOf(Blocks.PACKED_ICE)&&!s.isOf(Blocks.BLUE_ICE)
                &&s.isFullCube(net.minecraft.world.EmptyBlockView.INSTANCE,BlockPos.ORIGIN))return true;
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

    static final String UNLOADED_SITE="Подойди ближе: участок не загружен";
    static String siteError(MinecraftClient c,FarmConfig config,FarmConfig.Zone zone,BlockPos p) {
        if (!c.world.isChunkLoaded(p)) return UNLOADED_SITE;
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
            case PATH -> s.isOf(pathBlock);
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
            case PATH -> s.isOf(pathBlock.asItem());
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

    static int workColumns(FarmConfig.Zone zone,List<BlockPos> steps){
        return (FarmLayout.width(zone)+2)*(FarmLayout.length(zone)+2)+(int)steps.stream().distinct()
                .filter(p->p.getY()!=zone.minY()||p.getX()<zone.minX()-1||p.getX()>zone.maxX()+1
                        ||p.getZ()<zone.minZ()-1||p.getZ()>zone.maxZ()+1).count();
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
                if(depth>1||next==null&&pathBlock==null)next=new Job(Work.FRAME,foot.up());
            }
        }
        if(next==null&&pathBlock!=null&&!zone.contains(ground)&&!steps.contains(ground)){
            var surface=c.world.getBlockState(ground);
            if(!surface.isOf(pathBlock))next=new Job(replaceableFluid(surface)?Work.PATH:Work.CLEAR,ground);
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

    static boolean hasIrrigation(BlockPos bed,java.util.function.Predicate<BlockPos> water) {
        for(var pos:BlockPos.iterate(bed.add(-4,0,-4),bed.add(4,1,4)))if(water.test(pos))return true;
        return false;
    }

    private boolean irrigated(MinecraftClient c,Job job){
        return job.work()!=Work.TILL||hasIrrigation(job.pos(),p->c.world.isChunkLoaded(p)
                &&c.world.getFluidState(p).isIn(FluidTags.WATER));
    }

    private BlockPos siteEntry(BlockPos from){
        return new BlockPos(MathHelper.clamp(from.getX(),zone.minX(),zone.maxX()),zone.minY()+1,
                MathHelper.clamp(from.getZ(),zone.minZ(),zone.maxZ()));
    }
    private boolean approachSite(MinecraftClient c){
        var from=c.player.getBlockPos();var entry=siteEntry(from);
        double horizontal=new BlockPos(entry.getX(),from.getY(),entry.getZ()).getSquaredDistance(from);
        var waypoint=travelWaypoint(from,entry);
        if(horizontal>18*18&&from.getY()>entry.getY()+1)
            waypoint=new BlockPos(waypoint.getX(),from.getY(),waypoint.getZ());
        if(horizontal<=18*18&&c.world.isChunkLoaded(entry))return false;
        farm.buildTarget(entry,null);
        if(c.world.getTime()>=nextApproach&&walk.beginToward(c,waypoint)){
            approachOrigin=from;travelingToSite=true;
            farm.log("BUILD_SITE_ROUTE start="+from.toShortString()+" entry="+entry.toShortString()+" waypoint="+waypoint.toShortString());
            farm.buildStatus("Ищу путь к стройплощадке",0);
        }else farm.buildStatus("Жду доступный путь к стройплощадке",0);
        return true;
    }

    static BlockPos travelWaypoint(BlockPos from,BlockPos entry){
        double dx=entry.getX()-(double)from.getX(),dz=entry.getZ()-(double)from.getZ();
        double distance=Math.hypot(dx,dz);
        if(distance<=32)return entry;
        return from.add((int)Math.round(dx*28/distance),0,(int)Math.round(dz*28/distance));
    }
    static List<BlockPos> descentClearance(BlockPos landing){
        return List.of(landing.up(2),landing.up(),landing);
    }
    private boolean safeDescentBlock(MinecraftClient c,BlockPos p){
        if(!c.world.isChunkLoaded(p)||!siteError(c,farm.config(),zone,p).isEmpty()
            ||farm.config().zones(zone.scope()).stream().anyMatch(other->other.contains(p)||other.contains(p.down())))return false;
        var state=c.world.getBlockState(p);
        if(state.isAir())return true;
        if(!state.getFluidState().isEmpty()||isCrop(state)||state.getHardness(c.world,p)<0)return false;
        for(var face:Direction.values()){
            var near=p.offset(face);
            if(!c.world.isChunkLoaded(near)||!c.world.getFluidState(near).isEmpty())return false;
            if(face==Direction.UP&&(c.world.getBlockState(near).getBlock() instanceof FallingBlock||isCrop(c.world.getBlockState(near))))return false;
        }
        return true;
    }
    private boolean followExistingDescent(MinecraftClient c,int completed){
        var feet=c.player.getBlockPos();var entry=siteEntry(feet);
        if(feet.getY()<=entry.getY()+1||c.world.getTime()<nextExistingDescent)return false;
        var targets=pending.values().stream().filter(FarmBuilder::breaking)
                .filter(j->cooldowns.getOrDefault(j,0L)<=c.world.getTime())
                .map(Job::pos).distinct().sorted(Comparator.comparingDouble(p->p.getSquaredDistance(entry))).limit(40).toList();
        if(!walk.beginLowerLanding(c,entry,targets))return false;
        nextExistingDescent=c.world.getTime()+200;
        approachOrigin=feet;descending=true;existingDescent=true;
        farm.buildTarget(entry,null);farm.buildStatus("Ищу готовый спуск к стройке",completed);
        farm.log("BUILD_LOOK_FOR_STAIRS from="+feet.toShortString()+" landing="+entry.toShortString()+" workTargets="+targets.size());
        return true;
    }

    private boolean openDescent(MinecraftClient c,int completed){
        var feet=c.player.getBlockPos();
        if(!c.player.isOnGround()||feet.getY()<=zone.minY()+1||feet.getY()>zone.minY()+32)return false;
        var entry=siteEntry(feet);
        var candidates=new ArrayList<BlockPos>();
        if(accessStep!=null&&accessStep.getY()==feet.getY()-1)candidates.add(accessStep);
        for(var direction:Direction.Type.HORIZONTAL)candidates.add(feet.offset(direction).down());
        for(var landing:new LinkedHashSet<>(candidates)){
            if(!zone.contains(new BlockPos(landing.getX(),zone.minY(),landing.getZ()))||!c.world.isChunkLoaded(landing.down())
                    ||landingRetry.getOrDefault(landing,0L)>c.world.getTime())continue;
            var floor=c.world.getBlockState(landing.down());
            if(!floor.isSideSolidFullSquare(c.world,landing.down(),Direction.UP)||floor.isOf(Blocks.MAGMA_BLOCK))continue;
            var clearance=descentClearance(landing);
            if(clearance.stream().anyMatch(p->!safeDescentBlock(c,p)))continue;
            var obstruction=clearance.stream().filter(p->!c.world.getBlockState(p).isAir()).findFirst();
            if(obstruction.isEmpty()){
                if(!walk.beginAt(c,landing))continue;
                approachOrigin=feet;descending=true;accessStep=landing;
                farm.buildTarget(landing,null);farm.buildStatus("Спускаюсь к площадке",completed);
                farm.log("BUILD_DESCEND from="+feet.toShortString()+" to="+landing.toShortString());return true;
            }
            var p=obstruction.get();var candidate=new Job(Work.ACCESS_CLEAR,p);
            if(cooldowns.getOrDefault(candidate,0L)>c.world.getTime())continue;
            var hit=WarehouseWalk.visible(c,c.player.getEyePos(),p);
            if(hit==null)continue;
            accessStep=landing;accessMining=true;job=candidate;
            farm.buildTarget(p,landing);farm.buildStatus("Расчищаю ступень спуска",completed);
            farm.log("BUILD_DESCENT_CLEAR block="+p.toShortString()+" landing="+landing.toShortString()+" site="+entry.toShortString());
            perform(c,hit);return true;
        }
        return false;
    }

    private void plan(MinecraftClient c) {
        if(approachSite(c))return;
        if(c.world.getTime()<nextPlan)return;
        if(!validatedSite){
            String issue=checkSite(c,zone,farm.config(),replaced);
            if(!issue.isEmpty()){
                if(!issue.equals(UNLOADED_SITE)){farm.buildPause(c,issue);return;}
                nextPlan=c.world.getTime()+60;
                farm.buildStatus("Жду загрузку границ стройплощадки",0);return;
            }
            validatedSite=true;
        }
        if((!scanned||pending.isEmpty())&&!scanSite(c))return;
        if(farm.collectBuildDrops(c,Math.max(0,(int)farm.total()-pending.size()),pending.isEmpty()))return;
        if(pending.isEmpty()){farm.buildDone(c,zone);return;}
        var jobs=new ArrayList<>(pending.values());
        int completed=Math.max(0,(int)farm.total()-pending.size());
        if(!checkedMaterials){
            String missing=materials(c,zone).shortage(stock(c));
            if(!missing.isEmpty())c.player.sendMessage(net.minecraft.text.Text.literal("[Ферма] Для завершения нужно добавить: "+missing),false);
            checkedMaterials=true;
        }

        jobs.sort(Comparator.comparingInt(this::floorPhase).thenComparingInt(j->phase(j.work()))
                .thenComparingDouble(j->c.player.squaredDistanceTo(Vec3d.ofCenter(j.pos()))));
        // Exhaust work supported by the current inventory before leaving the site for supplies.
        var stocked=new HashSet<Job>();
        for(var candidate:jobs)if(breaking(candidate)||slot(c,candidate,false)>=0)stocked.add(candidate);
        jobs.sort(Comparator.comparing(j->!stocked.contains(j)));
        Job routeJob=null,occupied=null;boolean waitingForWater=false;Approach routeApproach=null;
        for (var candidate:jobs) {
            if(routeJob!=null&&stocked.contains(routeJob)&&!stocked.contains(candidate))break;
            if(waitingForSupply(c,candidate)||cooldowns.getOrDefault(candidate,0L)>c.world.getTime())continue;
            if(!irrigated(c,candidate)){waitingForWater=true;continue;}
            var options=approaches(c,candidate);
            if (options.isEmpty()) continue;
            if (!breaking(candidate)&&candidate.work()!=Work.LIGHT&&candidate.work()!=Work.TILL &&
                    new Box(candidate.pos()).expand(0,.08,0).intersects(c.player.getBoundingBox())) {occupied=candidate;continue;}
            for (var a:options) {
                var hit=candidate.work()==Work.ROOF
                        ?WarehouseWalk.visibleLowerSide(c,c.player.getEyePos().add(0,-.35,0),a.support(),a.face())
                        :WarehouseWalk.visible(c,c.player.getEyePos(),a.support(),a.face());
                if (hit!=null) {
                    job=candidate;farm.buildTarget(job.pos(),a.support());farm.buildStatus(describe(job.work()),completed);perform(c,hit);return;
                }
                if (routeJob==null && !unreachable.contains(new RouteAttempt(candidate,a))) {routeJob=candidate;routeApproach=a;}
            }
        }
        if (occupied!=null && !unreachable.contains(new RouteAttempt(occupied,null)) && walk.beginStepAside(c,occupied.pos())) {
            job=occupied;farm.buildTarget(job.pos(),null);attempt=new RouteAttempt(job,null);walking=true;farm.buildStatus("Освобождаю место для работы",completed);return;
        }
        if(approachBlocked&&(followExistingDescent(c,completed)||openDescent(c,completed)))return;
        if (routeJob!=null) {
            if(!stocked.contains(routeJob)&&!breaking(routeJob)){
                if(routeJob.work()==Work.WATER&&water.begin(c))return;
                if(restock(c,routeJob))return;
                missingSupply.put(routeJob.work(),c.world.getTime()+100);
                farm.buildStatus("Жду материалы • "+describe(routeJob.work()),completed);return;
            }
            job=routeJob;farm.buildTarget(job.pos(),routeApproach.support());attempt=new RouteAttempt(job,routeApproach);
            clearingRoute=List.of();
            if(breaking(job))clearingRoute=jobs.stream().filter(FarmBuilder::breaking)
                    .filter(j->cooldowns.getOrDefault(j,0L)<=c.world.getTime())
                    .map(j->new RouteAttempt(j,new Approach(j.pos(),null))).filter(a->!unreachable.contains(a)).limit(24).toList();
            boolean routed=!clearingRoute.isEmpty()?walk.begin(c,clearingRoute.stream().map(a->a.approach().support()).distinct().toList())
                    :job.work()==Work.ROOF?walk.beginLowerSide(c,routeApproach.support(),routeApproach.face())
                    :walk.begin(c,List.of(routeApproach.support()),routeApproach.face());
            if (routed) {
                walking=true;routeStarted=c.world.getTime();farm.buildStatus("Ищу подход к "+job.pos().toShortString(),completed);return;
            }
        }
        for(var candidate:jobs)if(!stocked.contains(candidate)&&!breaking(candidate)&&irrigated(c,candidate)&&!waitingForSupply(c,candidate)){
            if(candidate.work()==Work.WATER&&water.begin(c)||restock(c,candidate))return;
        }
        if(waitingForWater){
            var dry=jobs.stream().filter(j->!irrigated(c,j)).findFirst().orElse(jobs.get(0));
            farm.buildTarget(dry.pos(),null);farm.buildStatus("Жду воду в радиусе 4 блоков • "+dry.pos().toShortString(),completed);return;
        }
        if(jobs.stream().anyMatch(j->waitingForSupply(c,j)||cooldowns.getOrDefault(j,0L)>c.world.getTime())){
            farm.buildStatus("Жду материалы или ответ сервера • осталось "+pending.size()+" работ",completed);return;
        }
        Job blocked=jobs.get(0);
        farm.buildTarget(blocked.pos(),null);
        if(c.world.getTime()>=pitRetry&&walk.beginPitEscape(c)){escapingPit=true;farm.buildStatus("Выхожу из ямы",completed);return;}
        if(followExistingDescent(c,completed)||openDescent(c,completed))return;
        nextPlan=c.world.getTime()+100;unreachable.clear();
        farm.log("BUILD_ACCESS_WAIT feet="+c.player.getBlockPos().toShortString()+" target="+blocked.pos().toShortString()+" jobs="+pending.size());
        farm.buildStatus("Нет прохода к "+blocked.pos().toShortString()+" • повторю поиск",completed);
    }

    private boolean waitingForSupply(MinecraftClient c,Job job){
        return missingSupply.getOrDefault(job.work(),0L)>c.world.getTime()&&slot(c,job,false)<0;
    }
    private int floorPhase(Job j){
        if(steps.contains(ground(j)))return 0;
        return breaking(j)||j.work()==Work.SEAL||j.work()==Work.FRAME||j.work()==Work.LIGHT?1:2;
    }
    private static int phase(Work w) {
        return switch(w) {case SEAL->-2;case CLEAR,ACCESS_CLEAR->0;case FRAME->1;case PATH,DIRT,SAND,SOUL_SAND->1;case WATER->2;case LIGHT->0;case LOG,FENCE->3;case TILL->4;case ROOF->5;};
    }

    private static String describe(Work w) {
        return switch(w) {case SEAL->"Закрываю лаву";case CLEAR->"Расчищаю участок";case ACCESS_CLEAR->"Готовлю проход к этажу";case FRAME->"Строю опору и настил";case DIRT,SAND,SOUL_SAND->"Укладываю грунт";case LOG->"Ставлю опору для какао";case WATER->"Ставлю источник воды";
            case PATH->"Укладываю дорожку";case LIGHT->"Устанавливаю факел";case TILL->"Вспахиваю грядку";
            case FENCE->"Ставлю опору над ягодами";case ROOF->"Закрываю ягодный ряд люками";};
    }

    private boolean restock(MinecraftClient c,Job job){
        if(job.work()==Work.TILL&&c.world.getTime()>=supplyRetry&&farm.fetchBuildHoe(c))return true;
        if(c.world.getTime()>=supplyRetry){
            supplyRetry=c.world.getTime()+60;
            var needed=job;var state=c.world.getBlockState(job.pos());
            var demand=materials(c,zone).counts;
            long frames=pending.values().stream().filter(j->j.work()==Work.FRAME||j.work()==Work.SEAL).count();
            if(pathBlock!=null)demand.merge(pathBlock.asItem(),(int)pending.values().stream().filter(j->j.work()==Work.PATH).count(),Integer::sum);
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
        if(accessMining){
            if(!safeDescentBlock(c,job.pos())){accessMining=false;job=null;return;}
        }else{
            refresh(c,ground);
            if(!irrigated(c,job)||!job.equals(pending.get(ground))){job=null;return;}
        }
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
        if(index<0&&job.work()==Work.WATER&&water.begin(c))return;
        if(index<0&&breaking(job)){
            var state=c.world.getBlockState(job.pos());
            if(state.isToolRequired()||job.work()==Work.ACCESS_CLEAR){
                long now=c.world.getTime();var material=state.getBlock().asItem();
                if(now>=toolRetry.getOrDefault(material,0L)){
                    toolRetry.put(material,now+100);
                    boolean started=farm.fetchBuildTool(c,s->usable(new Job(Work.CLEAR,BlockPos.ORIGIN),state,s,false));
                    farm.log("BUILD_TOOL_REQUEST block="+job.pos().toShortString()+" state="+state+" started="+started);
                    if(started){accessMining=false;job=null;return;}
                }
                if(state.isToolRequired()){
                    cooldowns.put(job,now+60);
                    farm.buildStatus("Нужен инструмент для "+state.getBlock().getName().getString(),Math.max(0,(int)farm.total()-pending.size()));
                    accessMining=false;job=null;return;
                }
            }
        }
        if(index<0&&!breaking(job)&&restock(c,job))return;
        if(index<0&&breaking(job))index=slot(c,job,true);
        if(index<0&&breaking(job)){
            for(int i=0;i<36;i++){var stack=c.player.getInventory().getStack(i);if(!stack.isDamageable()&&ordinary(stack)){index=i;break;}}
        }
        if(index<0){
            String missing=materials(c,zone).shortage(stock(c));
            farm.log("BUILD_MATERIAL_WAIT "+job+" missing="+missing);
            if(!missing.isEmpty())farm.buildStatus("Нужно пополнить: "+missing,0);
            missingSupply.put(job.work(),c.world.getTime()+100);
            accessMining=false;job=null;return;
        }
        if (!farm.select(c,index)) {accessMining=false;job=null;return;}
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

    private void yieldMovement(MinecraftClient c){
        if(c.world.getTime()>=manualUntil)farm.buildLog("BUILD_MANUAL feet="+c.player.getBlockPos().toShortString());
        interrupt(c);manualUntil=c.world.getTime()+20;
        farm.buildStatus("Ручное управление • продолжу после отпускания клавиш",Math.max(0,(int)farm.total()-pending.size()));
    }

    void tick(MinecraftClient c) {
        if(c.world.getTime()<manualUntil){
            if(walk.manualInput(c)||c.options.forwardKey.isPressed())manualUntil=c.world.getTime()+20;
            return;
        }
        if(water.active()){water.tick(c);return;}
        if(travelingToSite||descending){
            var result=walk.tick(c);
            if(result==WarehouseWalk.Result.WALKING){
                if(walk.planning())farm.buildStatus("Рассчитываю маршрут • "+walk.expanded()+" узлов",0);
                return;
            }
            if(result==WarehouseWalk.Result.BLOCKED&&walk.failure().contains("вмешательство")){
                yieldMovement(c);return;
            }
            var at=c.player.getBlockPos();
            farm.log("BUILD_ACCESS_ROUTE result="+result+" from="+approachOrigin.toShortString()+" to="+at.toShortString()+" "+(result==WarehouseWalk.Result.BLOCKED?"reason="+walk.failure():walk.lastPlan()));
            if(travelingToSite)nextApproach=c.world.getTime()+(at.equals(approachOrigin)?100:5);
            if(descending&&result==WarehouseWalk.Result.BLOCKED&&!existingDescent){
                nextPlan=c.world.getTime()+20;landingRetry.put(accessStep,c.world.getTime()+160);accessStep=null;
            }else if(descending&&result==WarehouseWalk.Result.ARRIVED){unreachable.clear();accessStep=null;}
            travelingToSite=descending=existingDescent=false;return;
        }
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
            if (result==WarehouseWalk.Result.WALKING){
                if(walk.planning())farm.buildStatus("Рассчитываю подход • "+walk.expanded()+" узлов",Math.max(0,(int)farm.total()-pending.size()));
                return;
            }
            if (result==WarehouseWalk.Result.BLOCKED) {
                if (walk.failure().contains("вмешательство")) {yieldMovement(c);return;}
                farm.log("BUILD_ROUTE_BLOCKED "+job+" approach="+attempt.approach()+" reason="+walk.failure());
                if(clearingRoute.isEmpty())unreachable.add(attempt);
                else unreachable.addAll(clearingRoute);
                approachBlocked=true;
                farm.log("BUILD_ROUTE_GROUP elapsed="+(c.world.getTime()-routeStarted)+" targets="+Math.max(1,clearingRoute.size())+" feet="+c.player.getBlockPos().toShortString());
                if(c.world.getTime()>=pitRetry&&walk.beginPitEscape(c)){escapingPit=true;farm.buildStatus("Выхожу из ямы",0);}
            }
            clearingRoute=List.of();walking=false;job=null;return;
        }
        if (walk.manualInput(c) || c.options.forwardKey.isPressed()) {yieldMovement(c);return;}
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
                if (breaking(job)){c.interactionManager.cancelBlockBreaking();farm.buildDrop(job.pos(),before);}
                retries.remove(job);cooldowns.remove(job);
                if(!accessMining){refresh(c,ground(job));approachBlocked=false;}
                accessMining=false;checking=false;job=null;unreachable.clear();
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
            unreachable.clear();accessMining=false;checking=false;job=null;return;
        }
        if (!breaking(job)) return;
        var state=c.world.getBlockState(job.pos());
        var hit=WarehouseWalk.visible(c,c.player.getEyePos(),job.pos());
        if (!state.equals(before) || hit==null || (accessMining?!safeDescentBlock(c,job.pos()):!siteError(c,farm.config(),zone,job.pos()).isEmpty())) {interrupt(c);return;}
        c.interactionManager.updateBlockBreakingProgress(job.pos(),hit.getSide());
    }
}
