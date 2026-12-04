package com.example.craftassistant.ui;
import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.storage.StorageConfig;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
public final class ZoneResizeScreen extends Screen{
 private int index,step=1;private StorageConfig.Zone selected;private int[] v;
 public ZoneResizeScreen(){super(Text.literal("Границы зоны"));}
 private void refresh(){clearChildren();init();}
 @Override protected void init(){
  var zones=CraftAssistantClient.SORTER.config().zones(StorageConfig.scope(client));
  int x=width/2-110,y=26;
  if(zones.isEmpty()){addDrawableChild(WarehouseButton.builder(Text.literal("Назад"),b->close()).dimensions(x,y,220,20).build());return;}
  index=Math.floorMod(index,zones.size());
  if(selected==null){selected=zones.get(index);v=new int[]{selected.minX(),selected.minY(),selected.minZ(),selected.maxX(),selected.maxY(),selected.maxZ()};}
  addDrawableChild(WarehouseButton.builder(Text.literal("<"),b->{index--;selected=null;refresh();}).dimensions(x,y,24,18).build());
  addDrawableChild(WarehouseButton.builder(Text.literal("Зона "+(index+1)+"/"+zones.size()+" • "+(selected.automatic()?"Авто":selected.dirty()?"Грязнульки":selected.category().label)),b->{}).dimensions(x+26,y,168,18).build());
  addDrawableChild(WarehouseButton.builder(Text.literal(">"),b->{index++;selected=null;refresh();}).dimensions(x+196,y,24,18).build());
  addDrawableChild(WarehouseButton.builder(Text.literal("Шаг: "+step),b->{step=step==1?5:step==5?16:step==16?64:1;refresh();}).dimensions(x,y+20,220,18).build());
  String[] names={"← Запад","↓ Нижняя грань","↑ Север","→ Восток","↑ Верхняя грань","↓ Юг"};int row=Math.max(14,Math.min(20,(height-100)/6));
  for(int i=0;i<6;i++){final int k=i;int yy=y+40+i*row;
   addDrawableChild(WarehouseButton.builder(Text.literal("−"),b->adjust(k,k<3?step:-step)).dimensions(x,yy,26,row-1).build());
   addDrawableChild(WarehouseButton.builder(Text.literal(names[i]),b->{}).dimensions(x+28,yy,164,row-1).build());
   addDrawableChild(WarehouseButton.builder(Text.literal("+"),b->adjust(k,k<3?-step:step)).dimensions(x+194,yy,26,row-1).build());
  }
  int bottom=y+41+6*row;
  addDrawableChild(WarehouseButton.builder(Text.literal("Правка в мире"),b->{var replacement=new StorageConfig.Zone(selected.scope(),v[0],v[1],v[2],v[3],v[4],v[5],selected.category(),selected.dirty(),selected.automatic());if(CraftAssistantClient.SORTER.config().resize(selected,replacement))com.example.craftassistant.storage.StorageEdit.resizeInWorld(client,replacement);}).dimensions(x,bottom,220,18).build());bottom+=19;
  addDrawableChild(WarehouseButton.builder(Text.literal("Сохранить"),b->{CraftAssistantClient.SORTER.config().resize(selected,new StorageConfig.Zone(selected.scope(),v[0],v[1],v[2],v[3],v[4],v[5],selected.category(),selected.dirty(),selected.automatic()));close();}).dimensions(x,bottom,108,18).build());
  addDrawableChild(WarehouseButton.builder(Text.literal("Отмена"),b->close()).dimensions(x+112,bottom,108,18).build());
 }
 private void adjust(int i,int delta){int value=v[i]+delta;if(i<3)value=Math.min(value,v[i+3]);else value=Math.max(value,v[i-3]);v[i]=value;refresh();}
 @Override public void close(){client.setScreen(new StorageScreen());}
 @Override public void render(DrawContext c,int x,int y,float d){renderBackground(c);super.render(c,x,y,d);c.drawCenteredTextWithShadow(textRenderer,v==null?title:Text.literal("Размер: "+(v[3]-v[0]+1)+" × "+(v[4]-v[1]+1)+" × "+(v[5]-v[2]+1)),width/2,8,0xFFFFFF);}
 @Override public boolean shouldPause(){return false;}
}