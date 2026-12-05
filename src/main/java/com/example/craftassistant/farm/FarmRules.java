package com.example.craftassistant.farm;
import java.util.Set;
/** Pure crop rules: support types, planting material, harvest thresholds. */
public final class FarmRules {
 private FarmRules(){}
 public enum Kind { FIELD, COLUMN, WART, FRUIT, BERRY, COCOA }
 public enum Crop {
  WHEAT("Пшеница","wheat_seeds","wheat",Kind.FIELD,7,9,0xE2C05A),
  CARROT("Морковь","carrot","carrots",Kind.FIELD,7,9,0xF5A248),
  POTATO("Картофель","potato","potatoes",Kind.FIELD,7,9,0xCDB07D),
  BEETROOT("Свёкла","beetroot_seeds","beetroots",Kind.FIELD,3,9,0xC84965),
  CANE("Тростник","sugar_cane","sugar_cane",Kind.COLUMN,3,0,0x8ACE61),
  BAMBOO("Бамбук","bamboo","bamboo",Kind.COLUMN,3,9,0x6CB94C),
  WART("Адский нарост","nether_wart","nether_wart",Kind.WART,3,0,0xA74458),
  PUMPKIN("Тыква","pumpkin_seeds","pumpkin_stem",Kind.FRUIT,7,9,0xE78D2F),
  MELON("Арбуз","melon_seeds","melon_stem",Kind.FRUIT,7,9,0x79B84E),
  CACTUS("Кактус","cactus","cactus",Kind.COLUMN,3,0,0x398D61),
  BERRY("Сладкие ягоды","sweet_berries","sweet_berry_bush",Kind.BERRY,2,10,0xE05B76),
  COCOA("Какао","cocoa_beans","cocoa",Kind.COCOA,2,0,0xAB784B);
  public final String label,seed,plant;public final Kind kind;public final int mature,light,color;
  Crop(String label,String seed,String plant,Kind kind,int mature,int light,int color){this.label=label;this.seed=seed;this.plant=plant;this.kind=kind;this.mature=mature;this.light=light;this.color=color;}
  public boolean hoe(){return kind==Kind.FIELD||kind==Kind.FRUIT;}
  public String fruit(){return this==PUMPKIN?"pumpkin":this==MELON?"melon":"";}
  public Set<String> products(){return switch(this){
   case WHEAT -> Set.of("wheat","wheat_seeds");
   case POTATO -> Set.of("potato","poisonous_potato");
   case BEETROOT -> Set.of("beetroot","beetroot_seeds");
   case PUMPKIN -> Set.of("pumpkin","pumpkin_seeds");
   case MELON -> Set.of("melon","melon_slice","melon_seeds");
   default -> Set.of(seed);
  };}
 }
 public static boolean hydratedOffset(int dx,int dy,int dz){return Math.abs(dx)<=4&&Math.abs(dz)<=4&&dy>=0&&dy<=1;}
 public static boolean caneWaterOffset(int dx,int dy,int dz){return dy==0&&Math.abs(dx)+Math.abs(dz)==1;}
 public static boolean ripe(Crop crop,int age){return age>=crop.mature;}
 public static boolean harvestedBerries(int before,int after){return ripe(Crop.BERRY,before)&&after==1;}
 public static boolean enoughLight(Crop crop,int light){return light>=crop.light;}
 public static boolean tillable(String id){return id.equals("dirt")||id.equals("grass_block");}
 public static boolean soil(Crop crop,String id){return switch(crop){
  case WHEAT,CARROT,POTATO,BEETROOT,PUMPKIN,MELON -> id.equals("farmland");
  case WART -> id.equals("soul_sand");
  case CACTUS -> id.equals("sand")||id.equals("red_sand");
  case CANE -> Set.of("grass_block","dirt","coarse_dirt","rooted_dirt","podzol","mycelium","sand","red_sand","mud","moss_block").contains(id);
  case BAMBOO -> Set.of("grass_block","dirt","coarse_dirt","rooted_dirt","gravel","mycelium","podzol","moss_block","sand","red_sand","mud","muddy_mangrove_roots").contains(id);
  case BERRY -> Set.of("grass_block","dirt","coarse_dirt","podzol","mycelium","farmland","moss_block","rooted_dirt").contains(id);
  case COCOA -> Set.of("jungle_log","jungle_wood","stripped_jungle_log","stripped_jungle_wood").contains(id);
 };}
 public record Drop(String id,int count){}
 public static java.util.List<Drop> harvestDrops(Crop crop){return switch(crop){
  case WHEAT -> java.util.List.of(new Drop("wheat",1),new Drop("wheat_seeds",4));
  case CARROT -> java.util.List.of(new Drop("carrot",5));
  case POTATO -> java.util.List.of(new Drop("potato",5),new Drop("poisonous_potato",1));
  case BEETROOT -> java.util.List.of(new Drop("beetroot",1),new Drop("beetroot_seeds",3));
  case MELON -> java.util.List.of(new Drop("melon_slice",7));
  case PUMPKIN -> java.util.List.of(new Drop("pumpkin",1));
  case CANE,BAMBOO,CACTUS -> java.util.List.of(new Drop(crop.seed,32));
  case WART -> java.util.List.of(new Drop("nether_wart",4));
  case BERRY -> java.util.List.of(new Drop("sweet_berries",3));
  case COCOA -> java.util.List.of(new Drop("cocoa_beans",3));
 };}
 public static int surplus(int total,int reserve,int stack){return total-stack>=reserve?stack:0;}
 public static boolean columnHarvest(Crop crop,int height){return crop.kind==Kind.COLUMN&&height>=crop.mature;}
 public static boolean fruitRow(int x,int minX){return Math.floorMod(x-minX,2)==0;}
}
