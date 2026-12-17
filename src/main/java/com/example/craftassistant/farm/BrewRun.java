package com.example.craftassistant.farm;

import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.storage.InventorySync;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.item.*;
import net.minecraft.potion.*;
import net.minecraft.screen.BrewingStandScreenHandler;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.*;

/** Service each parallel stand only when its next operation is due. */
public final class BrewRun {
 private BrewRun(){}
 private enum Step {INPUT,FILL,BREW,OUTPUT}
 private static Step step;
 private static Blueprint line;
 private static net.minecraft.screen.GenericContainerScreenHandler barrel;
 private static boolean opening;
 private static int original;
 private static int bottles(MinecraftClient c,Potion type){
  int result=0;
  for(int i=0;i<36;i++){
   var s=c.player.getInventory().getStack(i);
   if(s.isOf(Items.POTION)&&PotionUtil.getPotion(s)==type)result++;
  }
  return result;
 }
 private static void logistics(MinecraftClient c){
  var inv=c.player.getInventory();var handler=c.player.currentScreenHandler;
  if(step==Step.FILL){
   if(handler!=c.player.playerScreenHandler||c.currentScreen!=null)return;
   if(bottles(c,Potions.WATER)>=3){
    inv.selectedSlot=original;step=Step.BREW;stations.get(0).due=0;next=clock+4;return;
   }
   if(clock-opened>120||inv.getEmptySlot()<0){finish(c,"Проверь воду, положение и место в инвентаре");return;}
   int i=0;while(i<36&&!inv.getStack(i).isOf(Items.GLASS_BOTTLE))i++;
   if(i==36){finish(c,"Нет бутылочек");return;}
   if(i>=9){
    c.interactionManager.clickSlot(handler.syncId,i,original,SlotActionType.SWAP,c.player);next=clock+5;return;
   }
   inv.selectedSlot=i;
   var pos=line.position(0,0,3);
   var delta=Vec3d.ofCenter(pos).add(0,.35,0).subtract(c.player.getEyePos());
   c.player.setYaw((float)Math.toDegrees(Math.atan2(-delta.x,delta.z)));
   c.player.setPitch((float)-Math.toDegrees(Math.atan2(delta.y,Math.hypot(delta.x,delta.z))));
   if(!c.world.getBlockState(pos).isOf(Blocks.WATER)||!near(c,pos)){finish(c,"Нет доступа к источнику");return;}
   c.interactionManager.interactItem(c.player,Hand.MAIN_HAND);next=clock+8;return;
  }
  boolean output=step==Step.OUTPUT;
  var pos=line.position(output?1:-1,0,0);
  if(!opening){
   if(c.currentScreen!=null||handler!=c.player.playerScreenHandler)return;
   if(!near(c,pos)||!c.world.getBlockState(pos).isOf(Blocks.BARREL)){finish(c,"Проверь бочку • "+pos.toShortString());return;}
   opened=clock;sync=InventorySync.serial();opening=true;
   c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,new BlockHitResult(Vec3d.ofCenter(pos),Direction.UP,pos,false));return;
  }
  if(clock-opened>100){finish(c,"Бочка не отвечает");return;}
  if(!(handler instanceof net.minecraft.screen.GenericContainerScreenHandler h)||h.getRows()!=3||!InventorySync.after(h,sync))return;
  barrel=h;
  if(!h.getCursorStack().isEmpty()){finish(c,"Освободи курсор");return;}
  if(output){
   if(h.slots.subList(0,27).stream().noneMatch(s->s.getStack().isEmpty())&&bottles(c,Potions.STRONG_SWIFTNESS)>0){finish(c,"Бочка готовых зелий заполнена");return;}
   for(int i=27;i<63;i++){
    var s=h.getSlot(i).getStack();
    if(s.isOf(Items.POTION)&&PotionUtil.getPotion(s)==Potions.STRONG_SWIFTNESS){
     c.interactionManager.clickSlot(h.syncId,i,0,SlotActionType.QUICK_MOVE,c.player);next=clock+5;return;
    }
   }
  }else{
   for(Item item:new Item[]{Items.GLASS_BOTTLE,Items.NETHER_WART,Items.SUGAR,Items.GLOWSTONE_DUST,Items.BLAZE_POWDER}){
    if(inv.count(item)>=(item==Items.GLASS_BOTTLE?3-bottles(c,Potions.WATER):1))continue;
    for(int i=0;i<27;i++)if(h.getSlot(i).getStack().isOf(item)&&!h.getSlot(i).getStack().hasCustomName()){
     c.interactionManager.clickSlot(h.syncId,i,0,SlotActionType.QUICK_MOVE,c.player);next=clock+4;return;
    }
    if(item!=Items.BLAZE_POWDER){finish(c,"Добавь во вход • "+item.getName().getString());return;}
   }
  }
  c.player.closeHandledScreen();barrel=null;opening=false;opened=clock;next=clock+5;
  step=output?Step.INPUT:Step.FILL;
 }
 private static final class Station {
  final BlockPos pos;
  int due,failures;
  String reason="";
  Station(BlockPos p){pos=p;}
 }
 private static final List<Station> stations=new ArrayList<>();
 private static ClientWorld world;
 private static Station current;
 private static BrewingStandScreenHandler menu;
 private static int clock,opened,next;
 private static long sync;
 private static String status="";
 public static String status(){return status;}
 public static boolean active(){return world!=null;}

 public static String start(MinecraftClient c,Blueprint plan){
  if(plan==null||!plan.design.brewing())return "Выбери начало установки";
  if(c.player==null||c.world==null||active()||CraftAssistantClient.FARM.hasJob()||FarmAssistant.busyOther()
     ||c.player.currentScreenHandler!=c.player.playerScreenHandler||!c.player.currentScreenHandler.getCursorStack().isEmpty())
   return "Заверши текущую задачу и освободи курсор";
  stations.clear();
  for(var cell:plan.cells())if(cell.block()==Blocks.BREWING_STAND){
   if(!cell.matches(c.world.getBlockState(cell.pos())))return "Нет стойки • "+cell.pos().toShortString();
   if(!near(c,cell.pos()))return "Встань ближе к центру • "+cell.pos().toShortString();
   stations.add(new Station(cell.pos()));
  }
  line=plan.design==Blueprint.Design.LINE?plan:null;
  if(line!=null){
   if(bottles(c,Potions.STRONG_SWIFTNESS)>0)return "Сначала убери личные зелья скорости II";
   original=c.player.getInventory().selectedSlot;
   step=Step.BREW;
  }
  world=c.world;clock=next=0;status="Запуск";c.setScreen(null);return "";
 }
 private static boolean near(MinecraftClient c,BlockPos pos){
  return c.player.getEyePos().squaredDistanceTo(Vec3d.ofCenter(pos))<=16;
 }
 private static void close(MinecraftClient c){
  if(menu!=null&&c.player!=null&&c.player.currentScreenHandler==menu&&menu.getCursorStack().isEmpty())
   c.player.closeHandledScreen();
  menu=null;current=null;next=clock+3;
 }
 public static void stop(MinecraftClient c){
  if(line!=null&&c.player!=null){
   if(barrel!=null&&c.player.currentScreenHandler==barrel&&barrel.getCursorStack().isEmpty())c.player.closeHandledScreen();
   c.player.getInventory().selectedSlot=original;
  }
  line=null;opening=false;barrel=null;
  close(c);world=null;stations.clear();
 }
 private static void finish(MinecraftClient c,String why){
  status=why;
  if(c.player!=null)c.player.sendMessage(Text.literal("[Скорость II] "+why),false);
  stop(c);
 }
 private static void defer(MinecraftClient c,int ticks,String reason){
  current.reason=reason;
  current.due=ticks<0?Integer.MAX_VALUE:clock+ticks;
  close(c);
 }
 private static void retry(MinecraftClient c,String reason){
  defer(c,++current.failures>=3?-1:30,reason+" • "+current.pos.toShortString());
 }
 public static void tick(MinecraftClient c){
  if(c.world!=world||c.player==null||!c.player.isAlive()||c.interactionManager==null){stop(c);return;}
  clock++;
  if(clock%20==1){
   long pending=stations.stream().filter(s->s.due<Integer.MAX_VALUE).count();
   status="Скорость II • стоек "+pending+"/"+stations.size()+" • "+clock/20+" с • Num1 стоп";
   c.player.sendMessage(Text.literal(status),true);
  }
  if(clock<next)return;
  if(line!=null&&step!=Step.BREW){logistics(c);return;}
  var handler=c.player.currentScreenHandler;
  if(current==null){
   if(c.currentScreen!=null||handler!=c.player.playerScreenHandler||!handler.getCursorStack().isEmpty())return;
   Station due=null;
   for(var s:stations)if(s.due<Integer.MAX_VALUE&&(due==null||s.due<due.due))due=s;
   if(due==null){
    finish(c,stations.stream().map(s->s.reason).filter(r->!r.equals("Нужны 3 бутылочки воды")).findFirst().orElse("Нет полной партии воды • варка завершена"));return;
   }
   if(due.due>clock)return;
   current=due;var pos=due.pos;
   if(!near(c,pos)||!c.world.getBlockState(pos).isOf(Blocks.BREWING_STAND)){retry(c,"Проверь доступ к стойке");return;}
   opened=clock;sync=InventorySync.serial();
   c.interactionManager.interactBlock(c.player,Hand.MAIN_HAND,new BlockHitResult(Vec3d.ofCenter(pos),Direction.UP,pos,false));
   return;
  }
  if(menu==null&&handler instanceof BrewingStandScreenHandler h)menu=h;
  if(menu!=null&&handler!=menu){retry(c,"Окно закрыто");return;}
  if(menu==null||!InventorySync.after(menu,sync)){
   if(clock-opened>50)retry(c,"Нет ответа стойки");
   return;
  }
  if(!menu.getCursorStack().isEmpty()){finish(c,"Освободи курсор");return;}
  if(clock-opened>90){retry(c,"Слоты не обновились");return;}
  next=clock+4;
  if(menu.getBrewTime()>0){current.failures=0;defer(c,menu.getBrewTime()+3,"");return;}
  if(!stack(3).isEmpty()){if(clock-opened>30)retry(c,"Проверь ингредиент и топливо");return;}
  Potion stage=null;int empty=-1,missing=0;
  for(int i=0;i<3;i++){
   var bottle=stack(i);
   if(bottle.isEmpty()){empty=i;missing++;continue;}
   var potion=PotionUtil.getPotion(bottle);
   if(!bottle.isOf(Items.POTION)||stage!=null&&stage!=potion){defer(c,-1,"Разные зелья • "+current.pos.toShortString());return;}
   stage=potion;
  }
  if(stage==Potions.STRONG_SWIFTNESS){
   if(c.player.getInventory().getEmptySlot()<0){defer(c,-1,"Освободи место под зелья");return;}
   for(int i=0;i<3;i++)if(!stack(i).isEmpty()){click(c,i,0,SlotActionType.QUICK_MOVE);return;}
  }
  boolean fresh=stage==null||stage==Potions.WATER;
  Item ingredient=fresh?Items.NETHER_WART:stage==Potions.AWKWARD?Items.SUGAR:stage==Potions.SWIFTNESS?Items.GLOWSTONE_DUST:null;
  if(ingredient==null){defer(c,-1,"Другое зелье • "+current.pos.toShortString());return;}
  if(line!=null&&stage==null){
   if(bottles(c,Potions.STRONG_SWIFTNESS)>0||bottles(c,Potions.WATER)<3){
    step=bottles(c,Potions.STRONG_SWIFTNESS)>0?Step.OUTPUT:Step.INPUT;close(c);return;
   }
  }
  if(fresh&&empty>=0){
   int water=0,from=-1;
   for(int i=5;i<41;i++)if(stack(i).isOf(Items.POTION)&&PotionUtil.getPotion(stack(i))==Potions.WATER){water++;from=i;}
   if(water<missing){defer(c,-1,"Нужны 3 бутылочки воды");return;}
   if(source(Items.NETHER_WART)<0||source(Items.SUGAR)<0||source(Items.GLOWSTONE_DUST)<0){
    defer(c,-1,"Нужны нарост, сахар и светопыль");return;
   }
   click(c,from,0,SlotActionType.QUICK_MOVE);return;
  }
  boolean fuel=menu.getFuel()==0;
  if(fuel&&!stack(4).isEmpty()){if(clock-opened>40)retry(c,"Нет подтверждения топлива");return;}
  Item item=fuel?Items.BLAZE_POWDER:ingredient;
  int from=source(item);
  if(from<0){defer(c,-1,"Нужно • "+item.getName().getString());return;}
  click(c,from,0,SlotActionType.PICKUP);
  click(c,fuel?4:3,1,SlotActionType.PICKUP);
  if(!menu.getCursorStack().isEmpty())click(c,from,0,SlotActionType.PICKUP);
 }
 private static ItemStack stack(int slot){return menu.getSlot(slot).getStack();}
 private static int source(Item item){
  for(int i=5;i<41;i++)if(stack(i).isOf(item)&&!stack(i).hasCustomName())return i;
  return -1;
 }
 private static void click(MinecraftClient c,int slot,int button,SlotActionType type){
  c.interactionManager.clickSlot(menu.syncId,slot,button,type,c.player);
 }
}
