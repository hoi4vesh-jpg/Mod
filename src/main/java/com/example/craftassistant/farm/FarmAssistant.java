package com.example.craftassistant.farm;
import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.storage.*;
import net.minecraft.block.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.screen.*;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.*;
import java.util.*;

public final class FarmAssistant {
 private enum Stage{SCAN,ACT,WALK,BREAK,VERIFY,PICKUP,CHEST_OPEN,CHEST_TRANSFER,CHEST_WAIT,REST}
 private enum Travel{TASK,CHEST,DROP,FRONTIER}
 private final FarmWaterExit swim=new FarmWaterExit();
 private FarmSweep sweep;
 private int tileCursor;
 private final List<FarmPlanner.Task> readyTasks=new ArrayList<>();
 private final Map<BlockPos,FarmRules.Crop> cutSites=new LinkedHashMap<>();
 private final Map<BlockPos,Long> missedDrops=new HashMap<>();
 private int pickupTrips;
 private FarmBuilder builder;
 private final FarmConfig config=new FarmConfig();
 private final WarehouseWalk walk=new WarehouseWalk().farmSafe();
 private List<FarmConfig.Zone> zones=List.of();
 private final Set<String> products=new HashSet<>(),seeds=new HashSet<>();
 private final Map<BlockPos,Long> blocked=new HashMap<>(),badChests=new HashMap<>();
 private final Map<String,Integer> warnings=new TreeMap<>();
 private Map<String,Integer> lastWarnings=Map.of();
 private final Map<Long,Long> frontierRetry=new HashMap<>();
 private BlockPos frontier;
 private boolean active,paused,supply,needHoe;private String scope="",status="Ожидание",wantedSeed="";
 private Object world;private Stage stage=Stage.SCAN;private Travel travel;
 private int zoneIndex,delay,timeout,stable,harvested,planted,tilled,stored,originalSlot,scanPass,unloaded;
 private long checked,total,openSerial,before;
 private FarmPlanner.Task task;private BlockPos verifyPos,chestPos,dropPos;private BlockState oldState;
 private ScreenHandler owned;private ItemStack pending=ItemStack.EMPTY;private int pendingSlot;
 public FarmConfig config(){return config;}public boolean active(){return active;}public boolean hasJob(){return active||paused;}public boolean paused(){return paused;}
 public String status(){return status;}public long checked(){return checked;}public long total(){return total;}public int harvested(){return harvested;}public int planted(){return planted;}public int tilled(){return tilled;}public int stored(){return stored;}
 public List<Vec3d> route(){return walk.preview();}
 public Map<String,Integer> warnings(){return warnings.isEmpty()?lastWarnings:Map.copyOf(warnings);}
 public static boolean busyOther(){return CraftAssistantClient.SORTER.hasJob()||CraftAssistantClient.AUTOMATION.isActive()||CraftAssistantClient.QUICK_AUTOMATION.isActive();}
 public void start(MinecraftClient c,FarmRules.Crop only){
  if(c.player==null||c.world==null||busyOther()||StorageConfig.scope(c).isEmpty())return;
  if(hasJob()){resume(c);return;}
  if(c.player.currentScreenHandler!=c.player.playerScreenHandler)return;
  zones=config.zones(StorageConfig.scope(c)).stream().filter(z->only==null||z.crop()==only).filter(z->z.size()>0&&z.size()<=262144).sorted(Comparator.comparingDouble(z->zoneDistance(c,z))).toList();
  if(zones.isEmpty()){status="Нет выбранных зон";return;}
  scope=StorageConfig.scope(c);world=c.world;products.clear();seeds.clear();
  for(var z:zones)products.addAll(z.crop().products());
  for(var z:config.zones(scope))seeds.add(z.crop().seed);
  total=zones.stream().mapToLong(FarmConfig.Zone::size).sum();checked=0;zoneIndex=0;harvested=planted=tilled=stored=scanPass=unloaded=0;warnings.clear();lastWarnings=Map.of();frontierRetry.clear();frontier=null;blocked.clear();badChests.clear();task=null;
  sweep=null;readyTasks.clear();cutSites.clear();missedDrops.clear();pickupTrips=0;originalSlot=c.player.getInventory().selectedSlot;active=true;paused=false;stage=Stage.SCAN;delay=0;FarmEdit.stop();StorageEdit.stop();c.setScreen(null);status="Проверяю грядки";log("START zones="+zones.size()+" cells="+total);
 }
 private static double zoneDistance(MinecraftClient c,FarmConfig.Zone z){
  double dx=c.player.getX()-MathHelper.clamp(c.player.getX(),z.minX(),z.maxX()+1.);
  double dz=c.player.getZ()-MathHelper.clamp(c.player.getZ(),z.minZ(),z.maxZ()+1.);
  double dy=c.player.getY()-MathHelper.clamp(c.player.getY(),z.minY(),z.maxY()+1.);
  return dx*dx+dy*dy+dz*dz;
 }
 public String startBuild(MinecraftClient c,FarmConfig.Zone z){
  if(hasJob()||busyOther()||c.player==null||c.world==null||c.player.currentScreenHandler!=c.player.playerScreenHandler||!z.scope().equals(StorageConfig.scope(c)))return "Сначала заверши другую задачу";
  String error=FarmBuilder.checkSite(c,z,config);
  if(!error.isEmpty())return error;
  FarmEdit.stop();StorageEdit.stop();world=c.world;scope=z.scope();originalSlot=c.player.getInventory().selectedSlot;
  builder=new FarmBuilder(this,z,walk);active=true;paused=false;stage=Stage.SCAN;task=null;zones=List.of(z);
  warnings.clear();lastWarnings=Map.of();checked=0;total=81;harvested=planted=tilled=stored=0;
  delay=0;c.setScreen(null);status="Проверяю стройплощадку";log("BUILD_START "+z);return "";
 }
 void buildStatus(String label,int done){status=label;checked=done;}
 void buildPause(MinecraftClient c,String why){pause(c,why);}
 void buildDone(MinecraftClient c,FarmConfig.Zone z){
  if(!config.zones(scope).contains(z)&&!config.add(z)){pause(c,"Не удалось зарегистрировать зону");return;}
  stop(c);status="Пашня готова: 76 грядок, вода и 4 факела";log("BUILD_DONE "+z);
  c.player.sendMessage(Text.literal("[Ферма] "+status+" • F6 — начать посадку"),false);
 }
 public void resume(MinecraftClient c){
  if(!hasJob()||busyOther()||c.player==null||c.world!=world||!scope.equals(StorageConfig.scope(c))||c.player.currentScreenHandler!=c.player.playerScreenHandler)return;
  if(active){c.setScreen(null);return;}
  paused=false;active=true;badChests.clear();blocked.clear();frontierRetry.clear();stage=task!=null?Stage.ACT:Stage.SCAN;delay=2;c.setScreen(null);status="Продолжаю";
 }
 private void release(MinecraftClient c){if(builder!=null)builder.interrupt(c);swim.stop(c);walk.stop(c);if(c.interactionManager!=null)c.interactionManager.cancelBlockBreaking();if(c.player!=null&&owned!=null&&c.player.currentScreenHandler==owned&&owned.getCursorStack().isEmpty())c.player.closeHandledScreen();owned=null;}
 public void stop(MinecraftClient c){if(!hasJob())return;release(c);if(c.player!=null&&c.world==world)c.player.getInventory().selectedSlot=originalSlot;active=paused=false;builder=null;task=null;status="Остановлено";log("STOP harvested="+harvested+" planted="+planted+" stored="+stored);}
 private void pause(MinecraftClient c,String why){release(c);active=false;paused=true;status=why;log("PAUSE "+why);if(c.player!=null)c.player.sendMessage(Text.literal("[Ферма] "+why+" · F6 — продолжить"),false);}
 private void warn(String reason){if(!reason.isBlank())warnings.merge(reason,1,Integer::sum);}
 private void log(String s){try{var dir=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir();java.nio.file.Files.createDirectories(dir);com.example.craftassistant.diagnostics.DiagnosticTrace.append(dir.resolve("craft-assistant-farm.log"),java.time.LocalDateTime.now()+" "+s+"\n",2L*1024*1024);}catch(Exception e){org.slf4j.LoggerFactory.getLogger("Craft Assistant").warn("Farm diagnostic",e);}}
 private String id(ItemStack s){return Registries.ITEM.getId(s.getItem()).getPath();}
 private boolean plain(ItemStack s){return !s.isEmpty()&&!s.hasNbt()&&Registries.ITEM.getId(s.getItem()).getNamespace().equals("minecraft");}
 private boolean hoe(ItemStack s){return !s.isEmpty()&&s.getItem() instanceof HoeItem&&s.getMaxDamage()-s.getDamage()>1&&(!s.hasNbt()||s.getNbt().getKeys().stream().allMatch(k->Set.of("Damage","Enchantments","RepairCost").contains(k)));}
 private boolean seed(ItemStack s,String id){return plain(s)&&id(s).equals(id);}
 private int count(MinecraftClient c,String id){int n=0;for(int i=0;i<36;i++){var s=c.player.getInventory().getStack(i);if(seed(s,id))n+=s.getCount();}return n;}
 private long count(MinecraftClient c,ItemStack wanted){long n=0;for(int i=0;i<36;i++)if(ItemStack.canCombine(c.player.getInventory().getStack(i),wanted))n+=c.player.getInventory().getStack(i).getCount();return n;}
 private int free(MinecraftClient c){int n=0;for(int i=0;i<36;i++)if(c.player.getInventory().getStack(i).isEmpty())n++;return n;}
 private int find(MinecraftClient c,java.util.function.Predicate<ItemStack> test){for(int i=0;i<36;i++)if(test.test(c.player.getInventory().getStack(i)))return i;return -1;}
 boolean select(MinecraftClient c,int index){
  if(index<0)return false;var inv=c.player.getInventory();
  if(index<9){inv.selectedSlot=index;return true;}
  if(c.player.currentScreenHandler!=c.player.playerScreenHandler)return false;
  int hot=inv.selectedSlot;for(int i=0;i<9;i++)if(inv.getStack(i).isEmpty()){hot=i;break;}
  var h=c.player.playerScreenHandler;for(var slot:h.slots)if(slot.inventory==inv&&slot.getIndex()==index){
   c.interactionManager.clickSlot(h.syncId,slot.id,hot,SlotActionType.SWAP,c.player);inv.selectedSlot=hot;delay=3;return false;
  }
  return false;
 }
 private boolean depositable(MinecraftClient c,ItemStack s){return plain(s)&&products.contains(id(s))&&FarmRules.surplus(count(c,id(s)),seeds.contains(id(s))?config.reserve():0,s.getCount())>0;}
 private boolean harvestRoom(MinecraftClient c,FarmRules.Crop crop){
  var held=new ArrayList<BatchPacking.Stack>();var stored=new ArrayList<BatchPacking.Stack>();long need=0;
  for(var drop:FarmRules.harvestDrops(crop)){var s=new ItemStack(Registries.ITEM.get(new net.minecraft.util.Identifier("minecraft",drop.id())));held.add(new BatchPacking.Stack(com.example.craftassistant.data.RecipeStore.fingerprint(s),drop.count(),s.getMaxCount()));need+=drop.count();}
  for(int i=0;i<36;i++){var s=c.player.getInventory().getStack(i);stored.add(new BatchPacking.Stack(com.example.craftassistant.data.RecipeStore.fingerprint(s),s.getCount(),s.isEmpty()?64:s.getMaxCount()));}
  return BatchPacking.fit(held,stored)>=need;
 }
 private boolean surplus(MinecraftClient c){return find(c,s->depositable(c,s))>=0;}
 private boolean chestValid(MinecraftClient c,BlockPos p){
  if(!c.world.isChunkLoaded(p)||!StorageAssistant.container(c,p))return false;
  var b=c.world.getBlockState(p).getBlock();if(!(b instanceof ChestBlock)&&!(b instanceof BarrelBlock))return false;
  var cfg=CraftAssistantClient.SORTER.config();if(cfg.excluded(scope,p))return false;
  var other=StorageAssistant.otherChestHalf(c,p);
  return other==null||c.world.isChunkLoaded(other)&&!cfg.excluded(scope,other)&&config.chests(scope,!supply).stream().noneMatch(x->x.pos().equals(other));
 }
 private BlockHitResult chestHit(MinecraftClient c,BlockPos p){var hit=WarehouseWalk.visible(c,c.player.getEyePos(),p);if(hit!=null)return hit;var other=StorageAssistant.otherChestHalf(c,p);return other==null?null:WarehouseWalk.visible(c,c.player.getEyePos(),other);}
 private boolean visitChest(MinecraftClient c,boolean from,String seedId,boolean tool){
  supply=from;wantedSeed=seedId;needHoe=tool;
  var hand=c.player.getMainHandStack();
  if(!hand.isEmpty()&&!plain(hand)){
   int safe=find(c,ItemStack::isEmpty);if(safe<0)safe=find(c,this::plain);
   if(safe<0){warn("Нет безопасного предмета в руке для сундука");return false;}
   if(!select(c,safe)){stage=task!=null?Stage.ACT:Stage.SCAN;return true;}
  }
  var candidates=config.chests(scope,from).stream().map(FarmConfig.Chest::pos).filter(p->badChests.getOrDefault(p,0L)<=System.currentTimeMillis()&&chestValid(c,p)).sorted(Comparator.comparingDouble(p->c.player.squaredDistanceTo(Vec3d.ofCenter(p)))).toList();
  for(var p:candidates)if(chestHit(c,p)!=null){openChest(c,p);return true;}
  var approaches=new LinkedHashSet<BlockPos>(candidates);for(var p:candidates){var other=StorageAssistant.otherChestHalf(c,p);if(other!=null)approaches.add(other);}
  if(!approaches.isEmpty()&&walk.begin(c,new ArrayList<>(approaches))){travel=Travel.CHEST;stage=Stage.WALK;status=from?"Иду за посадочным материалом":"Иду выгружать урожай";return true;}
  return false;
 }
 private void openChest(MinecraftClient c,BlockPos p){
  var hit=chestHit(c,p);if(hit==null)return;
  chestPos=p;openSerial=InventorySync.serial();c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,hit);
  stage=Stage.CHEST_OPEN;timeout=50;status=supply?"Открываю сундук семян":"Открываю сундук урожая";
 }
 private void closeChest(MinecraftClient c,boolean retry){
  if(owned!=null&&c.player.currentScreenHandler==owned&&owned.getCursorStack().isEmpty())c.player.closeHandledScreen();owned=null;
  if(retry&&chestPos!=null){long until=System.currentTimeMillis()+30000;badChests.put(chestPos,until);var other=StorageAssistant.otherChestHalf(c,chestPos);if(other!=null)badChests.put(other,until);}
  delay=4;stage=task!=null?Stage.ACT:Stage.SCAN;
 }
 private boolean validHandler(MinecraftClient c){
  if(owned==null||c.player.currentScreenHandler!=owned||!(c.currentScreen instanceof GenericContainerScreen screen)||!(owned instanceof GenericContainerScreenHandler h)||!owned.getCursorStack().isEmpty()||!chestValid(c,chestPos))return false;
  if(CraftAssistantClient.STORE.matchesPickaxeStorage(screen.getTitle().getString(),h.getRows()))return false;
  return h.getRows()==(StorageAssistant.otherChestHalf(c,chestPos)==null?3:6);
 }
 private void transfer(MinecraftClient c){
  if(!validHandler(c)){pause(c,"Интерфейс сундука изменился");return;}
  int boundary=((GenericContainerScreenHandler)owned).getRows()*9;
  for(int i=supply?0:boundary;i<(supply?boundary:owned.slots.size());i++){
   var slot=owned.getSlot(i);var s=slot.getStack();if(s.isEmpty())continue;
   if(supply){
    if(needHoe? !hoe(s)||find(c,this::hoe)>=0:!seed(s,wantedSeed)||count(c,wantedSeed)>=config.reserve())continue;
    if(free(c)==0&&!needHoe&&count(c,s)<1)continue;
   }else{
    if(slot.inventory!=c.player.getInventory()||slot.getIndex()<0||slot.getIndex()>=36||!depositable(c,s))continue;
    boolean room=false;for(int k=0;k<boundary;k++){var dest=owned.getSlot(k);var existing=dest.getStack();if(dest.canInsert(s)&&(existing.isEmpty()||ItemStack.canCombine(existing,s)&&existing.getCount()<dest.getMaxItemCount(s))){room=true;break;}}
    if(!room)continue;
   }
   pending=s.copy();before=count(c,pending);pendingSlot=i;c.interactionManager.clickSlot(owned.syncId,i,0,SlotActionType.QUICK_MOVE,c.player);stage=Stage.CHEST_WAIT;timeout=35;delay=4;return;
  }
  boolean done=supply?(needHoe?find(c,this::hoe)>=0:count(c,wantedSeed)>0):!surplus(c);
  closeChest(c,!done);
 }
 private void scan(MinecraftClient c){
  if(free(c)<=2&&surplus(c)){if(visitChest(c,false,"",false))return;if(free(c)==0){pause(c,"Инвентарь заполнен — нужен доступный сундук урожая");return;}}
  for(int n=0;n<48;n++){
   if(zoneIndex>=zones.size()){
    if(surplus(c)&&visitChest(c,false,"",false))return;
    if(!config.continuous()){if(unloaded>0||!warnings.isEmpty()){zoneIndex=0;checked=0;unloaded=0;lastWarnings=Map.copyOf(warnings);pause(c,"Обход завершён с замечаниями: "+warnings);warnings.clear();return;}stop(c);status="Обход завершён";return;}
    lastWarnings=Map.copyOf(warnings);scanPass++;log("PASS "+scanPass+" warnings="+warnings+" harvested="+harvested+" planted="+planted);zoneIndex=0;checked=0;unloaded=0;warnings.clear();stage=Stage.REST;delay=100;status="Ожидаю роста • новый обход через 5 сек";return;
   }
   var z=zones.get(zoneIndex);
   if(sweep==null){sweep=new FarmSweep(z,c.player.getBlockPos());tileCursor=0;}
   if(tileCursor>=sweep.cells().size()){
    if(!readyTasks.isEmpty()){
     task=nearestTask(c);stage=Stage.ACT;return;
    }
    if(!cutSites.isEmpty()){startPickup();return;}
    if(!sweep.nextTile(c.player.getBlockPos())){zoneIndex++;sweep=null;continue;}
    tileCursor=0;
   }
   BlockPos cell=sweep.cells().get(tileCursor++);checked++;
   if(!c.world.isChunkLoaded(cell)){
    long key=net.minecraft.util.math.ChunkPos.toLong(cell.getX()>>4,cell.getZ()>>4);
    if(frontierRetry.getOrDefault(key,0L)<=System.currentTimeMillis()&&walk.canStart(c)&&walk.beginToward(c,cell)){
     frontier=cell;tileCursor--;checked--;travel=Travel.FRONTIER;stage=Stage.WALK;status="Исследую следующий участок фермы";return;
    }
    unloaded++;warn("Незагруженные участки");continue;
   }
   if(blocked.getOrDefault(cell,0L)>System.currentTimeMillis())continue;
   var check=FarmPlanner.inspect(c,z,cell,config.till());warn(check.warning());
   if(check.task()!=null)readyTasks.add(check.task());
  }
  status="Проверяю грядки "+checked+"/"+total;
 }
 private FarmPlanner.Task nearestTask(MinecraftClient c){
  var eye=c.player.getEyePos();
  readyTasks.sort(Comparator.comparingDouble(t->eye.squaredDistanceTo(Vec3d.ofCenter(t.target()))));
  for(int i=0;i<readyTasks.size();i++){
   var candidate=readyTasks.get(i);
   if(eye.squaredDistanceTo(Vec3d.ofCenter(candidate.target()))>25)break;
   var face=candidate.action()==FarmPlanner.Action.TILL||candidate.action()==FarmPlanner.Action.PLANT?candidate.face():null;
   if(WarehouseWalk.visible(c,eye,candidate.target(),face)!=null)return readyTasks.remove(i);
  }
  return readyTasks.remove(0);
 }
 private void skip(MinecraftClient c,String reason){warn(reason);if(task!=null)blocked.put(task.cell(),System.currentTimeMillis()+10000);task=null;stage=Stage.SCAN;delay=2;}
 private void act(MinecraftClient c){
  if(task==null){stage=Stage.SCAN;return;}
  if(!FarmPlanner.stillValid(c,task,config.till())){task=null;stage=Stage.SCAN;return;}
  var crop=task.zone().crop();boolean planting=task.action()==FarmPlanner.Action.PLANT,till=task.action()==FarmPlanner.Action.TILL;
  if(planting||till){
   if(count(c,crop.seed)==0){if(visitChest(c,true,crop.seed,false))return;skip(c,"Нет семян: "+crop.label);return;}
   int i=till?find(c,this::hoe):find(c,s->seed(s,crop.seed));
   if(i<0){if(visitChest(c,true,"",true))return;skip(c,"Нет пригодной мотыги");return;}
   if(!select(c,i))return;
  }else if(!harvestRoom(c,crop)){
   if(surplus(c)&&visitChest(c,false,"",false))return;
   skip(c,"Недостаточно места для урожая");return;
  }else{
   // Avoid using an enchanted tool or a food item to harvest a berry bush.
   int i=find(c,ItemStack::isEmpty);if(i>=0&&!select(c,i))return;
   if(i<0&&task.action()==FarmPlanner.Action.BREAK){int safe=find(c,s->plain(s)&&products.contains(id(s)));if(safe<0){if(surplus(c)&&visitChest(c,false,"",false))return;skip(c,"Нужна свободная рука или обычный урожай в руке");return;}if(!select(c,safe))return;}
   if(i<0&&task.action()==FarmPlanner.Action.USE){if(surplus(c)&&visitChest(c,false,"",false))return;skip(c,"Нужна свободная рука");return;}
  }
  Direction face=planting||till?task.face():null;
  var hit=WarehouseWalk.visible(c,c.player.getEyePos(),task.target(),face);
  if(hit==null){
   if(walk.begin(c,List.of(task.target()),face)){travel=Travel.TASK;stage=Stage.WALK;status="Иду к "+crop.label;return;}
   skip(c,"Нет подхода к грядке");return;
  }
  verifyPos=planting?task.target().offset(task.face()):task.target();
  oldState=c.world.getBlockState(verifyPos);stable=0;timeout=60;
  if(task.action()==FarmPlanner.Action.BREAK){
   c.interactionManager.attackBlock(task.target(),hit.getSide());c.player.swingHand(Hand.MAIN_HAND);stage=Stage.BREAK;
  }else{c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,hit);c.player.swingHand(Hand.MAIN_HAND);stage=Stage.VERIFY;}
  delay=task.action()==FarmPlanner.Action.BREAK?0:2;status=switch(task.action()){case TILL->"Вспахиваю";case PLANT->"Сажаю "+crop.label;default->"Собираю "+crop.label;};
 }
 private boolean changed(MinecraftClient c){
  var s=c.world.getBlockState(verifyPos);if(s.equals(oldState))return false;
  return switch(task.action()){
   case TILL -> s.isOf(Blocks.FARMLAND);
   case PLANT -> FarmPlanner.id(s).equals(task.zone().crop().plant)||task.zone().crop()==FarmRules.Crop.BAMBOO&&s.isOf(Blocks.BAMBOO_SAPLING);
   case BREAK -> s.isAir()||s.getBlock()!=oldState.getBlock();
   case USE -> s.getBlock()==oldState.getBlock();
  };
 }
 private void completeAction(MinecraftClient c){
  log("ACTION "+task.action()+" "+task.zone().crop()+" "+verifyPos);
  if(task.action()==FarmPlanner.Action.TILL){tilled++;task=FarmPlanner.inspect(c,task.zone(),task.cell(),config.till()).task();stage=task!=null?Stage.ACT:Stage.SCAN;return;}
  if(task.action()==FarmPlanner.Action.PLANT){planted++;task=null;stage=Stage.SCAN;return;}
  harvested++;
  cutSites.put(verifyPos,task.zone().crop());
  var next=FarmPlanner.inspect(c,task.zone(),task.cell(),config.till()).task();
  task=next!=null&&next.action()==FarmPlanner.Action.PLANT?next:null;
  if(task!=null)stage=Stage.ACT;
  else if(cutSites.size()>=8)startPickup();
  else stage=Stage.SCAN;
 }
 private void startPickup(){stage=Stage.PICKUP;pickupTrips=0;delay=1;}
 private void pickup(MinecraftClient c){
  long now=c.world.getTime();
  missedDrops.entrySet().removeIf(e->e.getValue()<=now);
  var drops=c.world.getEntitiesByClass(ItemEntity.class,c.player.getBoundingBox().expand(12,5,12),e->{
   if(!e.isAlive()||!plain(e.getStack())||missedDrops.containsKey(e.getBlockPos()))return false;
   var at=e.getPos();var here=c.player.getPos();
   if(PickupReach.overlaps(here.x,here.y,here.z,at.x,at.y,at.z))return false;
   var item=id(e.getStack());
   for(var cut:cutSites.entrySet()){
    if(cut.getValue().products().contains(item)&&new Box(cut.getKey()).expand(2.5,4,2.5).contains(at))return true;
   }
   return false;
  });
  var nearest=drops.stream().min(Comparator.comparingDouble(e->e.squaredDistanceTo(c.player))).orElse(null);
  if(pickupTrips<3&&nearest!=null&&walk.beginPickup(c,nearest.getPos())){
   pickupTrips++;dropPos=nearest.getBlockPos();travel=Travel.DROP;stage=Stage.WALK;status="Подбираю урожай рядом";return;
  }
  cutSites.clear();stage=Stage.SCAN;
 }
 public void tick(MinecraftClient c){
  if(!hasJob())return;
  if(c.player==null||c.world!=world||!scope.equals(StorageConfig.scope(c))){stop(c);return;}
  if(!active)return;
  if(c.currentScreen instanceof GameMenuScreen){c.setScreen(null);return;}
  if(c.currentScreen instanceof com.example.craftassistant.ui.FarmScreen){swim.stop(c);if(builder!=null){builder.interrupt(c);return;}if(stage==Stage.WALK){walk.stop(c);stage=task!=null?Stage.ACT:Stage.SCAN;}else if(stage==Stage.BREAK){c.interactionManager.cancelBlockBreaking();stage=Stage.ACT;}return;}
  if(c.currentScreen!=null&&stage!=Stage.CHEST_OPEN&&stage!=Stage.CHEST_TRANSFER&&stage!=Stage.CHEST_WAIT){pause(c,"Открыто другое меню");return;}
  if(c.currentScreen==null&&(swim.active()||c.player.isTouchingWater())){
   if(!swim.active()){
    swim.prefer(walk.intendedBank(c));
    if(builder!=null)builder.interrupt(c);
    walk.stop(c);
    if(stage==Stage.WALK)stage=travel==Travel.DROP?Stage.PICKUP:task!=null?Stage.ACT:Stage.SCAN;
    if(stage==Stage.BREAK){c.interactionManager.cancelBlockBreaking();stage=Stage.ACT;}
   }
   switch(swim.tick(c)){
    case MANUAL -> {pause(c,"Ручное управление в воде");return;}
    case BLOCKED -> {pause(c,"Не нашёл доступный берег");return;}
    case SWIMMING -> {status="Выплываю на берег";return;}
    case DRY -> {}
   }
  }
  if(delay>0){delay--;return;}
  if(builder!=null){builder.tick(c);return;}
  switch(stage){
   case SCAN -> scan(c);
   case ACT -> act(c);
   case REST -> {stage=Stage.SCAN;}
   case WALK -> {
    var result=walk.tick(c);if(result==WarehouseWalk.Result.WALKING){if(walk.planning())status="Строю маршрут • "+walk.expanded()+" узлов";return;}
    if(result==WarehouseWalk.Result.BLOCKED){log("ROUTE_BLOCKED "+travel+" "+walk.failure());
     if(walk.failure().contains("вмешательство")){pause(c,"Ручное управление — ферма на паузе");return;}
     if(travel==Travel.TASK){skip(c,"Нет маршрута к грядке");return;}
     if(travel==Travel.CHEST){pause(c,"Нет маршрута к сундуку: "+walk.failure());return;}
     if(travel==Travel.DROP){missedDrops.put(dropPos,c.world.getTime()+600);stage=Stage.PICKUP;return;}
    }
    if(travel==Travel.FRONTIER){if(frontier!=null&&!c.world.isChunkLoaded(frontier)){long key=net.minecraft.util.math.ChunkPos.toLong(frontier.getX()>>4,frontier.getZ()>>4);frontierRetry.put(key,System.currentTimeMillis()+30000);warn("Нет прохода к незагруженному участку");}frontier=null;stage=Stage.SCAN;delay=3;}
    else if(travel==Travel.CHEST){if(!visitChest(c,supply,wantedSeed,needHoe))pause(c,"Сундук недоступен");}
    else if(travel==Travel.DROP){missedDrops.put(dropPos,c.world.getTime()+40);stage=Stage.PICKUP;delay=2;}
    else stage=Stage.ACT;
   }
   case BREAK -> {
    if(changed(c)){c.interactionManager.cancelBlockBreaking();stage=Stage.VERIFY;stable=0;return;}
    if(--timeout<=0){c.interactionManager.cancelBlockBreaking();skip(c,"Сервер не подтвердил сбор");return;}
    var hit=WarehouseWalk.visible(c,c.player.getEyePos(),task.target());
    if(hit==null||!FarmPlanner.stillValid(c,task,config.till())){c.interactionManager.cancelBlockBreaking();skip(c,"Растение изменилось");return;}
    c.interactionManager.updateBlockBreakingProgress(task.target(),hit.getSide());
   }
   case VERIFY -> {
    if(changed(c)){if(++stable>=(task.action()==FarmPlanner.Action.BREAK?2:4))completeAction(c);}
    else {stable=0;if(--timeout<=0)skip(c,"Действие не подтверждено");}
   }
   case PICKUP -> pickup(c);
   case CHEST_OPEN -> {
    var h=c.player.currentScreenHandler;
    if(h!=c.player.playerScreenHandler){
     owned=h;if(!validHandler(c)){
      log("CHEST_WRONG_MENU pos="+chestPos+" handler="+h.getClass().getName());
      if(!h.getCursorStack().isEmpty()){owned=null;pause(c,"В неожиданном меню предмет на курсоре");return;}
      c.player.closeHandledScreen();owned=null;closeChest(c,true);warn("Открыто другое меню");return;
     }
     if(InventorySync.after(h,openSerial)){stage=Stage.CHEST_TRANSFER;return;}
    }
    if(--timeout<=0){closeChest(c,true);warn("Сундук не ответил");}
   }
   case CHEST_TRANSFER -> transfer(c);
   case CHEST_WAIT -> {
    if(!validHandler(c)){pause(c,"Сундук изменился");return;}
    long n=count(c,pending);if(supply?n>before:n<before){if(!supply)stored+=(int)(before-n);stage=Stage.CHEST_TRANSFER;return;}
    if(--timeout<=0){closeChest(c,true);warn("Перенос не подтверждён");}
   }
  }
 }
}
