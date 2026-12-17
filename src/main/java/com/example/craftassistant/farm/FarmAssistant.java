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
 public enum Tactic {
  CENTER("Центр 9×9"), EDGES("С краёв • посадка по пути"), LOCAL("Уборка и посадка рядом");
  public final String label;
  Tactic(String label){this.label=label;}
 }
 private Tactic tactic=Tactic.CENTER;
 private FarmTrial trial;
 private int edgePass;
 private boolean plantingOnPickup;
 private boolean clearBackpack;
 private boolean checkBackpack;
 private boolean resumePickupAfterChest;
 private long nextBackpackCheck;
 public void startTrial(MinecraftClient c,Tactic method){
  if(hasJob())return;
  start(c,null);
  if(!active)return;
  tactic=method;trial=new FarmTrial();
  trial.tick(System.nanoTime(),stage.name(),trialInventory(c),false);
  trialLog("START tactic="+method+" crops="+trialCrops()+" zones="+zones.size()+" duration=300s");
 }
 private List<FarmRules.Crop> trialCrops(){return zones.stream().map(FarmConfig.Zone::crop).distinct().toList();}
 private Map<String,Integer> trialInventory(MinecraftClient c){
  var inventory=new HashMap<String,Integer>();
  for(int n=0;n<36;n++)recordTrialStack(inventory,c.player.getInventory().getStack(n));
  recordTrialStack(inventory,c.player.getOffHandStack());
  return inventory;
 }
 private void recordTrialStack(Map<String,Integer> inventory,ItemStack stack){
  if(plain(stack)&&products.contains(id(stack)))inventory.merge(id(stack),stack.getCount(),Integer::sum);
 }
 private void trialLog(String message){
  log("FARM_TRIAL "+message);
  try{
   var dir=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir();
   java.nio.file.Files.createDirectories(dir);
   java.nio.file.Files.writeString(dir.resolve("craft-assistant-farm-trials.log"),
       java.time.LocalDateTime.now()+" "+message+System.lineSeparator(),
       java.nio.file.StandardOpenOption.CREATE,java.nio.file.StandardOpenOption.APPEND);
  }catch(java.io.IOException e){warn("Не удалось записать журнал тактик");}
 }
 private void endTrial(){
  if(trial==null)return;
  var times=new TreeMap<String,Long>();
  trial.timeByActivity.forEach((activity,nanos)->times.put(activity,nanos/1_000_000));
  trialLog("RESULT tactic="+tactic+" crops="+trialCrops()+" seconds="+trial.seconds()
      +" complete="+trial.finished()+" harvested="+trial.harvested+" picked="+trial.picked
      +" planted="+planted+" stored="+trial.stored+" activityMs="+times);
  trial=null;
 }
 public String trialLabel(){
  return trial==null?"":tactic.label+" • "+trial.seconds()+"/300 с";
 }

 private enum Stage{SCAN,ACT,WALK,BREAK,VERIFY,PICKUP,CHEST_OPEN,CHEST_TRANSFER,CHEST_WAIT,REST}
 private enum Travel{TASK,CHEST,DROP,FRONTIER,ASIDE,ESCAPE,BERRY_ROW,FIELD_CENTER}
 private final FarmWaterExit swim=new FarmWaterExit();
 private FarmSweep sweep;
 private boolean centeredTile,berryAlongX,berryRowWalkStarted;
 private int berryDirection;
 private long berryPickupSince=-1;
 private final Set<BlockPos> berrySingleOnly=new HashSet<>();
 public boolean hasBlueprintJob(){return blueprintBuilder!=null||returning&&blueprintReturn;}
 private boolean blueprintReturn;

 private int tileCursor;
 private final List<FarmPlanner.Task> readyTasks=new ArrayList<>();
 private final Map<BlockPos,FarmRules.Crop> cutSites=new LinkedHashMap<>();
 private final Map<BlockPos,Long> missedDrops=new HashMap<>();
 private int pickupTrips;
 private boolean tileDropsChecked;
 private ItemEntity seekingDrop;
 private ItemStack seekingStack=ItemStack.EMPTY;
 private long pickupBefore;
 private boolean pickupWaiting,harvestFirst;
 private BlockPos buildTarget,buildApproach;
 private Long pausedConfig;
 private FarmRules.Crop selectedCrop;
 private FarmPlanner.Task afterNearby;
 private long checkedAtField;
 private int collected;
 private FarmConfig.Zone replacing;
 private final List<FarmPlanner.Task> unsown=new ArrayList<>();
 private FarmBuilder builder;
 private BlueprintBuilder blueprintBuilder;
 public String applyBlueprint(MinecraftClient c,Blueprint plan){
  if(hasJob()||busyOther()||c.player==null||c.world==null||c.player.currentScreenHandler!=c.player.playerScreenHandler)return "Заверши текущую задачу";
  String error=BlueprintBuilder.site(c,plan,config);
  if(!error.isEmpty())return error;
  FarmEdit.stop();StorageEdit.stop();scope=StorageConfig.scope(c);world=c.world;originalSlot=c.player.getInventory().selectedSlot;
  config.remember(scope,plan);zones=List.of();pausedConfig=null;badChests.clear();warnings.clear();lastWarnings=Map.of();
  checked=0;total=plan.cells().size();harvested=planted=tilled=stored=collected=0;
  active=true;paused=false;task=null;afterNearby=null;stage=Stage.SCAN;delay=0;buildTarget(null,null);
  resetBuildDrops();blueprintBuilder=new BlueprintBuilder(plan,this,walk,scope);c.setScreen(null);
  blueprintBuilder.sampleStand(c.player.getMainHandStack());
  status="Строю "+plan.design.label;log("BLUEPRINT_START "+plan.design+" modules="+plan.modules+" longCane="+plan.longCane+" soil="+plan.caneSoil()+" origin="+plan.origin.toShortString());
  return "";
 }
 void blueprintDone(MinecraftClient c,Blueprint plan){
  log("BLUEPRINT_DONE "+plan.design+" origin="+plan.origin.toShortString());
  if(plan.design.brewing()){
   checked=total;finish(c,"Построено • "+plan.design.label+" • припасы оставлены для варки");return;
  }
  beginReturn(c,"Построено • "+plan.design.label);
 }

 private final FarmConfig config=new FarmConfig();
 private final WarehouseWalk walk=new WarehouseWalk().farmSafe();
 private List<FarmConfig.Zone> zones=List.of();
 private final Set<String> products=new HashSet<>(),seeds=new HashSet<>();
 private final Map<BlockPos,Long> blocked=new HashMap<>(),badChests=new HashMap<>();
 private final Map<String,Integer> warnings=new TreeMap<>();
 private Map<String,Integer> lastWarnings=Map.of();
 private final Map<Long,Long> frontierRetry=new HashMap<>();
 private BlockPos frontier;
 private record BerryClick(FarmPlanner.Task task,long deadline){}
 private final Map<BlockPos,BerryClick> berryClicks=new LinkedHashMap<>();
 private long nextBerryClick,nextBerryRow;
 private boolean eating;
 private long eatDeadline,nextMeal,foodClock,nextFoodTrace;
 private Stage mealResume=Stage.SCAN;
 private final Set<BlockPos> checkedFoodChests=new HashSet<>();
 private int mealSlot,mealHunger;
 private boolean mealChest,fetchingMeal,fetchingBuildTool;
 private long nextFoodStock,nextFarmTrace,lastFarmProgress;
 private final EnumMap<FarmRules.Crop,Long> seedRetry=new EnumMap<>(FarmRules.Crop.class);
 private boolean suspendedByMenu;
 private String farmProgress="";
 private long nextHoeRetry;
 private boolean seekingHoe;
 private final Set<BlockPos> checkedHoeChests=new HashSet<>();
 private FarmReport report;
 private boolean reportRunning;
 private boolean berryAudit,berryAuditDone;
 private int berryStartHarvested,berryStartPicked;
 private String lastBerryAudit="";
 public long reportSeconds(){return report==null?0:report.seconds();}
 public Map<String,Integer> reportPicked(){return report==null?Map.of():Map.copyOf(report.picked);}
 public Map<String,Integer> reportStored(){return report==null?Map.of():Map.copyOf(report.stored);}
 public Map<String,Integer> reportHarvested(){return report==null?Map.of():Map.copyOf(report.harvested);}
 public long reportCropSeconds(FarmRules.Crop crop){
  return report==null?0:report.timeByCrop.getOrDefault(crop.name(),0L)/1_000_000_000L;
 }
 public String lastBerryAudit(){return lastBerryAudit;}
 private void logReport(){
  if(!reportRunning)return;
  var times=new TreeMap<String,Long>();
  report.timeByCrop.forEach((crop,nanos)->times.put(crop,nanos/1_000_000));
  log("FARM_REPORT seconds="+report.seconds()+" harvested="+report.harvested+" picked="+report.picked
      +" stored="+report.stored+" planted="+planted+" cropMs="+times);
 }
 private void recordHarvest(FarmRules.Crop crop){
  harvested++;
  if(reportRunning)report.harvested.merge(crop.name(),1,Integer::sum);
  if(trial!=null)trial.harvested.merge(crop,1,Integer::sum);
 }
 private java.util.function.Predicate<ItemStack> constructionItem;
 private final Set<BlockPos> changedBeds=new LinkedHashSet<>();
 private FarmConfig.Zone watchedZone;
 private long watchUntil;
 private boolean returning,loadedConstruction;
 private String completion;
 private boolean active,paused,supply,needHoe;private String scope="",status="Ожидание",wantedSeed="";
 private Object world;private Stage stage=Stage.SCAN;private Travel travel;
 private int zoneIndex,delay,timeout,stable,harvested,planted,tilled,stored,originalSlot,scanPass,unloaded;
 private long checked,total,openSerial,before;
 private FarmPlanner.Task task;private BlockPos verifyPos,chestPos,dropPos;private BlockState oldState;
 private ScreenHandler owned;private ItemStack pending=ItemStack.EMPTY;private int pendingSlot;
 public FarmConfig config(){return config;}public boolean active(){return active;}public boolean hasJob(){return active||paused;}public boolean paused(){return paused;}
 public String status(){return status;}public long checked(){return checked;}public long total(){return total;}public int harvested(){return harvested;}public int planted(){return planted;}public int tilled(){return tilled;}public int stored(){return stored;}
 public BlockPos target(){return passageBlock!=null?passageBlock:builder!=null||blueprintBuilder!=null?buildTarget:travel==Travel.DROP&&stage==Stage.WALK?dropPos:task==null?null:task.target();}
 public BlockPos approach(){
  var path=walk.preview();
  return path.isEmpty()?(builder==null&&blueprintBuilder==null?null:buildApproach):BlockPos.ofFloored(path.get(path.size()-1));
 }
 void buildTarget(BlockPos target,BlockPos approach){buildTarget=target;buildApproach=approach;}
 public boolean canEditFields(){return !active&&builder==null&&!busyOther();}
 private long fieldSettings(){return config.fieldRevision();}
 public List<Vec3d> route(){return walk.preview();}
 public Map<String,Integer> warnings(){return warnings.isEmpty()?lastWarnings:Map.copyOf(warnings);}
 public static boolean busyOther(){return CraftAssistantClient.SORTER.hasJob()||CraftAssistantClient.AUTOMATION.isActive()||CraftAssistantClient.QUICK_AUTOMATION.isActive();}
 public void start(MinecraftClient c,FarmRules.Crop only){
  if(c.player==null||c.world==null||busyOther()||StorageConfig.scope(c).isEmpty())return;
  if(hasJob()){resume(c);return;}
  if(c.player.currentScreenHandler!=c.player.playerScreenHandler)return;
  passageRetry.clear();unloadGoals=List.of();nextUnload=0;nextEscape=0;nextFoodStock=0;nextFarmTrace=lastFarmProgress=nextHoeRetry=0;farmProgress="";seedRetry.clear();suspendedByMenu=false;selectedCrop=only;tactic=Tactic.CENTER;checkBackpack=true;clearBackpack=false;resumePickupAfterChest=false;nextBackpackCheck=0;edgePass=0;centeredTile=false;plantingOnPickup=false;afterNearby=null;nextMeal=nextFoodTrace=nextBerryClick=nextBerryRow=0;
  zones=config.zones(StorageConfig.scope(c)).stream().filter(config::enabled).filter(z->only==null||z.crop()==only).filter(z->z.size()>0&&z.size()<=262144).sorted(Comparator.comparingInt((FarmConfig.Zone z)->config.priority(z.crop())).thenComparingDouble(z->zoneDistance(c,z))).toList();
  if(zones.isEmpty()){status="Нет выбранных зон";return;}
  changedBeds.clear();watchedZone=null;scope=StorageConfig.scope(c);world=c.world;products.clear();seeds.clear();
  for(var z:zones)products.addAll(z.crop().products());
  for(var z:config.zones(scope))seeds.add(z.crop().seed);
  total=zones.stream().mapToLong(FarmConfig.Zone::size).sum();checked=0;zoneIndex=0;harvested=planted=tilled=stored=scanPass=unloaded=0;warnings.clear();lastWarnings=Map.of();frontierRetry.clear();frontier=null;blocked.clear();badChests.clear();task=null;
  report=new FarmReport();reportRunning=true;lastBerryAudit="";seekingHoe=false;checkedHoeChests.clear();
  sweep=null;berryAudit=berryAuditDone=false;berryDirection=0;berryPickupSince=-1;berrySingleOnly.clear();unsown.clear();readyTasks.clear();cutSites.clear();missedDrops.clear();pickupTrips=collected=0;tileDropsChecked=false;seekingDrop=null;originalSlot=c.player.getInventory().selectedSlot;active=true;paused=false;stage=Stage.SCAN;delay=0;FarmEdit.stop();StorageEdit.stop();c.setScreen(null);status="Проверяю грядки";log("START zones="+zones.size()+" cells="+total);
 }
 private static double zoneDistance(MinecraftClient c,FarmConfig.Zone z){
  double dx=c.player.getX()-MathHelper.clamp(c.player.getX(),z.minX(),z.maxX()+1.);
  double dz=c.player.getZ()-MathHelper.clamp(c.player.getZ(),z.minZ(),z.maxZ()+1.);
  double dy=c.player.getY()-MathHelper.clamp(c.player.getY(),z.minY(),z.maxY()+1.);
  return dx*dx+dy*dy+dz*dz;
 }
 public String proposeBuild(MinecraftClient c,FarmConfig.Zone selection){
  return proposeBuild(c,selection,null);
 }
 public String proposeBuild(MinecraftClient c,FarmConfig.Zone selection,FarmConfig.Zone previous){
  if(hasJob()||busyOther()||c.player==null||c.world==null||c.player.currentScreenHandler!=c.player.playerScreenHandler||!selection.scope().equals(StorageConfig.scope(c)))return "Сначала заверши другую задачу";
  if(selection.minY()!=selection.maxY()||selection.size()>262144)return "Выбери участок на одной высоте (до 262 144 блоков)";
  var original=FarmLayout.plan(selection);
  if(previous==null&&!FarmBuilder.checkSite(c,original.zone(),config,null).isEmpty()){
   var fitted=fitInside(c,selection);
   if(fitted==null)return FarmBuilder.checkSite(c,original.zone(),config,null);
   original=fitted;selection=fitted.zone();
  }
  var choices=new ArrayList<Project>();
  int[] adjustments={0,1,-1,2,-2};
  for(int dx:adjustments)for(int dz:adjustments){
   if(dx==0&&dz==0)continue;
   var expanded=new FarmConfig.Zone(selection.scope(),selection.minX()+Math.min(dx,0),selection.minY(),
       selection.minZ()+Math.min(dz,0),selection.maxX()+Math.max(dx,0),selection.maxY(),selection.maxZ()+Math.max(dz,0),selection.crop());
   if(expanded.size()>262144)continue;
   var candidate=FarmLayout.plan(expanded);
   if(previous!=null&&protectedExpansion(c,previous,candidate.zone()))continue;
   if(previous==null?!FarmLayout.improves(original,candidate):candidate.beds()<=original.beds())continue;
   if(FarmBuilder.checkSite(c,candidate.zone(),config,previous).isEmpty())
    choices.add(project(c,candidate,List.of(),"Расширение "+direction(dx,dz)));
  }
  choices.sort(Comparator.comparingInt((Project p)->p.plan().beds()).reversed().thenComparingInt(Project::work));
  var distinct=new LinkedHashMap<String,Project>();
  for(var option:choices)distinct.putIfAbsent(option.label(),option);
  choices=new ArrayList<>(distinct.values().stream().limit(previous==null?4:5).toList());
  if(previous==null&&original.beds()>0&&FarmBuilder.checkSite(c,original.zone(),config,null).isEmpty())
   choices.add(0,project(c,original,List.of(),"В выбранных границах"));
  if(choices.isEmpty())return "Подходящих проектов нет";
  return showProjects(c,choices,previous);
 }
 private FarmLayout.Plan fitInside(MinecraftClient c,FarmConfig.Zone z){
  // Trim a mislabeled edge by up to three blocks, then validate the entire footprint and aisle.
  FarmLayout.Plan best=null;
  for(int trim=1;trim<=3;trim++){
   for(int west=0;west<=trim;west++)for(int north=0;north<=trim-west;north++)for(int east=0;east<=trim-west-north;east++){
    int south=trim-west-north-east;
    if(z.minX()+west>z.maxX()-east||z.minZ()+north>z.maxZ()-south)continue;
    var candidate=FarmLayout.plan(new FarmConfig.Zone(z.scope(),z.minX()+west,z.minY(),z.minZ()+north,
        z.maxX()-east,z.maxY(),z.maxZ()-south,z.crop()));
    if(candidate.beds()>0&&(best==null||candidate.beds()>best.beds())&&FarmBuilder.checkSite(c,candidate.zone(),config,null).isEmpty())best=candidate;
   }
   if(best!=null)return best;
  }
  return null;
 }
 public String selectPathBlock(MinecraftClient c,Block block){
  if(hasJob()||c.player==null||!FarmBuilder.canBuildWith(c,block))return "Выбери сплошной блок до начала стройки";
  config.pathBlock(block);return "Материал дорожки: "+block.getName().getString();
 }
 private record Project(FarmLayout.Plan plan,List<BlockPos> steps,String label,int work){}
 private static String direction(int dx,int dz){
  return (dx==0?"":dx>0?"восток":"запад")+(dx!=0&&dz!=0?" / ":"")+(dz==0?"":dz>0?"юг":"север");
 }
 private static Project project(MinecraftClient c,FarmLayout.Plan plan,List<BlockPos> steps,String label){
  int work=0;
  for(int i=0;i<plan.zone().floorSize();i++){
   var pos=plan.zone().cell(i);
   for(int h=1;h<=2;h++)if(!c.world.getBlockState(pos.up(h)).isAir())work++;
   if(!steps.isEmpty()&&c.world.getBlockState(pos.down()).isAir())work++;
  }
  for(var p:steps)for(int h=0;h<=2;h++)
   if(c.world.getBlockState(p.up(h)).isAir()==(h==0))work++;
  return new Project(plan,steps,label,work);
 }
 private String showProjects(MinecraftClient c,List<Project> choices,FarmConfig.Zone replaced){
  var back=c.currentScreen==null?new com.example.craftassistant.ui.FarmScreen():c.currentScreen;
  var labels=choices.stream().map(p->p.label()+" · "+layoutSummary(p.plan())).toList();
  var details=choices.stream().map(p->{
   var z=p.plan().zone();
   return "Y "+z.minY()+" · X "+z.minX()+"…"+z.maxX()+" · Z "+z.minZ()+"…"+z.maxZ()
    +" · работы по подготовке ≈ "+p.work();
  }).toList();
  c.setScreen(new com.example.craftassistant.ui.FarmProjectsScreen(back,labels,details,index->{
   var p=choices.get(index);String error=startBuild(c,p.plan(),replaced,p.steps());
   if(!error.isEmpty())c.player.sendMessage(Text.literal("[Ферма] "+error),false);
  }));
  FarmEdit.suspend();
  return "";
 }
 public String selectStructuralBlock(MinecraftClient c,Block block){
  if(hasJob()||c.player==null||c.world==null)return "Сначала заверши стройку";
  if(!FarmBuilder.canBuildWith(c,block))return "Выбери сплошной строительный блок";
  config.structuralBlock(block);return "Материал опор: "+block.getName().getString();
 }
 private static String layoutSummary(FarmLayout.Plan plan){
  var z=plan.zone();
  return FarmLayout.width(z)+"×"+FarmLayout.length(z)+" • посадок "+plan.beds()+" • воды "+plan.water()+" • факелов "+plan.lights();
 }
 private static boolean protectedExpansion(MinecraftClient c,FarmConfig.Zone previous,FarmConfig.Zone next){
  for(int x=next.minX()-1;x<=next.maxX()+1;x++)for(int z=next.minZ()-1;z<=next.maxZ()+1;z++){
   if(previous!=null&&x>=previous.minX()&&x<=previous.maxX()&&z>=previous.minZ()&&z<=previous.maxZ())continue;
   for(int h=0;h<=3;h++){
    var pos=new BlockPos(x,next.minY()+h,z);
    if(!c.world.isChunkLoaded(pos))return true;
    if(FarmBuilder.isCrop(c.world.getBlockState(pos)))return true;
   }
  }
  return false;
 }

 public String proposeFloor(MinecraftClient c,FarmConfig.Zone field,boolean above){
  if(hasJob()||busyOther()||c.player==null||c.world==null)return "Заверши текущую задачу";
  var choices=new ArrayList<Project>();
  for(int height=5;height<=9;height++){
   int y=field.minY()+(above?height:-height);
   if(y-1<c.world.getBottomY()||y+3>=c.world.getTopY())continue;
   var selection=new FarmConfig.Zone(field.scope(),field.minX(),y,field.minZ(),field.maxX(),y,field.maxZ(),field.crop());
   var plan=FarmLayout.plan(selection);
   if(plan.beds()==0||protectedExpansion(c,null,plan.zone()))continue;
   if(!FarmBuilder.checkSite(c,plan.zone(),config,null).isEmpty())continue;
   if(!supportedFloor(c,plan.zone()))continue;
   var steps=planSteps(c,field,y);
   if(!steps.isEmpty())choices.add(project(c,plan,steps,(above?"Верхний этаж Y ":"Нижний этаж Y ")+y));
  }
  if(choices.isEmpty())return "Для этажа нужна площадка с опорой и проход";
  choices.sort(Comparator.comparingInt(Project::work));
  return showProjects(c,choices,null);
 }
 private static boolean supportedFloor(MinecraftClient c,FarmConfig.Zone z){
  for(int i=0;i<z.floorSize();i++){
   var pos=z.cell(i).down();
   for(var side:Direction.values()){
    var adjacent=pos.offset(side);
    if(side!=Direction.UP&&c.world.isChunkLoaded(adjacent)
       &&c.world.getBlockState(adjacent).isSideSolidFullSquare(c.world,adjacent,side.getOpposite()))return true;
   }
   for(int depth=1;depth<=6;depth++){
    var base=pos.down(depth);
    if(!c.world.isChunkLoaded(base)||FarmBuilder.isCrop(c.world.getBlockState(base)))break;
    if(c.world.getBlockState(base).isSideSolidFullSquare(c.world,base,Direction.UP))return true;
    if(!c.world.getBlockState(base).isAir())break;
   }
  }
  return false;
 }

 private List<BlockPos> planSteps(MinecraftClient c,FarmConfig.Zone field,int y){
  int delta=Integer.signum(y-field.minY()),rise=Math.abs(y-field.minY());
  for(var direction:Direction.Type.HORIZONTAL){
   int span=direction.getAxis()==Direction.Axis.X?FarmLayout.length(field):FarmLayout.width(field);
   for(int offset=0;offset<span;offset++){
    int x=direction.getAxis()==Direction.Axis.X?(direction==Direction.EAST?field.maxX()+1:field.minX()-1):field.minX()+offset;
    int z=direction.getAxis()==Direction.Axis.Z?(direction==Direction.SOUTH?field.maxZ()+1:field.minZ()-1):field.minZ()+offset;
    var start=new BlockPos(x,field.minY(),z);
    for(var sideways:List.of(direction.rotateYClockwise(),direction.rotateYCounterclockwise())){
     var steps=new ArrayList<BlockPos>();
     for(int step=0;step<=rise;step++){
      var p=start.offset(sideways,step).up(step*delta);
      var landing=c.world.getBlockState(p);
      if(!c.world.isChunkLoaded(p)||config.zones(field.scope()).stream().anyMatch(zone->zone.contains(p))
          ||!FarmBuilder.siteError(c,config,field,p).isEmpty()||!accessClearable(c,field,p.up())||!accessClearable(c,field,p.up(2)))break;
      boolean solid=landing.isSideSolidFullSquare(c.world,p,Direction.UP)||landing.getBlock() instanceof StairsBlock;
      boolean placeable=step>0&&step<rise&&landing.isAir()&&stepSupported(c,field,p);
      if(!solid&&!placeable)break;
      steps.add(p);
     }
     if(steps.size()==rise+1&&field.contains(start.offset(sideways,rise).offset(direction.getOpposite())))return List.copyOf(steps);
    }
   }
  }
  return List.of();
 }
 private boolean accessClearable(MinecraftClient c,FarmConfig.Zone field,BlockPos p){
  var state=c.world.getBlockState(p);
  return state.getFluidState().isEmpty()&&!FarmBuilder.isCrop(state)&&state.getHardness(c.world,p)>=0
      &&FarmBuilder.siteError(c,config,field,p).isEmpty();
 }
 private boolean stepSupported(MinecraftClient c,FarmConfig.Zone field,BlockPos p){
  for(int depth=1;depth<=6;depth++){
   var below=p.down(depth);
   if(!c.world.isChunkLoaded(below)||config.zones(field.scope()).stream().anyMatch(zone->zone.contains(below)))return false;
   var state=c.world.getBlockState(below);
   if(state.isSideSolidFullSquare(c.world,below,Direction.UP))return true;
   if(!state.isAir())return false;
  }
  return false;
 }
 public String rebuild(MinecraftClient c,FarmConfig.Zone target,FarmConfig.Zone previous){
  if(target.size()<1||target.size()>262144)return "Слишком большая площадь";
  return startBuild(c,FarmLayout.plan(target),previous);
 }
 private String startBuild(MinecraftClient c,FarmLayout.Plan plan,FarmConfig.Zone previous){
  return startBuild(c,plan,previous,List.of());
 }
 private String startBuild(MinecraftClient c,FarmLayout.Plan plan,FarmConfig.Zone previous,List<BlockPos> steps){
  var z=plan.zone();
  if(hasJob()||busyOther()||c.player==null||c.world==null||c.player.currentScreenHandler!=c.player.playerScreenHandler
      ||!z.scope().equals(StorageConfig.scope(c)))return "Сначала заверши другую задачу";
  if(plan.beds()==0)return "В выделении нет места для этой культуры. Выбери участок шире или длиннее";
  String error=FarmBuilder.checkSite(c,z,config,previous);
  if(!error.isEmpty()&&!error.equals(FarmBuilder.UNLOADED_SITE))return error;
  FarmEdit.stop();StorageEdit.stop();world=c.world;scope=z.scope();originalSlot=c.player.getInventory().selectedSlot;
  replacing=previous;buildTarget(null,null);zones=List.of(z);
  resetBuildDrops();builder=new FarmBuilder(this,z,walk,steps,previous);active=true;paused=false;stage=Stage.SCAN;task=null;
  badChests.clear();warnings.clear();lastWarnings=Map.of();checked=0;total=FarmBuilder.workColumns(z,steps);harvested=planted=tilled=stored=collected=0;
  delay=0;c.setScreen(null);status="Проверяю стройплощадку";log("BUILD_START "+z+" "+layoutSummary(plan));
  c.player.sendMessage(Text.literal("[Ферма] "+layoutSummary(plan)),false);
  return "";
 }
 void buildStatus(String label,int done){status=label;checked=done;}
 void buildPause(MinecraftClient c,String why){buildLog("PAUSE "+why);pause(c,why);}
 void buildDone(MinecraftClient c,FarmConfig.Zone z){
  if(replacing!=null?!config.resize(replacing,z):!config.add(z)){pause(c,"Не удалось зарегистрировать зону");return;}
  log("BUILD_DONE "+z);
  checked=total;beginReturn(c,"Ферма построена");
  c.player.sendMessage(Text.literal("[Ферма] "+status+" • F6 — начать посадку"),false);
 }
 public void resume(MinecraftClient c){
  if(!hasJob()||busyOther()||c.player==null||c.world!=world||!scope.equals(StorageConfig.scope(c))||c.player.currentScreenHandler!=c.player.playerScreenHandler)return;
  if(active){c.setScreen(null);return;}
  if(!returning&&blueprintBuilder==null&&builder==null&&pausedConfig!=null&&pausedConfig!=fieldSettings()){
   finish(c,"Очередь полей обновлена");start(c,selectedCrop);return;
  }
  originalSlot=c.player.getInventory().selectedSlot;
  paused=false;active=true;badChests.clear();blocked.clear();frontierRetry.clear();delay=2;c.setScreen(null);status="Продолжаю";
 }
 private void release(MinecraftClient c){
  finishMeal(c);
  berryClicks.values().forEach(p->readyTasks.add(p.task()));berryClicks.clear();
  if(blueprintBuilder!=null)blueprintBuilder.interrupt(c);
  if(builder!=null)builder.interrupt(c);
  swim.stop(c);walk.stop(c);
  if(c.interactionManager!=null)c.interactionManager.cancelBlockBreaking();
  if(c.player!=null&&owned!=null&&c.player.currentScreenHandler==owned&&owned.getCursorStack().isEmpty())c.player.closeHandledScreen();
  owned=null;mealChest=false;fetchingMeal=fetchingBuildTool=false;checkedFoodChests.clear();constructionItem=null;checkBackpack|=clearBackpack;clearBackpack=false;resumePickupAfterChest=false;
 }
 private void interrupt(MinecraftClient c){
  if(reportRunning)report.suspend();
  passageBlock=null;buildDropWalk=buildUnloading=false;
  if(stage==Stage.BREAK)stage=changed(c)?Stage.VERIFY:Stage.ACT;
  if(stage==Stage.WALK&&travel==Travel.DROP){stage=Stage.PICKUP;seekingDrop=null;}
  else if(stage==Stage.WALK||stage==Stage.CHEST_OPEN||stage==Stage.CHEST_TRANSFER||stage==Stage.CHEST_WAIT)
   stage=task!=null?Stage.ACT:Stage.SCAN;
  if(fetchingMeal)stage=mealResume;
  release(c);
 }
 private final Set<BlockPos> buildDropSites=new LinkedHashSet<>();
 private final Set<Item> collectedBuildItems=new HashSet<>();
 private boolean buildDropWalk,buildUnloading,buildCheckpoint;
 private int nextBuildPercent;
 private long buildDropRetry;
 private UUID buildDropId;
 private final Set<UUID> blockedBuildDrops=new HashSet<>();
 private void resetBuildDrops(){
  buildDropSites.clear();collectedBuildItems.clear();buildDropWalk=buildUnloading=buildCheckpoint=false;
  blockedBuildDrops.clear();buildDropId=null;nextBuildPercent=20;buildDropRetry=0;
 }
 void buildDrop(BlockPos pos,BlockState state){
  buildDropSites.add(pos.toImmutable());
  if(state.getBlock().asItem()!=Items.AIR)collectedBuildItems.add(state.getBlock().asItem());
  if(state.isOf(Blocks.STONE))collectedBuildItems.add(Items.COBBLESTONE);
  if(state.isOf(Blocks.DEEPSLATE))collectedBuildItems.add(Items.COBBLED_DEEPSLATE);
 }

 boolean collectBuildDrops(MinecraftClient c,int complete,boolean finalPass){
  if(total>0&&complete*100L>=nextBuildPercent*total){
   while(complete*100L>=nextBuildPercent*total&&nextBuildPercent<=100)nextBuildPercent+=20;
   buildCheckpoint=true;
  }
  if(finalPass&&!buildDropSites.isEmpty())buildCheckpoint=true;
  if(c.world.getTime()<buildDropRetry)return buildCheckpoint;
  if(!buildCheckpoint&&free(c)>0)return false;
  var drops=new LinkedHashSet<ItemEntity>();
  boolean stagingOnly=blueprintBuilder!=null&&blueprintBuilder.planIsWall();
  for(var p:buildDropSites)if(c.world.isChunkLoaded(p))drops.addAll(c.world.getEntitiesByClass(ItemEntity.class,new Box(p).expand(2.5),e->e.isAlive()&&(!stagingOnly||e.getStack().isOf(Items.DIRT))&&!blockedBuildDrops.contains(e.getUuid())&&plain(e.getStack())));
  var sorted=drops.stream().sorted(Comparator.comparingDouble(e->e.squaredDistanceTo(c.player))).toList();
  if(free(c)==0||sorted.stream().anyMatch(e->!roomFor(c,e.getStack()))){
   buildUnloading=true;
   if(visitChest(c,false,"",false))return true;
   buildUnloading=false;buildCheckpoint=false;buildDropRetry=c.world.getTime()+100;
   log("BUILD_DROPS_STORAGE_WAIT");return false;
  }
  for(var entity:sorted){
   if(PickupReach.overlaps(c.player.getX(),c.player.getY(),c.player.getZ(),entity.getX(),entity.getY(),entity.getZ())){
    blockedBuildDrops.add(entity.getUuid());buildDropRetry=c.world.getTime()+12;return true;
   }
   if(!walk.beginPickup(c,entity.getPos()))continue;
   buildDropId=entity.getUuid();collectedBuildItems.add(entity.getStack().getItem());buildDropWalk=true;status="Подбираю строительные ресурсы";return true;
  }
  buildCheckpoint=false;buildDropSites.clear();blockedBuildDrops.clear();return false;
 }
 static boolean buildReturn(ItemStack stack){
  if(stack.isEmpty())return false;
  String id=Registries.ITEM.getId(stack.getItem()).getPath();
  for(var crop:FarmRules.Crop.values())if(crop.products().contains(id))return false;
  if(stack.getItem() instanceof BlockItem item && (item.getBlock() instanceof PlantBlock || item.getBlock() instanceof LeavesBlock))return false;
  return true;
 }
 private void beginReturn(MinecraftClient c,String label){
  blueprintReturn=blueprintBuilder!=null;builder=null;blueprintBuilder=null;checked=total;completion=label;returning=true;stage=Stage.SCAN;badChests.clear();
  log("BUILD_RETURN_START "+label);
  returnInventory(c);
 }
 private void returnInventory(MinecraftClient c){
  if(buildReturn(c.player.getOffHandStack())&&c.player.currentScreenHandler==c.player.playerScreenHandler){
   int empty=find(c,ItemStack::isEmpty);
   if(empty<0&&find(c,FarmAssistant::buildReturn)<0)empty=c.player.getInventory().selectedSlot;
   if(empty>=0)for(var slot:c.player.playerScreenHandler.slots)if(slot.inventory==c.player.getInventory()&&slot.getIndex()==empty){
    c.interactionManager.clickSlot(c.player.playerScreenHandler.syncId,slot.id,40,SlotActionType.SWAP,c.player);delay=3;return;
   }
  }
  if(find(c,FarmAssistant::buildReturn)<0){finish(c,completion+" • инвентарь разгружен");return;}
  if(config.construction(scope).isEmpty()){finish(c,completion+" • сундук стройматериалов не назначен");return;}
  if(!visitChest(c,false,"",false))finish(c,completion+" • нет места на складе, остатки в инвентаре");
 }
 private void restoreSlot(MinecraftClient c){
  if(c.player!=null&&c.world==world)c.player.getInventory().selectedSlot=originalSlot;
 }
 public void stop(MinecraftClient c){
  suspendedByMenu=false;
  if(!active)return;
  if(c.player==null||c.world!=world){finish(c,"Мир изменился");return;}
  pause(c,"Остановлено • «Продолжить» возобновит задачу");
 }
 public void reset(MinecraftClient c){
  if(hasJob())finish(c,"Задача сброшена");
  else status="Выделение сброшено";
  FarmEdit.stop();zones=List.of();sweep=null;berryAudit=berryAuditDone=false;unsown.clear();readyTasks.clear();cutSites.clear();missedDrops.clear();
  checked=total=0;harvested=planted=tilled=stored=collected=0;warnings.clear();lastWarnings=Map.of();
 }
 private void finish(MinecraftClient c,String label){
  logReport();reportRunning=false;seekingHoe=false;checkedHoeChests.clear();
  endTrial();release(c);returning=false;blueprintBuilder=null;watchedZone=null;changedBeds.clear();if(active)restoreSlot(c);active=paused=false;builder=null;task=null;status=label;
  log("STOP harvested="+harvested+" planted="+planted+" stored="+stored+" picked="+collected);
 }
 private void pause(MinecraftClient c,String why){
  if(trial!=null)trial.suspend();
  suspendedByMenu=false;interrupt(c);restoreSlot(c);active=false;paused=true;pausedConfig=fieldSettings();status=why;log("PAUSE "+why);
  if(c.player!=null)c.player.sendMessage(Text.literal("[Ферма] "+why+" · F6 — продолжить"),false);
 }
 private void warn(String reason){if(!reason.isBlank())warnings.merge(reason,1,Integer::sum);}
 void log(String s){
  writeLog("craft-assistant-farm.log",s);
  if(s.startsWith("BLUEPRINT_")||s.startsWith("BUILD_"))buildLog(s);
 }
 void buildLog(String s){writeLog("craft-assistant-construction.log",s);}
 private void writeLog(String file,String message){
  try{
   var dir=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir();
   java.nio.file.Files.createDirectories(dir);
   com.example.craftassistant.diagnostics.DiagnosticTrace.append(dir.resolve(file),
       java.time.LocalDateTime.now()+" "+message+System.lineSeparator(),2L*1024*1024);
  }catch(java.io.IOException e){org.slf4j.LoggerFactory.getLogger("Craft Assistant").warn("Farm diagnostic",e);}
 }
 private String id(ItemStack s){return Registries.ITEM.getId(s.getItem()).getPath();}
 private boolean plain(ItemStack s){return !s.isEmpty()&&!s.hasNbt()&&Registries.ITEM.getId(s.getItem()).getNamespace().equals("minecraft");}
 static boolean worn(ItemStack s){return s.isDamageable()&&s.getMaxDamage()-s.getDamage()<=Math.max(3,Math.min(16,s.getMaxDamage()/20));}
 static boolean hoe(ItemStack s){return !s.isEmpty()&&s.getItem() instanceof HoeItem&&!worn(s);}
 private boolean seed(ItemStack s,String id){return plain(s)&&id(s).equals(id);}
 private int count(MinecraftClient c,String id){int n=0;for(int i=0;i<36;i++){var s=c.player.getInventory().getStack(i);if(seed(s,id))n+=s.getCount();}return n;}
 private long count(MinecraftClient c,ItemStack wanted){long n=0;for(int i=0;i<36;i++)if(ItemStack.canCombine(c.player.getInventory().getStack(i),wanted))n+=c.player.getInventory().getStack(i).getCount();return n;}
 private int free(MinecraftClient c){int n=0;for(int i=0;i<36;i++)if(c.player.getInventory().getStack(i).isEmpty())n++;return n;}
 private int find(MinecraftClient c,java.util.function.Predicate<ItemStack> test){
  var inventory=c.player.getInventory();int selected=inventory.selectedSlot;
  if(test.test(inventory.getStack(selected)))return selected;
  for(int i=0;i<36;i++)if(i!=selected&&test.test(inventory.getStack(i)))return i;
  return -1;
 }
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
 static boolean backpackExtra(ItemStack stack,Set<String> products,Set<String> seeds){
  if(stack.isEmpty()||stack.isFood()||stack.hasNbt()||stack.isDamageable()||stack.getItem() instanceof HoeItem)return false;
  String id=Registries.ITEM.getId(stack.getItem()).getPath();
  return !products.contains(id)&&!seeds.contains(id);
 }
 private boolean extra(MinecraftClient c,ItemStack stack){
  if(stack.getItem() instanceof HoeItem){
   int better=0,index=find(c,v->v==stack);
   for(int i=0;i<36;i++){var other=c.player.getInventory().getStack(i);if(other!=stack&&hoe(other)
      &&(other.getMaxDamage()-other.getDamage()>stack.getMaxDamage()-stack.getDamage()
      ||other.getMaxDamage()-other.getDamage()==stack.getMaxDamage()-stack.getDamage()&&i<index))better++;}
   return worn(stack)||better>=2;
  }
  if(stack.getItem() instanceof PickaxeItem&&!worn(stack)&&find(c,s->s.getItem() instanceof PickaxeItem&&!worn(s))==find(c,s->s==stack))return false;
  return stack.getItem() instanceof MiningToolItem||stack.getItem() instanceof ShearsItem||backpackExtra(stack,products,seeds);
 }
 private long nextUnload,nextEscape;
 private void storageNotice(MinecraftClient c){
  if(c.world.getTime()>=nextUnload)c.player.sendMessage(Text.literal("[Ферма] Нет места или маршрута к сундукам урожая. Повторю выгрузку через 10 секунд."),false);
  nextUnload=c.world.getTime()+200;
 }
 private boolean seekUnload(MinecraftClient c,boolean extras,boolean pickup){
  if(extras&&c.world.getTime()>=nextBackpackCheck
      &&find(c,s->extra(c,s))>=0&&(!config.construction(scope).isEmpty()||!config.chests(scope,true).isEmpty())){
   nextBackpackCheck=c.world.getTime()+200;clearBackpack=true;
   if(visitChest(c,false,"",false)){resumePickupAfterChest=pickup;return true;}
   clearBackpack=false;
  }
  if(c.world.getTime()>=nextUnload&&surplus(c)){if(visitChest(c,false,"",false)){resumePickupAfterChest=pickup;return true;}storageNotice(c);}
  return false;
 }
 private boolean surplus(MinecraftClient c){return find(c,s->depositable(c,s))>=0;}
 static boolean liveChest(MinecraftClient c,BlockPos p){
  if(p==null||!c.world.isChunkLoaded(p))return false;
  var block=c.world.getBlockState(p).getBlock();
  return (block instanceof ChestBlock||block instanceof BarrelBlock)&&StorageAssistant.container(c,p);
 }
 private List<BlockPos> unloadGoals=List.of();
 private BlockPos passageBlock,passageChest;
 private BlockState passageState;
 private long passageDeadline;
 private final Map<BlockPos,Long> passageRetry=new HashMap<>();
 private boolean safePassageBlock(MinecraftClient c,BlockPos p){
  if(!c.world.isChunkLoaded(p)||!c.world.getWorldBorder().contains(p)
      ||CraftAssistantClient.SORTER.config().excluded(scope,p)
      ||config.zones(scope).stream().anyMatch(z->z.contains(p)||z.contains(p.down())))return false;
  var state=c.world.getBlockState(p);
  return !state.hasBlockEntity()&&state.getFluidState().isEmpty()&&state.isIn(net.minecraft.registry.tag.BlockTags.PICKAXE_MINEABLE)
      &&state.getHardness(c.world,p)>=0&&state.getHardness(c.world,p)<=5;
 }
 private boolean clearUnloadPassage(MinecraftClient c){
  if(!c.player.isOnGround()||c.interactionManager==null)return false;
  int pick=find(c,s->s.getItem() instanceof PickaxeItem&&!worn(s));if(pick<0)return false;
  var feet=c.player.getBlockPos();long now=c.world.getTime();
  for(var chest:unloadGoals){
   if(!chestValid(c,chest)||feet.getSquaredDistance(chest)>64)continue;
   for(var side:Direction.Type.HORIZONTAL){
    var door=feet.offset(side);var exit=door.offset(side);
    if(exit.getSquaredDistance(chest)>=feet.getSquaredDistance(chest))continue;
    if(!c.world.isChunkLoaded(exit)||!c.world.getBlockState(exit).isAir()||!c.world.getBlockState(exit.up()).isAir()
        ||!c.world.getBlockState(exit.down()).isSideSolidFullSquare(c.world,exit.down(),Direction.UP)
        ||!c.world.getBlockState(door.down()).isSideSolidFullSquare(c.world,door.down(),Direction.UP))continue;
    var blocks=List.of(door.up(),door);
    if(blocks.stream().anyMatch(p->!c.world.getBlockState(p).isAir()&&!safePassageBlock(c,p)))continue;
    for(var p:blocks){
     if(c.world.getBlockState(p).isAir()||passageRetry.getOrDefault(p,0L)>now)continue;
     boolean fluid=false;
     for(var face:Direction.values())if(!c.world.isChunkLoaded(p.offset(face))||!c.world.getFluidState(p.offset(face)).isEmpty())fluid=true;
     if(fluid)continue;
     var hit=WarehouseWalk.visible(c,c.player.getEyePos(),p);if(hit==null)continue;
     if(!select(c,pick)){stage=Stage.SCAN;return true;}
     passageBlock=p;passageChest=chest;passageState=c.world.getBlockState(p);passageDeadline=now+100;
     c.interactionManager.attackBlock(p,hit.getSide());c.player.swingHand(Hand.MAIN_HAND);
     status="Расчищаю проход к сундуку";log("UNLOAD_CLEAR block="+p+" chest="+chest);return true;
    }
   }
  }
  return false;
 }
 private void tickPassage(MinecraftClient c){
  var hit=WarehouseWalk.visible(c,c.player.getEyePos(),passageBlock);
  if(chestValid(c,passageChest)&&safePassageBlock(c,passageBlock)&&passageState.equals(c.world.getBlockState(passageBlock))
     &&hit!=null&&c.world.getTime()<passageDeadline&&c.player.getMainHandStack().getItem() instanceof PickaxeItem&&!worn(c.player.getMainHandStack())){
   c.interactionManager.updateBlockBreakingProgress(passageBlock,hit.getSide());return;
  }
  c.interactionManager.cancelBlockBreaking();
  passageRetry.put(passageBlock,c.world.getTime()+200);passageBlock=null;walk.worldChanged();stage=Stage.SCAN;nextUnload=0;
  seekUnload(c,false,false);
 }
 private boolean chestValid(MinecraftClient c,BlockPos p){
  if(!liveChest(c,p))return false;
  var cfg=CraftAssistantClient.SORTER.config();if(cfg.excluded(scope,p))return false;
  var other=StorageAssistant.otherChestHalf(c,p);
  return other==null||c.world.isChunkLoaded(other)&&!cfg.excluded(scope,other)&&(seekingHoe&&needHoe&&constructionItem==null||clearBackpack||buildUnloading||config.chests(scope,!supply).stream().noneMatch(x->x.pos().equals(other)));
 }
 private BlockHitResult chestHit(MinecraftClient c,BlockPos p){var hit=WarehouseWalk.visible(c,c.player.getEyePos(),p);if(hit!=null)return hit;var other=StorageAssistant.otherChestHalf(c,p);return other==null?null:WarehouseWalk.visible(c,c.player.getEyePos(),other);}
 boolean fetchBuildHoe(MinecraftClient c){
  constructionItem=stack->hoe(stack)&&find(c,FarmAssistant::hoe)<0;loadedConstruction=false;
  if(visitChest(c,true,"",true))return true;
  constructionItem=null;return false;
 }
 boolean fetchBuildTool(MinecraftClient c,java.util.function.Predicate<ItemStack> tool){
  fetchingBuildTool=true;
  boolean started=fetchConstruction(c,tool);
  if(!started)fetchingBuildTool=false;
  return started;
 }
 boolean fetchConstruction(MinecraftClient c,java.util.function.Predicate<ItemStack> item){
  constructionItem=item;loadedConstruction=false;
  if(visitChest(c,true,"",false))return true;
  constructionItem=null;return false;
 }
 private void markSupplyChest(MinecraftClient c,Set<BlockPos> checked,BlockPos pos){
  if(pos==null)return;
  checked.add(pos);
  var other=StorageAssistant.otherChestHalf(c,pos);
  if(other!=null)checked.add(other);
 }
 private boolean seekHoe(MinecraftClient c){
  if(find(c,FarmAssistant::hoe)>=0){
   if(seekingHoe)log("FARM_HOE_FOUND chest="+chestPos);
   seekingHoe=false;checkedHoeChests.clear();nextHoeRetry=0;
   return false;
  }
  long now=c.world.getTime();
  if(now<nextHoeRetry){status="Жду мотыгу • повторю поиск";return true;}
  if(free(c)==0){
   if(seekUnload(c,true,false))return true;
   status="Нет места для мотыги";
   nextHoeRetry=now+100;
   return true;
  }
  if(!seekingHoe){seekingHoe=true;checkedHoeChests.clear();}
  if(visitChest(c,true,"",true))return true;
  log("FARM_HOE_EXHAUSTED checkedPositions="+checkedHoeChests.size());
  warn("Не нашёл пригодную мотыгу в доступных сундуках");
  c.player.sendMessage(Text.literal("[Ферма] В доступных сундуках нет пригодной мотыги. Повторю поиск через 15 секунд."),false);
  seekingHoe=false;nextHoeRetry=now+300;status="Жду мотыгу • повторю поиск";
  return true;
 }
 private boolean visitChest(MinecraftClient c,boolean from,String seedId,boolean tool){
  supply=from;wantedSeed=seedId;needHoe=tool;
  var hand=c.player.getMainHandStack();
  if(!hand.isEmpty()&&!plain(hand)){
   int safe=find(c,ItemStack::isEmpty);if(safe<0)safe=find(c,this::plain);
   if(safe<0){warn("Нет безопасного предмета в руке для сундука");return false;}
   if(!select(c,safe)){stage=task!=null?Stage.ACT:Stage.SCAN;return true;}
  }
  var sources=new ArrayList<>(constructionItem==null&&!returning&&!clearBackpack&&!buildUnloading?config.chests(scope,from):config.construction(scope));
  if(fetchingMeal||fetchingBuildTool)sources.addAll(config.chests(scope,true));
  if(clearBackpack&&sources.isEmpty())sources.addAll(config.chests(scope,true));
  if(tool&&from&&constructionItem==null)sources.addAll(config.construction(scope));
  if(fetchingMeal)return visitSupplyChests(c,supplyCandidates(c,sources,checkedFoodChests),checkedFoodChests,"Ищу еду в сундуках");
  boolean hoeSearch=tool&&from&&seekingHoe&&constructionItem==null;
  if(hoeSearch){
   var primary=supplyCandidates(c,sources,checkedHoeChests);
   if(visitSupplyChests(c,primary,checkedHoeChests,"Ищу мотыгу в сундуках"))return true;
   return visitSupplyChests(c,supplyCandidates(c,config.chests(scope,false),checkedHoeChests),checkedHoeChests,"Ищу мотыгу в сундуках");
  }
  var candidates=sources.stream().map(FarmConfig.Chest::pos).filter(p->badChests.getOrDefault(p,0L)<=System.currentTimeMillis()&&chestValid(c,p)).sorted(Comparator.comparingDouble(p->c.player.squaredDistanceTo(Vec3d.ofCenter(p)))).toList();
  if(!from&&!returning&&!clearBackpack){unloadGoals=candidates;walk.worldChanged();}
  if(fetchingBuildTool)log("BUILD_TOOL_CHESTS configured="+sources.size()+" available="+candidates.size()
     +" candidates="+candidates.stream().map(BlockPos::toShortString).toList());
  if(tool)log("FARM_HOE_CHESTS configured="+sources.size()+" available="+candidates.size());
  for(var p:candidates)if(chestHit(c,p)!=null){openChest(c,p);return true;}
  if(clearBackpack||buildUnloading){
   // Track one destination so a failed route can exclude that chest and try the next.
   for(var p:candidates){
    var other=StorageAssistant.otherChestHalf(c,p);
    if(walk.begin(c,other==null?List.of(p):List.of(p,other))){
     chestPos=p;travel=Travel.CHEST;stage=Stage.WALK;status="Освобождаю место для урожая";return true;
    }
   }
   return false;
  }
  var approaches=new LinkedHashSet<BlockPos>(candidates);for(var p:candidates){var other=StorageAssistant.otherChestHalf(c,p);if(other!=null)approaches.add(other);}
  if(!approaches.isEmpty()&&walk.begin(c,new ArrayList<>(approaches))){travel=Travel.CHEST;stage=Stage.WALK;status=clearBackpack?"Освобождаю место для урожая":returning?"Возвращаю вещи на стройсклад":constructionItem!=null?"Иду за стройматериалами":from?"Иду за посадочным материалом":"Иду выгружать урожай";return true;}
  return false;
 }
 private List<BlockPos> supplyCandidates(MinecraftClient c,List<FarmConfig.Chest> sources,Set<BlockPos> checked){
  return sources.stream().map(FarmConfig.Chest::pos).distinct()
      .filter(p->!checked.contains(p)&&chestValid(c,p))
      .sorted(Comparator.comparingDouble(p->c.player.squaredDistanceTo(Vec3d.ofCenter(p)))).toList();
 }
 private boolean visitSupplyChests(MinecraftClient c,List<BlockPos> candidates,Set<BlockPos> checked,String message){
  for(var p:candidates)if(chestHit(c,p)!=null){openChest(c,p);return true;}
  if(!candidates.isEmpty()&&!walk.canStart(c)){status="Жду опору • "+message;delay=3;return true;}
  for(var p:candidates){
   if(checked.contains(p))continue;
   var other=StorageAssistant.otherChestHalf(c,p);
   if(walk.begin(c,other==null?List.of(p):List.of(p,other))){
    chestPos=p;travel=Travel.CHEST;stage=Stage.WALK;status=message;return true;
   }
   markSupplyChest(c,checked,p);
  }
  return false;
 }
 private void openChest(MinecraftClient c,BlockPos p){
  if(!chestValid(c,p))return;
  var hit=chestHit(c,p);if(hit==null)return;
  chestPos=p;if(fetchingMeal)log("FARM_FOOD_OPEN "+p.toShortString());if(needHoe)log("FARM_HOE_OPEN "+p.toShortString());openSerial=InventorySync.serial();c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,hit);
  stage=Stage.CHEST_OPEN;timeout=50;status=returning||clearBackpack||constructionItem!=null?"Открываю сундук стройматериалов":supply?"Открываю сундук семян":"Открываю сундук урожая";
 }
 private void closeChest(MinecraftClient c,boolean retry){
  if(owned!=null&&c.player.currentScreenHandler==owned&&owned.getCursorStack().isEmpty())c.player.closeHandledScreen();owned=null;
  if(fetchingMeal){
   markSupplyChest(c,checkedFoodChests,chestPos);
   log("FARM_FOOD_CHECK chest="+chestPos+" tookFood="+loadedConstruction+" retry="+retry);
   if(loadedConstruction)endFoodSearch(true);else stage=Stage.SCAN;
   delay=2;return;
  }
  if(seekingHoe&&needHoe&&constructionItem==null){
   markSupplyChest(c,checkedHoeChests,chestPos);
   log("FARM_HOE_CHECK chest="+chestPos+" found="+(find(c,FarmAssistant::hoe)>=0));
   stage=task!=null?Stage.ACT:Stage.SCAN;delay=2;return;
  }
  if(retry&&chestPos!=null){long until=System.currentTimeMillis()+(constructionItem!=null?5000:30000);badChests.put(chestPos,until);var other=StorageAssistant.otherChestHalf(c,chestPos);if(other!=null)badChests.put(other,until);}
  if(buildUnloading){buildUnloading=false;buildDropRetry=c.world.getTime()+20;stage=Stage.SCAN;return;}
  if(clearBackpack&&retry&&find(c,s->extra(c,s))>=0){
   log("FARM_BACKPACK_NEXT previous="+chestPos);
   // Keep the cleanup transaction active until every configured destination is tried.
   stage=Stage.SCAN;delay=2;return;
  }
  if(clearBackpack)nextBackpackCheck=retry?c.world.getTime()+200:0;
  fetchingMeal=fetchingBuildTool=false;constructionItem=null;clearBackpack=false;delay=2;
  stage=resumePickupAfterChest?Stage.PICKUP:task!=null?Stage.ACT:Stage.SCAN;
  resumePickupAfterChest=false;
 }
 private boolean buildDebris(ItemStack stack){
  return plain(stack)&&!stack.isEmpty()&&!stack.isFood()&&!stack.isDamageable()
      &&(collectedBuildItems.contains(stack.getItem())||stack.isOf(Items.FLINT)||stack.isOf(Items.GRAVEL));
 }
 private boolean validHandler(MinecraftClient c){
  if(owned==null||c.player.currentScreenHandler!=owned||!(c.currentScreen instanceof GenericContainerScreen screen)||!(owned instanceof GenericContainerScreenHandler h)||!owned.getCursorStack().isEmpty()||!chestValid(c,chestPos))return false;
  if(CraftAssistantClient.STORE.matchesPickaxeStorage(screen.getTitle().getString(),h.getRows()))return false;
  return h.getRows()==(StorageAssistant.otherChestHalf(c,chestPos)==null?3:6);
 }
 private void transfer(MinecraftClient c){
  if(!validHandler(c)){if((fetchingMeal||seekingHoe&&needHoe)&&owned!=null&&owned.getCursorStack().isEmpty())closeChest(c,true);else pause(c,"Интерфейс сундука изменился");return;}
  int boundary=((GenericContainerScreenHandler)owned).getRows()*9;
  var indices=new ArrayList<Integer>();
  for(int i=supply?0:boundary;i<(supply?boundary:owned.slots.size());i++)indices.add(i);
  if(fetchingMeal){
   int hunger=c.player.getHungerManager().getFoodLevel();
   indices.sort(Comparator.comparingDouble((Integer i)->foodScore(owned.getSlot(i).getStack(),hunger)).reversed());
  }
  for(int i:indices){
   var slot=owned.getSlot(i);var s=slot.getStack();if(s.isEmpty())continue;
   if(supply){
    if(constructionItem!=null){if((fetchingMeal||fetchingBuildTool)&&loadedConstruction||!constructionItem.test(s)||!roomFor(c,s))continue;}
    else if(needHoe? !hoe(s)||find(c,FarmAssistant::hoe)>=0:!seed(s,wantedSeed)||count(c,wantedSeed)>=config.reserve())continue;
    if(free(c)==0&&!needHoe&&count(c,s)<1)continue;
   }else{
    if(slot.inventory!=c.player.getInventory()||slot.getIndex()<0||slot.getIndex()>=36||!(returning?buildReturn(s):buildUnloading?buildDebris(s):clearBackpack?extra(c,s):depositable(c,s)))continue;
    boolean room=false;for(int k=0;k<boundary;k++){var dest=owned.getSlot(k);var existing=dest.getStack();if(dest.canInsert(s)&&(existing.isEmpty()||ItemStack.canCombine(existing,s)&&existing.getCount()<dest.getMaxItemCount(s))){room=true;break;}}
    if(!room)continue;
   }
   if(needHoe&&free(c)==0){warn("Нет места для мотыги");break;}
   pending=s.copy();before=count(c,pending);pendingSlot=i;c.interactionManager.clickSlot(owned.syncId,i,0,SlotActionType.QUICK_MOVE,c.player);stage=Stage.CHEST_WAIT;timeout=35;delay=tactic==Tactic.LOCAL&&!supply&&!returning?3:4;return;
  }
  boolean done=constructionItem!=null?loadedConstruction:supply?(needHoe?find(c,FarmAssistant::hoe)>=0:count(c,wantedSeed)>0):returning?find(c,FarmAssistant::buildReturn)<0:buildUnloading?find(c,this::buildDebris)<0:clearBackpack?find(c,s->extra(c,s))<0:!surplus(c);
  closeChest(c,!done);
 }
 private void scan(MinecraftClient c){
  if(checkBackpack){checkBackpack=false;if(seekUnload(c,true,false))return;}
  if(free(c)<=(tactic==Tactic.LOCAL?5:2)&&seekUnload(c,true,false))return;
  if(free(c)==0&&surplus(c)&&c.world.getTime()>=nextUnload)storageNotice(c);
  if(zoneIndex<zones.size()&&seekHoe(c))return;
  for(int n=0;n<48;n++){
   if(zoneIndex>=zones.size()){
    if(c.world.getTime()>=nextUnload&&surplus(c)&&visitChest(c,false,"",false))return;
    logReport();
    if(trial==null&&!config.continuous()){if(unloaded>0||!warnings.isEmpty()){zoneIndex=0;checked=0;unloaded=0;lastWarnings=Map.copyOf(warnings);pause(c,"Обход завершён с замечаниями: "+warnings);warnings.clear();return;}finish(c,"Обход завершён");return;}
    lastWarnings=Map.copyOf(warnings);scanPass++;log("PASS "+scanPass+" warnings="+warnings+" harvested="+harvested+" planted="+planted);zoneIndex=0;checked=0;unloaded=0;warnings.clear();stage=Stage.REST;delay=100;status="Ожидаю роста • новый обход через 5 сек";return;
   }
   if(afterNearby!=null){stage=Stage.ACT;act(c);return;}
   var z=zones.get(zoneIndex);
   boolean field=z.crop().kind==FarmRules.Kind.FIELD&&tactic!=Tactic.LOCAL;
   var replant=!field||tileDropsChecked?replantChanged(c,z):null;
   if(replant!=null){task=replant;stage=Stage.ACT;act(c);return;}
   if(sweep==null){sweep=newSweep(c,z);tileCursor=0;tileDropsChecked=false;harvestFirst=!field&&!hasSeed(c,z.crop());checkedAtField=checked;
    berryStartHarvested=harvested;berryStartPicked=report.picked("sweet_berries");
   }
   if(tileCursor>=sweep.cells().size()){
    if(field&&!tileDropsChecked&&!sweep.cells().isEmpty()){
     if(readyTasks.stream().anyMatch(FarmAssistant::harvest)&&approachField(c))return;
     if(readyTasks.stream().noneMatch(FarmAssistant::harvest)){
      tileDropsChecked=true;startPickup();return;
     }
    }
    if(!harvestFirst&&!unsown.isEmpty()&&hasSeed(c,z.crop())
        &&(z.crop()!=FarmRules.Crop.BERRY||readyTasks.stream().noneMatch(FarmAssistant::harvest))){
     task=unsown.remove(unsown.size()-1);stage=Stage.ACT;act(c);return;
    }
    if(!readyTasks.isEmpty()){
     if(!berryClicks.isEmpty())return;
     if(z.crop()==FarmRules.Crop.BERRY){
      if(berryDirection==0&&readyTasks.stream().anyMatch(FarmAssistant::harvest)){
       var bushes=readyTasks.stream().filter(FarmAssistant::harvest).map(FarmPlanner.Task::target).toList();
       berryDirection=FarmSweep.berryDirection(bushes,c.player.getBlockPos(),berryAlongX);
      }
      if(beginBerryRow(c,z))return;
     }
     if(!readyTasks.isEmpty()){task=nearestTask(c);stage=Stage.ACT;act(c);return;}
    }
    if(!berryClicks.isEmpty())return;
    boolean berry=z.crop()==FarmRules.Crop.BERRY;
    boolean berryBatchDue=berryPickupSince>=0&&(c.world.getTime()-berryPickupSince>=1200||free(c)<=2||!unsown.isEmpty()&&!hasSeed(c,z.crop()));
    if(!tileDropsChecked&&(berry?berryBatchDue:!harvestFirst||!cutSites.isEmpty())){tileDropsChecked=true;startPickup();return;}
    if(field&&tileDropsChecked&&!sweep.cells().isEmpty()&&!verifySownTile(c,z))return;
    if(!sweep.nextTile(c.player.getBlockPos())){
     if(harvestFirst){
      harvestFirst=false;checked=checkedAtField;sweep=newSweep(c,z);tileCursor=0;tileDropsChecked=true;
      if(berry&&!cutSites.isEmpty()){startPickup();return;}
      continue;
     }
     if(z.crop()==FarmRules.Crop.BERRY){
      if(!berryAuditDone){
       berryAudit=true;berryAuditDone=true;missedDrops.clear();startPickup();return;
      }
      int bushes=harvested-berryStartHarvested;
      int berries=report.picked("sweet_berries")-berryStartPicked;
      lastBerryAudit="Ягоды, поле "+(zoneIndex+1)+" • "+berries+" шт. (оценка "+(bushes*3)+")";
      log("FARM_BERRY_AUDIT zone="+(zoneIndex+1)+" bushes="+bushes+" expectedApprox="+(bushes*3)+" picked="+berries);
     }
     berryAudit=berryAuditDone=false;berryDirection=0;berryRowWalkStarted=false;berrySingleOnly.clear();unsown.clear();changedBeds.clear();watchedZone=null;zoneIndex++;sweep=null;continue;
    }
    if(field)unsown.clear();
    tileCursor=0;tileDropsChecked=false;centeredTile=false;edgePass=0;berryDirection=0;berryRowWalkStarted=false;berrySingleOnly.clear();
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
   var check=FarmPlanner.inspect(c,z,cell,config.till());if(!harvestFirst)warn(check.warning());
   if(check.task()!=null&&(!harvestFirst||harvest(check.task())))readyTasks.add(check.task());
  }
  status="Проверяю грядки "+checked+"/"+total;
 }
 private boolean obtainSeeds(MinecraftClient c,FarmRules.Crop crop){
  long now=c.world.getTime();
  if(seedRetry.getOrDefault(crop,0L)>now)return false;
  seedRetry.put(crop,now+100);
  boolean started=visitChest(c,true,crop.seed,false);
  log("FARM_SEED_SUPPLY crop="+crop+" item="+crop.seed+" started="+started);
  return started;
 }
 private boolean verifySownTile(MinecraftClient c,FarmConfig.Zone z){
  int inaccessible=0,unloadedCells=0,empty=0;BlockPos first=null;
  boolean seed=hasSeed(c,z.crop());
  for(var p:sweep.cells()){
   if(!c.world.isChunkLoaded(p)||!c.world.isChunkLoaded(p.up())){unloadedCells++;continue;}
   var work=FarmPlanner.inspect(c,z,p,config.till()).task();
   if(work==null||harvest(work))continue;
   empty++;if(first==null)first=p;
   if(blocked.getOrDefault(p,0L)>System.currentTimeMillis()){inaccessible++;continue;}
   if(seed){task=work;stage=Stage.ACT;act(c);return false;}
  }
  if(empty>0&&!seed&&obtainSeeds(c,z.crop()))return false;
  if(empty>0||unloadedCells>0){
   var reason=!seed&&empty>0?"Нет семян":inaccessible>0?"Нет подхода к части грядок":"Участок загружен частично";
   warn(reason+" • "+z.crop().label);
   log("FARM_TILE_DEFER crop="+z.crop()+" first="+first+" unsown="+empty+" inaccessible="+inaccessible
       +" unloaded="+unloadedCells+" seed="+seed+" zone="+zoneIndex+" pass="+scanPass);
  }
  return true;
 }
 private boolean approachField(MinecraftClient c){
  var cells=sweep.cells();
  var a=cells.get(0);var b=cells.get(cells.size()-1);
  var here=c.player.getBlockPos();
  int x=(a.getX()+b.getX())>>1,z=(a.getZ()+b.getZ())>>1,y=a.getY()+1;
  BlockPos goal;
  if(tactic==Tactic.EDGES){
   if(edgePass>=2)return false;
   boolean alongX=b.getX()-a.getX()>=b.getZ()-a.getZ();
   if(edgePass==0){
    var near=alongX?new BlockPos(a.getX(),y,z):new BlockPos(x,y,a.getZ());
    var far=alongX?new BlockPos(b.getX(),y,z):new BlockPos(x,y,b.getZ());
    firstEdge=near.getSquaredDistance(here)<=far.getSquaredDistance(here)?near:far;
    secondEdge=firstEdge.equals(near)?far:near;
   }else if(readyTasks.stream().anyMatch(t->harvest(t)&&WarehouseWalk.visible(c,c.player.getEyePos(),t.target())!=null)){
    return false;
   }
   goal=edgePass++==0?firstEdge:secondEdge;
  }else{
   if(centeredTile)return false;
   centeredTile=true;goal=new BlockPos(x,y,z);
  }
  if(goal.getSquaredDistance(here)<=4||!walk.beginToward(c,goal))return false;
  travel=Travel.FIELD_CENTER;stage=Stage.WALK;
  status=tactic==Tactic.EDGES?"Подхожу к краю грядки":"Подхожу к середине грядки";return true;
 }
 private BlockPos firstEdge,secondEdge;
 private static boolean harvest(FarmPlanner.Task task){
  return task.action()==FarmPlanner.Action.USE||task.action()==FarmPlanner.Action.BREAK;
 }
 private FarmSweep newSweep(MinecraftClient c,FarmConfig.Zone zone){
  if(zone.crop()!=FarmRules.Crop.BERRY)return new FarmSweep(zone,c.player.getBlockPos());
  berryAlongX=FarmSweep.berryRunsAlongX(zone,c.player.getBlockPos(),
      p->c.world.isChunkLoaded(p)&&c.world.getBlockState(p).isOf(Blocks.SWEET_BERRY_BUSH));
  berryDirection=0;berryRowWalkStarted=false;berrySingleOnly.clear();
  log("FARM_BERRY_ROWS zone="+(zoneIndex+1)+" axis="+(berryAlongX?"X":"Z"));
  return new FarmSweep(zone,c.player.getBlockPos(),berryAlongX);
 }
 private int berryOrder(FarmPlanner.Task candidate){return berryDirection*FarmSweep.berryAxis(candidate.target(),berryAlongX);}
 private void markBerryCut(MinecraftClient c,BlockPos pos){
  cutSites.put(pos,FarmRules.Crop.BERRY);
  if(berryPickupSince<0)berryPickupSince=c.world.getTime();
 }
 private boolean beginBerryRow(MinecraftClient c,FarmConfig.Zone zone){
  if(berryRowWalkStarted||c.world.getTime()<nextBerryRow||zone.crop()!=FarmRules.Crop.BERRY||!harvestRoom(c,zone.crop()))return false;
  var candidates=readyTasks.stream().filter(FarmAssistant::harvest)
      .sorted(Comparator.comparingInt(this::berryOrder)).toList();
  if(candidates.size()<3||berrySingleOnly.contains(candidates.get(0).target()))return false;
  if(!hoe(c.player.getMainHandStack())){int slot=find(c,FarmAssistant::hoe);if(slot<0)return false;if(!select(c,slot))return true;}
  var eye=c.player.getEyePos();
  var first=candidates.get(0);var last=candidates.get(candidates.size()-1);
  if(WarehouseWalk.visible(c,eye,first.target())==null||berryOrder(last)-berryOrder(first)<4
      ||!walk.begin(c,List.of(last.target())))return false;
  log("FARM_BERRY_ROW start="+first.target().toShortString()+" end="+last.target().toShortString()+" bushes="+candidates.size());
  berryRowWalkStarted=true;travel=Travel.BERRY_ROW;stage=Stage.WALK;status="Собираю ягоды вдоль ряда";
  return true;
 }

 private void confirmBerries(MinecraftClient c){
  var it=berryClicks.entrySet().iterator();
  while(it.hasNext()){
   var entry=it.next();var pos=entry.getKey();var click=entry.getValue();
   if(!c.world.isChunkLoaded(pos)){
    if(c.world.getTime()>=click.deadline()){berrySingleOnly.add(pos);readyTasks.add(click.task());it.remove();}
    continue;
   }
   var state=c.world.getBlockState(pos);
   if(state.isOf(Blocks.SWEET_BERRY_BUSH)&&state.get(SweetBerryBushBlock.AGE)==1){
    recordHarvest(FarmRules.Crop.BERRY);markBerryCut(c,pos);
    log("ACTION USE BERRY "+pos);it.remove();
   }else if(c.world.getTime()>=click.deadline()){
    berrySingleOnly.add(pos);readyTasks.add(click.task());it.remove();
   }
  }
 }

 private void pickWhileWalking(MinecraftClient c){
  long now=c.world.getTime();
  if(now<nextBerryClick||berryClicks.size()>=4||!hoe(c.player.getMainHandStack())
      ||!harvestRoom(c,FarmRules.Crop.BERRY))return;
  var eye=c.player.getEyePos();
  readyTasks.sort(Comparator.comparingInt(this::berryOrder));
  for(var it=readyTasks.iterator();it.hasNext();){
   var candidate=it.next();
   if(candidate.action()!=FarmPlanner.Action.USE||berrySingleOnly.contains(candidate.target())||candidate.target().getSquaredDistance(c.player.getBlockPos())>25)continue;
   var hit=WarehouseWalk.visible(c,eye,candidate.target());
   if(hit==null||!FarmPlanner.stillValid(c,candidate,config.till()))continue;
   if(c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,hit).isAccepted()){
    c.player.swingHand(Hand.MAIN_HAND);
    berryClicks.put(candidate.target(),new BerryClick(candidate,now+15));it.remove();
   }
   nextBerryClick=now+3;return;
  }
 }

 private FarmPlanner.Task nearestTask(MinecraftClient c){
  if(berryDirection!=0&&readyTasks.get(0).zone().crop()==FarmRules.Crop.BERRY){
   var next=readyTasks.stream().filter(FarmAssistant::harvest).min(Comparator.comparingInt(this::berryOrder));
   if(next.isPresent()){readyTasks.remove(next.get());return next.get();}
  }
  var eye=c.player.getEyePos();
  readyTasks.sort(Comparator.comparingDouble(t->eye.squaredDistanceTo(Vec3d.ofCenter(t.target()))));
  if(tactic!=Tactic.LOCAL&&!tileDropsChecked&&readyTasks.get(0).zone().crop().kind==FarmRules.Kind.FIELD){
   if(tactic==Tactic.EDGES)for(int i=0;i<readyTasks.size();i++){
    var candidate=readyTasks.get(i);
    if(harvest(candidate)&&WarehouseWalk.visible(c,eye,candidate.target())!=null)return readyTasks.remove(i);
   }
   for(int i=0;i<readyTasks.size();i++)if(harvest(readyTasks.get(i)))return readyTasks.remove(i);
  }
  var first=readyTasks.get(0);
  // Stay within the current strip when choosing another reachable plant.
  double localDistance=eye.squaredDistanceTo(Vec3d.ofCenter(first.target()))+9;

  for(int i=0;i<readyTasks.size();i++){
   var candidate=readyTasks.get(i);
   if(eye.squaredDistanceTo(Vec3d.ofCenter(candidate.target()))>Math.min(25,localDistance))break;
   var face=candidate.action()==FarmPlanner.Action.TILL||candidate.action()==FarmPlanner.Action.PLANT?candidate.face():null;
   if(WarehouseWalk.visible(c,eye,candidate.target(),face)!=null)return readyTasks.remove(i);
  }
  return readyTasks.remove(0);
 }
 private void skip(MinecraftClient c,String reason){warn(reason);if(task!=null)blocked.put(task.cell(),System.currentTimeMillis()+10000);task=null;stage=plantingOnPickup?Stage.PICKUP:Stage.SCAN;plantingOnPickup=false;delay=2;}
 private boolean hasSeed(MinecraftClient c,FarmRules.Crop crop){
  return seed(c.player.getOffHandStack(),crop.seed)||find(c,s->seed(s,crop.seed))>=0;
 }
 private void act(MinecraftClient c){
  if(task==null&&afterNearby!=null){task=afterNearby;afterNearby=null;}
  if(task==null){stage=Stage.SCAN;return;}
  if(!FarmPlanner.stillValid(c,task,config.till())){task=null;stage=Stage.SCAN;return;}
  var crop=task.zone().crop();boolean planting=task.action()==FarmPlanner.Action.PLANT,till=task.action()==FarmPlanner.Action.TILL;
  if(planting&&!hasSeed(c,crop)&&readyTasks.stream().anyMatch(t->t.action()==FarmPlanner.Action.USE||t.action()==FarmPlanner.Action.BREAK)){
   unsown.add(task);task=null;stage=Stage.SCAN;return;
  }
  if(planting&&!hasSeed(c,crop)&&!cutSites.isEmpty()){
   unsown.add(task);task=null;startPickup();return;
  }
  if((planting||till)&&!hasSeed(c,crop)){
   if(planting)unsown.add(task);
   if(!cutSites.isEmpty()){task=null;startPickup();return;}
   if(obtainSeeds(c,crop)){if(planting)unsown.remove(unsown.size()-1);return;}
   warn("Нет семян: "+crop.label);task=null;stage=Stage.SCAN;return;
  }
  if(planting&&crop==FarmRules.Crop.BERRY&&new Box(task.target().up()).intersects(c.player.getBoundingBox())){
   if(walk.beginStepAside(c,task.target().up())){travel=Travel.ASIDE;stage=Stage.WALK;status="Освобождаю место для куста";return;}
   skip(c,"Нет свободного места для посадки ягоды");return;
  }
  var hit=actionHit(c);
  if(hit==null){
   if(walk.begin(c,nearbyApproaches(task),actionFace(task))){travel=Travel.TASK;stage=Stage.WALK;status="Иду к "+crop.label;return;}
   skip(c,"Нет подхода к грядке");return;
  }
  Hand hand=Hand.MAIN_HAND;
  if(planting||till){
   int seedSlot=find(c,s->seed(s,crop.seed));
   if(seedSlot<0&&!seed(c.player.getOffHandStack(),crop.seed)){
    if(obtainSeeds(c,crop))return;
    if(planting)unsown.add(task);
    warn("Нет семян: "+crop.label);task=null;stage=Stage.SCAN;return;
   }
   if(planting&&(seed(c.player.getOffHandStack(),crop.seed)||(c.player.getOffHandStack().isEmpty()||plain(c.player.getOffHandStack())&&seeds.contains(id(c.player.getOffHandStack()))))){
    if(!seed(c.player.getOffHandStack(),crop.seed)){
     var inv=c.player.getInventory();
     for(var slot:c.player.playerScreenHandler.slots)if(slot.inventory==inv&&slot.getIndex()==seedSlot){
      c.interactionManager.clickSlot(c.player.playerScreenHandler.syncId,slot.id,40,SlotActionType.SWAP,c.player);delay=2;return;
     }
    }
    hand=Hand.OFF_HAND;
   }else{
    int i=till?find(c,FarmAssistant::hoe):seedSlot;
    if(i<0){seekHoe(c);return;}
    if(!select(c,i))return;
   }
  }else if(!harvestRoom(c,crop)){
   if(seekUnload(c,true,false))return;
   skip(c,"Недостаточно места для урожая");return;
  }else{
   int i=find(c,FarmAssistant::hoe);
   if(i<0){seekHoe(c);return;}
   if(!select(c,i))return;
  }
  verifyPos=planting?task.target().offset(task.face()):task.target();
  oldState=c.world.getBlockState(verifyPos);stable=0;timeout=60;
  if((task.action()==FarmPlanner.Action.BREAK||till)&&(crop.kind==FarmRules.Kind.FIELD||crop.kind==FarmRules.Kind.WART)){
   watchedZone=task.zone();watchUntil=c.world.getTime()+80;
  }
  if(task.action()==FarmPlanner.Action.BREAK){
   c.interactionManager.attackBlock(task.target(),hit.getSide());c.player.swingHand(Hand.MAIN_HAND);stage=Stage.BREAK;
  }else{c.interactionManager.interactBlock(c.player,hand,hit);c.player.swingHand(hand);stage=Stage.VERIFY;}
  delay=0;status=switch(task.action()){case TILL->"Вспахиваю";case PLANT->"Сажаю "+crop.label;default->"Собираю "+crop.label;};
 }
 private List<BlockPos> nearbyApproaches(FarmPlanner.Task current){
  var approaches=new ArrayList<BlockPos>();approaches.add(current.target());
  for(var candidate:readyTasks){
   if(actionFace(current)==actionFace(candidate)&&current.target().getSquaredDistance(candidate.target())<=36
      &&!approaches.contains(candidate.target()))approaches.add(candidate.target());
   if(approaches.size()>=5)break;
  }
  return approaches;
 }
 private void chooseReachedTask(MinecraftClient c){
  if(task==null||actionHit(c)!=null)return;
  var current=task;
  for(int i=0;i<readyTasks.size();i++){
   var candidate=readyTasks.get(i);
   if(actionFace(current)==actionFace(candidate)&&current.target().getSquaredDistance(candidate.target())<=36
      &&WarehouseWalk.visible(c,c.player.getEyePos(),candidate.target(),actionFace(candidate))!=null
      &&FarmPlanner.stillValid(c,candidate,config.till())){
    task=readyTasks.remove(i);readyTasks.add(current);return;
   }
  }
 }
 private static Direction actionFace(FarmPlanner.Task task){
  return task.action()==FarmPlanner.Action.TILL||task.action()==FarmPlanner.Action.PLANT?task.face():null;
 }
 private BlockHitResult actionHit(MinecraftClient c){
  return WarehouseWalk.visible(c,c.player.getEyePos(),task.target(),actionFace(task));
 }
 private boolean changed(MinecraftClient c){
  var s=c.world.getBlockState(verifyPos);if(s.equals(oldState))return false;
  return switch(task.action()){
   case TILL -> s.isOf(Blocks.FARMLAND);
   case PLANT -> FarmPlanner.id(s).equals(task.zone().crop().plant)||task.zone().crop()==FarmRules.Crop.BAMBOO&&s.isOf(Blocks.BAMBOO_SAPLING);
   case BREAK -> s.isAir()||s.getBlock()!=oldState.getBlock();
   case USE -> s.isOf(Blocks.SWEET_BERRY_BUSH)&&oldState.isOf(Blocks.SWEET_BERRY_BUSH)
           &&FarmRules.harvestedBerries(oldState.get(SweetBerryBushBlock.AGE),s.get(SweetBerryBushBlock.AGE));
  };
 }
 static BlockPos changedBed(FarmConfig.Zone zone,BlockPos pos,BlockState state){
  var cell=state.isAir()?pos.down():state.isOf(Blocks.FARMLAND)?pos:null;
  return cell!=null&&zone.contains(cell)&&(!zone.built()||FarmLayout.cell(zone,cell)==FarmLayout.Cell.BED)?cell.toImmutable():null;
 }
 public boolean watchingBeds(MinecraftClient c){
  return active&&c.world==world&&watchedZone!=null&&zoneIndex<zones.size()&&watchedZone.equals(zones.get(zoneIndex))&&c.world.getTime()<=watchUntil;
 }
 public void serverBlock(BlockPos pos,BlockState state){
  var cell=changedBed(watchedZone,pos,state);
  if(cell!=null)changedBeds.add(cell);
 }
 private FarmPlanner.Task replantChanged(MinecraftClient c,FarmConfig.Zone z){
  if(changedBeds.isEmpty()||!hasSeed(c,z.crop()))return null;
  var origin=c.player.getBlockPos();
  BlockPos best=null;
  for(var it=changedBeds.iterator();it.hasNext();){
   var p=it.next();
   if(!z.contains(p)||!c.world.getBlockState(p.up()).isAir()){it.remove();continue;}
   if(best==null||p.getSquaredDistance(origin)<best.getSquaredDistance(origin))best=p;
  }
  if(best==null)return null;
  changedBeds.remove(best);
  var action=FarmPlanner.inspect(c,z,best,config.till()).task();
  if(action==null||action.action()!=FarmPlanner.Action.PLANT)return null;
  readyTasks.removeIf(t->t.cell().equals(action.cell()));
  log("FARM_REPLANT_CHANGED "+best.toShortString());
  return action;
 }
 private boolean taskCropNeedsEarlyPickup(){
  return zoneIndex<zones.size()&&zones.get(zoneIndex).crop()!=FarmRules.Crop.BERRY;
 }
 private void completeAction(MinecraftClient c){
  log("ACTION "+task.action()+" "+task.zone().crop()+" "+verifyPos);
  if(task.action()==FarmPlanner.Action.TILL){tilled++;task=FarmPlanner.inspect(c,task.zone(),task.cell(),config.till()).task();stage=task!=null?Stage.ACT:Stage.SCAN;return;}
  if(plantingOnPickup&&task.action()==FarmPlanner.Action.PLANT){
   plantingOnPickup=false;changedBeds.remove(task.cell());planted++;task=null;stage=Stage.PICKUP;return;
  }
  if(task.action()==FarmPlanner.Action.PLANT){changedBeds.remove(task.cell());planted++;task=null;if(cutSites.size()>=8&&taskCropNeedsEarlyPickup())startPickup();else stage=Stage.SCAN;return;}
  var crop=task.zone().crop();
  recordHarvest(crop);
  if(crop==FarmRules.Crop.BERRY)markBerryCut(c,verifyPos);else cutSites.put(verifyPos,crop);
  if(crop.kind==FarmRules.Kind.FIELD&&tactic!=Tactic.LOCAL){
   changedBeds.add(task.cell());task=null;stage=Stage.SCAN;return;
  }
  var next=FarmPlanner.inspect(c,task.zone(),task.cell(),config.till()).task();
  task=next!=null&&next.action()==FarmPlanner.Action.PLANT?next:null;
  if(task!=null&&hasSeed(c,crop)){stage=Stage.ACT;act(c);}
  else if(task!=null)stage=Stage.ACT;
  else if(cutSites.size()>=8&&crop!=FarmRules.Crop.BERRY)startPickup();
  else stage=Stage.SCAN;
 }
 private void harvestOnArrival(MinecraftClient c){
  if(task==null||harvest(task)||afterNearby!=null||task.zone().crop().kind==FarmRules.Kind.FIELD)return;
  var feet=c.player.getBlockPos();var zone=task.zone();var eye=c.player.getEyePos();
  for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++){
   var cell=new BlockPos(feet.getX()+x,task.cell().getY(),feet.getZ()+z);
   if(!zone.contains(cell)||blocked.containsKey(cell))continue;
   var nearby=FarmPlanner.inspect(c,zone,cell,config.till()).task();
   if(nearby!=null&&harvest(nearby)&&WarehouseWalk.visible(c,eye,nearby.target())!=null){
    afterNearby=task;task=nearby;return;
   }
  }
 }
 private void startPickup(){stage=Stage.PICKUP;pickupTrips=0;seekingDrop=null;pickupWaiting=false;delay=0;}
 private boolean roomFor(MinecraftClient c,ItemStack wanted){
  var inv=c.player.getInventory();
  for(int i=0;i<36;i++){var s=inv.getStack(i);if(s.isEmpty()||ItemStack.canCombine(s,wanted)&&s.getCount()<s.getMaxCount())return true;}
  return false;
 }
 static Box dropArea(List<BlockPos> cells,boolean columns){
  var first=cells.get(0);
  int minX=first.getX(),minY=first.getY(),minZ=first.getZ(),maxX=minX,maxY=minY,maxZ=minZ;
  for(var p:cells){
   minX=Math.min(minX,p.getX());minY=Math.min(minY,p.getY());minZ=Math.min(minZ,p.getZ());
   maxX=Math.max(maxX,p.getX());maxY=Math.max(maxY,p.getY());maxZ=Math.max(maxZ,p.getZ());
  }
  return new Box(minX,minY-.5,minZ,maxX+1,maxY+(columns?5:3),maxZ+1);
 }
 private void pickup(MinecraftClient c){
  long now=c.world.getTime();
  if(pickupWaiting){
   long increase=count(c,seekingStack)-pickupBefore;
   if(increase>0){collected+=(int)increase;log("PICKUP "+id(seekingStack)+" count="+increase+" total="+collected);}
   if(seekingDrop.isAlive())missedDrops.put(dropPos,now+(increase>0?60:120));
   seekingDrop=null;pickupWaiting=false;
  }
  if(sweep==null||!berryAudit&&sweep.cells().isEmpty()&&cutSites.isEmpty()){stage=Stage.SCAN;return;}
  missedDrops.entrySet().removeIf(e->e.getValue()<=now);
  var zone=zones.get(zoneIndex);var crop=zone.crop();
  var area=berryAudit
      ?new Box(zone.minX(),zone.minY(),zone.minZ(),zone.maxX()+1,zone.maxY()+2,zone.maxZ()+1).expand(3.25,.75,3.25)
      :dropArea(sweep.cells().isEmpty()?List.copyOf(cutSites.keySet()):sweep.cells(),crop.kind==FarmRules.Kind.COLUMN);
  var search=area;
  for(var cut:cutSites.keySet())search=search.union(new Box(cut).expand(3.25,2,3.25));
  if(tactic!=Tactic.LOCAL&&tileDropsChecked&&crop.kind==FarmRules.Kind.FIELD&&plantWithinReach(c,zones.get(zoneIndex)))return;
  var drops=new ArrayList<>(c.world.getEntitiesByClass(ItemEntity.class,search,e->{
   if(!e.isAlive()||!plain(e.getStack())||missedDrops.containsKey(e.getBlockPos()))return false;
   if(!crop.products().contains(id(e.getStack())))return false;
   if(area.contains(e.getPos()))return true;
   return crop.products().contains(id(e.getStack()))&&cutSites.keySet().stream().anyMatch(p->new Box(p).expand(3.25,2,3.25).contains(e.getPos()));
  }));
  drops.sort(Comparator.comparing((ItemEntity e)->!id(e.getStack()).equals(crop.seed))
      .thenComparingDouble(e->e.squaredDistanceTo(c.player)/(crop==FarmRules.Crop.BERRY?1:1+Math.min(16,e.getStack().getCount())*.15)));
  for(var candidate:drops){
   if(pickupTrips>=(berryAudit||crop.kind==FarmRules.Kind.FIELD?96:24))break;
   var pos=candidate.getPos();var here=c.player.getPos();
   if(!roomFor(c,candidate.getStack())){
    if(seekUnload(c,true,true))return;
    continue;
   }
   boolean nearby=PickupReach.overlaps(here.x,here.y,here.z,pos.x,pos.y,pos.z);
   if(!nearby&&crop==FarmRules.Crop.BERRY&&(!candidate.isOnGround()||!berryAudit&&Math.abs(pos.y-here.y)>1.25))continue;
   if(!nearby&&!walk.beginPickup(c,pos,berryAudit))continue;
   seekingDrop=candidate;seekingStack=candidate.getStack().copy();pickupBefore=count(c,seekingStack);
   pickupTrips++;dropPos=candidate.getBlockPos();status="Подбираю урожай";
   if(nearby){pickupWaiting=true;delay=6;}
   else {travel=Travel.DROP;stage=Stage.WALK;}
   return;
  }
  if(berryAudit)log("FARM_BERRY_SWEEP zone="+(zoneIndex+1)+" remainingCandidates="+drops.size()+" trips="+pickupTrips);
  if(crop==FarmRules.Crop.BERRY)berryPickupSince=-1;
  cutSites.clear();stage=Stage.SCAN;
 }
 private boolean plantWithinReach(MinecraftClient c,FarmConfig.Zone zone){
  if(!hasSeed(c,zone.crop()))return false;
  var eye=c.player.getEyePos();
  for(var p:changedBeds){
   if(blocked.getOrDefault(p,0L)>System.currentTimeMillis()||eye.squaredDistanceTo(Vec3d.ofCenter(p))>20.25)continue;
   var candidate=FarmPlanner.inspect(c,zone,p,config.till()).task();
   if(candidate!=null&&candidate.action()==FarmPlanner.Action.PLANT&&WarehouseWalk.visible(c,eye,p,Direction.UP)!=null){
    plantingOnPickup=true;task=candidate;stage=Stage.ACT;act(c);return true;
   }
  }
  return false;
 }
 private void finishMeal(MinecraftClient c){
  if(!eating)return;
  eating=false;
  c.options.useKey.setPressed(false);
  if(c.player!=null&&c.player.isUsingItem()&&c.interactionManager!=null)c.interactionManager.stopUsingItem(c.player);
  if(c.player!=null)c.player.getInventory().selectedSlot=mealSlot;
 }

 static double foodScore(ItemStack stack,int hunger){
  var food=stack.getItem().getFoodComponent();
  if(stack.isEmpty()||food==null||food.getStatusEffects().stream().anyMatch(effect->
      effect.getFirst().getEffectType().getCategory()==net.minecraft.entity.effect.StatusEffectCategory.HARMFUL))return -1;
  int restored=Math.min(20-hunger,food.getHunger());
  return restored+Math.min(hunger+restored,food.getHunger()*food.getSaturationModifier()*2)*0.75
      -(food.getHunger()-restored)*0.35;
 }
 private int bestMeal(MinecraftClient c,int hunger){
  var inv=c.player.getInventory();
  int best=-1;double rating=0;
  for(int n=0;n<37;n++){
   int slot=n==36?40:(inv.selectedSlot+n)%36;
   var stack=inv.getStack(slot);
   double value=foodScore(stack,hunger);
   if(value>0&&hunger>6&&seeds.contains(id(stack))&&count(c,id(stack))<=config.reserve())value*=0.25;
   if(value>rating){best=slot;rating=value;}
  }
  return best;
 }
 private void endFoodSearch(boolean found){
  if(!found)log("FARM_FOOD_EXHAUSTED checkedPositions="+checkedFoodChests.size());
  fetchingMeal=false;constructionItem=null;checkedFoodChests.clear();
  stage=mealResume;nextFoodStock=foodClock+(found?1200:240);
 }
 private boolean continueFoodSearch(MinecraftClient c){
  if(visitChest(c,true,"",false))return true;
  endFoodSearch(false);
  return false;
 }
 private boolean startFoodSearch(MinecraftClient c,int food,int hunger){
  if(foodClock<nextFoodStock||constructionItem!=null||returning||clearBackpack||buildUnloading||buildDropWalk
      ||mealChest||stage==Stage.WALK&&travel==Travel.CHEST||stage==Stage.PICKUP&&pickupWaiting)return false;
  int sources=config.construction(scope).size()+config.chests(scope,true).size();
  if(sources==0){nextFoodStock=foodClock+240;return false;}
  double current=food<0?0:foodScore(c.player.getInventory().getStack(food),hunger);
  // Restore sprint first when food is already at hand and hunger is critical.
  if(food>=0&&(hunger<=6||current>=6))return false;
  if(stage==Stage.WALK){
   walk.stop(c);
   if(travel==Travel.DROP){stage=Stage.PICKUP;seekingDrop=null;}
   else stage=task!=null?Stage.ACT:Stage.SCAN;
  }
  if(blueprintBuilder!=null)blueprintBuilder.stopWalkingForMeal(c);
  mealResume=stage;checkedFoodChests.clear();fetchingMeal=true;loadedConstruction=false;
  constructionItem=s->foodScore(s,hunger)>current+.01&&(food<0||!seeds.contains(id(s)))&&roomFor(c,s);
  log("FARM_FOOD_SEARCH hunger="+hunger+" sources="+sources+" inventoryScore="+current);
  return continueFoodSearch(c);
 }
 private boolean eat(MinecraftClient c){
  if(c.currentScreen!=null||c.interactionManager==null)return false;
  long now=foodClock;
  if(eating){
   if(now>=eatDeadline||!c.player.isUsingItem()){
    nextMeal=now+(c.player.getHungerManager().getFoodLevel()>mealHunger?5:40);
    log("FARM_EAT_END hungerBefore="+mealHunger+" hungerAfter="+c.player.getHungerManager().getFoodLevel());
    finishMeal(c);
   }else{
    c.options.useKey.setPressed(true);
   }
   return true;
  }
  int hunger=c.player.getHungerManager().getFoodLevel();
  if(hunger>17||fetchingMeal)return false;
  String wait=null;
  if(now<nextMeal)wait="cooldown";
  else if(!c.player.canConsume(false)||c.player.isUsingItem()||c.options.useKey.isPressed())wait="item-use";
  else if(stage==Stage.CHEST_OPEN||stage==Stage.CHEST_TRANSFER||stage==Stage.CHEST_WAIT)wait="chest";
  else if((builder!=null&&!builder.canEat())||(blueprintBuilder!=null&&!blueprintBuilder.canEat())
      ||stage==Stage.BREAK||stage==Stage.VERIFY||!berryClicks.isEmpty())wait="pending-action";
  if(wait!=null){
   if(hunger<=10&&now>=nextFoodTrace){
    nextFoodTrace=now+100;
    log("FARM_FOOD_WAIT hunger="+hunger+" reason="+wait+" stage="+stage+" useKey="+c.options.useKey.isPressed()
        +" usingItem="+c.player.isUsingItem()+" retryTicks="+Math.max(0,nextMeal-now));
   }
   return false;
  }
  int food=bestMeal(c,hunger);
  if(startFoodSearch(c,food,hunger))return true;
  if(food<0){
   if(now>=nextFoodTrace){nextFoodTrace=now+100;log("FARM_FOOD_MISSING hunger="+hunger);}
   nextMeal=now+40;return false;
  }
  Hand hand=food==40?Hand.OFF_HAND:Hand.MAIN_HAND;
  if(stage==Stage.WALK){
   walk.stop(c);
   if(travel==Travel.CHEST){mealChest=true;stage=Stage.SCAN;}
   else if(travel==Travel.DROP){stage=Stage.PICKUP;seekingDrop=null;pickupWaiting=false;}
   else stage=task!=null?Stage.ACT:Stage.SCAN;
  }
  if(blueprintBuilder!=null)blueprintBuilder.stopWalkingForMeal(c);
  mealSlot=c.player.getInventory().selectedSlot;
  if(hand==Hand.MAIN_HAND&&!select(c,food))return true;
  mealHunger=c.player.getHungerManager().getFoodLevel();
  var result=c.interactionManager.interactItem(c.player,hand);
  if(result.isAccepted()&&c.player.isUsingItem()){
   // Vanilla cancels active item use on the next input tick unless use is held.
   c.options.useKey.setPressed(true);
   eating=true;eatDeadline=now+52;log("FARM_EAT "+id(c.player.getStackInHand(hand))+" hunger="+mealHunger);
   status="Восстанавливаю сытость";return true;
  }
  log("FARM_EAT_REJECTED item="+id(c.player.getStackInHand(hand))+" hunger="+hunger+" hand="+hand+" result="+result);
  c.player.getInventory().selectedSlot=mealSlot;nextMeal=now+40;
  return false;
 }

 private void traceFarm(MinecraftClient c){
  if(builder!=null||blueprintBuilder!=null||returning)return;
  long now=c.world.getTime();
  String progress=stage+"/"+(stage==Stage.WALK?travel:"")+"/"+zoneIndex+"/"+tileCursor+"/"+checked+"/"
      +harvested+"/"+planted+"/"+stored+"/"+collected+"/"+scanPass+"/"+(task==null?"-":task.cell())+"/"+c.player.getBlockPos();
  if(!progress.equals(farmProgress)||now<lastFarmProgress){farmProgress=progress;lastFarmProgress=now;}
  if(now<nextFarmTrace)return;
  nextFarmTrace=now+160;
  log("FARM_STATE stage="+stage+" travel="+travel+" zone="+zoneIndex+"/"+zones.size()
      +" cell="+tileCursor+" checked="+checked+"/"+total+" task="+(task==null?"none":task.action()+"@"+task.cell().toShortString())
      +" free="+free(c)+" ready="+readyTasks.size()+" unsown="+unsown.size()+" delay="+delay+" status="+status
      +" chest="+chestPos+" routeNodes="+walk.expanded()+" seedSourceCount="+config.chests(scope,true).size()+" harvestChestCount="+config.chests(scope,false).size()+" warnings="+warnings+" unchangedTicks="+(now-lastFarmProgress));
  if(now-lastFarmProgress>=480&&c.currentScreen==null&&!eating&&!seekingHoe&&now>=nextHoeRetry
      &&(stage==Stage.SCAN||stage==Stage.ACT||stage==Stage.PICKUP)){
   log("FARM_RECOVER stage="+stage+" task="+task);
   if(task!=null)blocked.put(task.cell(),System.currentTimeMillis()+10000);
   interrupt(c);skip(c,"Повторю застрявшую работу при следующем обходе");stage=Stage.SCAN;lastFarmProgress=now;
  }
 }

 public void tick(MinecraftClient c){
  if(!hasJob())return;
  if(c.player==null||c.world!=world||!scope.equals(StorageConfig.scope(c))){finish(c,"Мир изменился");return;}
  if(!active){
   if(suspendedByMenu&&c.currentScreen==null){
    resume(c);
    if(active){suspendedByMenu=false;log("FARM_MENU_RESUME");}
   }
   if(!active)return;
  }
  if(!c.player.isAlive()){log("FARM_DEATH "+c.player.getBlockPos().toShortString());pause(c,"Персонаж погиб");return;}
  if(c.currentScreen instanceof GameMenuScreen){if(reportRunning)report.suspend();if(trial!=null)trial.suspend();c.setScreen(null);return;}
  if(c.currentScreen instanceof com.example.craftassistant.ui.FarmScreen
      ||hasBlueprintJob()&&c.currentScreen instanceof com.example.craftassistant.ui.BuildingScreen){if(trial!=null)trial.suspend();interrupt(c);return;}
  if(blueprintBuilder!=null&&blueprintBuilder.expectsCartMenu(c)){blueprintBuilder.tick(c);return;}
  if(c.currentScreen!=null&&stage!=Stage.CHEST_OPEN&&stage!=Stage.CHEST_TRANSFER&&stage!=Stage.CHEST_WAIT){
   boolean harvesting=builder==null&&blueprintBuilder==null&&!returning;
   log("FARM_MENU_PAUSE screen="+c.currentScreen.getClass().getName()+" stage="+stage);
   pause(c,"Открыто другое меню");suspendedByMenu=harvesting;return;
  }
  if(reportRunning){
   boolean chest=stage==Stage.CHEST_OPEN||stage==Stage.CHEST_TRANSFER||stage==Stage.CHEST_WAIT;
   String crop=!seekingHoe&&!fetchingMeal&&!chest&&stage!=Stage.REST&&zoneIndex<zones.size()?zones.get(zoneIndex).crop().name():null;
   report.tick(System.nanoTime(),crop,trialInventory(c),!chest);
  }
  if(trial!=null){
   boolean chest=stage==Stage.CHEST_OPEN||stage==Stage.CHEST_TRANSFER||stage==Stage.CHEST_WAIT;
   trial.tick(System.nanoTime(),eating?"EAT":stage==Stage.WALK?travel.name():stage.name(),trialInventory(c),!chest);
   if(trial.finished()&&!chest&&stage!=Stage.BREAK&&stage!=Stage.VERIFY&&!eating){
    finish(c,"Испытание завершено • craft-assistant-farm-trials.log");return;
   }
  }
  foodClock++;traceFarm(c);
  if(passageBlock!=null){tickPassage(c);return;}
  if(eating){eat(c);return;}
  if(c.currentScreen==null&&(swim.active()||c.player.isTouchingWater())){
   if(!swim.active()){
    swim.prefer(walk.intendedBank(c));
    if(blueprintBuilder!=null)blueprintBuilder.interrupt(c);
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
  confirmBerries(c);
  boolean syncingSlot=delay>0&&delay<=3;
  if(!syncingSlot&&eat(c))return;
  if(delay>0){delay--;return;}
  if(mealChest){
   mealChest=false;
   if(seekingHoe&&needHoe&&constructionItem==null){seekHoe(c);return;}
   if(visitChest(c,supply,wantedSeed,needHoe))return;
   closeChest(c,false);return;
  }
  if(fetchingMeal&&stage!=Stage.WALK&&stage!=Stage.CHEST_OPEN&&stage!=Stage.CHEST_TRANSFER&&stage!=Stage.CHEST_WAIT){
   continueFoodSearch(c);return;
  }
  if(clearBackpack&&(stage==Stage.SCAN||stage==Stage.ACT)){
   if(visitChest(c,false,"",false))return;
   closeChest(c,false);
   nextBackpackCheck=c.world.getTime()+200;
   log("FARM_BACKPACK_NO_DESTINATION freeSlots="+free(c));
   return;
  }
  if(buildUnloading&&stage==Stage.SCAN){if(!visitChest(c,false,"",false))closeChest(c,false);return;}
  if(buildDropWalk){
   var result=walk.tick(c);
   if(result!=WarehouseWalk.Result.WALKING){buildDropWalk=false;buildDropRetry=c.world.getTime()+10;if(result==WarehouseWalk.Result.BLOCKED&&buildDropId!=null)blockedBuildDrops.add(buildDropId);}
   return;
  }
  if(returning&&stage==Stage.SCAN){returnInventory(c);return;}
  if(blueprintBuilder!=null&&(!buildUnloading&&(constructionItem==null||stage==Stage.SCAN))){constructionItem=null;blueprintBuilder.tick(c);return;}
  if(builder!=null&&(!buildUnloading&&(constructionItem==null||stage==Stage.SCAN))){
   constructionItem=null;builder.tick(c);return;
  }
  switch(stage){
   case SCAN -> scan(c);
   case ACT -> {if(!(seekingHoe||nextHoeRetry>0)||!seekHoe(c))act(c);}
   case REST -> {stage=Stage.SCAN;scan(c);}
   case WALK -> {
    if(travel==Travel.BERRY_ROW){
     pickWhileWalking(c);
     var result=walk.tick(c);
     if(result==WarehouseWalk.Result.BLOCKED&&walk.failure().contains("вмешательство")){pause(c,"Ручное управление — ферма на паузе");return;}
     if(result!=WarehouseWalk.Result.WALKING){stage=Stage.SCAN;nextBerryRow=c.world.getTime()+12;}
     return;
    }
    if(travel==Travel.DROP&&tactic!=Tactic.LOCAL&&tileDropsChecked&&zoneIndex<zones.size()
        &&zones.get(zoneIndex).crop().kind==FarmRules.Kind.FIELD&&c.player.isOnGround()&&c.world.getTime()%6==0
        &&plantWithinReach(c,zones.get(zoneIndex))){walk.stop(c);seekingDrop=null;pickupWaiting=false;return;}
    if(travel==Travel.DROP&&seekingDrop!=null&&seekingDrop.isAlive()&&seekingDrop.getBlockPos().getSquaredDistance(dropPos)>2){
    dropPos=seekingDrop.getBlockPos();
    if(!walk.beginPickup(c,seekingDrop.getPos(),berryAudit)){stage=Stage.PICKUP;seekingDrop=null;}
    return;
   }
   if(travel==Travel.DROP && seekingDrop!=null && (!seekingDrop.isAlive() ||
       PickupReach.overlaps(c.player.getX(),c.player.getY(),c.player.getZ(),seekingDrop.getX(),seekingDrop.getY(),seekingDrop.getZ()))){
     walk.stop(c);stage=Stage.PICKUP;pickupWaiting=true;delay=5;return;
    }
    if(travel==Travel.TASK&&task!=null&&c.world.getTime()%8==0&&task.zone().crop().kind!=FarmRules.Kind.BERRY){
     var previous=task;harvestOnArrival(c);
     if(task!=previous){walk.stop(c);stage=Stage.ACT;return;}
    }
    if(travel==Travel.CHEST&&!buildUnloading&&!supply&&!returning&&!clearBackpack
        &&unloadGoals.stream().noneMatch(p->chestValid(c,p))){
     walk.stop(c);storageNotice(c);closeChest(c,false);return;
    }
    var result=walk.tick(c);if(result==WarehouseWalk.Result.WALKING){if(walk.planning())status="Строю маршрут • "+walk.expanded()+" узлов";return;}
    if(result==WarehouseWalk.Result.BLOCKED){log("ROUTE_BLOCKED "+travel+" "+walk.failure()+" feet="+c.player.getPos()+" block="+FarmPlanner.id(c.world.getBlockState(c.player.getBlockPos())));
     if(walk.failure().contains("вмешательство")){pause(c,"Ручное управление — ферма на паузе");return;}
     if((travel==Travel.TASK||travel==Travel.ASIDE)&&c.world.getTime()>=nextEscape&&walk.beginPitEscape(c)){
      nextEscape=c.world.getTime()+100;
      travel=Travel.ESCAPE;status="Выхожу из ямы";return;
     }
     if(travel==Travel.TASK||travel==Travel.ASIDE||travel==Travel.ESCAPE){skip(c,"Нет маршрута к грядке");return;}
     if(travel==Travel.CHEST){if(fetchingMeal||seekingHoe&&needHoe&&constructionItem==null)closeChest(c,true);else if(constructionItem!=null){if(builder!=null)builder.deferSupplies(c);fetchingMeal=fetchingBuildTool=false;constructionItem=null;stage=Stage.SCAN;}else if(clearBackpack||buildUnloading)closeChest(c,true);else if(!returning&&!supply){if(clearUnloadPassage(c))return;storageNotice(c);closeChest(c,false);}else if(returning)finish(c,completion+" • склад недоступен, остатки в инвентаре");else pause(c,"Нет маршрута к сундуку: "+walk.failure());return;}
     if(travel==Travel.DROP){missedDrops.put(dropPos,c.world.getTime()+200);seekingDrop=null;stage=Stage.PICKUP;return;}
    }
    if(travel==Travel.FIELD_CENTER){stage=Stage.SCAN;}
    else if(travel==Travel.FRONTIER){if(frontier!=null&&!c.world.isChunkLoaded(frontier)){long key=net.minecraft.util.math.ChunkPos.toLong(frontier.getX()>>4,frontier.getZ()>>4);frontierRetry.put(key,System.currentTimeMillis()+30000);warn("Нет прохода к незагруженному участку");}frontier=null;stage=Stage.SCAN;delay=3;}
    else if(travel==Travel.CHEST&&(fetchingMeal||seekingHoe&&needHoe&&constructionItem==null)){
     if(chestValid(c,chestPos)&&chestHit(c,chestPos)!=null)openChest(c,chestPos);
     else closeChest(c,true);
    }
    else if(travel==Travel.CHEST){if(!visitChest(c,supply,wantedSeed,needHoe)){if(constructionItem!=null){fetchingMeal=fetchingBuildTool=false;constructionItem=null;stage=Stage.SCAN;}else if(clearBackpack||buildUnloading)closeChest(c,true);else if(!returning&&!supply){storageNotice(c);closeChest(c,true);}else if(returning)finish(c,completion+" • склад недоступен, остатки в инвентаре");else pause(c,"Сундук недоступен");}}
    else if(travel==Travel.DROP){stage=Stage.PICKUP;pickupWaiting=true;delay=6;}
    else {if(travel==Travel.TASK){chooseReachedTask(c);harvestOnArrival(c);}stage=Stage.ACT;}
   }
   case BREAK -> {
    if(changed(c)){c.interactionManager.cancelBlockBreaking();stage=Stage.VERIFY;stable=1;return;}
    if(!hoe(c.player.getMainHandStack())){c.interactionManager.cancelBlockBreaking();stage=Stage.ACT;return;}
    if(--timeout<=0){c.interactionManager.cancelBlockBreaking();skip(c,"Сервер не подтвердил сбор");return;}
    var hit=WarehouseWalk.visible(c,c.player.getEyePos(),task.target());
    if(hit==null||!FarmPlanner.stillValid(c,task,config.till())){c.interactionManager.cancelBlockBreaking();skip(c,"Растение изменилось");return;}
    c.interactionManager.updateBlockBreakingProgress(task.target(),hit.getSide());
   }
   case VERIFY -> {
    if(changed(c)){if(++stable>=2)completeAction(c);}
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
    if(!validHandler(c)){if((fetchingMeal||seekingHoe&&needHoe)&&owned!=null&&owned.getCursorStack().isEmpty())closeChest(c,true);else pause(c,"Сундук изменился");return;}
    long n=count(c,pending);if(supply?n>before:n<before){if(constructionItem!=null||returning){
      if(supply)loadedConstruction=true;
      if(fetchingMeal)log("FARM_FOOD_TAKE chest="+chestPos+" item="+id(pending)+" count="+(n-before));
      log("BUILD_CHEST_"+(supply?"TAKE":"RETURN")+" chest="+chestPos.toShortString()+" item="+Registries.ITEM.getId(pending.getItem())+" name="+pending.getName().getString()+" count="+Math.abs(n-before));
     }
     if(clearBackpack&&!supply)log("FARM_BACKPACK_DEPOSIT chest="+chestPos.toShortString()+" item="+id(pending)+" count="+(before-n));
     if(!supply&&!clearBackpack&&!buildUnloading){
      stored+=(int)(before-n);
      if(reportRunning)report.stored.merge(id(pending),(int)(before-n),Integer::sum);
      if(trial!=null)trial.stored.merge(id(pending),(int)(before-n),Integer::sum);
     }stage=Stage.CHEST_TRANSFER;return;}
    if(--timeout<=0){closeChest(c,true);warn("Перенос не подтверждён");}
   }
  }
 }
}
