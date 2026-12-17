package com.example.craftassistant.farm;

import java.util.*;
import net.minecraft.block.*;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EmptyBlockView;

/** Substitutions preserve the function of each part even if two roles use the same material. */
public final class BuildPalette {
 private BuildPalette(){}
 public enum Role {
  FRAME("Каркас",Blocks.COBBLESTONE), WALL("Ограждение и окна",Blocks.GLASS),
  CANE_SOIL("Грунт тростника",Blocks.SAND), BAMBOO_SOIL("Грунт бамбука",Blocks.MUD),
  OUTPUT("Приёмник урожая",Blocks.BARREL), SLAB("Плита",Blocks.STONE_SLAB),
  GATE("Калитка",Blocks.OAK_FENCE_GATE), LIGHT("Освещение",Blocks.TORCH),
  FIRE("Костёр",Blocks.CAMPFIRE);
  public final String label;
  public final Block original;
  Role(String label,Block original){this.label=label;this.original=original;}
  public boolean accepts(Block b){
   if(b==null||b.asItem()==Items.AIR)return false;
   var state=b.getDefaultState();
   return switch(this){
    case FRAME,WALL -> !(b instanceof FallingBlock)&&!state.hasBlockEntity()&&state.getFluidState().isEmpty()
        &&!state.emitsRedstonePower()&&!(b instanceof PistonBlock)&&b!=Blocks.REDSTONE_BLOCK
        &&state.getHardness(EmptyBlockView.INSTANCE,BlockPos.ORIGIN)>=0&&state.isFullCube(EmptyBlockView.INSTANCE,BlockPos.ORIGIN);
    case CANE_SOIL,BAMBOO_SOIL -> b==Blocks.MUD||b==Blocks.DIRT||b==Blocks.GRASS_BLOCK||b==Blocks.SAND
        ||b==Blocks.RED_SAND||b==Blocks.COARSE_DIRT||b==Blocks.ROOTED_DIRT||b==Blocks.PODZOL||b==Blocks.MYCELIUM||b==Blocks.MOSS_BLOCK;
    case OUTPUT -> b==Blocks.BARREL||b==Blocks.CHEST||b==Blocks.TRAPPED_CHEST;
    case SLAB -> b instanceof SlabBlock;
    case GATE -> b instanceof FenceGateBlock;
    case LIGHT -> b==Blocks.TORCH||b==Blocks.SOUL_TORCH||b==Blocks.LANTERN||b==Blocks.SOUL_LANTERN
        ||b==Blocks.GLOWSTONE||b==Blocks.SEA_LANTERN||b==Blocks.SHROOMLIGHT||b==Blocks.OCHRE_FROGLIGHT||b==Blocks.PEARLESCENT_FROGLIGHT||b==Blocks.VERDANT_FROGLIGHT;
    case FIRE -> b instanceof CampfireBlock;
   };
  }
 }
 public static List<Role> roles(Blueprint.Design design){
  if(design==Blueprint.Design.WALL)return List.of(Role.FRAME);
  if(design==Blueprint.Design.SKY)return List.of(Role.FRAME,Role.WALL);
  if(design.brewing())return List.of(Role.FRAME);
  var result=new ArrayList<>(List.of(Role.FRAME));
  if(!design.mobs())result.add(Role.WALL);
  if(design.plants())result.add(design==Blueprint.Design.CANE?Role.CANE_SOIL:Role.BAMBOO_SOIL);
  if(design.mobs()||design.plants()||design.bees()||design.blaze())result.add(Role.OUTPUT);
  if(design.blaze())result.add(Role.SLAB);
  if(design.mobs()){result.add(Role.SLAB);result.add(Role.GATE);if(design==Blueprint.Design.LOOT)result.add(Role.FIRE);}
  if(!design.mobs()&&!design.plants()&&!design.bees()&&!design.blaze())result.add(Role.LIGHT);
  return List.copyOf(result);
 }
 public static Map<Role,Block> decode(Map<String,String> ids){
  var result=new EnumMap<Role,Block>(Role.class);
  if(ids!=null)for(var role:Role.values()){
   var value=ids.get(role.name());if(value==null)continue;
   var id=Identifier.tryParse(value);
   if(id!=null)Registries.BLOCK.getOrEmpty(id).filter(role::accepts).ifPresent(block->result.put(role,block));
  }
  return result;
 }
 public static Map<String,String> encode(Map<Role,Block> blocks){
  var result=new TreeMap<String,String>();
  blocks.forEach((role,b)->result.put(role.name(),Registries.BLOCK.getId(b).toString()));
  return result;
 }
}
