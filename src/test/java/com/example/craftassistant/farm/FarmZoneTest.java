package com.example.craftassistant.farm;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class FarmZoneTest{
 @Test void reversedCornersAndSerpentineOrder(){
  var zone=FarmConfig.Zone.of("server",new BlockPos(2,64,1),new BlockPos(0,64,0),FarmRules.Crop.CARROT);
  assertEquals(6,zone.size());assertEquals(List.of(new BlockPos(0,64,0),new BlockPos(1,64,0),new BlockPos(2,64,0),new BlockPos(2,64,1),new BlockPos(1,64,1),new BlockPos(0,64,1)),java.util.stream.LongStream.range(0,zone.size()).mapToObj(zone::cell).toList());
 }
 @Test void overlapRequiresSameScopeAndAllThreeAxes(){
  var a=FarmConfig.Zone.of("s",new BlockPos(0,60,0),new BlockPos(5,60,5),FarmRules.Crop.WHEAT);
  assertTrue(a.overlaps(FarmConfig.Zone.of("s",new BlockPos(5,60,5),new BlockPos(7,60,7),FarmRules.Crop.CARROT)));
  assertFalse(a.overlaps(FarmConfig.Zone.of("s",new BlockPos(0,61,0),new BlockPos(5,61,5),FarmRules.Crop.CARROT)));
  assertFalse(a.overlaps(FarmConfig.Zone.of("other",new BlockPos(0,60,0),new BlockPos(5,60,5),FarmRules.Crop.CARROT)));
 }
}
