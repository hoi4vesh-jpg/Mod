package com.example.craftassistant.ui;
import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.farm.*;
import com.example.craftassistant.storage.StorageConfig;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
public final class FarmScreen extends Screen{
 private enum Page{MAIN,CROPS,ZONES,FIELD,SIZE,SETTINGS,SUPPLIES,REPORT,TRIALS}
 private Page page=Page.MAIN;private static FarmRules.Crop crop=FarmRules.Crop.CARROT;
 private FarmConfig.Zone field;private boolean choosingCrop;private int dx,dz;
 private int offset;private int x,w,y,step;private String message="";
 public FarmScreen(){super(Text.literal("Farm Assistant"));}
 private FarmAssistant farm(){return CraftAssistantClient.FARM;}
 private void refresh(){clearChildren();init();}
 private void page(Page p){page=p;offset=0;refresh();}
 private void btn(String label,int row,int col,int span,Runnable action){
  int half=(w-6)/2;int bx=x+(col==1?half+6:0),bw=span==2?w:half;
  addDrawableChild(WarehouseButton.builder(Text.literal(label).styled(s->s.withFont(new Identifier("minecraft","uniform"))),b->action.run()).dimensions(bx,y+row*step,bw,step-3).build());
 }
 private boolean editable(){if(farm().hasJob()||FarmAssistant.busyOther()){message="Сначала останови текущую задачу";return false;}return true;}
 private void edit(FarmEdit.Mode mode){if(mode==FarmEdit.Mode.BUILD&&!editable())return;FarmEdit.start(client,mode,crop);}
 @Override protected void init(){
  w=Math.min(416,width-16);x=(width-w)/2;y=39;step=Math.max(13,Math.min(26,(height-59)/7));
  var config=farm().config();String scope=StorageConfig.scope(client);
  if(page==Page.MAIN){
   btn("Культура: "+crop.label+"  ▾",0,0,2,()->page(Page.CROPS));
   btn("Выделить ферму",1,0,1,()->edit(FarmEdit.Mode.ZONE));btn("Мои зоны ("+config.zones(scope).size()+")",1,1,1,()->page(Page.ZONES));
   btn("Снабжение и вода",2,0,1,()->page(Page.SUPPLIES));btn("Настройки",2,1,1,()->page(Page.SETTINGS));
   boolean editing=FarmEdit.canResume(client);
   btn(farm().hasJob()?"Продолжить задачу":editing?"Продолжить выделение":"Запустить все фермы",3,0,2,()->{
    if(farm().hasJob()&&FarmEdit.dirty())client.setScreen(new net.minecraft.client.gui.screen.ConfirmScreen(ok->{if(ok){FarmEdit.stop();farm().resume(client);}else client.setScreen(this);},Text.literal("Продолжить без сохранения?"),Text.literal("Изменения разметки будут отменены.")));
    else if(farm().hasJob()){FarmEdit.stop();farm().resume(client);}
    else if(editing)FarmEdit.resume(client);
    else if(!FarmAssistant.busyOther())farm().start(client,null);
    else message="Сначала останови другую автоматизацию";
   });
   btn("Только "+crop.label,4,0,1,()->{if(!farm().hasJob()&&!FarmAssistant.busyOther())farm().start(client,crop);else message="Сначала останови текущую задачу";});
   btn("Построить ферму",4,1,1,()->edit(FarmEdit.Mode.BUILD));
   btn("Стоп",5,0,1,()->{farm().stop(client);FarmEdit.suspend();message=FarmEdit.canSave(client)?"Разметка ждёт сохранения":"Работа остановлена";refresh();});btn("Сброс",5,1,1,()->{farm().reset(client);message="";refresh();});
   if(FarmEdit.canSave(client))btn("Сохранить разметку",6,0,1,()->{message=FarmEdit.save(client);refresh();});
   else btn("Отчёт",6,0,1,()->page(Page.REPORT));
   btn("Назад",6,1,1,()->client.setScreen(new CraftAssistantScreen()));return;
  }
  if(page==Page.CROPS){
   var crops=FarmRules.Crop.values();int count=Math.min(12,crops.length-offset);
   for(int i=0;i<count;i++){var selected=crops[offset+i];btn(selected.label,i/2,i%2,1,()->{if(choosingCrop){
      choosingCrop=false;
      var changed=new FarmConfig.Zone(field.scope(),field.minX(),field.minY(),field.minZ(),field.maxX(),field.maxY(),field.maxZ(),selected);
      if(config.resize(field,changed))field=changed;
      page(Page.FIELD);
     }else{crop=selected;page(Page.MAIN);}});}
   btn("Назад",6,0,2,()->{boolean back=choosingCrop;choosingCrop=false;page(back?Page.FIELD:Page.MAIN);});return;
  }
  if(page==Page.SETTINGS){
   btn("Запас семян: "+config.reserve(),0,0,2,()->{if(editable()){config.cycleReserve();refresh();}});
   btn("Вспашка: "+(config.till()?"да":"нет"),1,0,2,()->{if(editable()){config.toggleTill();refresh();}});
   btn("Режим: "+(config.continuous()?"непрерывный":"один обход"),2,0,2,()->{if(editable()){config.toggleContinuous();refresh();}});
   btn("Отчёт фермы",3,0,1,()->page(Page.REPORT));
   btn("Тест тактик • 5 минут",3,1,1,()->page(Page.TRIALS));
   btn("Зоны: "+(FarmEdit.visible()?"видны":"скрыты"),4,0,2,()->{FarmEdit.toggle();refresh();});
   btn("Снабжение и вода",5,0,2,()->page(Page.SUPPLIES));
   btn("Назад",6,0,2,()->page(Page.MAIN));return;
  }
  if(page==Page.SUPPLIES){
   btn("Урожай ("+config.chests(scope,false).size()+")",0,0,1,()->edit(FarmEdit.Mode.HARVEST));
   btn("Семена и мотыги ("+config.chests(scope,true).size()+")",0,1,1,()->edit(FarmEdit.Mode.SUPPLY));
   btn("Стройматериалы ("+config.construction(scope).size()+")",1,0,1,()->edit(FarmEdit.Mode.MATERIALS));
   btn("Водозабор ("+config.water(scope).size()+")",1,1,1,()->edit(FarmEdit.Mode.WATER));
   btn("Дорожка • "+(config.pathBlock()==null?"как есть":config.pathBlock().getName().getString()),5,1,1,()->{
    if(client.player!=null&&client.player.getMainHandStack().getItem() instanceof net.minecraft.item.BlockItem item)
     message=farm().selectPathBlock(client,item.getBlock());
    else message="Возьми блок дорожки в основную руку перед открытием F6";
    refresh();
   });
   btn("Опоры • "+config.structuralBlock().getName().getString(),2,0,2,()->{
    if(client.player!=null&&client.player.getMainHandStack().getItem() instanceof net.minecraft.item.BlockItem item)
     setMaterial(item.getBlock());
    else message="Возьми строительный блок в основную руку перед открытием F6";
   });
   btn("Земля",3,0,1,()->setMaterial(net.minecraft.block.Blocks.DIRT));
   btn("Булыжник",3,1,1,()->setMaterial(net.minecraft.block.Blocks.COBBLESTONE));
   btn("Андезит",4,0,1,()->setMaterial(net.minecraft.block.Blocks.ANDESITE));
   btn("Камень",4,1,1,()->setMaterial(net.minecraft.block.Blocks.STONE));
   btn("Назад",6,0,2,()->page(Page.MAIN));return;
  }
  if(page==Page.TRIALS){
   var tactics=FarmAssistant.Tactic.values();
   for(int i=0;i<tactics.length;i++){
    var tactic=tactics[i];btn(tactic.label,i,0,2,()->{if(editable())farm().startTrial(client,tactic);});
   }
   btn("Назад",6,0,2,()->page(Page.SETTINGS));return;
  }
  if(page==Page.REPORT){
   btn("‹",5,0,1,()->{offset=Math.max(0,offset-reportRows());refresh();});
   btn("›",5,1,1,()->{if(offset+reportRows()<reportLines().size())offset+=reportRows();refresh();});
   btn("Назад",6,0,2,()->page(Page.MAIN));return;
  }
  if(page==Page.FIELD){
   btn(field.crop().label+" • "+field.minX()+", "+field.minZ(),0,0,2,()->{choosingCrop=true;page(Page.CROPS);});
   btn(config.enabled(field)?"Поле включено":"Поле выключено",1,0,2,()->{config.toggle(field);refresh();});
   btn("Приоритет культуры: "+(config.priority(field.crop())+1)+" • поднять на первое",2,0,2,()->{config.promote(field.crop());refresh();});
   btn("Размер и перестройка",3,0,2,()->{dx=dz=0;page(Page.SIZE);});
   btn("Этаж выше",4,0,1,()->message=farm().proposeFloor(client,field,true));
   btn("Этаж ниже",4,1,1,()->message=farm().proposeFloor(client,field,false));
   btn("Материал опор",5,0,2,()->page(Page.SUPPLIES));
   btn("Назад",6,0,2,()->page(Page.ZONES));return;
  }
  if(page==Page.SIZE){
   int width=field.maxX()-field.minX()+1+dx,length=field.maxZ()-field.minZ()+1+dz;
   btn("Ширина −",0,0,1,()->{if(width>1)dx--;refresh();});btn("Ширина +",0,1,1,()->{dx++;refresh();});
   btn("Длина −",1,0,1,()->{if(length>1)dz--;refresh();});btn("Длина +",1,1,1,()->{dz++;refresh();});
   btn("Перестроить "+width+"×"+length,2,0,2,()->{var target=new FarmConfig.Zone(scope,field.minX(),field.minY(),field.minZ(),field.maxX()+dx,field.minY(),field.maxZ()+dz,field.crop());
    message=farm().rebuild(client,target,field);});
   btn("Предложить расширение",3,0,2,()->{var target=new FarmConfig.Zone(scope,field.minX(),field.minY(),field.minZ(),field.maxX(),field.minY(),field.maxZ(),field.crop());
    message=farm().proposeBuild(client,target,field);});
   if(!field.built())btn("Изменить границы в мире",4,0,2,()->FarmEdit.resize(client,field));
   btn("Этаж выше",5,0,1,()->message=farm().proposeFloor(client,field,true));
   btn("Этаж ниже",5,1,1,()->message=farm().proposeFloor(client,field,false));
   btn("Назад",6,0,2,()->page(Page.FIELD));return;
  }
  var zones=config.zones(scope);offset=Math.max(0,Math.min(offset,Math.max(0,zones.size()-1)));
  for(int i=0;i<Math.min(5,zones.size()-offset);i++){
   var z=zones.get(offset+i);int row=i;
   btn("№"+(offset+i+1)+" "+z.crop().label+(z.built()?" • "+(z.maxX()-z.minX()+1)+"×"+(z.maxZ()-z.minZ()+1):" • границы"),row,0,1,()->{if(farm().canEditFields()){field=z;page(Page.FIELD);}else message="Сначала нажми «Стоп»";});
   btn("Удалить",row,1,1,()->{if(editable()){config.remove(z);refresh();}});
  }
  btn("‹",5,0,1,()->{offset=Math.max(0,offset-5);refresh();});btn("›",5,1,1,()->{offset=Math.min(Math.max(0,zones.size()-1),offset+5);refresh();});btn("Назад",6,0,2,()->page(Page.MAIN));
 }
 @Override public void render(DrawContext ctx,int mouseX,int mouseY,float delta){
  renderBackground(ctx);ctx.fill(x-4,5,x+w+4,height-5,WarehouseButton.PANEL);ctx.fill(x-4,5,x+w+4,7,WarehouseButton.ACCENT);
  ctx.drawCenteredTextWithShadow(textRenderer,Text.literal("Фермерство").styled(s->s.withBold(true)),width/2,12,0xFFE0F3DC);
  String sub=switch(page){case MAIN->"Зоны • урожай • автоматизация";case CROPS->"Выбери культуру";case FIELD->"Культура, очередь и состояние поля";case SIZE->"Размер поля в блоках";case ZONES->"Нажми название — изменить границы";case SETTINGS->"Посадка и режим работы";case SUPPLIES->"Сундуки, вода и материал опор";case REPORT->"Статистика текущего или последнего запуска";case TRIALS->"Все включённые зоны • 5 минут на тактику";};
  ctx.drawCenteredTextWithShadow(textRenderer,sub,width/2,25,0xFFA8BEB3);super.render(ctx,mouseX,mouseY,delta);
  if(page==Page.CROPS&&w>=300&&step>=19){int half=(w-6)/2;for(int i=0;i<FarmRules.Crop.values().length;i++){var cr=FarmRules.Crop.values()[i];ctx.drawItem(icon(cr),x+(i%2)*(half+6)+4,y+(i/2)*step);}}
  if(page==Page.MAIN&&w>=300&&step>=19)ctx.drawItem(icon(crop),x+4,y);
  if(page==Page.REPORT){
   long seconds=farm().reportSeconds();
   ctx.drawTextWithShadow(textRenderer,"В работе "+duration(seconds)+"  •  Посажено "+farm().planted(),x+5,y+2,0xFFA8E6A4);
   var lines=reportLines();
   for(int i=offset;i<Math.min(lines.size(),offset+reportRows());i++){
    ctx.drawTextWithShadow(textRenderer,textRenderer.trimToWidth(lines.get(i),w-10),x+5,y+15+(i-offset)*12,0xFFFFFFFF);
   }
  }
  String line=message.isBlank()?(farm().trialLabel().isBlank()?farm().status():farm().trialLabel()):message;ctx.drawCenteredTextWithShadow(textRenderer,textRenderer.trimToWidth(line,w-8),width/2,height-14,0xFFB4DBCC);
 }
 private int reportRows(){return (step*5-15)/12;}
 private static String duration(long seconds){return String.format(java.util.Locale.ROOT,"%d:%02d",seconds/60,seconds%60);}
 private java.util.List<String> reportLines(){
  var farm=farm();
  var lines=new java.util.ArrayList<String>();
  var picked=farm.reportPicked();var stored=farm.reportStored();
  var products=new java.util.TreeSet<>(picked.keySet());products.addAll(stored.keySet());
  if(!products.isEmpty())lines.add("Предмет                 Подобрано / Сложено");
  for(String item:products){
   String name=Registries.ITEM.get(new Identifier("minecraft",item)).getName().getString();
   lines.add(name+"  •  "+picked.getOrDefault(item,0)+" / "+stored.getOrDefault(item,0));
  }
  var harvested=farm.reportHarvested();
  for(var crop:FarmRules.Crop.values()){
   int count=harvested.getOrDefault(crop.name(),0);
   long seconds=farm.reportCropSeconds(crop);
   if(count>0||seconds>0)lines.add(crop.label+"  •  сборов "+count+"  •  "+duration(seconds));
  }
  if(!farm.lastBerryAudit().isBlank())lines.add(farm.lastBerryAudit());
  farm.warnings().entrySet().stream().sorted(java.util.Map.Entry.<String,Integer>comparingByValue().reversed())
      .forEach(entry->lines.add(entry.getKey()+" · "+entry.getValue()));
  if(lines.isEmpty())lines.add("Пока нет данных о сборе");
  return lines;
 }
 private void setMaterial(net.minecraft.block.Block block){message=farm().selectStructuralBlock(client,block);refresh();}
 private ItemStack icon(FarmRules.Crop c){return new ItemStack(Registries.ITEM.get(new Identifier("minecraft",c.seed)));}
 @Override public boolean shouldPause(){return false;}
}
