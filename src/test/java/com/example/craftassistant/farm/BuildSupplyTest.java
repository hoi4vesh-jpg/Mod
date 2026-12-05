package com.example.craftassistant.farm;

import net.minecraft.block.Blocks;
import net.minecraft.item.*;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class BuildSupplyTest {
 @BeforeAll static void boot(){net.minecraft.SharedConstants.createGameVersion();net.minecraft.Bootstrap.initialize();}
 @Test void constructionReturnsBlocksAndWornToolsButKeepsPlantingStock(){
  assertTrue(FarmAssistant.buildReturn(new ItemStack(Items.COBBLESTONE)));
  assertFalse(FarmAssistant.buildReturn(new ItemStack(Items.CARROT)));
  assertFalse(FarmAssistant.buildReturn(new ItemStack(Items.WHEAT_SEEDS)));
  var hoe=new ItemStack(Items.DIAMOND_HOE);
  hoe.setDamage(hoe.getMaxDamage()-3);
  assertTrue(FarmAssistant.buildReturn(hoe));
  assertFalse(FarmAssistant.hoe(hoe));
 }
 @Test void serverSideChangesMapBackToTheActiveBed(){
  var zone=FarmConfig.Zone.of("s",BlockPos.ORIGIN,new BlockPos(12,0,2),FarmRules.Crop.CARROT);
  for(int x=0;x<10;x++)assertEquals(new BlockPos(x,0,0),FarmAssistant.changedBed(zone,new BlockPos(x,1,0),Blocks.AIR.getDefaultState()));
  assertNull(FarmAssistant.changedBed(zone,new BlockPos(14,1,0),Blocks.AIR.getDefaultState()));
  assertNull(FarmAssistant.changedBed(zone,new BlockPos(1,1,0),Blocks.CARROTS.getDefaultState()));
 }
}
