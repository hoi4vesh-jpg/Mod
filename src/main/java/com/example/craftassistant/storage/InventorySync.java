package com.example.craftassistant.storage;
import net.minecraft.screen.ScreenHandler;
public final class InventorySync{
 private static ScreenHandler handler;
 private static long serial;
 private InventorySync(){}
 public static void received(ScreenHandler h){handler=h;serial++;}
 public static long serial(){return serial;}
 public static boolean after(ScreenHandler h,long before){return handler==h&&serial>before;}
}