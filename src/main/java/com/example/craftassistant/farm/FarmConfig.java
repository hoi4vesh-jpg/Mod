package com.example.craftassistant.farm;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.math.BlockPos;
import java.nio.file.*;
import java.util.*;
public final class FarmConfig {
 public record Zone(String scope,int minX,int minY,int minZ,int maxX,int maxY,int maxZ,FarmRules.Crop crop,boolean built,int layout){
  public Zone(String scope,int minX,int minY,int minZ,int maxX,int maxY,int maxZ,FarmRules.Crop crop,boolean built){
   this(scope,minX,minY,minZ,maxX,maxY,maxZ,crop,built,0);
  }
  public Zone(String scope,int minX,int minY,int minZ,int maxX,int maxY,int maxZ,FarmRules.Crop crop){
   this(scope,minX,minY,minZ,maxX,maxY,maxZ,crop,false);
  }
  public static Zone of(String scope,BlockPos a,BlockPos b,FarmRules.Crop crop){return new Zone(scope,Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),Math.max(a.getX(),b.getX()),Math.max(a.getY(),b.getY()),Math.max(a.getZ(),b.getZ()),crop);}
  public boolean adaptive(){return built&&layout!=0;}
  public long floorSize(){return (maxX-(long)minX+1)*(maxZ-(long)minZ+1);}
  public long size(){return (maxX-(long)minX+1)*(maxY-(long)minY+1)*(maxZ-(long)minZ+1);}
  public boolean contains(BlockPos p){return p.getX()>=minX&&p.getX()<=maxX&&p.getY()>=minY&&p.getY()<=maxY&&p.getZ()>=minZ&&p.getZ()<=maxZ;}
  public boolean overlaps(Zone z){return scope.equals(z.scope)&&minX<=z.maxX&&maxX>=z.minX&&minY<=z.maxY&&maxY>=z.minY&&minZ<=z.maxZ&&maxZ>=z.minZ;}
  public BlockPos cell(long index){int w=maxX-minX+1,l=maxZ-minZ+1;int x=(int)(index%w),z=(int)((index/w)%l),y=(int)(index/((long)w*l));return new BlockPos(minX+(z%2==0?x:w-1-x),minY+y,minZ+z);}
 }
 public record Chest(String scope,int x,int y,int z,boolean supply,boolean construction){public BlockPos pos(){return new BlockPos(x,y,z);}}
 private record Data(List<Zone> zones,List<Chest> chests,int reserve,boolean till,boolean continuous,List<Zone> disabled,List<FarmRules.Crop> priorities,List<Zone> water,String structuralBlock,List<Anchor> anchors,String pathBlock){}
 private final Path path=FabricLoader.getInstance().getConfigDir().resolve("craft-assistant-farm.json");
 private final Gson gson=new GsonBuilder().setPrettyPrinting().create();
 private final List<Zone> zones=new ArrayList<>();private final List<Chest> chests=new ArrayList<>();
 private final List<Zone> water=new ArrayList<>();
 public List<Zone> water(String scope){return water.stream().filter(z->z.scope().equals(scope)).toList();}
 public boolean addWater(Zone z){if(z.size()<1||z.size()>4096)return false;water.add(z);persist();return true;}
 public void removeWater(String scope,BlockPos p){water.removeIf(z->z.scope().equals(scope)&&z.contains(p));persist();}
 public List<Chest> construction(String scope){return chests.stream().filter(c->c.scope().equals(scope)&&c.construction()).toList();}
 private String pathBlock;
 public net.minecraft.block.Block pathBlock(){
  return pathBlock==null?null:net.minecraft.registry.Registries.BLOCK.getOrEmpty(net.minecraft.util.Identifier.tryParse(pathBlock)).orElse(null);
 }
 public void pathBlock(net.minecraft.block.Block block){pathBlock=net.minecraft.registry.Registries.BLOCK.getId(block).toString();persist();}
 private String structuralBlock="minecraft:dirt";
 public net.minecraft.block.Block structuralBlock(){
  var block=net.minecraft.registry.Registries.BLOCK.get(net.minecraft.util.Identifier.tryParse(structuralBlock));
  return block==net.minecraft.block.Blocks.AIR?net.minecraft.block.Blocks.DIRT:block;
 }
 public void structuralBlock(net.minecraft.block.Block block){
  structuralBlock=net.minecraft.registry.Registries.BLOCK.getId(block).toString();save();
 }
 public record Anchor(String scope,Blueprint.Design design,int x,int y,int z,int modules,String material,int turns,boolean mirrored,String caneSoil,boolean longCane,Map<String,String> palette){
  public BlockPos pos(){return new BlockPos(x,y,z);}
 }
 private final List<Anchor> anchors=new ArrayList<>();
 public Anchor anchor(String scope,Blueprint.Design design){
  return anchors.stream().filter(a->a.scope().equals(scope)&&a.design()==design).findFirst().orElse(null);
 }
 void remember(String scope,Blueprint plan){
  var p=plan.origin;
  anchors.removeIf(a->a.scope().equals(scope)&&a.design()==plan.design);
  anchors.add(new Anchor(scope,plan.design,p.getX(),p.getY(),p.getZ(),plan.modules,net.minecraft.registry.Registries.BLOCK.getId(plan.material()).toString(),plan.turns,plan.mirrored,net.minecraft.registry.Registries.BLOCK.getId(plan.caneSoil()).toString(),plan.longCane,BuildPalette.encode(plan.palette())));
  save();
 }
 private long fieldRevision;
 public long fieldRevision(){return fieldRevision;}
 private final List<Zone> disabled=new ArrayList<>();
 private final List<FarmRules.Crop> priorities=new ArrayList<>(List.of(FarmRules.Crop.values()));
 public boolean enabled(Zone z){return !disabled.contains(z);}
 public void toggle(Zone z){if(!disabled.remove(z))disabled.add(z);save();}
 public int priority(FarmRules.Crop crop){return priorities.indexOf(crop);}
 public void promote(FarmRules.Crop crop){priorities.remove(crop);priorities.add(0,crop);save();}
 private int reserve=32;private boolean till=true,continuous=true;
 public void load(){try{if(Files.isRegularFile(path)){var data=gson.fromJson(Files.readString(path),Data.class);if(data!=null){if(data.structuralBlock()!=null&&net.minecraft.util.Identifier.tryParse(data.structuralBlock())!=null)structuralBlock=data.structuralBlock();if(data.pathBlock()!=null&&net.minecraft.util.Identifier.tryParse(data.pathBlock())!=null)pathBlock=data.pathBlock();if(data.anchors()!=null)anchors.addAll(data.anchors());if(data.water()!=null)water.addAll(data.water());if(data.disabled()!=null)disabled.addAll(data.disabled());if(data.priorities()!=null){var order=new LinkedHashSet<>(data.priorities());order.remove(null);order.addAll(priorities);priorities.clear();priorities.addAll(order);}if(data.zones()!=null)zones.addAll(data.zones());if(data.chests()!=null)chests.addAll(data.chests());reserve=Math.max(1,Math.min(64,data.reserve()));till=data.till();continuous=data.continuous();}}}catch(Exception e){org.slf4j.LoggerFactory.getLogger("Craft Assistant").warn("Farm config load",e);}}
 private void save(){fieldRevision++;persist();}
 private void persist(){try{Files.createDirectories(path.getParent());var tmp=path.resolveSibling(path.getFileName()+".tmp");Files.writeString(tmp,gson.toJson(new Data(zones,chests,reserve,till,continuous,disabled,priorities,water,structuralBlock,anchors,pathBlock)));Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING);}catch(Exception e){org.slf4j.LoggerFactory.getLogger("Craft Assistant").warn("Farm config save",e);}}
 public List<Zone> zones(String scope){return zones.stream().filter(z->z.scope().equals(scope)).toList();}
 public List<Chest> chests(String scope,boolean supply){return chests.stream().filter(z->z.scope().equals(scope)&&!z.construction()&&z.supply()==supply).toList();}
 public boolean add(Zone z){if(z.scope().isEmpty()||z.size()<1||z.size()>262144||zones.stream().anyMatch(z::overlaps))return false;zones.add(z);save();return true;}
 public void remove(String scope,BlockPos pos){zones.removeIf(z->z.scope().equals(scope)&&z.contains(pos));save();}
 public void remove(Zone z){if(zones.remove(z)){disabled.remove(z);save();}}
 public boolean resize(Zone old,Zone next){int i=zones.indexOf(old);if(i<0||!old.scope().equals(next.scope())||next.size()<1||next.size()>262144)return false;for(int k=0;k<zones.size();k++)if(k!=i&&next.overlaps(zones.get(k)))return false;if(disabled.remove(old))disabled.add(next);zones.set(i,next);save();return true;}
 public void chest(String scope,BlockPos pos,boolean supply){chest(scope,pos,supply,false);}
 public void chest(String scope,BlockPos pos,boolean supply,boolean construction){if(scope.isEmpty())return;chests.removeIf(c->c.scope().equals(scope)&&c.pos().equals(pos));chests.add(new Chest(scope,pos.getX(),pos.getY(),pos.getZ(),supply,construction));persist();}
 public boolean reserved(String scope,BlockPos pos){return chests.stream().anyMatch(c->c.scope().equals(scope)&&c.pos().equals(pos));}
 public void removeChest(String scope,BlockPos pos){chests.removeIf(c->c.scope().equals(scope)&&c.pos().equals(pos));persist();}
 public int reserve(){return reserve;} public void cycleReserve(){reserve=reserve==16?32:reserve==32?64:16;save();}
 public boolean till(){return till;}public void toggleTill(){till=!till;save();}
 public boolean continuous(){return continuous;}public void toggleContinuous(){continuous=!continuous;save();}
}
