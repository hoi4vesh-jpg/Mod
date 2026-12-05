package com.example.craftassistant.farm;
import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.storage.*;
import net.fabricmc.fabric.api.client.rendering.v1.*;
import net.fabricmc.fabric.api.event.player.*;
import net.minecraft.block.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.text.Text;
import net.minecraft.util.*;
import net.minecraft.util.math.*;
import java.util.*;
public final class FarmEdit {
 public enum Mode{ZONE,HARVEST,SUPPLY}
 private static Mode mode;private static FarmRules.Crop crop=FarmRules.Crop.CARROT;
 private static String scope="";private static BlockPos first;private static boolean visible=true;
 public static boolean active(){return mode!=null;}public static boolean visible(){return visible;}public static void toggle(){visible=!visible;}
 public static void stop(){mode=null;first=null;scope="";}
 public static void start(MinecraftClient c,Mode m,FarmRules.Crop selected){
  if(c.player==null||StorageConfig.scope(c).isEmpty()||FarmAssistant.busyOther()||CraftAssistantClient.FARM.hasJob())return;
  StorageEdit.stop();mode=m;crop=selected;scope=StorageConfig.scope(c);first=null;c.setScreen(null);
 }
 private static boolean editing(MinecraftClient c){return active()&&scope.equals(StorageConfig.scope(c))&&!CraftAssistantClient.FARM.hasJob()&&!FarmAssistant.busyOther();}
 private static BlockPos ground(MinecraftClient c,BlockPos p){
  if(crop.kind==FarmRules.Kind.COCOA)return p;
  var name=FarmPlanner.id(c.world.getBlockState(p));
  if(name.equals(crop.plant)||name.equals("attached_"+crop.plant)||name.equals(crop.fruit())||crop==FarmRules.Crop.BAMBOO&&name.equals("bamboo_sapling")){
   p=p.down();if(crop.kind==FarmRules.Kind.COLUMN)while(FarmPlanner.id(c.world.getBlockState(p)).equals(crop.plant))p=p.down();
  }return p;
 }
 public static void register(){
  UseBlockCallback.EVENT.register((player,world,hand,hit)->{
   var c=MinecraftClient.getInstance();if(!world.isClient||player!=c.player||!editing(c))return ActionResult.PASS;
   if(hand!=Hand.MAIN_HAND)return ActionResult.FAIL;
   var cfg=CraftAssistantClient.FARM.config();BlockPos pos=hit.getBlockPos();
   if(mode==Mode.ZONE){
    pos=ground(c,pos);
    if(first==null){first=pos.toImmutable();player.sendMessage(Text.literal("[Ферма] Первый угол. Выбери второй угол грунта."),true);}
    else {var z=FarmConfig.Zone.of(scope,first,pos,crop);boolean ok=cfg.add(z);first=null;player.sendMessage(Text.literal(ok?"[Ферма] "+crop.label+" — зона сохранена":"[Ферма] Пересечение зон или слишком большой объём (до 262 144 блоков)"),false);}
   }else if(StorageAssistant.container(c,pos)&&(world.getBlockState(pos).getBlock() instanceof ChestBlock||world.getBlockState(pos).getBlock() instanceof BarrelBlock)){
    var other=StorageAssistant.otherChestHalf(c,pos);
    if(CraftAssistantClient.SORTER.config().excluded(scope,pos)||other!=null&&CraftAssistantClient.SORTER.config().excluded(scope,other)){player.sendMessage(Text.literal("[Ферма] Сундук защищён складом"),true);return ActionResult.FAIL;}
    cfg.chest(scope,pos,mode==Mode.SUPPLY);if(other!=null)cfg.chest(scope,other,mode==Mode.SUPPLY);
    player.sendMessage(Text.literal("[Ферма] Назначено: "+(mode==Mode.SUPPLY?"Семена и инструменты":"Урожай")),true);
   }
   return ActionResult.FAIL;
  });
  AttackBlockCallback.EVENT.register((player,world,hand,pos,dir)->{
   var c=MinecraftClient.getInstance();if(!world.isClient||player!=c.player||!editing(c))return ActionResult.PASS;
   if(hand!=Hand.MAIN_HAND)return ActionResult.FAIL;
   var cfg=CraftAssistantClient.FARM.config();
   if(mode==Mode.ZONE){if(first!=null)first=null;else {cfg.remove(scope,ground(c,pos));if(cfg.zones(scope).stream().noneMatch(z->z.contains(pos)))cfg.remove(scope,pos.down());}}
   else if(StorageAssistant.container(c,pos)){cfg.removeChest(scope,pos);var other=StorageAssistant.otherChestHalf(c,pos);if(other!=null)cfg.removeChest(scope,other);}
   player.sendMessage(Text.literal("[Ферма] Разметка снята"),true);return ActionResult.FAIL;
  });
  HudRenderCallback.EVENT.register((ctx,tick)->{
   var c=MinecraftClient.getInstance();if(c.player==null)return;var f=CraftAssistantClient.FARM;
   if(editing(c)){
    ctx.fill(5,5,280,42,0xCC172D23);ctx.drawTextWithShadow(c.textRenderer,"ФЕРМА • "+(mode==Mode.ZONE?crop.label:mode==Mode.SUPPLY?"Семена / инструменты":"Сундуки урожая"),8,8,0xFFA8E6A4);
    ctx.drawTextWithShadow(c.textRenderer,mode==Mode.ZONE?(first==null?"ПКМ — первый угол грунта":"ПКМ — второй угол грунта"):"ПКМ — назначить сундук",8,20,0xFFFFFFFF);
    ctx.drawTextWithShadow(c.textRenderer,"ЛКМ — удалить | F6 — меню | Num1 — выход",8,32,0xFFFFFFFF);
   }else if(f.hasJob()){
    int width=Math.min(270,c.getWindow().getScaledWidth()-12);ctx.fill(5,5,5+width,49,0xCC172D23);
    ctx.drawTextWithShadow(c.textRenderer,c.textRenderer.trimToWidth("ФЕРМА • "+f.status(),width-6),8,8,0xFFA8E6A4);
    ctx.drawTextWithShadow(c.textRenderer,"Сбор "+f.harvested()+" | Посадка "+f.planted()+" | Выгрузка "+f.stored(),8,20,0xFFFFFFFF);
    ctx.drawTextWithShadow(c.textRenderer,"Проверено "+f.checked()+"/"+f.total()+" • F6",8,32,0xFFB4DBCC);
    ctx.fill(8,44,5+width-3,46,0xFF304438);if(f.total()>0)ctx.fill(8,44,8+(int)((width-6)*Math.min(1,f.checked()/(double)f.total())),46,0xFF74C46A);
   }
  });
  WorldRenderEvents.AFTER_ENTITIES.register(context->{
   var c=MinecraftClient.getInstance();if(c.player==null||c.world==null||context.consumers()==null)return;
   var f=CraftAssistantClient.FARM;var route=f.route();if(!visible&&!editing(c)&&route.isEmpty())return;
   var matrices=context.matrixStack();var cam=context.camera().getPos();matrices.push();matrices.translate(-cam.x,-cam.y,-cam.z);
   var vertices=context.consumers().getBuffer(RenderLayer.getLines());String sc=StorageConfig.scope(c);
   if(visible||editing(c)){
    for(var z:f.config().zones(sc)){var box=new Box(z.minX(),z.minY(),z.minZ(),z.maxX()+1,z.maxY()+2,z.maxZ()+1);if(box.expand(96).contains(c.player.getPos()))draw(matrices,vertices,box,z.crop().color);}
    for(boolean supply:new boolean[]{false,true})for(var chest:f.config().chests(sc,supply))if(c.player.squaredDistanceTo(Vec3d.ofCenter(chest.pos()))<4096)draw(matrices,vertices,new Box(chest.pos()).expand(.03),supply?0xE2B85A:0x74C46A);
    if(editing(c)&&first!=null){draw(matrices,vertices,new Box(first).expand(.04),crop.color);if(c.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult hit){var z=FarmConfig.Zone.of(sc,first,ground(c,hit.getBlockPos()),crop);draw(matrices,vertices,new Box(z.minX(),z.minY(),z.minZ(),z.maxX()+1,z.maxY()+2,z.maxZ()+1),crop.color);}}
   }
   for(int i=1;i<route.size();i++){var a=route.get(i-1);var b=route.get(i);int steps=Math.max(1,(int)Math.ceil(a.distanceTo(b)*5));for(int k=0;k<=steps;k++){var v=a.lerp(b,k/(double)steps);draw(matrices,vertices,new Box(v.x-.045,v.y-.025,v.z-.045,v.x+.045,v.y+.025,v.z+.045),0x88EE78);}}
   matrices.pop();
  });
 }
 private static void draw(net.minecraft.client.util.math.MatrixStack matrices,VertexConsumer vertices,Box box,int rgb){WorldRenderer.drawBox(matrices,vertices,box,((rgb>>16)&255)/255f,((rgb>>8)&255)/255f,(rgb&255)/255f,.85f);}
}
