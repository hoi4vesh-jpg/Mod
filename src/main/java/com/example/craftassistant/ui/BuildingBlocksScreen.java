package com.example.craftassistant.ui;

import java.util.*;
import java.util.function.BiConsumer;
import net.minecraft.block.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;

final class BuildingBlocksScreen extends Screen {
 private final Screen parent;
 private final boolean cane;
 private final BiConsumer<Block,Block> accept;
 private Block frame,ground;
 private TextFieldWidget query;
 private boolean soilMode;
 private int offset,columns,rows,left;
 private List<Block> matches=List.of();
 private static final Set<Block> SOILS=Set.of(Blocks.SAND,Blocks.RED_SAND,Blocks.MUD,Blocks.DIRT,Blocks.GRASS_BLOCK);
 BuildingBlocksScreen(Screen parent,boolean cane,Block frame,Block ground,BiConsumer<Block,Block> accept){
  super(Text.literal("Библиотека блоков"));
  this.parent=parent;this.cane=cane;this.frame=frame;this.ground=ground;this.accept=accept;
 }
 private void filter(){
  String search=query.getText().strip().toLowerCase(Locale.ROOT);
  matches=Registries.BLOCK.stream().filter(b->b.asItem()!=net.minecraft.item.Items.AIR)
      .filter(b->Registries.BLOCK.getId(b).toString().contains(search)||b.getName().getString().toLowerCase(Locale.ROOT).contains(search)).toList();
  offset=0;
 }
 private boolean suitable(Block block){
  if(soilMode)return SOILS.contains(block);
  var state=block.getDefaultState();
  return !(block instanceof FallingBlock)&&!state.hasBlockEntity()&&state.isOpaqueFullCube(client.world,client.player.getBlockPos())
      &&state.getFluidState().isEmpty();
 }
 @Override protected void init(){
  int pane=Math.min(376,width-16);
  left=(width-pane)/2;columns=Math.max(1,pane/22);rows=Math.max(1,(height-102)/22);
  query=new TextFieldWidget(textRenderer,left,26,pane,18,Text.literal("Название или ID"));
  query.setPlaceholder(Text.literal("Название или ID"));
  addDrawableChild(query);query.setChangedListener(value->filter());filter();
  addDrawableChild(WarehouseButton.builder(Text.literal("Каркас"),b->soilMode=false).dimensions(left,49,pane/2-2,18).build());
  addDrawableChild(WarehouseButton.builder(Text.literal("Грунт тростника"),b->soilMode=true).dimensions(left+pane/2+2,49,pane/2-2,18).build()).active=cane;
  addDrawableChild(WarehouseButton.builder(Text.literal("Готово"),b->close()).dimensions(left,height-24,pane,18).build());
 }
 private Block at(double x,double y){
  int col=(int)(x-left)/22,row=(int)(y-71)/22,i=offset+row*columns+col;
  return x>=left&&y>=71&&col<columns&&row<rows&&i<matches.size()?matches.get(i):null;
 }
 @Override public boolean mouseClicked(double x,double y,int button){
  var block=at(x,y);
  if(button==0&&block!=null&&suitable(block)){
   if(soilMode)ground=block;else frame=block;
   return true;
  }
  return super.mouseClicked(x,y,button);
 }
 @Override public boolean mouseScrolled(double x,double y,double amount){
  offset=Math.max(0,Math.min(Math.max(0,((matches.size()+columns-1)/columns-rows)*columns),offset-(int)Math.signum(amount)*columns));return true;
 }
 @Override public void render(DrawContext ctx,int mx,int my,float delta){
  renderBackground(ctx);ctx.drawCenteredTextWithShadow(textRenderer,title,width/2,10,0xFFFFFFFF);
  for(int i=offset;i<Math.min(matches.size(),offset+columns*rows);i++){
   var b=matches.get(i);int x=left+(i-offset)%columns*22,y=71+(i-offset)/columns*22;
   ctx.fill(x,y,x+20,y+20,b==(soilMode?ground:frame)?0xFF397E85:0xFF263135);
   ctx.drawItem(new ItemStack(b),x+2,y+2);
   if(!suitable(b))ctx.fill(x,y,x+20,y+20,0x990A1014);
  }
  super.render(ctx,mx,my,delta);
  var hovered=at(mx,my);
  var selected=hovered==null?(soilMode?ground:frame):hovered;
  ctx.drawCenteredTextWithShadow(textRenderer,selected.getName().getString(),width/2,height-35,0xFFE6DFCF);
 }
 @Override public void close(){accept.accept(frame,ground);client.setScreen(parent);}
 @Override public boolean shouldPause(){return false;}
}
