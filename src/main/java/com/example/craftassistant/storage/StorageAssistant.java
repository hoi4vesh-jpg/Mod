package com.example.craftassistant.storage;

import com.example.craftassistant.automation.CraftAutomation;
import com.example.craftassistant.data.RecipeDefinition;
import com.example.craftassistant.data.RecipeStore;
import net.minecraft.block.BarrelBlock;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.item.PickaxeItem;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.*;

public final class StorageAssistant {
    public enum Source { INVENTORY, PICKAXE, DIRTY, AUTO }
    private enum Stage { CHOOSE, OPEN, TRANSFER, WAIT, CLOSE, COMPRESS, PAUSE, WALK, SURVEY, TABLE }
    private final StorageConfig config=new StorageConfig();
    private final RecipeStore store;
    private final WarehouseWalk walk=new WarehouseWalk();
    private final CraftAutomation compressor;
    private final Set<BlockPos> exhausted=new HashSet<>();
    private final Set<BlockPos> audited=new HashSet<>();
    private final Set<BlockPos> deferredAudits=new HashSet<>();
    private boolean auditIncomplete;
    private boolean auditing,fallbackDeposit;
    private int movedCount;
    private String previousPause="";
    private final Set<BlockPos> blockedDestinations=new HashSet<>();
    private final Map<BlockPos,Set<String>> rejectedItems=new HashMap<>();
    private final Map<BlockPos,AutoLayout.Chest> observations=new LinkedHashMap<>();
    private final Set<BlockPos> autoTargets=new HashSet<>(), machineOutputs=new HashSet<>(), protectedMachines=new HashSet<>();
    private final Map<BlockPos,BlockPos> observedHalves=new HashMap<>();
    private final Set<Long> scannedChunks=new HashSet<>();
    private final Set<BlockPos> machineInputs=new HashSet<>();
    private final Map<BlockPos,List<ItemStack>> snapshots=new HashMap<>();
    private final Map<BlockPos,Integer> consolidationRanks=new HashMap<>();
    private final Set<String> failedPairs=new HashSet<>();
    private record Consolidation(BlockPos from,BlockPos to,String key,StorageRules.Category category){}
    private Consolidation consolidation;
    private boolean carryingConsolidation;
    private long consolidationRemaining;
    private boolean exchangeDeposit, temporaryDeposit;
    private final Set<BlockPos> temporaryUsed=new HashSet<>(),temporaryBuffers=new HashSet<>();
    private StorageConfig.Zone jobZone;
    private BlockPos currentTarget;
    private String purpose="";
    public StorageConfig.Zone jobZone(){return hasJob()?jobZone:null;}
    public BlockPos target(){return hasJob()?currentTarget:null;}
    public String purpose(){return purpose;}
    private void aim(BlockPos target,String action){
        currentTarget=target;purpose=action;
        if(target!=null)log("TARGET action="+action+" xyz="+target.toShortString());
    }
    public StorageRules.Category categoryAt(BlockPos pos){return config.destination(scope,pos);}
    public boolean temporaryAt(BlockPos pos){return temporaryBuffers.contains(pos)||observedHalves.entrySet().stream().anyMatch(e->e.getValue().equals(pos)&&temporaryBuffers.contains(e.getKey()));}
    private boolean navigationEnabled(){return config.walk()||source==Source.AUTO;}
    public boolean showProgress(MinecraftClient c){return source==Source.AUTO&&scope.equals(StorageConfig.scope(c))&&hasJob();}
    public int surveyedCount(){return observations.size();}
    public int discoveredCount(){return autoTargets.size();}
    public boolean layoutReady(){return surveyDone;}
    public Map<BlockPos,Integer> surveyColors(){var result=new HashMap<BlockPos,Integer>();for(var pos:autoTargets){var cat=surveyDone?config.destination(scope,pos):null;int color=cat!=null?cat.color():surveyDone&&config.dirty(scope,pos)?0xFFAA44:observations.containsKey(pos)?0x66CCAA:0xF5D34C;result.put(pos,color);var other=observedHalves.get(pos);if(other!=null)result.put(other,color);}return result;}
    private Comparator<BlockPos> sweepOrder(){var zones=jobZone==null?List.<StorageConfig.Zone>of():List.of(jobZone);int x=zones.stream().mapToInt(StorageConfig.Zone::minX).min().orElse(0),z=zones.stream().mapToInt(StorageConfig.Zone::minZ).min().orElse(0);return Comparator.comparing(p->new SurveyOrder.Cell(p.getX(),p.getY(),p.getZ()),SurveyOrder.fromCorner(x,z));}
    private boolean suspended;
    private long openSerial;
    private Object cacheWorld;
    private final TimedCache<BlockPos,List<ItemStack>> memory=new TimedCache<>(System::currentTimeMillis);
    public boolean suspended(){return suspended;}
    public boolean hasJob(){return active||suspended;}
    public int cacheSize(){return memory.size();}
    public void resetMemory(MinecraftClient c){if(hasJob())stop(c);memory.clear();log("CACHE_RESET");}
    public void resume(MinecraftClient c){
        if(com.example.craftassistant.CraftAssistantClient.FARM.hasJob())return;
        if(!hasJob()||!scope.equals(StorageConfig.scope(c))||com.example.craftassistant.CraftAssistantClient.AUTOMATION.isActive()||com.example.craftassistant.CraftAssistantClient.QUICK_AUTOMATION.isActive())return;
        if(active&&stage!=Stage.PAUSE){c.setScreen(null);return;}
        suspended=false;active=true;noProgress=0;surveyRetry.clear();routeRetry.clear();surveyWaitUntil=0;rejectedItems.clear();deferredAudits.clear();stage=Stage.CHOOSE;delay=2;previousPause="";c.setScreen(null);say(c,"Продолжаю сохранённую задачу.");
    }
    private boolean surveying, surveyDone;
    private boolean surveyRoute;
    private final Map<BlockPos,Long> surveyRetry=new HashMap<>(),routeRetry=new HashMap<>();
    private String reportedPlan="";
    private List<BlockPos> walkingTargets=List.of();
    private long surveyWaitUntil;
    private int noProgress, sessionFailures;
    private int surveySettle;
    private final Set<String> failedCompression=new HashSet<>();
    private Source source;
    private Stage stage;
    private String scope="",status="Ожидание";
    private boolean active,pickaxe,deposit,sourceMoved,pickaxeDone;
    private int delay,slotIndex,pendingSlot;
    private long before;
    private ItemStack pending=ItemStack.EMPTY;
    private BlockPos position;
    private ScreenHandler owned;
    private StorageRules.Category category;
    private String compressionId="";
    private BlockPos tableTarget;
    private List<BlockPos> tableCache=List.of();
    private BlockPos tableScanOrigin;
    private long tableScanTime;
    private final Set<BlockPos> badTables=new HashSet<>(), goodTables=new HashSet<>();
    private List<BlockPos> tableRouteTargets=List.of();
    private RecipeDefinition compressionRecipe;
    private long compressionLimit;
    private int compressionIdle;
    private String lastCompressionStatus="";
    public List<Vec3d> routePreview(){return walk.preview();}
    public StorageAssistant(RecipeStore store) { this.store=store; compressor=new CraftAutomation(store); }
    public StorageConfig config() { return config; }
    public boolean active() { return active; }
    public String status() { return status; }
    public static boolean container(MinecraftClient c,BlockPos pos) {
        if(c.world==null || pos==null) return false;
        var block=c.world.getBlockState(pos).getBlock();
        return block instanceof ChestBlock || block instanceof BarrelBlock || block instanceof ShulkerBoxBlock;
    }
    public static StorageRules.Category category(ItemStack stack) {
        // Tagged server variants take priority over the underlying vanilla item.
        // Vanilla NBT is indistinguishable from server NBT in the general case.
        if(stack.isEmpty()) return null;
        Identifier id=Registries.ITEM.getId(stack.getItem());
        if(stack.hasNbt())return StorageRules.classify(id.getPath(),true);
        if(!"minecraft".equals(id.getNamespace())) return null;
        if(stack.isIn(ItemTags.FLOWERS) || stack.isIn(ItemTags.SAPLINGS) || stack.isIn(ItemTags.LEAVES))
            return StorageRules.Category.PLANTS;
        if(stack.isIn(ItemTags.LOGS) || stack.isIn(ItemTags.PLANKS)) return StorageRules.Category.WOOD;
        StorageRules.Category result=StorageRules.classify(id.getPath());
        if(stack.getMaxCount()<2 && !StorageRules.allowsUnstackable(result)) return null;
        return result==StorageRules.Category.OTHER && stack.getItem().isFood() ? StorageRules.Category.FOOD : result;
    }
    private StorageRules.Category routingCategory(ItemStack stack){
        var cat=category(stack);if(cat==null)return null;
        if(source!=Source.AUTO&&!config.hasDestination(scope,cat)){
            var legacy=StorageRules.legacy(cat,Registries.ITEM.getId(stack.getItem()).getPath());
            if(config.hasDestination(scope,legacy))return legacy;
        }
        return cat;
    }
    public void start(MinecraftClient c,Source selected) {
        if(com.example.craftassistant.CraftAssistantClient.FARM.hasJob())return;
        com.example.craftassistant.farm.FarmEdit.stop();
        if(c.player==null || c.world==null || StorageConfig.scope(c).isEmpty()) return;
        if(hasJob()&&source==selected&&scope.equals(StorageConfig.scope(c))){resume(c);return;}
        stop(c); source=selected; scope=StorageConfig.scope(c);
        timedTicks=0;peakNanos=0;peakAuditNanos=0;slowLogAt=System.nanoTime()-500_000_000L;
        jobZone=selected==Source.AUTO?config.selected(scope,c.player.getBlockPos()):null;
        aim(null,"");
        if(selected==Source.AUTO){
            if(jobZone==null){say(c,"Сначала выдели автозону.");return;}
            if(jobZone.distanceSquared(c.player.getBlockPos())>4096){say(c,"Подойди к складу: "+jobZone.corners());return;}
            // A new audit must see edits, replacement chests and external transfers.
            memory.clear();
            log("AUTO_ZONE bounds="+jobZone.corners()+" extra="+jobZone.added().size()+" holes="+jobZone.removed().size()+" player="+c.player.getBlockPos());
        }
        if(cacheWorld!=c.world){memory.clear();cacheWorld=c.world;}
        exhausted.clear();audited.clear();deferredAudits.clear();blockedDestinations.clear();failedCompression.clear();badTables.clear();goodTables.clear();tableRouteTargets=List.of();tableCache=List.of();tableScanOrigin=null;tableTarget=null;compressionRecipe=null;
        movedCount=0;previousPause="";auditing=false;fallbackDeposit=false;
        rejectedItems.clear();observations.clear();autoTargets.clear();machineOutputs.clear();protectedMachines.clear();machineInputs.clear();snapshots.clear();temporaryUsed.clear();temporaryBuffers.clear();temporaryDeposit=false;consolidationRanks.clear();failedPairs.clear();consolidation=null;carryingConsolidation=false;observedHalves.clear();scannedChunks.clear();surveying=false;surveyDone=false;surveyRoute=false;surveyRetry.clear();routeRetry.clear();walkingTargets=List.of();surveyWaitUntil=0;noProgress=0;
        pickaxeDone=false;active=true;stage=Stage.CHOOSE;delay=4;
        say(c,jobZone==null?"Сортировка запущена: "+selected+".":"Проверяю склад "+jobZone.corners());
        c.setScreen(null);
    }
    public void stop(MinecraftClient c) {
        auditPass=null;
        walk.stop(c);
        if(compressor.isActive()) compressor.stop(c);
        if(c.player!=null && owned!=null && c.player.currentScreenHandler==owned && owned.getCursorStack().isEmpty())
            c.player.closeHandledScreen();
        if(position!=null&&owned!=null&&c.world!=null)memory.remove(canonical(c,position));
        if(!temporaryBuffers.isEmpty())log("BUFFER_UNRESOLVED "+temporaryBuffers);
        if(active) log("STOP moved="+movedCount+" status="+status);
        owned=null;active=false;suspended=false;compressionRecipe=null;tableTarget=null;status="Остановлено";
    }
    private void say(MinecraftClient c,String text) {
        status=text;log(text);if(c.player!=null)c.player.sendMessage(Text.literal("[Storage Assistant] "+text),false);
    }
    private void log(String message){
        try {
            var dir=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir();
            java.nio.file.Files.createDirectories(dir);
            com.example.craftassistant.diagnostics.DiagnosticTrace.append(dir.resolve("craft-assistant-storage.log"),
                java.time.LocalDateTime.now()+" "+message+"\n",2L*1024*1024);
        } catch(Exception error){org.slf4j.LoggerFactory.getLogger("Craft Assistant").warn("Storage diagnostic write failed",error);}
    }
    private void pause(MinecraftClient c,String text) {
        auditPass=null;
        walk.stop(c);
        if(surveying&&position!=null){surveyRetry.put(position,System.currentTimeMillis()+10000);log("SURVEY_RETRY pos="+position+" reason="+text);}
        surveying=false;
        if(stage==Stage.TABLE){compressionRecipe=null;failedCompression.add(compressionId);tableTarget=null;}
        if(position!=null&&owned!=null){var key=canonical(c,position);memory.remove(key);snapshots.remove(key);if(!surveyDone)observations.remove(key);}
        if(owned!=null && c.player.currentScreenHandler==owned && owned.getCursorStack().isEmpty()) c.player.closeHandledScreen();
        owned=null;stage=Stage.PAUSE;delay=60;
        if(++noProgress>=4){active=false;suspended=true;say(c,"Пауза: нет прогресса. "+text+" F7 — Продолжить.");return;}
        if(!text.equals(previousPause)){previousPause=text;say(c,text);}else status=text;
    }
    // These indexes are valid only within one client tick. No cached decision authorizes a click.
    private final Map<StorageRules.Category,List<BlockPos>> localDestinations=new EnumMap<>(StorageRules.Category.class);
    private final Map<StorageRules.Category,List<BlockPos>> targetCache=new EnumMap<>(StorageRules.Category.class);
    private boolean destinationsReady;
    private AuditPass<BlockPos> auditPass;
    private Set<StorageRules.Category> waitingAfterAudit=Set.of();
    private void indexDestinations(){
        if(destinationsReady)return;
        for(var pos:observations.keySet()){
            if(!allowedArea(pos))continue;
            var cat=config.destination(scope,pos);
            if(cat!=null)localDestinations.computeIfAbsent(cat,k->new ArrayList<>()).add(pos);
            var other=observedHalves.get(pos);
            if(other!=null&&allowedArea(other)){
                var right=config.destination(scope,other);
                if(right!=null&&right!=cat)localDestinations.computeIfAbsent(right,k->new ArrayList<>()).add(other);
            }
        }
        destinationsReady=true;
    }
    private boolean eligible(ItemStack stack) {
        var cat=routingCategory(stack);
        if(cat==null)return false;
        if(source==Source.AUTO){
            indexDestinations();
            return localDestinations.containsKey(cat);
        }
        return config.hasDestination(scope,cat)||(StorageRules.allowsReserve(cat)&&config.fallback());
    }
    private long count(MinecraftClient c,ItemStack wanted) {
        long n=0;for(int i=0;i<36;i++){var s=c.player.getInventory().getStack(i);if(ItemStack.canCombine(s,wanted)) n+=s.getCount();}return n;
    }
    private long inventoryCapacity(MinecraftClient c,ItemStack wanted){
        long n=0;for(int i=0;i<36;i++){var stack=c.player.getInventory().getStack(i);if(stack.isEmpty())n+=wanted.getMaxCount();else if(ItemStack.canCombine(stack,wanted))n+=Math.max(0,stack.getMaxCount()-stack.getCount());}return n;
    }
    private boolean space(MinecraftClient c,ItemStack wanted) {
        for(int i=0;i<36;i++){var s=c.player.getInventory().getStack(i);
            if(s.isEmpty() || (ItemStack.canCombine(s,wanted)&&s.getCount()<s.getMaxCount()))return true;}return false;
    }
    public static BlockPos otherChestHalf(MinecraftClient c,BlockPos pos){
        var state=c.world.getBlockState(pos);
        if(state.getBlock() instanceof ChestBlock && state.get(ChestBlock.CHEST_TYPE)!=net.minecraft.block.enums.ChestType.SINGLE)
            return pos.offset(ChestBlock.getFacing(state));
        return null;
    }
    private boolean compatibleChest(MinecraftClient c,BlockPos pos){
        if(config.excluded(scope,pos)||com.example.craftassistant.CraftAssistantClient.FARM.config().reserved(scope,pos))return false;
        BlockPos other=otherChestHalf(c,pos);
        if(other==null)return true;
        if(source==Source.AUTO&&!inAutoZone(other))return false;
        if(config.excluded(scope,other)||com.example.craftassistant.CraftAssistantClient.FARM.config().reserved(scope,other))return false;
        if(!c.world.isChunkLoaded(other)||!container(c,other))return false;
        // A double chest with conflicting explicit categories must not be used.
        var left=config.destination(scope,pos);var right=config.destination(scope,other);
        return (left==null||right==null||left==right)
            && !(config.dirty(scope,pos)&&right!=null)
            && !(config.dirty(scope,other)&&left!=null);
    }
    private BlockHitResult chestHit(MinecraftClient c,BlockPos pos){
        var hit=WarehouseWalk.visible(c,c.player.getEyePos(),pos);
        if(hit!=null)return hit;
        var other=otherChestHalf(c,pos);
        return other==null?null:WarehouseWalk.visible(c,c.player.getEyePos(),other);
    }
    private boolean reach(MinecraftClient c,BlockPos pos) {
        return container(c,pos) && compatibleChest(c,pos) && chestHit(c,pos)!=null;
    }
    private List<BlockPos> nearby(MinecraftClient c,StorageRules.Category cat) {
        if(source==Source.AUTO)return warehouseTargets(c,cat).stream().filter(p->reach(c,p))
            .sorted(Comparator.comparingDouble(p->c.player.squaredDistanceTo(Vec3d.ofCenter(p)))).toList();
        Set<BlockPos> out=new HashSet<>();
        for(var p:config.points(scope)) if(!p.dirty()&&p.category()==cat&&reach(c,p.pos()))out.add(p.pos());
        if(config.zones(scope).stream().anyMatch(z->!z.dirty()&&!z.automatic()&&z.category()==cat)) {
            BlockPos center=c.player.getBlockPos();
            for(int x=-5;x<=5;x++)for(int y=-5;y<=5;y++)for(int z=-5;z<=5;z++){
                BlockPos pos=center.add(x,y,z);
                if(reach(c,pos)&&config.destination(scope,pos)==cat)out.add(pos.toImmutable());
            }
        }
        return out.stream().filter(p->allowedArea(p)&&!blockedDestinations.contains(p)&&config.destination(scope,p)==cat)
            .sorted(Comparator.comparingDouble(p->c.player.squaredDistanceTo(Vec3d.ofCenter(p)))).toList();
    }
    private boolean walkFor(MinecraftClient c,List<BlockPos> targets,String reason){
        if(!walkTo(c,targets))return false;
        aim(currentTarget,reason);return true;
    }
    private boolean walkTo(MinecraftClient c,List<BlockPos> points){
        if(!navigationEnabled()||points.isEmpty())return false;
        long now=System.currentTimeMillis();
        var candidates=points.stream().distinct().filter(this::allowedArea).filter(p->routeRetry.getOrDefault(p,0L)<=now).toList();
        if(candidates.isEmpty())return false;
        var loaded=candidates.stream().filter(p->c.world.isChunkLoaded(p)&&container(c,p)&&compatibleChest(c,p)).toList();
        var approaches=new LinkedHashSet<BlockPos>(loaded);
        for(var p:loaded){var other=otherChestHalf(c,p);if(other!=null)approaches.add(other);}
        if(!approaches.isEmpty()){
            if(!walk.begin(c,new ArrayList<>(approaches)))return false;
            walkingTargets=List.copyOf(loaded);
        }else{
            if(source==Source.AUTO)return false;
            var target=candidates.stream().filter(p->!c.world.isChunkLoaded(p)).min(Comparator.comparingDouble(p->c.player.squaredDistanceTo(Vec3d.ofCenter(p)))).orElse(null);
            if(target==null||!walk.beginToward(c,target))return false;
            walkingTargets=List.of(target);
        }
        surveyRoute=source==Source.AUTO&&!surveyDone;
        aim(walkingTargets.stream().min(Comparator.comparingDouble(p->c.player.squaredDistanceTo(Vec3d.ofCenter(p)))).orElseThrow(),surveyRoute?"Проверка сундука":"Маршрут к сундуку");
        stage=Stage.WALK;status="Строю маршрут к контейнерам.";log("ROUTE_SEARCH targets="+walkingTargets.size()+" player="+c.player.getBlockPos());return true;
    }
    private List<BlockPos> warehouseTargets(MinecraftClient c,StorageRules.Category cat){
        return targetCache.computeIfAbsent(cat,key->findTargets(c,key));
    }
    private List<BlockPos> findTargets(MinecraftClient c,StorageRules.Category cat){
        if(source==Source.AUTO){
            indexDestinations();
            return localDestinations.getOrDefault(cat,List.of()).stream()
                .filter(p->!blockedDestinations.contains(p)&&c.world.isChunkLoaded(p)&&container(c,p)&&compatibleChest(c,p)).toList();
        }
        Set<BlockPos> points=new HashSet<>();
        for(var p:config.points(scope)) if(!p.dirty()&&p.category()==cat)points.add(p.pos());
        points.addAll(ZoneDiscovery.find(c,config.zones(scope).stream().filter(z->!z.dirty()&&!z.automatic()&&z.category()==cat).toList()).containers());
        return points.stream().filter(p->allowedArea(p)&&!blockedDestinations.contains(p)&&config.destination(scope,p)==cat
            && (!c.world.isChunkLoaded(p)||container(c,p)&&compatibleChest(c,p))).map(p->c.world.isChunkLoaded(p)&&config.destination(scope,canonical(c,p))==cat?canonical(c,p):p).distinct().toList();
    }
    private boolean allowedArea(BlockPos pos){return !config.excluded(scope,pos)&&!com.example.craftassistant.CraftAssistantClient.FARM.config().reserved(scope,pos)&&(source!=Source.AUTO||inAutoZone(pos)&&!protectedMachines.contains(pos)&&(!surveyDone||observations.containsKey(snapshotKey(pos))));}
    private boolean openBlock(MinecraftClient c,BlockPos pos,boolean output,StorageRules.Category cat) {
        return openBlock(c,pos,output,cat,false,false);
    }
    private boolean openBlock(MinecraftClient c,BlockPos pos,boolean output,StorageRules.Category cat,boolean audit,boolean reserve) {
        if(c.currentScreen!=null || c.player.currentScreenHandler!=c.player.playerScreenHandler || !allowedArea(pos)|| !reach(c,pos))return false;
        aim(pos,source==Source.AUTO&&!surveyDone?"Инвентаризация":output?"Выгрузка • "+(cat==null?"резерв":cat.label):audit?"Проверка содержимого":"Забрать предметы");
        position=pos;deposit=output;category=cat;pickaxe=false;owned=null;slotIndex=0;sourceMoved=false;
        auditing=audit;fallbackDeposit=reserve;auditIncomplete=false;exchangeDeposit=false;temporaryDeposit=false;sessionFailures=0;
        BlockHitResult hit=chestHit(c,pos);
        if(hit==null)return false;
        openSerial=InventorySync.serial();
        c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,hit);
        stage=Stage.OPEN;delay=60;return true;
    }
    private void openPickaxe(MinecraftClient c) {
        if(!store.hasPickaxeStorage() || !(c.player.getMainHandStack().getItem() instanceof PickaxeItem)) {
            pause(c,"Возьми кирку и запомни её хранилище в настройках Craft Assistant.");return;
        }
        openSerial=InventorySync.serial();
        boolean sneak=c.player.isSneaking();
        if(!sneak)c.player.networkHandler.sendPacket(new ClientCommandC2SPacket(c.player,ClientCommandC2SPacket.Mode.PRESS_SHIFT_KEY));
        try { c.interactionManager.interactItem(c.player,Hand.MAIN_HAND); }
        finally { if(!sneak)c.player.networkHandler.sendPacket(new ClientCommandC2SPacket(c.player,ClientCommandC2SPacket.Mode.RELEASE_SHIFT_KEY)); }
        aim(null,"Хранилище кирки");
        pickaxe=true;deposit=false;position=null;owned=null;slotIndex=0;sourceMoved=false;auditing=false;fallbackDeposit=false;temporaryDeposit=false;sessionFailures=0;stage=Stage.OPEN;delay=60;
    }
    private int slots(ScreenHandler h) {
        if(h instanceof GenericContainerScreenHandler g)return g.getRows()*9;
        if(h instanceof ShulkerBoxScreenHandler)return 27;
        return 0;
    }
    private boolean validOpen(MinecraftClient c,ScreenHandler h) {
        if(pickaxe) return h instanceof GenericContainerScreenHandler g && c.currentScreen instanceof GenericContainerScreen screen
            && store.matchesPickaxeStorage(screen.getTitle().getString(),g.getRows());
        if(!container(c,position)||!compatibleChest(c,position)||!allowedArea(position))return false;
        if(surveying)return autoTargets.contains(position)&&slots(h)>0;
        if(temporaryDeposit)return allowedArea(position)&&config.generated(scope,position)&&config.destination(scope,position)!=null&&!machineInputs.contains(position)&&!machineOutputs.contains(position)&&slots(h)>0;
        if(consolidation!=null&&!deposit&&position.equals(consolidation.from()))return allowedArea(position)&&config.destination(scope,position)==consolidation.category()&&slots(h)>0;
        if(fallbackDeposit){if(!config.fallback()||!config.unassigned(scope,position))return false;
            BlockPos other=otherChestHalf(c,position);
            if(other!=null&&!config.unassigned(scope,other))return false;}
        else if(deposit && config.destination(scope,position)!=category)return false;
        if(auditing){if(config.destination(scope,position)!=category)return false;}
        else if(!deposit && !config.dirty(scope,position))return false;
        var block=c.world.getBlockState(position).getBlock();
        return block instanceof ShulkerBoxBlock ? h instanceof ShulkerBoxScreenHandler : h instanceof GenericContainerScreenHandler;
    }
    private List<BlockPos> nearbyTables(MinecraftClient c,int radius){
        var points=new ArrayList<BlockPos>();BlockPos center=c.player.getBlockPos();
        for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++)for(int y=-Math.min(12,radius);y<=Math.min(12,radius);y++){
            BlockPos pos=center.add(x,y,z);
            if(c.world.isChunkLoaded(pos)&&c.world.getBlockState(pos).getBlock() instanceof net.minecraft.block.CraftingTableBlock)
                points.add(pos.toImmutable());
        }
        return points;
    }
    private boolean hasVisibleTable(MinecraftClient c){
        return nearbyTables(c,5).stream().anyMatch(p->WarehouseWalk.visible(c,c.player.getEyePos(),p)!=null);
    }
    private List<BlockPos> tables(MinecraftClient c){
        long now=System.currentTimeMillis();BlockPos here=c.player.getBlockPos();
        if(tableScanOrigin==null||here.getManhattanDistance(tableScanOrigin)>12||now-tableScanTime>15000){
            tableCache=nearbyTables(c,32);tableScanOrigin=here;tableScanTime=now;
        }
        return tableCache.stream().filter(p->source!=Source.AUTO||jobZone.distanceSquared(p)<=25).filter(p->!badTables.contains(p)&&c.world.isChunkLoaded(p)
            &&c.world.getBlockState(p).getBlock() instanceof net.minecraft.block.CraftingTableBlock)
            .sorted(Comparator.<BlockPos>comparingInt(p->goodTables.contains(p)?0:1).thenComparingDouble(p->c.player.squaredDistanceTo(Vec3d.ofCenter(p)))).toList();
    }
    private boolean seekTable(MinecraftClient c){
        if(compressionRecipe==null)return false;
        var candidates=tables(c);
        if(tableTarget!=null&&!candidates.contains(tableTarget))tableTarget=null;
        if(tableTarget!=null&&openTable(c,tableTarget))return true;
        for(var pos:candidates)if(openTable(c,pos))return true;
        if(navigationEnabled()&&!candidates.isEmpty()&&walk.begin(c,candidates)){
            aim(candidates.get(0),"Сжатие • верстак");
            tableRouteTargets=List.copyOf(candidates);tableTarget=null;surveyRoute=false;stage=Stage.WALK;
            status="Иду к доступному верстаку";log("TABLE_ROUTE candidates="+candidates.size());return true;
        }
        log("TABLE_UNREACHABLE candidates="+candidates.size());
        failedCompression.add(compressionId);compressionRecipe=null;tableTarget=null;return false;
    }
    private boolean openTable(MinecraftClient c,BlockPos pos){
        if(!c.world.isChunkLoaded(pos)||!(c.world.getBlockState(pos).getBlock() instanceof net.minecraft.block.CraftingTableBlock))return false;
        var hit=WarehouseWalk.visible(c,c.player.getEyePos(),pos);
        if(hit==null||c.currentScreen!=null||c.player.currentScreenHandler!=c.player.playerScreenHandler)return false;
        tableTarget=pos;
        var aim=hit.getPos().subtract(c.player.getEyePos());
        c.player.setYaw((float)Math.toDegrees(Math.atan2(-aim.x,aim.z)));
        c.player.setPitch((float)-Math.toDegrees(Math.atan2(aim.y,Math.hypot(aim.x,aim.z))));
        c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,hit);
        stage=Stage.TABLE;delay=40;status="Открываю верстак";log("TABLE_OPEN pos="+pos);return true;
    }
    private boolean compress(MinecraftClient c) {
        if(!config.compress())return false;
        for(int i=0;i<36;i++) {
            ItemStack stack=c.player.getInventory().getStack(i);
            if(stack.hasNbt()||routingCategory(stack)==null||stack.getMaxCount()<2||protectedPlayerSlot(c,i,stack))continue;
            String id=Registries.ITEM.getId(stack.getItem()).getPath(), out=StorageRules.compressed(id,stack.hasNbt());
            if(out==null||failedCompression.contains(id)||count(c,stack)<9)continue;
            // Do not let the recipe identity merge an unapproved server variant.
            boolean unsafe=false;
            for(int j=0;j<36;j++){ItemStack other=c.player.getInventory().getStack(j);
                if(RecipeStore.matches(other,stack)&&!ItemStack.canCombine(other,stack)){unsafe=true;break;}}
            if(unsafe)continue;
            ItemStack output=new ItemStack(Registries.ITEM.get(new Identifier("minecraft",out)));
            if(!eligible(output))continue;
            // Keep at least a complete first output batch in free/merge capacity.
            if(inventoryCapacity(c,output)<Math.min(64,count(c,stack)/9))continue;
            List<RecipeDefinition.Ingredient> ingredients=new ArrayList<>();
            for(int cell=0;cell<9;cell++)ingredients.add(new RecipeDefinition.Ingredient(cell,new ItemStack(stack.getItem())));
            compressionId=id;
            compressionRecipe=new RecipeDefinition(output.getName().getString(),"storage",0,output,ingredients);
            compressionLimit=Math.min(count(c,stack)/9,inventoryCapacity(c,output));
            if(seekTable(c))return true;
            failedCompression.add(id);
        }
        return false;
    }
    private boolean protectedPlayerSlot(MinecraftClient c,int inventoryIndex,ItemStack stack){
        if(inventoryIndex==c.player.getInventory().selectedSlot&&stack.getMaxCount()<2)return true;
        var cat=routingCategory(stack);
        return inventoryIndex<9 && StorageRules.protectHotbar(cat);
    }
    private List<BlockPos> reserves(MinecraftClient c){
        if(!config.fallback()||source==Source.AUTO)return List.of();
        var out=new ArrayList<BlockPos>();BlockPos center=c.player.getBlockPos();
        for(int x=-5;x<=5;x++)for(int y=-5;y<=5;y++)for(int z=-5;z<=5;z++){
            BlockPos pos=center.add(x,y,z);
            if(config.unassigned(scope,pos)&&!blockedDestinations.contains(pos)&&reach(c,pos))out.add(pos.toImmutable());
        }
        out.sort(Comparator.comparingDouble(p->c.player.squaredDistanceTo(Vec3d.ofCenter(p))));
        return out;
    }
    private BlockPos snapshotKey(BlockPos pos){
        if(snapshots.containsKey(pos))return pos;
        for(var e:observedHalves.entrySet())if(e.getValue().equals(pos))return e.getKey();
        return pos;
    }
    private BatchPacking.Stack packing(ItemStack stack){return new BatchPacking.Stack(RecipeStore.fingerprint(stack),stack.getCount(),stack.isEmpty()?64:stack.getMaxCount());}
    private List<ItemStack> inventoryBatch(MinecraftClient c,StorageRules.Category cat,BlockPos target){
        var items=new ArrayList<ItemStack>();
        for(int i=0;i<36;i++){var stack=c.player.getInventory().getStack(i);if(routingCategory(stack)==cat&&!protectedPlayerSlot(c,i,stack)&&!rejected(target,stack))items.add(stack);}
        return items;
    }
    private record EstimateKey(BlockPos pos,StorageRules.Category category){}
    private final Map<EstimateKey,Long> estimates=new HashMap<>();
    private long estimateDeposit(MinecraftClient c,BlockPos pos,StorageRules.Category cat){
        return estimates.computeIfAbsent(new EstimateKey(pos,cat),k->calculateDeposit(c,pos,cat));
    }
    private long calculateDeposit(MinecraftClient c,BlockPos pos,StorageRules.Category cat){
        var items=inventoryBatch(c,cat,pos);if(items.isEmpty())return 0;
        var stored=snapshots.get(snapshotKey(pos));if(stored==null)stored=memory.get(snapshotKey(pos));if(stored==null)return 1;
        return BatchPacking.fit(items.stream().map(this::packing).toList(),stored.stream().map(this::packing).toList());
    }
    private record DepositTarget(BlockPos pos,StorageRules.Category cat,long amount){}
    private double visitScore(MinecraftClient c,DepositTarget target){
        var held=inventoryBatch(c,target.cat(),target.pos());long count=held.stream().mapToLong(ItemStack::getCount).sum();double stacks=held.stream().mapToDouble(st->st.getCount()/(double)st.getMaxCount()).sum();
        double fraction=count==0?0:Math.min(1,target.amount()/(double)count);
        double distance=Math.max(0,Math.sqrt(c.player.squaredDistanceTo(Vec3d.ofCenter(target.pos())))-4);
        return VisitPriority.score(target.amount(),stacks*fraction,distance);
    }
    private boolean depositBatch(MinecraftClient c){
        var targets=new ArrayList<DepositTarget>();
        var held=EnumSet.noneOf(StorageRules.Category.class);
        for(int i=0;i<36;i++){
            var stack=c.player.getInventory().getStack(i);
            var cat=routingCategory(stack);
            if(cat!=null&&!protectedPlayerSlot(c,i,stack))held.add(cat);
        }
        for(var cat:held)for(var pos:warehouseTargets(c,cat)){
            long amount=estimateDeposit(c,pos,cat);
            if(amount>0)targets.add(new DepositTarget(pos,cat,amount));
        }
        var priority=new HashMap<DepositTarget,Double>();
        for(var target:targets)priority.put(target,visitScore(c,target));
        targets.sort(Comparator.<DepositTarget>comparingDouble(priority::get).reversed());
        for(var target:targets.stream().limit(12).toList()){
            if(reach(c,target.pos())){if(openBlock(c,target.pos(),true,target.cat()))return true;}
            else if(walkFor(c,List.of(target.pos()),"Выгрузка"))return true;
        }
        return false;
    }
    private static boolean fitsOne(ItemStack item,List<ItemStack> contents){
        if(contents==null)return true;
        for(var slot:contents)if(slot.isEmpty()||slot.getCount()<slot.getMaxCount()&&ItemStack.canCombine(slot,item))return true;
        return false;
    }
    private boolean hasRoomElsewhere(ItemStack stack){
        var c=MinecraftClient.getInstance();
        for(var target:warehouseTargets(c,routingCategory(stack))){
            if(snapshotKey(target).equals(snapshotKey(position))||rejected(target,stack))continue;
            var stored=snapshots.get(snapshotKey(target));
            if(fitsOne(stack,stored))return true;
        }
        return false;
    }
    private boolean wrongContents(BlockPos pos){
        var stored=snapshots.get(snapshotKey(pos));if(stored==null)stored=memory.get(snapshotKey(pos));if(stored==null)return true;
        var cat=config.destination(scope,pos);
        return stored.stream().anyMatch(st->eligible(st)&&routingCategory(st)!=cat);
    }
    private boolean bufferReady(MinecraftClient c,BlockPos pos){
        var stored=snapshots.get(snapshotKey(pos));if(stored==null)return true;
        var cat=config.destination(scope,pos);
        for(var item:stored)if(eligible(item)&&routingCategory(item)!=cat&&space(c,item)){
            for(var target:warehouseTargets(c,routingCategory(item))){
                if(snapshotKey(target).equals(snapshotKey(pos))||rejected(target,item))continue;
                var contents=snapshots.get(snapshotKey(target));
                if(fitsOne(item,contents))return true;
            }
        }
        return false;
    }
    private boolean tryTemporaryBuffer(MinecraftClient c,Set<StorageRules.Category> waiting){
        if(source!=Source.AUTO||!surveyDone||waiting.isEmpty())return false;
        // A temporary buffer only solves a known capacity deadlock, not missing routes.
        boolean deadlock=false;
        for(var entry:snapshots.entrySet()){
            var cat=config.destination(scope,entry.getKey());
            if(!waiting.contains(cat)||!allowedArea(entry.getKey())||machineInputs.contains(entry.getKey()))continue;
            if(entry.getValue().stream().anyMatch(st->eligible(st)&&routingCategory(st)!=cat&&!space(c,st))){deadlock=true;break;}
        }
        if(!deadlock)return false;
        var candidates=new ArrayList<DepositTarget>();
        for(var entry:snapshots.entrySet()){
            BlockPos pos=entry.getKey();var cat=config.destination(scope,pos);
            if(cat==null||!StorageRules.allowsReserve(cat)||waiting.contains(cat)||!allowedArea(pos)||!config.generated(scope,pos)||temporaryUsed.contains(pos)
                ||machineInputs.contains(pos)||machineOutputs.contains(pos)||protectedMachines.contains(pos))continue;
            // Keep at least one empty slot uncommitted in the destination.
            if(entry.getValue().stream().filter(ItemStack::isEmpty).count()<2)continue;
            for(var wanted:waiting){
                if(!StorageRules.allowsReserve(wanted))continue;
                long n=estimateDeposit(c,pos,wanted);
                if(n>0)candidates.add(new DepositTarget(pos,wanted,n));
            }
        }
        candidates.sort(Comparator.<DepositTarget>comparingLong(DepositTarget::amount).reversed()
            .thenComparingDouble(a->c.player.squaredDistanceTo(Vec3d.ofCenter(a.pos()))));
        for(var target:candidates)if(reach(c,target.pos())&&openBlock(c,target.pos(),true,target.cat())){
            temporaryDeposit=true;BlockPos key=snapshotKey(target.pos());temporaryUsed.add(key);temporaryBuffers.add(key);
            audited.remove(key);deferredAudits.remove(key);var other=observedHalves.get(key);
            if(other!=null){audited.remove(other);deferredAudits.remove(other);}
            log("BUFFER_BEGIN pos="+key+" temporaryCategory="+target.cat()+" permanentCategory="+config.destination(scope,key));
            return true;
        }
        return !candidates.isEmpty()&&walkFor(c,List.of(candidates.get(0).pos()),"Временное хранение");
    }
    private double auditValue(MinecraftClient c,BlockPos pos){
        var stored=snapshots.get(snapshotKey(pos));if(stored==null)stored=memory.get(snapshotKey(pos));if(stored==null)return .05;
        var cat=config.destination(scope,pos);
        double stacks=stored.stream().filter(st->eligible(st)&&routingCategory(st)!=cat&&space(c,st)).mapToDouble(st->st.getCount()/(double)st.getMaxCount()).sum();
        return stacks/(1+Math.max(0,Math.sqrt(c.player.squaredDistanceTo(Vec3d.ofCenter(pos)))-4)*.14);
    }
    private boolean auditNext(MinecraftClient c,boolean allowWalk){
        if(!config.audit()&&source!=Source.AUTO)return false;
        var world=c.world;
        if(world==null||c.player==null){auditPass=null;return true;}
        phase="audit";
        if(auditPass==null){
            Set<BlockPos> candidates=new HashSet<>();
            if(source==Source.AUTO){
                indexDestinations();
                for(var group:localDestinations.values())candidates.addAll(group);
            }else{
                for(var cat:StorageRules.Category.values())candidates.addAll(warehouseTargets(c,cat));
                for(var p:config.points(scope))if(!p.dirty()&&world.isChunkLoaded(p.pos())&&container(c,p.pos()))candidates.add(p.pos());
            }
            candidates.removeIf(p->!allowedArea(p)||machineInputs.contains(p)||audited.contains(p)||deferredAudits.contains(p)
                    ||config.destination(scope,p)==null||world.isChunkLoaded(p)&&!container(c,p));
            auditPass=new AuditPass<>(candidates);
        }
        if(!auditPass.advance(pos->{
            if(!wrongContents(pos)){
                audited.add(pos);temporaryBuffers.remove(snapshotKey(pos));
                var other=observedHalves.get(pos);if(other!=null)audited.add(other);
                return -1;
            }
            if((temporaryAt(pos)||source==Source.AUTO)&&!bufferReady(c,pos))return -1;
            return auditValue(c,pos);
        },System::nanoTime)){
            status="Проверяю содержимое • "+auditPass.processed()+"/"+auditPass.size();
            return true;
        }
        Comparator<BlockPos> order=source==Source.AUTO?sweepOrder():Comparator.comparingDouble(p->c.player.squaredDistanceTo(Vec3d.ofCenter(p)));
        Set<BlockPos> temporary=new HashSet<>(temporaryBuffers);
        for(var pos:temporaryBuffers){
            var other=observedHalves.get(pos);
            if(other!=null)temporary.add(other);
        }
        var ordered=auditPass.ordered(temporary,order);
        auditPass=null;
        for(BlockPos pos:ordered)if(reach(c,pos)&&openBlock(c,pos,false,config.destination(scope,pos),true,false))return true;
        return allowWalk && walkFor(c,ordered,"Проверка содержимого");
    }
    private void finish(MinecraftClient c,String text){
        if(!temporaryBuffers.isEmpty()){suspended=true;active=false;say(c,"Пауза: временные буферы ещё не освобождены: "+temporaryBuffers+". F7 — продолжить.");return;}
        long unvisited=config.points(scope).stream().filter(p->allowedArea(p.pos())&&!p.dirty()&&!machineInputs.contains(p.pos())&&!audited.contains(p.pos())).count();
        var remaining=new java.util.EnumMap<StorageRules.Category,Long>(StorageRules.Category.class);
        if(source==Source.AUTO){
            for(var entry:snapshots.entrySet()){
                if(!allowedArea(entry.getKey())||machineInputs.contains(entry.getKey()))continue;
                var assigned=config.destination(scope,entry.getKey());
                for(var st:entry.getValue()){var cat=routingCategory(st);if(cat!=null&&cat!=assigned)remaining.merge(cat,(long)st.getCount(),Long::sum);}
            }
            for(int i=0;i<36;i++){var st=c.player.getInventory().getStack(i);var cat=routingCategory(st);if(cat!=null&&!protectedPlayerSlot(c,i,st))remaining.merge(cat,(long)st.getCount(),Long::sum);}
        }
        if(!remaining.isEmpty())log("SORT_REMAINING items="+remaining);
        active=false;say(c,text+" Переносов предметов: "+movedCount+(remaining.isEmpty()?"":"; не распределено: "+remaining)+
            (config.audit()&&unvisited>0?"; непроверенных отмеченных сундуков: "+unvisited:"")+
            (!deferredAudits.isEmpty()?"; отложенные проверки: "+deferredAudits.size():"")+".");
    }
    private void choose(MinecraftClient c) {
        if(c.currentScreen!=null || c.player.currentScreenHandler!=c.player.playerScreenHandler)return;
        aim(null,"Выбор действия");
        if(auditPass!=null){afterDeposits(c,waitingAfterAudit);return;}
        if(source==Source.AUTO&&!surveyDone){phase="survey";surveyNext(c);return;}
        if(consolidation!=null){continueConsolidation(c);return;}
        if(compressionRecipe!=null&&seekTable(c))return;
        // If compression has no reserved output capacity, normal deposits free inventory first.
        phase="compression";
        if(compress(c))return;
        phase="deposit";
        if(depositBatch(c))return;
        boolean waitingDestination=false;
        Set<StorageRules.Category> unavailableCategories=new HashSet<>();
        for(int i=0;i<36;i++){
            ItemStack stack=c.player.getInventory().getStack(i);
            if(!eligible(stack)||protectedPlayerSlot(c,i,stack))continue;
            var cat=routingCategory(stack);var targets=nearby(c,cat).stream().filter(p->!rejected(p,stack)&&estimateDeposit(c,p,cat)>0).toList();
            if(!targets.isEmpty()&&openBlock(c,targets.get(0),true,cat))return;
            if(StorageRules.allowsReserve(cat)&&!config.hasDestination(scope,cat)){
                var reserve=reserves(c).stream().filter(p->!rejected(p,stack)).toList();
                if(!reserve.isEmpty()){openBlock(c,reserve.get(0),true,cat,false,true);return;}
            }
            waitingDestination=true;unavailableCategories.add(cat);
        }
        if(waitingDestination){
            if(navigationEnabled()) {
                List<BlockPos> targets=new ArrayList<>();
                for(var cat:unavailableCategories) for(var pos:warehouseTargets(c,cat)){
                    boolean useful=false;for(int i=0;i<36;i++){var stack=c.player.getInventory().getStack(i);if(routingCategory(stack)==cat&&!protectedPlayerSlot(c,i,stack)&&!rejected(pos,stack)&&estimateDeposit(c,pos,cat)>0){useful=true;break;}}
                    if(useful)targets.add(pos);
                }
                if(walkFor(c,targets,"Выгрузка"))return;
            }
        }
        waitingAfterAudit=unavailableCategories;
        afterDeposits(c,unavailableCategories);
    }
    private void afterDeposits(MinecraftClient c,Set<StorageRules.Category> waiting){
        long start=System.nanoTime();
        boolean busy=auditNext(c,true);
        peakAuditNanos=Math.max(peakAuditNanos,System.nanoTime()-start);
        if(busy)return;
        phase="sources";
        if(!waiting.isEmpty()){
            if(tryTemporaryBuffer(c,waiting))return;
            pause(c,"Нет свободного доступного назначения или ровного маршрута. Подойди к зоне или освободи сундук.");return;
        }
        if(source==Source.INVENTORY){finish(c,"Доступные контейнеры обработаны.");return;}
        if(source==Source.PICKAXE){
            if(pickaxeDone){finish(c,"Доступные ресурсы кирки отсортированы.");return;}
            openPickaxe(c);return;
        }
        Set<BlockPos> dirtyPoints=new HashSet<>();
        for(var p:config.points(scope))if(p.dirty())dirtyPoints.add(p.pos());
        dirtyPoints.addAll(ZoneDiscovery.find(c,config.zones(scope).stream().filter(StorageConfig.Zone::dirty).toList()).containers());
        var pendingPoints=dirtyPoints.stream().filter(p->allowedArea(p)&&config.dirty(scope,p)&&!exhausted.contains(p)).sorted(Comparator.comparingDouble(p->c.player.squaredDistanceTo(Vec3d.ofCenter(p)))).toList();
        for(var p:pendingPoints)if(reach(c,p)&&openBlock(c,p,false,null))return;
        if(!pendingPoints.isEmpty()){
            if(walkFor(c,pendingPoints.stream().filter(p->!c.world.isChunkLoaded(p)||container(c,p)).toList(),"Забрать предметы"))return;
            pause(c,"Подойди к следующему входному сундуку: ровного маршрута нет.");return;
        }
        phase="consolidation";
        if(source==Source.AUTO&&chooseConsolidation(c))return;
        finish(c,"Грязнульки обработаны.");
    }
    private boolean rejected(BlockPos pos,ItemStack stack){var rejected=rejectedItems.get(pos);return rejected!=null&&!rejected.isEmpty()&&rejected.contains(RecipeStore.fingerprint(stack));}
    private void reject(BlockPos pos,ItemStack stack){
        if(pos!=null){rejectedItems.computeIfAbsent(pos,k->new HashSet<>()).add(RecipeStore.fingerprint(stack));
            var c=MinecraftClient.getInstance();if(c.world!=null){var other=otherChestHalf(c,pos);if(other!=null)rejectedItems.computeIfAbsent(other,k->new HashSet<>()).add(RecipeStore.fingerprint(stack));}}
    }
    private long destinationCapacity(ScreenHandler h,int boundary,ItemStack stack){
        var cells=new ArrayList<CapacityPolicy.Cell>();
        for(int i=0;i<boundary;i++){
            var slot=h.getSlot(i);var existing=slot.getStack();
            cells.add(new CapacityPolicy.Cell(slot.canInsert(stack),existing.isEmpty(),ItemStack.canCombine(existing,stack),existing.getCount(),slot.getMaxItemCount(stack)));
        }
        return CapacityPolicy.capacity(cells);
    }
    private BlockPos canonical(MinecraftClient c,BlockPos p){
        BlockPos other=otherChestHalf(c,p);
        if(other==null)return p;
        return p.asLong()<other.asLong()?p:other;
    }
    private boolean inAutoZone(BlockPos p){return jobZone!=null&&jobZone.contains(p);}
    private int furnaceRole(MinecraftClient c,BlockPos p){
        // Follow hopper output direction from below a chest. Top input is
        // raw material, side input is fuel, unknown networks are protected.
        var first=c.world.getBlockState(p.down());
        int input=0;
        if(first.getBlock() instanceof net.minecraft.block.HopperBlock){
            BlockPos hopper=p.down();Set<BlockPos> seen=new HashSet<>();input=3;
            for(int n=0;n<16&&seen.add(hopper);n++){
                var state=c.world.getBlockState(hopper);
                if(!(state.getBlock() instanceof net.minecraft.block.HopperBlock))break;
                Direction facing=state.get(net.minecraft.block.HopperBlock.FACING);
                BlockPos target=hopper.offset(facing);var next=c.world.getBlockState(target);
                if(next.getBlock() instanceof net.minecraft.block.AbstractFurnaceBlock){input=facing==Direction.DOWN?1:3;break;}
                if(!(next.getBlock() instanceof net.minecraft.block.HopperBlock))break;
                hopper=target;
            }
        }
        // Reverse traversal from a receiving chest through incoming hoppers.
        ArrayDeque<BlockPos> queue=new ArrayDeque<>();Set<BlockPos> visited=new HashSet<>();
        queue.add(p);visited.add(p);boolean output=false,linked=false;
        while(!queue.isEmpty()&&visited.size()<64){
            BlockPos target=queue.removeFirst();
            for(Direction direction:Direction.values()){
                BlockPos hopper=target.offset(direction);
                var state=c.world.getBlockState(hopper);
                if(!(state.getBlock() instanceof net.minecraft.block.HopperBlock)
                    ||!hopper.offset(state.get(net.minecraft.block.HopperBlock.FACING)).equals(target))continue;
                linked=true;
                if(c.world.getBlockState(hopper.up()).getBlock() instanceof net.minecraft.block.AbstractFurnaceBlock)output=true;
                if(visited.add(hopper))queue.addLast(hopper);
            }
        }
        if(output)return input==0?2:3;
        return input!=0?input:linked?3:0;
    }
    private void surveyNext(MinecraftClient c){
        var zones=jobZone==null?List.<StorageConfig.Zone>of():List.of(jobZone);
        if(zones.isEmpty()){finish(c,"Сначала выдели автозону.");return;}
        var discovered=ZoneDiscovery.find(c,zones,scannedChunks);
        for(var p:discovered.containers()){
            BlockPos other=otherChestHalf(c,p);
            if(other!=null&&!inAutoZone(other)){log("SURVEY_SKIP_PARTIAL_DOUBLE "+p);continue;}
            if(!config.excluded(scope,p)&&(other==null||!config.excluded(scope,other))&&compatibleChest(c,p))autoTargets.add(canonical(c,p));
        }
        autoTargets.removeIf(p->c.world.isChunkLoaded(p)&&(!container(c,p)||!compatibleChest(c,p)||!canonical(c,p).equals(p)));
        observations.keySet().retainAll(autoTargets);
        snapshots.keySet().retainAll(autoTargets);
        for(var pos:autoTargets)if(!observations.containsKey(pos)&&c.world.isChunkLoaded(pos)&&container(c,pos)){
            var cached=memory.get(pos);if(cached!=null){recordObservation(c,pos,cached);snapshots.put(pos,cached);log("SURVEY_CACHE pos="+pos);}
        }
        var pendingPoints=autoTargets.stream().filter(p->!observations.containsKey(p)).sorted(sweepOrder()).toList();
        if(!pendingPoints.isEmpty()){
            long now=System.currentTimeMillis();
            var candidates=pendingPoints.stream().filter(p->surveyRetry.getOrDefault(p,0L)<=now).toList();
            // Always inspect all currently accessible containers before computing a new path.
            for(var p:candidates)if(reach(c,p)&&openBlock(c,p,false,null)){surveying=true;return;}
            if(!walk.canStart(c)){status="Инвентаризация: жду опоры и свободного управления";delay=3;return;}
            if(candidates.isEmpty()){
                status="Инвентаризация: повтор недоступных контейнеров";delay=10;
                if(surveyWaitUntil==0)surveyWaitUntil=now+30000;
                if(now>=surveyWaitUntil){surveyWaitUntil=0;pause(c,"Инвентаризация: осталось "+pendingPoints.size()+" контейнеров, нет безопасного прохода.");}
                return;
            }
            // One search for every remaining access point; never stop at the first eight.
            if(walkTo(c,candidates)){surveyWaitUntil=0;return;}
            log("SURVEY_NO_ROUTE targets="+candidates.size()+" player="+c.player.getBlockPos()+" reason="+walk.failure());
            for(var p:candidates)surveyRetry.put(p,now+5000);
            pause(c,"Инвентаризация: нет маршрута к "+pendingPoints.size()+" контейнерам.");return;
        }
        if(discovered.missingChunks()>0){
            aim(discovered.frontier(),"Не загружено");
            suspended=true;active=false;
            say(c,"Часть выбранной зоны не загружена. Подойди ближе и нажми F7 → Продолжить.");return;
        }
        aim(null,"Распределение");
        if(observations.isEmpty()){finish(c,"В автозоне нет доступных контейнеров.");return;}
        var demandStacks=new ArrayList<StockDemand.Stack>();
        for(var entry:snapshots.entrySet()){
            if(machineInputs.contains(entry.getKey())||protectedMachines.contains(entry.getKey()))continue;
            for(var stack:entry.getValue())addDemand(demandStacks,stack);
        }
        for(int i=0;i<36;i++){var stack=c.player.getInventory().getStack(i);if(!protectedPlayerSlot(c,i,stack))addDemand(demandStacks,stack);}
        var totals=new TreeMap<String,Long>();for(var entry:snapshots.entrySet())if(!machineInputs.contains(entry.getKey())&&!protectedMachines.contains(entry.getKey()))for(var stack:entry.getValue())if(routingCategory(stack)!=null)totals.merge(Registries.ITEM.getId(stack.getItem()).toString(),(long)stack.getCount(),Long::sum);
        for(int i=0;i<36;i++){var stack=c.player.getInventory().getStack(i);if(routingCategory(stack)!=null&&!protectedPlayerSlot(c,i,stack))totals.merge(Registries.ITEM.getId(stack.getItem()).toString(),(long)stack.getCount(),Long::sum);}
        log("SURVEY_ITEM_TOTALS "+totals);
        var demand=StockDemand.slots(demandStacks);
        var layout=AutoLayout.plan(new ArrayList<>(observations.values()),demand);
        log("LAYOUT_DEMAND slots="+demand);
        var deficit=AutoLayout.shortages(new ArrayList<>(observations.values()),demand,layout);
        if(!deficit.isEmpty())log("LAYOUT_SHORTAGE slots="+deficit);
        var assignments=new HashMap<BlockPos,StorageRules.Category>();var inputs=new HashSet<BlockPos>();var observed=new HashSet<BlockPos>();
        for(var entry:observations.entrySet()){
            BlockPos pos=entry.getKey(),other=observedHalves.get(pos);
            observed.add(pos);if(other!=null)observed.add(other);
            var cat=layout.get(entry.getValue().id());
            if(cat!=null){assignments.put(pos,cat);if(other!=null)assignments.put(other,cat);}
            if(machineOutputs.contains(pos)||cat==null&&!entry.getValue().stock().isEmpty()&&!protectedMachines.contains(pos)){
                inputs.add(pos);if(other!=null)inputs.add(other);
            }
        }
        config.applyAssignments(scope,assignments,inputs,observed);
        rankConsolidationTargets();
        surveyDone=true;surveying=false;noProgress=0;
        say(c,"Инвентаризация: "+observations.size()+" контейнеров; назначений "+layout.size()+"; источников "+inputs.size()+". Начинаю сортировку."+(deficit.isEmpty()?"":" Не хватает слотов: "+deficit));
    }
    private void addDemand(List<StockDemand.Stack> demand,ItemStack stack){
        var cat=routingCategory(stack);if(cat==null)return;
        demand.add(new StockDemand.Stack(RecipeStore.fingerprint(stack),cat,stack.getCount(),stack.getMaxCount()));
        if(config.compress()&&!stack.hasNbt()&&stack.getCount()>=9){
            String out=StorageRules.compressed(Registries.ITEM.getId(stack.getItem()).getPath(),stack.hasNbt());
            if(out!=null){var output=new ItemStack(Registries.ITEM.get(new Identifier("minecraft",out)));if(routingCategory(output)!=cat)demand.add(new StockDemand.Stack(RecipeStore.fingerprint(output),routingCategory(output),stack.getCount()/9,output.getMaxCount()));}
        }
    }
    private void observe(MinecraftClient c){
        if(owned==null||owned!=c.player.currentScreenHandler||!validOpen(c,owned)||!owned.getCursorStack().isEmpty()){pause(c,"Интерфейс инвентаризации изменился.");return;}
        var items=new ArrayList<ItemStack>();for(int i=0;i<slots(owned);i++)items.add(owned.getSlot(i).getStack().copy());
        recordObservation(c,position,items);noProgress=0;surveyRetry.remove(position);surveyWaitUntil=0;close(c);
    }
    private void recordObservation(MinecraftClient c,BlockPos pos,List<ItemStack> items){
        var counts=new EnumMap<StorageRules.Category,Integer>(StorageRules.Category.class);
        int boundary=items.size(),usable=boundary;
        for(int i=0;i<boundary;i++){
            var stack=items.get(i);var cat=routingCategory(stack);
            if(cat!=null)counts.merge(cat,1,Integer::sum);else if(!stack.isEmpty())usable--;
        }
        BlockPos other=otherChestHalf(c,pos);
        int role=furnaceRole(c,pos);
        if(other!=null){int second=furnaceRole(c,other);if(role==0)role=second;else if(second!=0&&second!=role)role=3;}
        if(other!=null)observedHalves.put(pos,other);
        var fixed=config.manualDestination(scope,pos);
        if(fixed==null&&other!=null)fixed=config.manualDestination(scope,other);
        boolean sourceOnly=config.manualDirty(scope,pos)||(other!=null&&config.manualDirty(scope,other));
        if(role==1){machineInputs.add(pos);if(other!=null)machineInputs.add(other);if(fixed==null&&!sourceOnly){fixed=StorageRules.Category.SMELT;counts.clear();}}
        if(role==2&&fixed==null){sourceOnly=true;machineOutputs.add(pos);
            if(config.compress())for(int k=0;k<boundary;k++){
                ItemStack raw=items.get(k);if(raw.hasNbt()||routingCategory(raw)==null)continue;
                String out=StorageRules.compressed(Registries.ITEM.getId(raw.getItem()).getPath(),raw.hasNbt());
                if(out!=null){var outputCategory=StorageRules.classify(out);if(outputCategory!=routingCategory(raw))counts.merge(outputCategory,1,Integer::sum);}
            }
        }
        if(role==3){sourceOnly=true;fixed=null;counts.clear();protectedMachines.add(pos);if(other!=null)protectedMachines.add(other);}
        observations.put(pos,new AutoLayout.Chest(pos.toShortString(),pos.getX(),pos.getY(),pos.getZ(),usable,counts,fixed,sourceOnly));
        log("SURVEY pos="+pos+" slots="+boundary+" stock="+counts+" machineRole="+role);

    }
    private void saveSnapshot(MinecraftClient c){
        if(slots(owned)==0)return;
        var list=new ArrayList<ItemStack>();
        for(int i=0;i<slots(owned);i++)list.add(owned.getSlot(i).getStack().copy());
        var key=canonical(c,position);var saved=List.copyOf(list);memory.put(key,saved);
        snapshots.put(key,saved);
    }
    private void rankConsolidationTargets(){
        consolidationRanks.clear();
        for(var cat:StorageRules.Category.values()){
            var group=observations.keySet().stream().filter(pos->allowedArea(pos)&&!machineInputs.contains(pos)
                &&!machineOutputs.contains(pos)&&config.destination(scope,pos)==cat).toList();
            var ordered=new ArrayList<>(group);
            ordered.sort(Comparator.<BlockPos>comparingInt(pos->observations.get(pos).stock().getOrDefault(cat,0)).reversed().thenComparingLong(BlockPos::asLong));
            if(ordered.isEmpty())continue;
            BlockPos main=ordered.get(0);
            ordered.sort(Comparator.<BlockPos>comparingInt(pos->pos.equals(main)?0:1)
                .thenComparingInt(pos->pos.getManhattanDistance(main)).thenComparingLong(BlockPos::asLong));
            for(int i=0;i<ordered.size();i++)consolidationRanks.put(ordered.get(i),i);
        }
    }
    private String pairKey(Consolidation move){return move.from().asLong()+":"+move.to().asLong()+":"+move.key();}
    private boolean chooseConsolidation(MinecraftClient c){
        if(!deferredAudits.isEmpty())return false;
        for(var cat:StorageRules.Category.values()){
            var map=new HashMap<String,BlockPos>();var containers=new ArrayList<ConsolidationPolicy.Container>();
            for(var entry:consolidationRanks.entrySet()){
                BlockPos pos=entry.getKey();
                if(config.destination(scope,pos)!=cat||!snapshots.containsKey(pos))continue;
                String id=pos.toShortString();map.put(id,pos);
                var items=snapshots.get(pos).stream().map(stack->new ConsolidationPolicy.Stack(RecipeStore.fingerprint(stack),stack.getCount(),stack.isEmpty()?64:stack.getMaxCount(),routingCategory(stack)==cat&&space(c,stack))).toList();
                containers.add(new ConsolidationPolicy.Container(id,entry.getValue(),items));
            }
            var move=ConsolidationPolicy.choose(containers,m->{
                var from=map.get(m.source());var to=map.get(m.target());
                if(failedPairs.contains(pairKey(new Consolidation(from,to,m.key(),cat))))return false;
                return !rejectedItems.getOrDefault(to,Set.of()).contains(m.key());
            }).orElse(null);
            if(move!=null){
                consolidation=new Consolidation(map.get(move.source()),map.get(move.target()),move.key(),cat);
                carryingConsolidation=false;
                var wanted=snapshots.get(consolidation.from()).stream().filter(st->!st.isEmpty()&&RecipeStore.fingerprint(st).equals(consolidation.key())).findFirst().orElse(ItemStack.EMPTY);
                consolidationRemaining=Math.min(inventoryCapacity(c,wanted),ConsolidationPolicy.capacity(
                    snapshots.get(consolidation.to()).stream().map(st->new ConsolidationPolicy.Stack(RecipeStore.fingerprint(st),st.getCount(),st.isEmpty()?64:st.getMaxCount(),false)).toList(),
                    new ConsolidationPolicy.Stack(consolidation.key(),wanted.getCount(),wanted.getMaxCount(),true)));
                log("CONSOLIDATE from="+consolidation.from()+" to="+consolidation.to()+" count="+move.count()+" key="+move.key());
                continueConsolidation(c);return true;
            }
        }
        return false;
    }
    private void continueConsolidation(MinecraftClient c){
        BlockPos target=carryingConsolidation?consolidation.to():consolidation.from();
        if(reach(c,target)&&openBlock(c,target,carryingConsolidation,consolidation.category()))return;
        if(walkFor(c,List.of(target),"Объединение стаков"))return;
        // Don't strand an extracted stack. Ordinary routing can deposit it at
        // another assigned chest if the preferred destination is inaccessible.
        failedPairs.add(pairKey(consolidation));consolidation=null;carryingConsolidation=false;
        stage=Stage.CHOOSE;delay=4;
        log("CONSOLIDATE_UNREACHABLE "+target);
    }
    private void close(MinecraftClient c) {
        if(position!=null&&owned!=null&&c.player.currentScreenHandler==owned&&InventorySync.after(owned,openSerial))saveSnapshot(c);
        if(owned!=null && c.player.currentScreenHandler==owned && owned.getCursorStack().isEmpty())c.player.closeHandledScreen();
        if(surveying){surveying=false;}
        else if(temporaryDeposit){
            if(!sourceMoved)temporaryBuffers.remove(snapshotKey(position));
            temporaryDeposit=false;log("BUFFER_CLOSE pos="+position+" moved="+sourceMoved);
            deferredAudits.clear();
        }
        else if(consolidation!=null){
            if(!deposit&&sourceMoved)carryingConsolidation=true;
            else {if(!sourceMoved)failedPairs.add(pairKey(consolidation));consolidation=null;carryingConsolidation=false;}
        }
        else if(auditing && position!=null){
            if(auditIncomplete){deferredAudits.add(position);BlockPos other=otherChestHalf(c,position);if(other!=null)deferredAudits.add(other);}
            else if(!sourceMoved||!wrongContents(position)){audited.add(position);BlockPos other=otherChestHalf(c,position);if(other!=null)audited.add(other);if(!wrongContents(position))temporaryBuffers.remove(snapshotKey(position));}
        }
        else if(!deposit){if(pickaxe)pickaxeDone=!sourceMoved;else if(!sourceMoved && position!=null)exhausted.add(position);}
        log("CLOSE pos="+position+" deposit="+deposit+" audit="+auditing+" moved="+sourceMoved);
        owned=null;stage=Stage.CLOSE;delay=4;
    }
    private void transfer(MinecraftClient c) {
        if(owned==null||c.player.currentScreenHandler!=owned||!validOpen(c,owned)||!owned.getCursorStack().isEmpty()){
            pause(c,"Меню изменилось; перенос остановлен.");return;
        }
        int boundary=slots(owned);
        int start=deposit?boundary:0,end=deposit?owned.slots.size():boundary;
        for(int i=Math.max(start,slotIndex);i<end;i++){
            var slot=owned.getSlot(i);ItemStack stack=slot.getStack();
            if(deposit && (slot.inventory!=c.player.getInventory() || slot.getIndex()<0 || slot.getIndex()>=36 || protectedPlayerSlot(c,slot.getIndex(),stack)))continue;
            if(!deposit && slot.inventory==c.player.getInventory())continue;
            if(!eligible(stack)|| (deposit && routingCategory(stack)!=category))continue;
            if(consolidation!=null&&(!RecipeStore.fingerprint(stack).equals(consolidation.key())||!deposit&&stack.getCount()>consolidationRemaining))continue;
            if(auditing && routingCategory(stack)==category && !deposit)continue;
            if(auditing&&!deposit&&source==Source.AUTO&&!hasRoomElsewhere(stack)&&inventoryBatch(c,category,position).isEmpty()){auditIncomplete=true;continue;}
            if(!deposit && !space(c,stack)){if(auditing)auditIncomplete=true;continue;}
            if((fallbackDeposit||temporaryDeposit)&&!StorageRules.allowsReserve(routingCategory(stack)))continue;
            if(fallbackDeposit && config.hasDestination(scope,routingCategory(stack)))continue;
            if(deposit&&routingCategory(stack)==StorageRules.Category.SERVER_NBT&&config.destination(scope,position)!=StorageRules.Category.SERVER_NBT)continue;
            if(temporaryDeposit&&deposit){
                int empty=0;for(int k=0;k<boundary;k++)if(owned.getSlot(k).getStack().isEmpty())empty++;
                if(empty<=1)continue;
            }
            if(deposit&&(rejected(position,stack)||destinationCapacity(owned,boundary,stack)==0)){
                if(!rejected(position,stack)){reject(position,stack);log("NO_CAPACITY pos="+position+" item="+Registries.ITEM.getId(stack.getItem()));}
                continue;
            }
            pending=stack.copy();before=count(c,pending);pendingSlot=i;
            c.interactionManager.clickSlot(owned.syncId,i,0,SlotActionType.QUICK_MOVE,c.player);
            stage=Stage.WAIT;delay=30;return;
        }
        if(auditing&&!deposit&&!exchangeDeposit){
            // Refill the cleaned chest with the correct category before closing it.
            for(int i=boundary;i<owned.slots.size();i++){
                var slot=owned.getSlot(i);var stack=slot.getStack();
                if(slot.inventory==c.player.getInventory()&&slot.getIndex()>=0&&slot.getIndex()<36&&!protectedPlayerSlot(c,slot.getIndex(),stack)&&routingCategory(stack)==category&&destinationCapacity(owned,boundary,stack)>0){
                    exchangeDeposit=true;deposit=true;slotIndex=boundary;stage=Stage.TRANSFER;delay=1;return;
                }
            }
        }
        close(c);
    }
    private String phase="";
    private long slowLogAt,peakNanos,peakAuditNanos;
    public long peakAuditMicros(){return peakAuditNanos/1000;}
    private int timedTicks;
    public void tick(MinecraftClient c) {
        if(!active){tickStage(c);return;}
        destinationsReady=false;localDestinations.clear();targetCache.clear();estimates.clear();
        phase=stage.name();
        long start=System.nanoTime();
        try {tickStage(c);}
        finally {
            long now=System.nanoTime(),elapsed=now-start;
            peakNanos=Math.max(peakNanos,elapsed);
            if(elapsed>=15_000_000L && now-slowLogAt>=500_000_000L){
                slowLogAt=now;
                log("SLOW_TICK phase="+phase+" us="+elapsed/1000+" chests="+observations.size()+" target="+currentTarget);
            }
            if(++timedTicks>=200||!active){
                log("PERF ticks="+timedTicks+" peak_us="+peakNanos/1000+" audit_peak_us="+peakAuditMicros()+" chests="+observations.size());
                timedTicks=0;peakNanos=0;
            }
        }
    }
    private void tickStage(MinecraftClient c) {
        if(cacheWorld!=null&&cacheWorld!=c.world){memory.clear();cacheWorld=null;}
        if(suspended&&(!scope.equals(StorageConfig.scope(c))||c.player==null)){stop(c);return;}
        if(!active)return;
        if(c.player==null||c.world==null||c.interactionManager==null||!scope.equals(StorageConfig.scope(c))){stop(c);return;}
        if(c.currentScreen instanceof net.minecraft.client.gui.screen.GameMenuScreen){c.setScreen(null);return;}
        if(c.currentScreen instanceof com.example.craftassistant.ui.StorageScreen || c.currentScreen instanceof com.example.craftassistant.ui.ZoneResizeScreen){if(stage==Stage.WALK){walk.stop(c);stage=Stage.CHOOSE;delay=2;}return;}
        switch(stage){
            case CHOOSE -> {if(delay>0){delay--;return;}choose(c);}
            case WALK -> {
                var result=walk.tick(c);
                if(walk.resolvedGoal()!=null&&!walk.resolvedGoal().equals(currentTarget))aim(walk.resolvedGoal(),purpose);
                if(walk.planning())status="Строю маршрут • узлов: "+walk.expanded();
                if(!walk.lastPlan().equals(reportedPlan)){reportedPlan=walk.lastPlan();if(!reportedPlan.isEmpty())log("ROUTE_PLAN "+reportedPlan+" goal="+currentTarget+" action="+purpose);}
                if(result==WarehouseWalk.Result.ARRIVED){surveyRoute=false;stage=Stage.CHOOSE;delay=1;}
                else if(result==WarehouseWalk.Result.BLOCKED){
                    log("ROUTE_BLOCKED "+walk.failure()+" goal="+currentTarget+" action="+purpose);
                    if(compressionRecipe!=null){if(tableTarget!=null)badTables.add(tableTarget);else if(!walk.failure().contains("вмешательство"))badTables.addAll(tableRouteTargets);tableTarget=null;stage=Stage.CHOOSE;delay=3;}
                    else if(surveyRoute){
                        surveyRoute=false;
                        if(walk.failure().contains("вмешательство")){stage=Stage.CHOOSE;delay=4;}
                        else {
                            for(var p:walkingTargets)surveyRetry.put(p,System.currentTimeMillis()+10000);
                            pause(c,"Инвентаризация: поиск пути не удался, повторю. "+walk.failure());
                        }
                    }else if(!walk.failure().contains("вмешательство")){
                        for(var p:walkingTargets)routeRetry.put(p,System.currentTimeMillis()+15000);
                        walkingTargets=List.of();stage=Stage.CHOOSE;delay=3;
                    }else pause(c,"Автоходьба: "+walk.failure());
                }
            }
            case PAUSE -> {if(--delay<=0){stage=Stage.CHOOSE;delay=0;}}
            case TABLE -> {
                if(c.currentScreen instanceof net.minecraft.client.gui.screen.ingame.CraftingScreen
                    &&c.player.currentScreenHandler instanceof net.minecraft.screen.CraftingScreenHandler){
                    compressor.armQuickCraft(c,compressionRecipe,compressionLimit);
                    goodTables.add(tableTarget);compressionRecipe=null;compressionIdle=0;lastCompressionStatus="";stage=Stage.COMPRESS;log("TABLE_READY pos="+tableTarget);return;
                }
                if(c.player.currentScreenHandler!=c.player.playerScreenHandler){
                    var unexpected=c.player.currentScreenHandler;log("TABLE_WRONG_MENU pos="+tableTarget+" handler="+unexpected.getClass().getName());
                    if(!unexpected.getCursorStack().isEmpty()){pause(c,"Предмет на курсоре в неожиданном меню.");return;}
                    if(tableTarget!=null)badTables.add(tableTarget);goodTables.remove(tableTarget);tableTarget=null;
                    c.player.closeHandledScreen();stage=Stage.CHOOSE;delay=5;return;
                }
                if(--delay<=0){log("TABLE_TIMEOUT pos="+tableTarget);badTables.add(tableTarget);tableTarget=null;stage=Stage.CHOOSE;delay=2;}
            }
            case COMPRESS -> {
                if(compressor.isActive()){
                    compressor.tick(c);
                    String state=compressor.status();
                    if(!state.equals(lastCompressionStatus)){compressionIdle=0;lastCompressionStatus=state;}
                    if(compressor.waitingForSpace()||++compressionIdle>200 && !(c.currentScreen instanceof net.minecraft.client.gui.screen.ingame.CraftingScreen)){
                        log("COMPRESS_STALLED "+state);compressor.stop(c);failedCompression.add(compressionId);
                    }else return;
                }
                if(!compressor.lastError().isEmpty())failedCompression.add(compressionId);
                if(c.player.currentScreenHandler instanceof net.minecraft.screen.CraftingScreenHandler h){
                    if(!h.getCursorStack().isEmpty()){pause(c,"Закончи возврат предметов с курсора.");return;}
                    c.player.closeHandledScreen();
                }
                tableTarget=null;stage=Stage.CLOSE;delay=2;
            }
            case OPEN -> {
                ScreenHandler live=c.player.currentScreenHandler;
                if(live!=c.player.playerScreenHandler){
                    if(!validOpen(c,live)){pause(c,"Неизвестный интерфейс; клики не отправлены.");return;}
                    owned=live;stage=surveying?Stage.SURVEY:Stage.TRANSFER;delay=surveying?40:3;return;
                }
                if(--delay<=0)pause(c,"Сервер не открыл контейнер; повтор после паузы.");
            }
            case SURVEY -> {if(owned!=null&&InventorySync.after(owned,openSerial)){observe(c);return;}if(--delay<=0)pause(c,"Не получены данные сундука.");}
            case TRANSFER -> {if(!InventorySync.after(owned,openSerial)){if(--delay<=-40)pause(c,"Не получены данные для переноса.");return;}if(delay>0){delay--;return;}transfer(c);}
            case WAIT -> {
                if(owned==null||c.player.currentScreenHandler!=owned||!validOpen(c,owned)){pause(c,"Контейнер изменился при переносе.");return;}
                // Allow the ordinary network update to settle before the next shift click.
                if(delay>28){delay--;return;}
                long current=count(c,pending);
                if(deposit?current<before:current>before){
                    sourceMoved=true;slotIndex=pendingSlot;movedCount+=(int)Math.abs(current-before);noProgress=0;sessionFailures=0;
                    if(!deposit&&position!=null){rejectedItems.remove(position);var other=otherChestHalf(c,position);if(other!=null)rejectedItems.remove(other);}
                    if(deposit)deferredAudits.clear();
                    if(temporaryDeposit)log("BUFFER_MOVE pos="+position+" key="+RecipeStore.fingerprint(pending)+" count="+Math.abs(current-before));
                    log("MOVE pos="+position+" item="+Registries.ITEM.getId(pending.getItem())+" count="+Math.abs(current-before)+" deposit="+deposit+" audit="+auditing);
                    if(consolidation!=null&&!deposit){consolidationRemaining-=Math.abs(current-before);if(consolidationRemaining<=0){close(c);return;}}
                    stage=Stage.TRANSFER;delay=0;return;
                }
                if(--delay<=0){
                    if(auditing)auditIncomplete=true;
                    log("TRANSFER_TIMEOUT pos="+position+" item="+Registries.ITEM.getId(pending.getItem())+" slot="+pendingSlot+" deposit="+deposit);
                    if(deposit && position!=null)reject(position,pending);
                    if(++sessionFailures>=2){if(consolidation==null&&!deposit&&!auditing&&!pickaxe&&position!=null)exhausted.add(position);close(c);return;}
                    slotIndex=pendingSlot+1;
                    stage=Stage.TRANSFER;delay=1;
                }
            }
            case CLOSE -> {if(--delay<=0 && c.player.currentScreenHandler==c.player.playerScreenHandler){stage=Stage.CHOOSE;delay=0;}}
        }
    }
}
