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
 private static String scope="";
 private static boolean visible=true;
 private Blueprint.Design design=Blueprint.Design.BAMBOO;
 private int modules=1,layer=0,left,w,step,offset;
 private Block material=Blocks.COBBLESTONE;
 private BlockPos origin;
 private String message="";
 private boolean shopping,initialized;
 private Blueprint drawing;
 private static final List<Block> PALETTE=List.of(Blocks.COBBLESTONE,Blocks.STONE,Blocks.ANDESITE,Blocks.STONE_BRICKS,Blocks.OAK_PLANKS,Blocks.DIRT);
 public BuildingScreen(){super(Text.literal("Строительство"));}
 public static Blueprint overlay(MinecraftClient c){return visible&&scope.equals(StorageConfig.scope(c))?preview:null;}
 private void select(Blueprint.Design next){
  design=next;layer=offset=0;modules=1;origin=null;material=Blocks.COBBLESTONE;
  var anchor=CraftAssistantClient.FARM.config().anchor(StorageConfig.scope(client),design);
  if(anchor!=null){
   origin=anchor.pos();modules=anchor.modules();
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
   origin=design.mobs()&&client.world.getBlockState(h.getBlockPos()).isOf(Blocks.SPAWNER)
       ?h.getBlockPos().add(-5,-5,-4):h.getBlockPos().up();message="Начало "+origin.toShortString()+" • ряды идут на восток";refresh();
  }else message="Наведи прицел на блок основания и снова открой меню";
 }
 private void rebuildPreview(){
  drawing=Blueprint.create(design,modules,material,origin==null?BlockPos.ORIGIN:origin);
  if(origin!=null){preview=drawing;scope=StorageConfig.scope(client);}
 }
 @Override protected void init(){
  w=Math.min(438,width-12);left=(width-w)/2;step=Math.max(14,Math.min(22,(height-60)/8));
  if(!initialized){
   initialized=true;
   if(preview==null||!scope.equals(StorageConfig.scope(client))){select(design);return;}
  }
  if(origin==null&&preview!=null&&scope.equals(StorageConfig.scope(client))&&message.isEmpty()){
   design=preview.design;origin=preview.origin;modules=preview.modules;material=preview.material();
  }
  rebuildPreview();
  int half=(w-4)/2,third=(w-8)/3;
  button(design.category+" ▾",left,0,half,()->{
   var next=switch(design){case BAMBOO,CANE->Blueprint.Design.XP;case XP->Blueprint.Design.LOOT;case LOOT->Blueprint.Design.HUT;default->Blueprint.Design.BAMBOO;};
   message="Выбран проект";select(next);
  });
  button(design.label+" ▾",left+half+4,0,half,()->{message="Выбран проект";select(switch(design){case BAMBOO->Blueprint.Design.CANE;case CANE->Blueprint.Design.BAMBOO;case HUT->Blueprint.Design.LODGE;case LODGE->Blueprint.Design.HUT;default->design;});});
  button((design.mobs()?"Спавнеры":"Модули")+"  "+modules+" / "+design.limit(),left,1,half,()->{modules=modules%design.limit()+1;refresh();});
  button("Каркас • "+material.getName().getString(),left+half+4,1,half,()->{
   var materials=new ArrayList<>(PALETTE);if(client.player.getMainHandStack().getItem() instanceof BlockItem b
      &&b.getBlock().getDefaultState().isOpaqueFullCube(client.world,client.player.getBlockPos())
      &&!b.getBlock().getDefaultState().hasBlockEntity()&&!(b.getBlock() instanceof FallingBlock)&&!materials.contains(b.getBlock()))materials.add(b.getBlock());
   material=materials.get((materials.indexOf(material)+1)%materials.size());refresh();
  });
  button("Начало под прицелом",left,2,half,this::anchorHere);
  button("Макет в мире "+(visible?"✓":"—"),left+half+4,2,half,()->{visible=!visible;refresh();});
  button(shopping?"Чертёж по слоям":"Ведомость материалов",left,3,half,()->{shopping=!shopping;offset=0;refresh();});
  button(shopping?"Следующие материалы":"Слой  "+(layer+1)+"  ›",left+half+4,3,half,()->{if(shopping)offset+=4;else layer=(layer+1)%(design.mobs()?8:design.plants()?6:5);refresh();});
  int y=height-25;
  bottom("Назад",left,y,third,this::close);
  bottom("Посмотреть в мире",left+third+4,y,third,()->{if(origin==null)anchorHere();if(origin!=null){visible=true;client.setScreen(null);}});
  bottom("Применить",left+2*(third+4),y,third,()->{
   if(origin==null){message="Сначала выбери начало под прицелом";return;}
   message=CraftAssistantClient.FARM.applyBlueprint(client,preview);
  });
 }
 private void bottom(String s,int x,int y,int w,Runnable run){addDrawableChild(WarehouseButton.builder(Text.literal(s),b->run.run()).dimensions(x,y,w,19).build());}
 @Override public void render(DrawContext ctx,int mx,int my,float delta){
  renderBackground(ctx);ctx.fill(left-4,4,left+w+4,height-3,0xF01B292F);
  ctx.drawCenteredTextWithShadow(textRenderer,title,width/2,10,0xFFE2ECE5);
  var plan=drawing;
  int top=26+4*step,bottom=height-42;
  if(shopping){
   var counts=new LinkedHashMap<net.minecraft.item.Item,Integer>();
   for(var cell:plan.cells())counts.merge(cell.item(),1,Integer::sum);
   var goods=new ArrayList<>(counts.entrySet());if(offset>=goods.size())offset=0;
   for(int i=offset;i<Math.min(offset+4,goods.size());i++)ctx.drawTextWithShadow(textRenderer,goods.get(i).getKey().getName().getString()+" ×"+goods.get(i).getValue(),left+8,top+(i-offset)*11,0xFFE6DFCF);
  }else{
   int maxX=1,maxZ=1;
   for(var cell:plan.cells()){maxX=Math.max(maxX,cell.pos().getX()-plan.origin.getX()+1);maxZ=Math.max(maxZ,cell.pos().getZ()-plan.origin.getZ()+1);}
   int size=Math.max(1,Math.min(10,Math.min((w-10)/maxX,(bottom-top-4)/maxZ)));
   int x0=width/2-maxX*size/2;
   for(var cell:plan.cells())if(cell.pos().getY()-plan.origin.getY()==layer){
    int x=x0+(cell.pos().getX()-plan.origin.getX())*size,z=top+(cell.pos().getZ()-plan.origin.getZ())*size;
    int color=cell.block()==material?0xFF89979B:cell.block()==Blocks.WATER?0xFF4A9BC5:cell.block()==Blocks.GLASS?0xFFB6E3EA:0xFFDAAF72;
    ctx.fill(x,z,x+Math.max(1,size-1),z+Math.max(1,size-1),color);
    if(mx>=x&&mx<x+size&&my>=z&&my<z+size)ctx.drawTextWithShadow(textRenderer,cell.block().getName().getString(),left+5,bottom-5,0xFFFFFFFF);
   }
  }
  String hint=message.isEmpty()?(origin==null?"Наведи прицел на северо-западный угол площадки":"Начало "+origin.toShortString()):message;
  ctx.drawCenteredTextWithShadow(textRenderer,textRenderer.trimToWidth(hint,w-4),width/2,height-37,0xFFFFDA98);
  super.render(ctx,mx,my,delta);
 }
 @Override public void close(){client.setScreen(new CraftAssistantScreen());}
 @Override public boolean shouldPause(){return false;}
}
