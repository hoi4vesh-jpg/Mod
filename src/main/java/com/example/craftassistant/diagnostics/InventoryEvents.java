package com.example.craftassistant.diagnostics;

import com.example.craftassistant.CraftAssistantClient;
import com.example.craftassistant.farm.BrewRun;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.screen.ScreenHandler;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.*;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Bounded, local-only IPN trace. Keep disk access off the render thread. */
public final class InventoryEvents {
 private InventoryEvents(){}
 private static final ArrayBlockingQueue<String> queue=new ArrayBlockingQueue<>(1024);
 private static final AtomicInteger lost=new AtomicInteger();
 private static final StackWalker walker=StackWalker.getInstance();
 private static volatile String owner="manual";
 public static String controller(){
  if(CraftAssistantClient.AUTOMATION.isActive())return "craft";
  if(CraftAssistantClient.QUICK_AUTOMATION.isActive())return "quick";
  if(CraftAssistantClient.SORTER.active())return "sort";
  if(CraftAssistantClient.FARM.active())return "farm/build";
  if(BrewRun.active())return "brew";
  return "manual";
 }
 public static boolean blocked(){
  String next=controller();
  if(!next.equals(owner)){owner=next;record("inventory-owner="+next);}
  return !"manual".equals(next);
 }
 public static void record(String detail){
  if(!queue.offer(Instant.now()+" "+detail.substring(0,Math.min(detail.length(),1200)).replace('\n',' ').replace('\r',' ')))lost.incrementAndGet();
 }
 public static void click(ScreenHandler h,int slot,int button,String action){
  String caller=walker.walk(frames->frames.limit(48).filter(f->f.getClassName().startsWith("org.anti_ad.mc."))
    .map(f->f.getClassName()+"."+f.getMethodName()).findFirst().orElse(null));
  if(caller==null)return;
  String item=slot>=0&&slot<h.slots.size()?h.getSlot(slot).getStack().toString():"outside";
  record(caller+" owner="+controller()+" sync="+h.syncId+" slot="+slot+" "+action+"/"+button+" before="+item+" cursor="+h.getCursorStack());
 }
 public static boolean source(String name){
  String n=name.toLowerCase(Locale.ROOT);
  return n.startsWith("org.anti_ad.mc.")||n.contains("inventoryprofiles")||n.contains("inventory profiles")||n.equals("ipn")||n.equals("libipn");
 }
 public static void start(){
  var loader=FabricLoader.getInstance();
  var file=loader.getConfigDir().resolve("craft-assistant-ipn.log");
  Thread writer=new Thread(()->{
   try{
    while(true){
     String first=queue.take();
     var rows=new java.util.ArrayList<String>();rows.add(first);queue.drainTo(rows,63);
     int dropped=lost.getAndSet(0);
     if(dropped>0)rows.add("dropped="+dropped);
     DiagnosticTrace.append(file,String.join("\n",rows)+"\n",2097152);
    }
   }catch(InterruptedException ex){Thread.currentThread().interrupt();}
   catch(java.io.IOException ex){System.err.println("Craft Assistant IPN log: "+ex);}
  },"CraftAssistant-IPN");
  writer.setDaemon(true);writer.start();
  record("session IPN="+loader.getModContainer("inventoryprofilesnext").map(m->m.getMetadata().getVersion().getFriendlyString()).orElse("absent"));
  if(LogManager.getRootLogger() instanceof Logger root){
   var sink=new AbstractAppender("CraftAssistantIpn",null,null,true,Property.EMPTY_ARRAY){
    @Override public void append(LogEvent e){
     if(e.getLoggerName()==null||!source(e.getLoggerName()))return;
     record(e.getLevel()+" "+e.getLoggerName()+" "+e.getMessage().getFormattedMessage()
       +(e.getThrown()==null?"":" "+e.getThrown()+" "+java.util.Arrays.stream(e.getThrown().getStackTrace()).limit(5).toList()));
    }
   };
   sink.start();root.addAppender(sink);
  }
 }
}
