package com.example.craftassistant.farm;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class FarmRulesTest{
 @Test void hydrationIsSquareAndOneLevelAbove(){assertTrue(FarmRules.hydratedOffset(4,1,-4));assertFalse(FarmRules.hydratedOffset(5,0,0));assertFalse(FarmRules.hydratedOffset(0,-1,0));}
 @Test void caneNeedsDirectWater(){assertTrue(FarmRules.caneWaterOffset(1,0,0));assertFalse(FarmRules.caneWaterOffset(1,0,1));assertFalse(FarmRules.caneWaterOffset(1,1,0));}
 @Test void individualAgesAndSoils(){assertFalse(FarmRules.ripe(FarmRules.Crop.WHEAT,6));assertTrue(FarmRules.ripe(FarmRules.Crop.BEETROOT,3));assertTrue(FarmRules.soil(FarmRules.Crop.WART,"soul_sand"));assertFalse(FarmRules.soil(FarmRules.Crop.WART,"soul_soil"));assertFalse(FarmRules.soil(FarmRules.Crop.CANE,"farmland"));assertTrue(FarmRules.enoughLight(FarmRules.Crop.WART,0));assertFalse(FarmRules.enoughLight(FarmRules.Crop.CARROT,8));}
 @Test void columnsRetainBase(){assertFalse(FarmRules.columnHarvest(FarmRules.Crop.CANE,2));assertTrue(FarmRules.columnHarvest(FarmRules.Crop.CANE,3));assertFalse(FarmRules.columnHarvest(FarmRules.Crop.CARROT,7));}
 @Test void seedReserveAndFruitRows(){assertEquals(0,FarmRules.surplus(64,32,64));assertEquals(64,FarmRules.surplus(96,32,64));assertTrue(FarmRules.fruitRow(-5,-5));assertFalse(FarmRules.fruitRow(-4,-5));}
}
