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
