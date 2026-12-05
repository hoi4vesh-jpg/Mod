package com.example.craftassistant.ui;

import java.util.*;
import java.util.function.Consumer;
import com.example.craftassistant.farm.*;
import net.minecraft.block.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;

final class BuildingBlocksScreen extends Screen {
 private final Screen parent;
 private final List<BuildPalette.Role> roles;
 private final EnumMap<BuildPalette.Role,Block> choices=new EnumMap<>(BuildPalette.Role.class);
 private final Consumer<Map<BuildPalette.Role,Block>> accept;
 private TextFieldWidget query;
 private int roleIndex,offset,columns,rows,left;
 private List<Block> matches=List.of();
 BuildingBlocksScreen(Screen parent,Blueprint plan,Consumer<Map<BuildPalette.Role,Block>> accept){
  super(Text.literal("Материалы проекта"));
  this.parent=parent;this.roles=BuildPalette.roles(plan.design);choices.putAll(plan.palette());this.accept=accept;
 }
 private BuildPalette.Role role(){return roles.get(roleIndex);}
 private Block selected(){return choices.getOrDefault(role(),role().original);}
 private String label(){return role().label+" • "+selected().getName().getString();}
 private void filter(){
  String search=query.getText().strip().toLowerCase(Locale.ROOT);
  matches=Registries.BLOCK.stream().filter(role()::accepts)
      .filter(b->Registries.BLOCK.getId(b).toString().contains(search)||b.getName().getString().toLowerCase(Locale.ROOT).contains(search)).toList();
  offset=0;
 }
 @Override protected void init(){
  int pane=Math.min(376,width-16);
  left=(width-pane)/2;columns=Math.max(1,pane/22);rows=Math.max(1,(height-102)/22);
  query=new TextFieldWidget(textRenderer,left,26,pane,18,Text.literal("Название или ID"));
  query.setPlaceholder(Text.literal("Название или ID"));
  addDrawableChild(query);query.setChangedListener(value->filter());filter();
  addDrawableChild(WarehouseButton.builder(Text.literal("‹"),b->cycle(-1)).dimensions(left,49,22,18).build());
  addDrawableChild(WarehouseButton.builder(Text.literal(textRenderer.trimToWidth(label(),pane-56)),b->cycle(1)).dimensions(left+24,49,pane-48,18).build());
  addDrawableChild(WarehouseButton.builder(Text.literal("›"),b->cycle(1)).dimensions(left+pane-22,49,22,18).build());
  addDrawableChild(WarehouseButton.builder(Text.literal("Готово"),b->close()).dimensions(left,height-24,pane,18).build());
 }
 private void cycle(int step){roleIndex=Math.floorMod(roleIndex+step,roles.size());clearChildren();init();}
 private Block at(double x,double y){
  int col=(int)(x-left)/22,row=(int)(y-71)/22,i=offset+row*columns+col;
  return x>=left&&y>=71&&col<columns&&row<rows&&i<matches.size()?matches.get(i):null;
 }
 @Override public boolean mouseClicked(double x,double y,int button){
  var block=at(x,y);
  if(button==0&&block!=null){
   choices.put(role(),block);
   for(var child:children())if(child instanceof net.minecraft.client.gui.widget.ButtonWidget b&&b.getY()==49&&b.getWidth()>22)b.setMessage(Text.literal(textRenderer.trimToWidth(label(),b.getWidth()-6)));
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
   ctx.fill(x,y,x+20,y+20,b==selected()?0xFF397E85:0xFF263135);
   ctx.drawItem(new ItemStack(b),x+2,y+2);
  }
  super.render(ctx,mx,my,delta);
  var hovered=at(mx,my);
  var selected=hovered==null?selected():hovered;
  ctx.drawCenteredTextWithShadow(textRenderer,selected.getName().getString(),width/2,height-35,0xFFE6DFCF);
 }
 @Override public void close(){accept.accept(Map.copyOf(choices));client.setScreen(parent);}
 @Override public boolean shouldPause(){return false;}
}
