package com.example.craftassistant.ui;

import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.farm.*;
import com.example.craftassistant.storage.StorageConfig;
import net.minecraft.block.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.BlockItem;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.*;
import net.minecraft.util.math.BlockPos;
import java.util.*;

public final class BuildingScreen extends Screen{
 private static Blueprint preview;
 private static BuildingScreen worldEditor;
 private static BuildingScreen chestEditor;
 private boolean choosing;
 public static boolean choosingChests(){return chestEditor!=null;}
 public static boolean worldKey(MinecraftClient c,int key,int action){
  if(c.currentScreen!=null||c.world==null||c.player==null)return false;
  boolean enter=key==257||key==335;
  if(chestEditor!=null&&FarmEdit.selectingMaterials(c)&&enter){
   var editor=chestEditor;chestEditor=null;
   editor.message=FarmEdit.save(c);c.setScreen(editor);return true;
  }
  if(worldEditor==null||!scope.equals(StorageConfig.scope(c))||CraftAssistantClient.FARM.hasJob()||FarmAssistant.busyOther())return false;
  if(enter||key==256){
   var editor=worldEditor;worldEditor=null;c.setScreen(editor);return true;
  }
  for(int i=0;i<KEYS.length;i++)if(key==KEYS[i]){
   if(action==1||i<6||i>=10)worldEditor.move(i);
   return true;
  }
  return false;
 }
 private static final int[] KEYS={263,262,265,264,266,267,90,88,77,76,49,50,51,52,53,54};
 private boolean picking;
 private int cut=-1;
 public static int slice(){return worldEditor==null?-1:worldEditor.cut;}
 private static final String CONTROLS="←↑↓→ сдвиг  •  PgUp/PgDn высота  •  Z/X поворот  •  M зеркало";
 private int turns;
 private boolean mirrored,longCane=true;
 private final Map<BuildPalette.Role,Block> palette=new EnumMap<>(BuildPalette.Role.class);
 private Block soil=Blocks.SAND;
 public static void editTick(MinecraftClient c){
  if(chestEditor!=null&&(c.world==null||c.player==null||!FarmEdit.selectingMaterials(c)))chestEditor=null;
  if(c.world==null||c.player==null)worldEditor=null;
  if(worldEditor==null||c.currentScreen!=null||c.player==null||c.world==null)return;
  if(!scope.equals(StorageConfig.scope(c))||CraftAssistantClient.FARM.hasJob()){worldEditor=null;return;}
  boolean pick=org.lwjgl.glfw.GLFW.glfwGetMouseButton(c.getWindow().getHandle(),2)==1;
  if(pick&&!worldEditor.picking&&worldEditor.design.resizable()
      &&c.crosshairTarget instanceof BlockHitResult h&&h.getType()==HitResult.Type.BLOCK){
   var block=c.world.getBlockState(h.getBlockPos()).getBlock();
   if(BuildPalette.Role.FRAME.accepts(block)){
    worldEditor.palette.put(BuildPalette.Role.FRAME,block);
    worldEditor.material=block;worldEditor.rebuildPreview();
    c.player.sendMessage(Text.literal("Материал • "+block.getName().getString()),true);
   }else c.player.sendMessage(Text.literal("Выбери устойчивый полный блок"),true);
  }
  worldEditor.picking=pick;
 }
 public static void stopEditing(){worldEditor=null;chestEditor=null;}
 public static boolean editingWorld(){return worldEditor!=null;}
 private void move(int i){
  if(origin==null||client==null||client.player==null)return;
  if(i>=10){
   if(!design.resizable())return;
   int step=(i%2==0?-1:1)*(hasShiftDown()?5:1);
   if(design==Blueprint.Design.WALL){
    int w=drawing.width()+(i<12?step:0),d=drawing.depth()+(i==12||i==13?step:0),h=drawing.height()+(i>=14?step:0);
    if(w*d*h>196608){
     client.player.sendMessage(Text.literal("Предел стены • 196 608 блоков"),true);return;
    }
    modules=Blueprint.wallSize(w,d,h);
   }
   else modules=Blueprint.size(drawing.width()+(i<12?step:0),drawing.depth()+(i==12||i==13?step:0),drawing.height()+(i>=14?step:0));
   cut=-1;rebuildPreview();return;
  }
  if(i==9){
   int top=drawing.cells().stream().mapToInt(cell->cell.pos().getY()-origin.getY()).max().orElse(0);
   cut=cut>=top?-1:cut+1;return;
  }
  if(i==6||i==7)turns=Math.floorMod(turns+(i==6?-1:1),4);
  else if(i==8)mirrored=!mirrored;
  else origin=origin.add(i==0?-1:i==1?1:0,i==4?1:i==5?-1:0,i==2?-1:i==3?1:0);
  message="";rebuildPreview();
 }
 @Override public boolean keyPressed(int key,int scanCode,int modifiers){
  if(choosing){if(key==256){choosing=false;refresh();return true;}return super.keyPressed(key,scanCode,modifiers);}
  for(int i=0;i<KEYS.length;i++)if(key==KEYS[i]&&origin!=null){move(i);return true;}
  return super.keyPressed(key,scanCode,modifiers);
 }
 private static String scope="";
 private static boolean visible=true;
 private Blueprint.Design design=Blueprint.Design.BAMBOO;
 private int modules=1,layer=0,left,w,step,offset;
 private Block material=Blocks.COBBLESTONE;
 private BlockPos origin;
 private String message="";
 private boolean shopping,initialized;
 private Blueprint drawing;

 public BuildingScreen(){super(Text.literal("Строительство"));}
 public static Blueprint overlay(MinecraftClient c){return visible&&scope.equals(StorageConfig.scope(c))?preview:null;}
 private void select(Blueprint.Design next){
  cut=-1;palette.clear();design=next;layer=offset=turns=0;mirrored=false;longCane=true;soil=Blocks.SAND;modules=next==Blueprint.Design.SKY?Blueprint.size(50,50,14):1;origin=null;material=Blocks.COBBLESTONE;
  var anchor=CraftAssistantClient.FARM.config().anchor(StorageConfig.scope(client),design);
  if(anchor!=null){
   palette.putAll(BuildPalette.decode(anchor.palette()));
   origin=anchor.pos();modules=anchor.modules();turns=anchor.turns();mirrored=anchor.mirrored();longCane=anchor.longCane();
   if(anchor.caneSoil()!=null){var soilId=Identifier.tryParse(anchor.caneSoil());if(soilId!=null)soil=Registries.BLOCK.get(soilId);}
   var id=Identifier.tryParse(anchor.material());if(id!=null)material=Registries.BLOCK.get(id);
  }
  preview=null;refresh();
 }
 private void refresh(){clearChildren();init();}
 private void button(String label,int x,int row,int width,Runnable action){
  addDrawableChild(WarehouseButton.builder(Text.literal(textRenderer.trimToWidth(label,width-5)),b->action.run())
      .dimensions(x,24+row*step,width,step-2).build());
 }
 private void anchorHere(){
  if(client.crosshairTarget instanceof BlockHitResult h&&h.getType()==HitResult.Type.BLOCK){
   origin=(design.mobs()||design.blaze())&&client.world.getBlockState(h.getBlockPos()).isOf(Blocks.SPAWNER)
       ?h.getBlockPos().subtract(Blueprint.create(design,modules,material,BlockPos.ORIGIN,turns,mirrored,soil).position(5,design.blaze()?1:5,4)):h.getBlockPos().up();longCane=true;message="";refresh();
  }else message="Наведи прицел на блок основания и снова открой меню";
 }
 private void rebuildPreview(){
  drawing=Blueprint.create(design,modules,material,origin==null?BlockPos.ORIGIN:origin,turns,mirrored,soil,longCane,palette);
  if(layer>=drawing.height()&&design.resizable())layer=0;
  if(origin!=null){preview=drawing;scope=StorageConfig.scope(client);}
 }
 @Override protected void init(){
  w=Math.min(438,width-12);left=(width-w)/2;step=Math.max(14,Math.min(22,(height-60)/8));
  if(!initialized){
   initialized=true;
   if(preview==null||!scope.equals(StorageConfig.scope(client))){select(design);return;}
  }
  if(origin==null&&preview!=null&&scope.equals(StorageConfig.scope(client))&&message.isEmpty()){
   palette.clear();palette.putAll(preview.palette());design=preview.design;origin=preview.origin;modules=preview.modules;material=preview.material();turns=preview.turns;mirrored=preview.mirrored;longCane=preview.longCane;soil=preview.caneSoil();
  }
  rebuildPreview();
  int half=(w-4)/2;
  if(choosing){
   var designs=Blueprint.Design.values();
   int rows=(designs.length+1)/2;
   step=Math.min(22,(height-28)/(rows+1));
   button("Выбрать постройку   ▴",left,0,w,()->{choosing=false;refresh();});
   for(int i=0;i<designs.length;i++){
    var option=designs[i];
    button((option==design?"✓ ":"")+option.label,left+(i/rows)*(half+4),1+i%rows,half,()->{
     choosing=false;
     if(option==design){refresh();return;}
     message="";shopping=false;select(option);
    });
   }
   return;
  }
  button("▾ "+design.label,left,0,half,()->{choosing=true;refresh();});
  int count=CraftAssistantClient.FARM.config().construction(StorageConfig.scope(client)).size();
  button("Сундуки стройки • "+count,left+half+4,0,half,()->{
   FarmEdit.start(client,FarmEdit.Mode.MATERIALS,FarmRules.Crop.CARROT);
   if(client.currentScreen==null&&FarmEdit.selectingMaterials(client))chestEditor=this;
   else message="Сначала останови другую задачу";
  });
  if(design.machine())button("Загрузка",left,1,half,()->{message="Сундуки • порошок, нарост, сахар, светопыль, 3–27 бутылок";visible=true;});
  else if(design.brewing())button("Варить скорость II",left,1,half,()->message=com.example.craftassistant.farm.BrewRun.start(client,preview));
  else if(design.resizable())button(drawing.dimensions()+" • Размер",left,1,half,()->{
   if(origin==null)anchorHere();
   if(origin!=null&&!CraftAssistantClient.FARM.hasJob()){visible=true;worldEditor=this;client.setScreen(null);}
  });
  else button(((design.mobs()||design.blaze())?"Спавнеры":design==Blueprint.Design.CANE&&longCane?"Длина ×4":"Модули")+"  "+modules+" / "+design.limit(),left,1,half,()->{modules=modules%design.limit()+1;refresh();});
  if(design.machine())button("Подсказки в мире",left+half+4,1,half,()->{visible=true;message="Наведи на сундук • бутылки кратно 3, выход должен быть пуст";});
  else button("Материалы проекта",left+half+4,1,half,()->client.setScreen(new BuildingBlocksScreen(this,drawing,choices->{
   palette.clear();palette.putAll(choices);
   material=choices.getOrDefault(BuildPalette.Role.FRAME,material);
   soil=choices.getOrDefault(BuildPalette.Role.CANE_SOIL,soil);
  })));
  button("Начало под прицелом",left,2,half,this::anchorHere);
  button("Макет в мире "+(visible?"✓":"—"),left+half+4,2,half,()->{visible=!visible;refresh();});
  button(shopping?"Чертёж по слоям":"Ведомость материалов",left,3,half,()->{shopping=!shopping;offset=0;refresh();});
  button(shopping?"Следующие материалы":"Слой  "+(layer+1)+"  ›",left+half+4,3,half,()->{if(shopping)offset+=4;else layer=(layer+1)%(1+drawing.cells().stream().mapToInt(cell->cell.pos().getY()-drawing.origin.getY()).max().orElse(0));refresh();});
  int y=height-25;
  var farm=CraftAssistantClient.FARM;
  int fifth=(w-20)/6;
  bottom("Назад",left,y,fifth,this::close);
  bottom("Двигать",left+fifth+4,y,fifth,()->{
   if(origin==null)anchorHere();
   if(origin!=null&&!farm.hasJob()){visible=true;worldEditor=this;client.setScreen(null);}
  });
  bottom("Начать",left+2*(fifth+4),y,fifth,()->{
   if(origin==null){message="Сначала выбери начало под прицелом";return;}
   message=farm.applyBlueprint(client,preview);
  }).active=!farm.hasJob();
  bottom("Стоп",left+3*(fifth+4),y,fifth,()->{farm.stop(client);refresh();}).active=farm.hasBlueprintJob()&&!farm.paused();
  bottom("Продолжить",left+4*(fifth+4),y,fifth,()->farm.resume(client)).active=farm.hasBlueprintJob()&&farm.paused();
  bottom("Сброс",left+5*(fifth+4),y,fifth,()->{
   if(farm.hasBlueprintJob())farm.reset(client);
   origin=null;preview=null;message="Макет сброшен";refresh();
  }).active=!farm.hasJob()||farm.hasBlueprintJob();
 }
 private net.minecraft.client.gui.widget.ButtonWidget bottom(String s,int x,int y,int w,Runnable run){return addDrawableChild(WarehouseButton.builder(Text.literal(s),b->run.run()).dimensions(x,y,w,19).build());}
 @Override public void render(DrawContext ctx,int mx,int my,float delta){
  renderBackground(ctx);ctx.fill(left-4,4,left+w+4,height-3,WarehouseButton.PANEL);
  ctx.drawCenteredTextWithShadow(textRenderer,title,width/2,10,0xFFE2ECE5);
  if(choosing){super.render(ctx,mx,my,delta);return;}
  var plan=drawing;
  int top=26+4*step,bottom=height-42;
  if(shopping){
   var counts=new LinkedHashMap<net.minecraft.item.Item,Integer>();
   for(var cell:plan.cells()){
    counts.merge(cell.item(),1,Integer::sum);
    if(cell.block()==Blocks.RAIL)counts.merge(net.minecraft.item.Items.HOPPER_MINECART,1,Integer::sum);
   }
   if(!plan.scaffold().isEmpty())counts.merge(net.minecraft.item.Items.DIRT,plan.scaffold().size(),Integer::sum);
   var goods=new ArrayList<>(counts.entrySet());if(offset>=goods.size())offset=0;
   for(int i=offset;i<Math.min(offset+4,goods.size());i++)ctx.drawTextWithShadow(textRenderer,goods.get(i).getKey().getName().getString()+" ×"+goods.get(i).getValue(),left+8,top+(i-offset)*11,0xFFE6DFCF);
  }else{
   int minX=plan.cells().stream().mapToInt(cell->cell.pos().getX()).min().orElse(0);
   int minZ=plan.cells().stream().mapToInt(cell->cell.pos().getZ()).min().orElse(0);
   int maxX=1,maxZ=1;
   for(var cell:plan.cells()){maxX=Math.max(maxX,cell.pos().getX()-minX+1);maxZ=Math.max(maxZ,cell.pos().getZ()-minZ+1);}
   int size=Math.max(1,Math.min(10,Math.min((w-10)/maxX,(bottom-top-4)/maxZ)));
   int x0=width/2-maxX*size/2;
   for(var cell:plan.cells())if(cell.pos().getY()-plan.origin.getY()==layer){
    int x=x0+(cell.pos().getX()-minX)*size,z=top+(cell.pos().getZ()-minZ)*size;
    int color=cell.block()==material?0xFF89979B:cell.block()==Blocks.WATER?0xFF4A9BC5:cell.block()==Blocks.GLASS?0xFFB6E3EA:0xFFDAAF72;
    ctx.fill(x,z,x+Math.max(1,size-1),z+Math.max(1,size-1),color);
    if(mx>=x&&mx<x+size&&my>=z&&my<z+size)ctx.drawTextWithShadow(textRenderer,cell.block().getName().getString(),left+5,bottom-5,0xFFFFFFFF);
   }
  }
  String hint=message.isEmpty()&&!design.setup().isEmpty()?design.setup():message.isEmpty()?(origin==null?"Наведи прицел на северо-западный угол площадки":"Начало "+origin.toShortString()):message;
  ctx.drawCenteredTextWithShadow(textRenderer,textRenderer.trimToWidth(hint,w-4),width/2,height-37,0xFFFFDA98);
  if(origin!=null&&!shopping)ctx.drawCenteredTextWithShadow(textRenderer,textRenderer.trimToWidth(design==Blueprint.Design.WALL?"1/2 длина • 3/4 толщина • 5/6 высота • Shift ×5":CONTROLS,w),width/2,height-48,0xFFB7CFDC);
  super.render(ctx,mx,my,delta);
 }
 @Override public void close(){client.setScreen(new CraftAssistantScreen());}
 @Override public boolean shouldPause(){return false;}
}
