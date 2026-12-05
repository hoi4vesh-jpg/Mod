package com.example.craftassistant.farm;
import net.minecraft.block.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.state.property.IntProperty;
import net.minecraft.util.math.*;
import java.util.*;
public final class FarmPlanner{
 public enum Action{TILL,PLANT,BREAK,USE}
 public record Task(FarmConfig.Zone zone,BlockPos cell,BlockPos target,Direction face,Action action){}
 public record Check(Task task,String warning){}
 private static Check none(String reason){return new Check(null,reason);}
 private static Check task(FarmConfig.Zone z,BlockPos cell,BlockPos target,Direction face,Action action){return new Check(new Task(z,cell,target,face,action),"");}
 public static String id(BlockState s){return Registries.BLOCK.getId(s.getBlock()).getPath();}
 private static int age(BlockState s){for(var p:s.getProperties())if(p instanceof IntProperty ip&&p.getName().equals("age"))return s.get(ip);return -1;}
 private static boolean water(MinecraftClient c,BlockPos p){return c.world.isChunkLoaded(p)&&c.world.getFluidState(p).isIn(FluidTags.WATER);}
 public static boolean hydrated(MinecraftClient c,BlockPos p){for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++)for(int y=0;y<=1;y++)if(water(c,p.add(x,y,z)))return true;return false;}
 private static boolean caneWater(MinecraftClient c,BlockPos p){for(var d:Direction.Type.HORIZONTAL)if(water(c,p.offset(d))||c.world.getBlockState(p.offset(d)).isOf(Blocks.FROSTED_ICE))return true;return false;}
 private static boolean light(MinecraftClient c,FarmRules.Crop crop,BlockPos p){
  return FarmRules.enoughLight(crop,c.world.getLightLevel(crop==FarmRules.Crop.BERRY?p.up():p));
 }
 private static boolean fruitGround(FarmConfig.Zone z,BlockPos ground){
  return z.adaptive()?FarmLayout.cell(z,ground)==FarmLayout.Cell.FRUIT:!FarmRules.fruitRow(ground.getX(),z.minX());
 }
 private static boolean room(MinecraftClient c,BlockPos p){return c.world.isChunkLoaded(p)&&c.world.getBlockState(p).isAir()&&c.world.getFluidState(p).isEmpty();}
 public static Check inspect(MinecraftClient c,FarmConfig.Zone z,BlockPos ground,boolean till){
  if(!z.contains(ground)||!c.world.isChunkLoaded(ground)||!c.world.isChunkLoaded(ground.up()))return none("Чанк не загружен");
  var crop=z.crop();
  if(z.built()){
   if(crop==FarmRules.Crop.COCOA){
    if(ground.getY()!=z.maxY()||FarmLayout.cell(z,ground)!=FarmLayout.Cell.BED)return none("");
   }else if(FarmLayout.cell(z,ground)!=FarmLayout.Cell.BED
      && !(crop.kind==FarmRules.Kind.FRUIT&&fruitGround(z,ground)
      && id(c.world.getBlockState(ground.up())).equals(crop.fruit())))return none("");
  }
  var base=c.world.getBlockState(ground);String soil=id(base);
  if(crop.kind==FarmRules.Kind.COCOA){
   if(!FarmRules.soil(crop,soil))return none("");
   for(var face:Direction.Type.HORIZONTAL){
    var p=ground.offset(face);var state=c.world.getBlockState(p);
    if(state.isOf(Blocks.COCOA)&&state.get(CocoaBlock.FACING)==face.getOpposite()&&FarmRules.ripe(crop,age(state)))return task(z,ground,p,face,Action.BREAK);
   }
   if(z.adaptive()){
    var face=FarmLayout.aisleDirection(z);
    if(room(c,ground.offset(face)))return task(z,ground,ground,face,Action.PLANT);
   }else for(var face:Direction.Type.HORIZONTAL)if(room(c,ground.offset(face)))return task(z,ground,ground,face,Action.PLANT);
   return none("");
  }
  BlockPos plant=ground.up();var state=c.world.getBlockState(plant);String name=id(state);
  if(crop.kind==FarmRules.Kind.FRUIT){
   if(name.equals(crop.fruit())){
    for(var face:Direction.Type.HORIZONTAL){
     BlockPos stem=plant.offset(face);var st=c.world.getBlockState(stem);
     if(z.contains(stem.down())&&id(st).equals("attached_"+crop.plant)&&st.get(AttachedStemBlock.FACING)==face.getOpposite())return task(z,ground,plant,Direction.UP,Action.BREAK);
    }
    return none("");
   }
   if(name.equals(crop.plant)||name.equals("attached_"+crop.plant))return none(fieldWarning(c,crop,ground,plant));
   // Reserve alternate rows for fruit; never convert their soil to farmland.
   if(fruitGround(z,ground))return none("");
  }else if(crop.kind==FarmRules.Kind.COLUMN){
   if(name.equals(crop.plant)){
    if(!FarmRules.soil(crop,soil))return none(""); // ignore upper segments as bases
    int height=1;while(height<32&&id(c.world.getBlockState(plant.up(height))).equals(crop.plant))height++;
    if(FarmRules.columnHarvest(crop,height))return task(z,ground,plant.up(),Direction.UP,Action.BREAK);
    return none(crop==FarmRules.Crop.BAMBOO&&!light(c,crop,plant.up(height))?"Бамбук: мало света":crop==FarmRules.Crop.CANE&&!caneWater(c,ground)?"Тростнику нужна вода рядом":"");
   }
   if(crop==FarmRules.Crop.BAMBOO&&state.isOf(Blocks.BAMBOO_SAPLING))return none("");
  }else if(name.equals(crop.plant)){
   if(FarmRules.ripe(crop,age(state)))return task(z,ground,plant,Direction.UP,crop.kind==FarmRules.Kind.BERRY?Action.USE:Action.BREAK);
   return none(crop.hoe()?fieldWarning(c,crop,ground,plant):!light(c,crop,plant)?"Недостаточно света":"");
  }
  if(!room(c,plant))return none("");
  if(crop.hoe()){
   if(!FarmRules.soil(crop,soil)&&!FarmRules.tillable(soil))return none("");
   if(!hydrated(c,ground))return none("Нет воды в радиусе 4");
   if(!light(c,crop,plant))return none("Недостаточно света");
   if(FarmRules.tillable(soil))return till?task(z,ground,ground,Direction.UP,Action.TILL):none("Вспашка выключена");
   if(crop.kind==FarmRules.Kind.FRUIT){
    boolean free=false;for(var d:Direction.Type.HORIZONTAL){var p=plant.offset(d);if(z.contains(p.down())&&room(c,p)&&fruitGround(z,p.down())&&Set.of("dirt","grass_block","farmland","coarse_dirt","podzol","moss_block").contains(id(c.world.getBlockState(p.down()))))free=true;}
    if(!free)return none("Нет места для плода");
   }
  }else{
   if(!FarmRules.soil(crop,soil))return none("");
   if(crop==FarmRules.Crop.CANE&&!caneWater(c,ground))return none("Тростнику нужна вода рядом");
   if(crop==FarmRules.Crop.CACTUS){for(var d:Direction.Type.HORIZONTAL)if(!room(c,plant.offset(d)))return none("Кактусу нужен свободный бок");}
   if(!light(c,crop,crop==FarmRules.Crop.BAMBOO?plant.up():plant))return none("Недостаточно света");
  }
  return task(z,ground,ground,Direction.UP,Action.PLANT);
 }
 private static String fieldWarning(MinecraftClient c,FarmRules.Crop crop,BlockPos ground,BlockPos plant){
  if(!light(c,crop,plant))return "Недостаточно света";
  if(!hydrated(c,ground)&&(!c.world.getBlockState(ground).isOf(Blocks.FARMLAND)||c.world.getBlockState(ground).get(FarmlandBlock.MOISTURE)==0))return "Сухая пашня";
  return "";
 }
 public static boolean stillValid(MinecraftClient c,Task task,boolean till){return task.equals(inspect(c,task.zone(),task.cell(),till).task());}
}
