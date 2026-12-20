package com.example.craftassistant.farm;
import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.ui.BuildingScreen;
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
 public enum Mode{ZONE,HARVEST,SUPPLY,RESIZE,BUILD,MATERIALS,WATER}
 private static Blueprint shown;
 private static Blueprint.Cell focus;
 private static int complete;
 private static boolean occupied;
 private static Mode mode;private static FarmRules.Crop crop=FarmRules.Crop.CARROT;
 private static String scope="";private static BlockPos first;private static boolean visible=true;
 private static FarmConfig.Zone resizing,resizeOriginal,buildSelection,draft;
 public static boolean canSave(MinecraftClient c){
  return active()&&scope.equals(StorageConfig.scope(c))&&(!removals.isEmpty()||draft!=null||mode==Mode.RESIZE||mode==Mode.MATERIALS||mode==Mode.HARVEST||mode==Mode.SUPPLY);
 }
 public static String save(MinecraftClient c){
  if(!canSave(c))return "Выбери оба угла";
  var cfg=CraftAssistantClient.FARM.config();
  boolean ok=switch(mode){
   case ZONE -> draft==null||cfg.add(draft);
   case WATER -> draft==null||cfg.addWater(draft);
   case RESIZE -> cfg.resize(resizeOriginal,resizing);
   default -> true;
  };
  if(!ok)return "Пересечение зон или превышен допустимый размер";
  for(var z:removals)if(mode==Mode.WATER)cfg.removeWater(scope,z.cell(0));else cfg.remove(z);
  chests.forEach((pos,add)->{if(add)cfg.chest(scope,pos,mode==Mode.SUPPLY,mode==Mode.MATERIALS);else cfg.removeChest(scope,pos);});
  boolean resume=resumeJob;stop();if(resume)CraftAssistantClient.FARM.resume(c);return "Разметка сохранена";
 }
 private static boolean suspended,resumeJob;
 private static final java.util.Map<BlockPos,Boolean> chests=new java.util.LinkedHashMap<>();
 public static boolean dirty(){return first!=null||draft!=null||!chests.isEmpty()||resizing!=null&&!resizing.equals(resizeOriginal)||!removals.isEmpty();}
 private static final java.util.Set<FarmConfig.Zone> removals=new java.util.LinkedHashSet<>();
 private static void begin(MinecraftClient c){boolean resume=resumeJob||CraftAssistantClient.FARM.hasJob()&&!CraftAssistantClient.FARM.paused();CraftAssistantClient.FARM.stop(c);stop();resumeJob=resume;}

 private static final boolean[] pressed=new boolean[6];
 public static boolean active(){return mode!=null;}public static boolean visible(){return visible;}public static void toggle(){visible=!visible;}
 public static void stopForHotkey(){resumeJob=false;suspend();}
 public static void suspend(){if(active())suspended=true;}
 public static boolean canResume(MinecraftClient c){return suspended&&active()&&scope.equals(StorageConfig.scope(c));}
 public static void resume(MinecraftClient c){
  if(!canResume(c)||CraftAssistantClient.FARM.hasJob()&&!CraftAssistantClient.FARM.paused()||FarmAssistant.busyOther())return;
  suspended=false;c.setScreen(null);
  if(buildSelection!=null)propose(c,buildSelection);
 }
 public static void stop(){removals.clear();chests.clear();resumeJob=false;suspended=false;mode=null;first=null;resizing=resizeOriginal=buildSelection=draft=null;scope="";java.util.Arrays.fill(pressed,false);}
 public static void resize(MinecraftClient c,FarmConfig.Zone z){if(c.player==null||FarmAssistant.busyOther()||!z.scope().equals(StorageConfig.scope(c)))return;begin(c);StorageEdit.stop();mode=Mode.RESIZE;crop=z.crop();scope=z.scope();resizing=resizeOriginal=z;c.setScreen(null);}
 public static void tick(MinecraftClient c){
  if(mode!=Mode.RESIZE||resizing==null||c.player==null||!editing(c)||c.currentScreen!=null)return;
  int[] keys={262,263,265,264,266,267};var forward=c.player.getHorizontalFacing();var dirs=new Direction[]{forward.rotateYClockwise(),forward.rotateYCounterclockwise(),forward,forward.getOpposite(),Direction.UP,Direction.DOWN};
  for(int i=0;i<keys.length;i++){boolean down=net.minecraft.client.util.InputUtil.isKeyPressed(c.getWindow().getHandle(),keys[i]);if(down&&!pressed[i])adjust(c,dirs[i],net.minecraft.client.gui.screen.Screen.hasShiftDown()?-1:1,net.minecraft.client.gui.screen.Screen.hasControlDown()?5:1);pressed[i]=down;}
 }
 private static void adjust(MinecraftClient c,Direction dir,int sign,int step){
  var z=resizing;int[] a={z.minX(),z.minY(),z.minZ(),z.maxX(),z.maxY(),z.maxZ()};int axis=switch(dir.getAxis()){case X->0;case Y->1;case Z->2;};boolean positive=dir.getDirection()==Direction.AxisDirection.POSITIVE;
  int i=axis+(positive?3:0),delta=step*sign*(positive?1:-1);a[i]=positive?Math.max(a[axis],a[i]+delta):Math.min(a[axis+3],a[i]+delta);
  if(a[1]<c.world.getBottomY()||a[4]>=c.world.getTopY()){c.player.sendMessage(Text.literal("[Ферма] Граница за пределами мира"),true);return;}
  var next=new FarmConfig.Zone(z.scope(),a[0],a[1],a[2],a[3],a[4],a[5],z.crop());
  if(next.size()<=262144&&CraftAssistantClient.FARM.config().zones(scope).stream().noneMatch(o->!o.equals(resizeOriginal)&&o.overlaps(next)))resizing=next;else c.player.sendMessage(Text.literal("[Ферма] Пересечение или превышен лимит зоны"),true);
 }
 public static void start(MinecraftClient c,Mode m,FarmRules.Crop selected){
  if(c.player==null||StorageConfig.scope(c).isEmpty()||FarmAssistant.busyOther()||m==Mode.BUILD&&CraftAssistantClient.FARM.hasJob())return;
  begin(c);StorageEdit.stop();mode=m;crop=selected;scope=StorageConfig.scope(c);first=null;c.setScreen(null);
 }
 public static boolean selectingMaterials(MinecraftClient c){return mode==Mode.MATERIALS&&editing(c);}
 private static boolean editing(MinecraftClient c){return active()&&!suspended&&scope.equals(StorageConfig.scope(c))&&(!CraftAssistantClient.FARM.hasJob()||CraftAssistantClient.FARM.paused())&&!FarmAssistant.busyOther();}
 private static BlockPos ground(MinecraftClient c,BlockPos p){return ground(c,p,crop);}
 private static BlockPos ground(MinecraftClient c,BlockPos p,FarmRules.Crop crop){
  if(crop.kind==FarmRules.Kind.COCOA)return p;
  var name=FarmPlanner.id(c.world.getBlockState(p));
  if(name.equals(crop.plant)||name.equals("attached_"+crop.plant)||name.equals(crop.fruit())||crop==FarmRules.Crop.BAMBOO&&name.equals("bamboo_sapling")){
   p=p.down();if(crop.kind==FarmRules.Kind.COLUMN)while(FarmPlanner.id(c.world.getBlockState(p)).equals(crop.plant))p=p.down();
  }return p;
 }
 private static void propose(MinecraftClient c,FarmConfig.Zone z){
  String error=CraftAssistantClient.FARM.proposeBuild(c,z);
  if(!error.isEmpty())c.player.sendMessage(Text.literal("[Ферма] "+error+" • ЛКМ — выбрать заново"),false);
 }
 public static void register(){
  UseBlockCallback.EVENT.register((player,world,hand,hit)->{
   var c=MinecraftClient.getInstance();if(!world.isClient||player!=c.player||!editing(c))return ActionResult.PASS;
   if(hand!=Hand.MAIN_HAND||mode==Mode.RESIZE)return ActionResult.FAIL;
   var cfg=CraftAssistantClient.FARM.config();BlockPos pos=hit.getBlockPos();
   if(mode==Mode.BUILD){
    if(first==null){first=pos.toImmutable();player.sendMessage(Text.literal("[Ферма] Выбери противоположный угол всего участка. ПКМ рассчитает схему."),false);}
    else {
     buildSelection=FarmConfig.Zone.of(scope,first,pos,crop);
     propose(c,buildSelection);
    }
    return ActionResult.FAIL;
   }
   if(mode==Mode.WATER){
    if(c.world.getFluidState(pos.up()).isIn(net.minecraft.registry.tag.FluidTags.WATER))pos=pos.up();
    if(first==null){first=pos.toImmutable();player.sendMessage(Text.literal("Выбери второй угол водозабора"),true);}
    else {draft=FarmConfig.Zone.of(scope,first,pos,crop);first=null;suspended=true;c.setScreen(new com.example.craftassistant.ui.FarmScreen());}
    return ActionResult.FAIL;
   }
   if(mode==Mode.ZONE){
    pos=ground(c,pos);
    if(first==null){first=pos.toImmutable();player.sendMessage(Text.literal("[Ферма] Первый угол. Выбери второй угол грунта."),true);}
    else {draft=FarmConfig.Zone.of(scope,first,pos,crop);first=null;suspended=true;c.setScreen(new com.example.craftassistant.ui.FarmScreen());}
   }else if(StorageAssistant.container(c,pos)&&(world.getBlockState(pos).getBlock() instanceof ChestBlock||world.getBlockState(pos).getBlock() instanceof BarrelBlock)){
    var other=StorageAssistant.otherChestHalf(c,pos);
    if(CraftAssistantClient.SORTER.config().excluded(scope,pos)||other!=null&&CraftAssistantClient.SORTER.config().excluded(scope,other)){player.sendMessage(Text.literal("[Ферма] Сундук защищён складом"),true);return ActionResult.FAIL;}
    chests.put(pos.toImmutable(),true);if(other!=null)chests.put(other,true);
    player.sendMessage(Text.literal("[Ферма] Выбрано до сохранения: "+(mode==Mode.MATERIALS?"Стройматериалы":mode==Mode.SUPPLY?"Семена и инструменты":"Урожай")),true);
   }
   return ActionResult.FAIL;
  });
  AttackBlockCallback.EVENT.register((player,world,hand,pos,dir)->{
   var c=MinecraftClient.getInstance();if(!world.isClient||player!=c.player||!editing(c))return ActionResult.PASS;
   if(hand!=Hand.MAIN_HAND||mode==Mode.RESIZE)return ActionResult.FAIL;
   var cfg=CraftAssistantClient.FARM.config();
   if(mode==Mode.WATER){if(first!=null||draft!=null){first=null;draft=null;}else {for(var z:cfg.water(scope))if(z.contains(pos)||z.contains(pos.up()))removals.add(z);}return ActionResult.FAIL;}
   if(mode==Mode.BUILD){first=null;buildSelection=null;return ActionResult.FAIL;}
   if(mode==Mode.ZONE){if(first!=null||draft!=null){first=null;draft=null;}else {var selected=cfg.zones(scope).stream().filter(z->z.contains(pos)||z.contains(ground(c,pos,z.crop()))).findFirst().orElse(null);if(selected!=null)removals.add(selected);}}
   else {
    var adjacent=pos.offset(dir);
    var marked=cfg.reserved(scope,pos)||chests.containsKey(pos)?pos:adjacent;
    if(!cfg.reserved(scope,marked)&&!chests.containsKey(marked))return ActionResult.FAIL;
    chests.put(marked.toImmutable(),false);
    var other=StorageAssistant.otherChestHalf(c,marked);if(other!=null)chests.put(other,false);
   }
   player.sendMessage(Text.literal("[Ферма] Разметка снята"),true);return ActionResult.FAIL;
  });
  HudRenderCallback.EVENT.register((ctx,tick)->{
        if(com.example.craftassistant.CraftAssistantClient.STORE.isInterfaceHidden())return;
   var c=MinecraftClient.getInstance();if(c.player==null)return;var f=CraftAssistantClient.FARM;
   if(shown!=null&&shown==BuildingScreen.overlay(c)&&c.currentScreen==null&&(focus!=null||BuildingScreen.editingWorld())){
    int y=c.getWindow().getScaledHeight()-88;
    int w=Math.min(265,c.getWindow().getScaledWidth()-12);
    ctx.fill(6,y,6+w,y+32,0xDE101C29);
    ctx.fill(6,y,8,y+32,occupied?0xFFFF746D:0xFF61D8DF);
    int x=12;
    if(focus!=null){
     ctx.drawItem(focus.item().getDefaultStack(),x,y+8);x+=21;
     String name=focus.block().getName().getString()+(focus.facing()==null?"":" • "+switch(focus.facing()){
      case NORTH->"север";case SOUTH->"юг";case EAST->"восток";case WEST->"запад";case UP->"вверх";case DOWN->"вниз";});
     if(!shown.port(focus).isEmpty())name=shown.port(focus);
     if(focus.block()==Blocks.REPEATER)name+=" • "+focus.delay();
     ctx.drawTextWithShadow(c.textRenderer,c.textRenderer.trimToWidth(name,w-31),x,y+5,0xFFFFFFFF);
    }else ctx.drawTextWithShadow(c.textRenderer,shown.design.label,x,y+5,0xFFFFFFFF);
    String detail=focus==null?"Наведи на макет":(occupied?"Занято • ":"")+focus.pos().toShortString();
    ctx.drawTextWithShadow(c.textRenderer,c.textRenderer.trimToWidth(detail+"  |  "+(shown.design==Blueprint.Design.WALL?"Всего ":complete+"/")+shown.cells().size(),w-31),x,y+18,occupied?0xFFFF938A:0xFF9CDEE8);
   }
   if(com.example.craftassistant.ui.BuildingScreen.editingWorld()&&c.currentScreen==null){
    ctx.fill(4,4,Math.min(307,c.getWindow().getScaledWidth()-4),shown!=null&&shown.design.resizable()?82:44,0xDE101C29);
    ctx.drawTextWithShadow(c.textRenderer,"Стрелки — сдвиг  •  PgUp/PgDn — высота",8,8,0xFFDBF5FF);
    ctx.drawTextWithShadow(c.textRenderer,"Z/X — поворот  •  M — зеркало  •  Enter — меню",8,20,0xFFDBF5FF);
    if(shown!=null&&shown.design.resizable()){
     ctx.drawTextWithShadow(c.textRenderer,shown.dimensions()+" • "+shown.cells().size()+" блоков",8,45,0xFFFFDD88);
     ctx.drawTextWithShadow(c.textRenderer,shown.design==Blueprint.Design.WALL?"1/2 длина • 3/4 толщина • 5/6 высота":"1/2 ширина • 3/4 длина • 5/6 высота",8,57,0xFFFFFFFF);
     ctx.drawTextWithShadow(c.textRenderer,"− / + в паре • Shift ×5 • СКМ материал",8,69,0xFF9CDEE8);
    }
    ctx.drawTextWithShadow(c.textRenderer,"L — слой • "+(BuildingScreen.slice()<0?"все":BuildingScreen.slice()+1),8,32,0xFF9CDEE8);
   }else if(editing(c)&&mode==Mode.RESIZE&&resizing!=null){
    var z=resizing;ctx.fill(5,5,280,42,0xCC172D23);ctx.drawTextWithShadow(c.textRenderer,"ГРАНИЦЫ "+z.crop().label+" • "+(z.maxX()-z.minX()+1)+" × "+(z.maxY()-z.minY()+1)+" × "+(z.maxZ()-z.minZ()+1),8,8,0xFFA8E6A4);
    ctx.drawTextWithShadow(c.textRenderer,"Стрелки: в стороны | PgUp/PgDn: высота",8,20,0xFFFFFFFF);
    ctx.drawTextWithShadow(c.textRenderer,"Shift: уменьшить | Ctrl: 5 блоков | F6: сохранить",8,32,0xFFFFFFFF);
   }else if(editing(c)&&mode==Mode.BUILD){
    ctx.fill(5,5,320,43,0xCC172D23);
    ctx.drawTextWithShadow(c.textRenderer,"СТРОЙКА • "+crop.label+"",8,8,0xFFA8E6A4);
    ctx.drawTextWithShadow(c.textRenderer,first==null?"ПКМ — угол на уровне грунта":"ПКМ — второй угол участка",8,20,0xFFFFFFFF);
    ctx.drawTextWithShadow(c.textRenderer,"ЛКМ — сбросить угол • F6 — меню",8,32,0xFFFFFFFF);
   }else if(editing(c)){
    ctx.fill(5,5,280,42,0xCC172D23);ctx.drawTextWithShadow(c.textRenderer,"ФЕРМА • "+(mode==Mode.WATER?"Водозабор":mode==Mode.MATERIALS?"Стройматериалы":mode==Mode.ZONE?crop.label:mode==Mode.SUPPLY?"Семена / инструменты":"Сундуки урожая"),8,8,0xFFA8E6A4);
    ctx.drawTextWithShadow(c.textRenderer,(mode==Mode.ZONE||mode==Mode.WATER)?(first==null?"ПКМ — первый угол грунта":"ПКМ — второй угол грунта"):"ПКМ — назначить сундук",8,20,0xFFFFFFFF);
    ctx.drawTextWithShadow(c.textRenderer,BuildingScreen.choosingChests()?"ЛКМ — убрать • Enter — сохранить и вернуться":"ЛКМ — удалить (можно по полу) | F6 — сохранить",8,32,0xFFFFFFFF);
   }else if(f.hasJob()){
    int width=Math.min(270,c.getWindow().getScaledWidth()-12);ctx.fill(5,5,5+width,49,0xCC172D23);
    ctx.drawTextWithShadow(c.textRenderer,c.textRenderer.trimToWidth("ФЕРМА • "+f.status(),width-6),8,8,0xFFA8E6A4);
    ctx.drawTextWithShadow(c.textRenderer,"Сбор "+f.harvested()+" | Посадка "+f.planted()+" | Выгрузка "+f.stored(),8,20,0xFFFFFFFF);
    ctx.drawTextWithShadow(c.textRenderer,"Проверено "+f.checked()+"/"+f.total()+" • F6",8,32,0xFFB4DBCC);
    ctx.fill(8,44,5+width-3,46,0xFF304438);if(f.total()>0)ctx.fill(8,44,8+(int)((width-6)*Math.min(1,f.checked()/(double)f.total())),46,0xFF74C46A);
   }
  });
  WorldRenderEvents.LAST.register(context->{
        if(com.example.craftassistant.CraftAssistantClient.STORE.isInterfaceHidden())return;
   var c=MinecraftClient.getInstance();if(c.player==null||c.world==null)return;
   var f=CraftAssistantClient.FARM;var route=f.route();var target=f.target();var approach=f.approach();var blueprint=com.example.craftassistant.ui.BuildingScreen.overlay(c);
   if(!visible&&!editing(c)&&target==null&&route.isEmpty()&&blueprint==null)return;
   var buffers=overlayBuffers();var matrices=context.matrixStack();var cam=context.camera().getPos();matrices.push();matrices.translate(-cam.x,-cam.y,-cam.z);
   String sc=StorageConfig.scope(c);
   shown=blueprint;focus=null;occupied=false;complete=0;
   if(blueprint!=null){
    var eye=c.player.getEyePos();var end=eye.add(c.player.getRotationVec(1).multiply(14));
    double nearest=Double.MAX_VALUE;
    if(blueprint.design.resizable()){
     var corner=blueprint.position(blueprint.width()-1,blueprint.height()-1,blueprint.depth()-1);
     draw(matrices,buffers.getBuffer(RenderLayer.getLines()),new Box(blueprint.origin).union(new Box(corner)),0x55FFCF);
    }
    if(BuildingScreen.editingWorld())for(var cell:blueprint.previewCells(c.player.getBlockPos(),true)){
     if(cell.pos().getSquaredDistance(c.player.getBlockPos())<1024)
      draw(matrices,buffers.getBuffer(RenderLayer.getLines()),new Box(cell.pos()),0xE8A45B);
    }
    var out=buffers.getBuffer(RenderLayer.getDebugQuads());
    for(var cell:blueprint.previewCells(c.player.getBlockPos(),false)){
     var pos=cell.pos();
     if(!c.world.isChunkLoaded(pos))continue;
     var state=c.world.getBlockState(pos);
     if(cell.matches(state)){
      complete++;
      if(blueprint.design.machine()&&c.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult aim
          &&aim.getBlockPos().equals(pos)&&!blueprint.port(cell).isEmpty()){focus=cell;nearest=-1;occupied=false;}
      continue;
     }
     if(pos.getSquaredDistance(c.player.getBlockPos())>=(blueprint.design.resizable()?16384:4096)||
        BuildingScreen.slice()>=0&&pos.getY()-blueprint.origin.getY()!=BuildingScreen.slice())continue;
     boolean conflict=!state.isReplaceable();
     var block=cell.block();
     int color=conflict?0xFF554B:block==Blocks.WATER?0x328BFF:block==blueprint.material()?0x86AFC6:
       block==Blocks.BREWING_STAND?0xD298FF:block==Blocks.GLASS?0x54E4DC:
       block==Blocks.REDSTONE_WIRE||block==Blocks.REDSTONE_BLOCK?0xFF759E:0xFFBF58;
     if(block==Blocks.BREWING_STAND||block==Blocks.HOPPER||block instanceof AbstractRailBlock||block instanceof SlabBlock){
      var model=block.getDefaultState();
      if(block==Blocks.HOPPER&&cell.facing()!=null)model=model.with(HopperBlock.FACING,cell.facing());
      for(var box:model.getOutlineShape(c.world,pos).getBoundingBoxes())ghost(matrices,out,box.offset(pos),color);
     }else ghost(matrices,out,new Box(pos),color);
     if(eye.squaredDistanceTo(Vec3d.ofCenter(pos))>225)continue;
     var hit=new Box(pos).raycast(eye,end);
     if(hit.isPresent()&&eye.squaredDistanceTo(hit.get())<nearest){
      nearest=eye.squaredDistanceTo(hit.get());focus=cell;occupied=conflict;
     }
    }
    if(focus!=null)draw(matrices,buffers.getBuffer(RenderLayer.getLines()),new Box(focus.pos()).expand(.015),occupied?0xFF6055:0xF5FFFF);
   }
   if(visible||editing(c)){
    if(scope.equals(sc))chests.forEach((pos,add)->draw(matrices,buffers.getBuffer(RenderLayer.getLines()),new Box(pos).expand(.09),add?0xFFDC60:0xEA5050));
    int number=0;
    for(var z:f.config().zones(sc)){number++;var box=new Box(z.minX(),z.minY(),z.minZ(),z.maxX()+1,z.maxY()+2,z.maxZ()+1);if(box.expand(96).contains(c.player.getPos()))draw(matrices,buffers.getBuffer(RenderLayer.getLines()),box,z.crop().color);
     if(mode==Mode.RESIZE&&editing(c)&&box.expand(48).contains(c.player.getPos())){
      String label=Integer.toString(number);
      matrices.push();matrices.translate(box.getCenter().x,box.maxY+.35,box.getCenter().z);
      matrices.multiply(context.camera().getRotation());matrices.scale(-.032f,-.032f,.032f);
      c.textRenderer.draw(label,-c.textRenderer.getWidth(label)/2f,0,z.equals(resizing)?0xFFFFD66E:0xBFFFFFFF,true,
       matrices.peek().getPositionMatrix(),buffers,net.minecraft.client.font.TextRenderer.TextLayerType.SEE_THROUGH,0x35000000,15728880);
      matrices.pop();
     }
    }
    for(boolean supply:new boolean[]{false,true})for(var chest:f.config().chests(sc,supply))if(c.player.squaredDistanceTo(Vec3d.ofCenter(chest.pos()))<4096&&FarmAssistant.liveChest(c,chest.pos()))draw(matrices,buffers.getBuffer(RenderLayer.getLines()),new Box(chest.pos()).expand(.03),supply?0xE2B85A:0x74C46A);
    for(var chest:f.config().construction(sc))if(c.player.squaredDistanceTo(Vec3d.ofCenter(chest.pos()))<4096&&FarmAssistant.liveChest(c,chest.pos()))
     draw(matrices,buffers.getBuffer(RenderLayer.getLines()),new Box(chest.pos()).expand(.04),0x6CB7FF);
    for(var water:f.config().water(sc))draw(matrices,buffers.getBuffer(RenderLayer.getLines()),new Box(water.minX(),water.minY(),water.minZ(),water.maxX()+1,water.maxY()+1,water.maxZ()+1),0x38C9ED);
    if(draft!=null&&draft.scope().equals(sc))draw(matrices,buffers.getBuffer(RenderLayer.getLines()),new Box(draft.minX(),draft.minY(),draft.minZ(),draft.maxX()+1,draft.maxY()+2,draft.maxZ()+1),0xFFE185);
    if(editing(c)&&resizing!=null){var z=resizing;draw(matrices,buffers.getBuffer(RenderLayer.getLines()),new Box(z.minX(),z.minY(),z.minZ(),z.maxX()+1,z.maxY()+2,z.maxZ()+1).expand(.035),0x88EE78);}
    if(editing(c)&&first!=null){draw(matrices,buffers.getBuffer(RenderLayer.getLines()),new Box(first).expand(.04),crop.color);if(c.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult hit){var z=FarmConfig.Zone.of(sc,first,mode==Mode.BUILD?hit.getBlockPos():ground(c,hit.getBlockPos()),crop);draw(matrices,buffers.getBuffer(RenderLayer.getLines()),new Box(z.minX(),z.minY(),z.minZ(),z.maxX()+1,z.maxY()+2,z.maxZ()+1),crop.color);}}
   }
   if(target!=null)draw(matrices,buffers.getBuffer(RenderLayer.getLines()),new Box(target).expand(.035),0xFFBD55);
   if(approach!=null&&!approach.equals(target))draw(matrices,buffers.getBuffer(RenderLayer.getLines()),new Box(approach).expand(.025),0x58DEFF);
   for(int i=1;i<route.size();i++){var a=route.get(i-1);var b=route.get(i);int steps=Math.max(1,(int)Math.ceil(a.distanceTo(b)*5));for(int k=0;k<=steps;k++){var v=a.lerp(b,k/(double)steps);draw(matrices,buffers.getBuffer(RenderLayer.getLines()),new Box(v.x-.045,v.y-.025,v.z-.045,v.x+.045,v.y+.025,v.z+.045),0x88EE78);}}
   buffers.draw();matrices.pop();
  });
 }
 private static VertexConsumerProvider.Immediate overlay;
 private static VertexConsumerProvider.Immediate overlayBuffers(){
  if(overlay==null)overlay=VertexConsumerProvider.immediate(new BufferBuilder(4096));
  return overlay;
 }
 private static final int[][] CUBE_FACES={{0,1,3,2},{4,6,7,5},{0,4,5,1},{2,3,7,6},{0,2,6,4},{1,5,7,3}};
 private static void ghost(net.minecraft.client.util.math.MatrixStack matrices,VertexConsumer out,Box box,int rgb){
  var matrix=matrices.peek().getPositionMatrix();
  for(int[] face:CUBE_FACES)for(int corner:face){
   out.vertex(matrix,(float)((corner&1)==0?box.minX+.014:box.maxX-.014),(float)((corner&2)==0?box.minY+.014:box.maxY-.014),(float)((corner&4)==0?box.minZ+.014:box.maxZ-.014))
       .color(rgb>>16&255,rgb>>8&255,rgb&255,85).next();
  }
 }
 private static void draw(net.minecraft.client.util.math.MatrixStack matrices,VertexConsumer vertices,Box box,int rgb){WorldRenderer.drawBox(matrices,vertices,box,((rgb>>16)&255)/255f,((rgb>>8)&255)/255f,(rgb&255)/255f,.85f);}
}
