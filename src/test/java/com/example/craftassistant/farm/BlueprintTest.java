package com.example.craftassistant.farm;

import net.minecraft.block.Blocks;
import net.minecraft.util.math.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class BlueprintTest {
 @Test void autonomousBrewerHasIsolatedWaterAndOrientedTimingLoop(){
  for(int turn=0;turn<4;turn++)for(boolean mirror:new boolean[]{false,true}){
   var p=Blueprint.create(Blueprint.Design.AUTO_SPEED,1,Blocks.STONE,BlockPos.ORIGIN,turn,mirror,Blocks.SAND);
   assertEquals(783,p.cells().size());
   assertEquals(214,p.cells().stream().filter(c->c.block()==Blocks.REPEATER).count());
   var stand=p.position(0,4,0);
   assertEquals(Blocks.BREWING_STAND,p.at(stand).block());
   assertEquals(Blocks.GLASS,p.at(p.position(-1,4,2)).block());
   assertFalse(p.design.brewing());
   for(var c:p.cells()){
    if(c.block()==Blocks.DISPENSER)assertEquals(Blocks.WATER,p.at(c.pos().offset(c.facing())).block());
    if(c.block()==Blocks.REPEATER){
     var state=Blocks.REPEATER.getDefaultState().with(net.minecraft.block.RepeaterBlock.FACING,c.facing());
     assertEquals(c.delay()==1,c.matches(state));
     assertTrue(c.matches(state.with(net.minecraft.block.RepeaterBlock.DELAY,c.delay())));
     assertNotNull(p.at(c.pos().down()));
    }
   }
  }
 }

 @Test void turboOnlyShortensReturnDelay(){
  var vanilla=Blueprint.create(Blueprint.Design.AUTO_SPEED,1,Blocks.STONE,BlockPos.ORIGIN);
  var fast=Blueprint.create(Blueprint.Design.TURBO,1,Blocks.STONE,BlockPos.ORIGIN);
  int saved=0;
  for(var c:fast.cells()){
   var base=vanilla.at(c.pos());
   assertEquals(base.block(),c.block());
   assertEquals(base.facing(),c.facing());
   if(base.delay()!=c.delay())assertTrue(c.pos().getX()>=13);
   saved+=base.delay()-c.delay();
   if(c.block()==Blocks.CHEST){
    assertEquals(Blocks.HOPPER,fast.at(c.pos().down()).block());
    assertFalse(fast.port(c).isBlank());
   }
  }
  assertEquals(288,saved);
  assertEquals(5,fast.cells().stream().filter(c->c.block()==Blocks.CHEST).count());
 }
 @Test void longWallPreviewFollowsPlayer(){
  var p=Blueprint.create(Blueprint.Design.WALL,Blueprint.wallSize(512,32),Blocks.STONE,BlockPos.ORIGIN);
  var start=p.previewCells(BlockPos.ORIGIN,false);
  assertTrue(start.size()<4096);
  assertTrue(start.contains(p.at(BlockPos.ORIGIN)));
  var end=p.position(511,31,0);
  assertFalse(start.contains(p.at(end)));
  assertTrue(p.previewCells(end,false).contains(p.at(end)));
 }
 @Test void thickWallsMoveAccessWithTheServiceFace(){
  assertEquals(12010,Blueprint.wallSize(12,1,10));
  for(int r=0;r<4;r++)for(boolean flip:new boolean[]{false,true})for(int w:new int[]{1,16,51}){
   var p=Blueprint.create(Blueprint.Design.WALL,Blueprint.wallSize(w,3,10),Blocks.BRICKS,BlockPos.ORIGIN,r,flip,Blocks.SAND);
   assertEquals(w*30,p.cells().size());
   assertEquals(3,p.depth());
   var seen=new java.util.HashSet<BlockPos>();
   for(var s:p.scaffold()){
    assertTrue(seen.add(s.pos()));
    assertNull(p.at(s.pos()));
    assertTrue(java.util.Arrays.stream(Direction.values()).anyMatch(d->seen.contains(s.pos().offset(d))||p.at(s.pos().offset(d))!=null));
   }
   for(int x=0;x<w;x++)for(int z=0;z<3;z++){
    assertEquals(p.position(x,5,3),p.serviceFeet(p.position(x,5,z)));
   }
   for(int y:new int[]{4,8}){
    assertTrue(seen.contains(p.wallLanding(y)));
    for(int x=0;x<w;x++)assertTrue(seen.contains(p.position(x,y,3)));
   }
   assertTrue(seen.contains(p.position(Math.max(0,(w-5)/2),0,3)));
  }
 }
 @Test void wallFootprint(){
  for(int r=0;r<4;r++)for(boolean flip:new boolean[]{false,true})for(int w:new int[]{1,11,50}){
   var p=Blueprint.create(Blueprint.Design.WALL,Blueprint.wallSize(w,23),Blocks.BRICKS,BlockPos.ORIGIN,r,flip,Blocks.SAND);
   assertEquals(w*23,p.cells().size());
   for(int y=0;y<23;y++)for(int x=0;x<w;x++)assertEquals(Blocks.BRICKS,p.at(p.position(x,y,0)).block());
   var seen=new java.util.HashSet<BlockPos>();
   for(var s:p.scaffold()){
    assertTrue(seen.add(s.pos()));
    assertNull(p.at(s.pos()));
    assertTrue(java.util.Arrays.stream(Direction.values()).anyMatch(d->seen.contains(s.pos().offset(d))||p.at(s.pos().offset(d))!=null));
   }
  }
 }

 @Test void skyBox(){
  for(int r=0;r<4;r++){
   var box=Blueprint.create(Blueprint.Design.SKY,Blueprint.size(50,50,14),Blocks.DIRT,BlockPos.ORIGIN,r,true,Blocks.SAND);
   for(int x=0;x<50;x++)for(int z=0;z<50;z++){
    assertEquals(Blocks.DIRT,box.at(box.position(x,0,z)).block());
    assertEquals(Blocks.GLASS,box.at(box.position(x,13,z)).block());
   }
   assertNull(box.at(box.position(25,4,25)));
   assertNull(box.at(box.position(1,1,0)));
   assertTrue(box.cells().size()>7000);
  }
 }
 @Test void automaticBasin(){
  var b=Blueprint.create(Blueprint.Design.LINE,1,Blocks.STONE,BlockPos.ORIGIN);
  var water=b.position(0,0,3);
  assertEquals(Blocks.WATER,b.at(water).block());
  for(var d:Direction.values())if(d!=Direction.UP)assertTrue(b.at(water.offset(d)).phase()<b.at(water).phase());
  assertEquals(2,b.cells().stream().filter(c->c.block()==Blocks.BARREL).count());
 }

 @BeforeAll static void boot(){net.minecraft.SharedConstants.createGameVersion();net.minecraft.Bootstrap.initialize();}
 @Test void beeModulesHaveIndependentHarvestersAndAnOutputBelowTheHive(){
  for(var design:java.util.List.of(Blueprint.Design.HONEY,Blueprint.Design.COMB)){
   var plan=Blueprint.create(design,2,Blocks.COBBLESTONE,BlockPos.ORIGIN);
   for(int x:new int[]{2,5}){
    assertEquals(Blocks.BEEHIVE,plan.at(plan.position(x,2,2)).block());
    assertEquals(Direction.DOWN,plan.at(plan.position(x,3,2)).facing());
    assertEquals(design==Blueprint.Design.HONEY?Blocks.COMPARATOR:Blocks.OBSERVER,plan.at(plan.position(x,2,3)).block());
    if(design==Blueprint.Design.HONEY){
     assertEquals(Blocks.REDSTONE_BLOCK,plan.at(plan.position(x+1,2,-8)).block());
     for(int z=-7;z<=3;z++)assertEquals(Blocks.REDSTONE_WIRE,plan.at(plan.position(x+1,2,z)).block());
    }
    assertEquals(Direction.DOWN,plan.at(plan.position(x,1,2)).facing());
    assertEquals(Blocks.BARREL,plan.at(plan.position(x,0,4)).block());
   }
  }
 }
 @Test void blazeRoomsUseDryManualKillWindows(){
  var design=Blueprint.Design.BLAZE_WIDE;
  var plan=Blueprint.create(design,3,Blocks.COBBLESTONE,BlockPos.ORIGIN);
  assertEquals(3,plan.cells().stream().filter(c->c.block()==Blocks.SPAWNER).count());
  assertTrue(plan.cells().stream().noneMatch(c->c.block()==Blocks.WATER||c.block()==Blocks.CAMPFIRE));
  assertEquals(Blocks.STONE_SLAB,plan.at(plan.position(5,1,10)).block());
 }
 @Test void collectorsRejectCurvesAndSlopesEvenOnAnIsolatedRail(){
  var plan=Blueprint.create(Blueprint.Design.CANE,1,Blocks.STONE,BlockPos.ORIGIN);
  var rail=plan.position(1,1,1);
  assertFalse(BlueprintBuilder.railShapeFits(plan,rail,net.minecraft.block.enums.RailShape.NORTH_WEST));
  assertFalse(BlueprintBuilder.railShapeFits(plan,rail,net.minecraft.block.enums.RailShape.ASCENDING_EAST));
  assertTrue(BlueprintBuilder.railShapeFits(plan,rail,net.minecraft.block.enums.RailShape.NORTH_SOUTH));
  var rotated=Blueprint.create(Blueprint.Design.CANE,1,Blocks.STONE,BlockPos.ORIGIN,1,true,Blocks.SAND,false);
  assertTrue(BlueprintBuilder.railShapeFits(rotated,rotated.position(2,1,1),net.minecraft.block.enums.RailShape.NORTH_SOUTH));
  assertFalse(BlueprintBuilder.railShapeFits(rotated,rotated.position(2,1,1),net.minecraft.block.enums.RailShape.EAST_WEST));
 }
 @Test void rotationAndMirrorKeepHopperFacingBarrel(){
  var plan=Blueprint.create(Blueprint.Design.CANE,1,Blocks.STONE,BlockPos.ORIGIN,1,true,Blocks.SAND);
  var hopper=plan.at(plan.position(1,0,1));
  assertEquals(plan.position(0,0,1),hopper.pos().offset(hopper.facing()));
  assertEquals(Blocks.RAIL,plan.at(plan.position(1,1,1)).block());
  assertEquals(Blocks.SAND,plan.at(plan.position(1,2,1)).block());
 }
 @Test void longCaneUsesOneHopperLineAndIsolatesRailsBeforePlacingCarts(){
  var plan=Blueprint.create(Blueprint.Design.CANE,3,Blocks.STONE,BlockPos.ORIGIN,3,true,Blocks.SAND);
  assertEquals(1,plan.cells().stream().filter(c->c.block()==Blocks.BARREL).count());
  assertEquals(12,plan.cells().stream().filter(c->c.block()==Blocks.SUGAR_CANE).count());
  for(int x=1;x<24;x+=2)assertEquals(Blocks.WATER,plan.at(plan.position(x,2,2)).block());
  for(int x=2;x<24;x+=2)assertEquals(Blocks.GLASS,plan.at(plan.position(x,4,1)).block());
  for(var rail:plan.cells())if(rail.block()==Blocks.RAIL){
   assertTrue(BlueprintBuilder.enclosedRail(rail.pos(),p->{
    var wall=plan.at(p);
    return wall!=null&&wall.phase()<rail.phase()&&(wall.block()==Blocks.GLASS||wall.block()==Blocks.STONE);
   }));
  }
  var previous=Blueprint.create(Blueprint.Design.CANE,3,Blocks.STONE,BlockPos.ORIGIN,0,false,Blocks.SAND,false);
  assertEquals(3,previous.cells().stream().filter(c->c.block()==Blocks.BARREL).count());
 }
 @Test void legacyModuleBuildsAllTrackStopsBeforeMissingCarts(){
  var plan=Blueprint.create(Blueprint.Design.CANE,2,Blocks.STONE,BlockPos.ORIGIN,1,true,Blocks.SAND,false);
  var rail=plan.at(plan.position(2,1,1));
  assertTrue(plan.railStops(rail.pos()).contains(plan.position(0,1,1)));
  assertTrue(plan.railStops(rail.pos()).contains(plan.position(5,1,1)));
  assertEquals(10,plan.railStops(rail.pos()).size());
  for(var stop:plan.railStops(rail.pos()))assertTrue(plan.at(stop).phase()<rail.phase());
 }
 @Test void windowOnlyOpensAcrossTheStraightRailAndSegmentLimitsSurviveRestart(){
  var east=net.minecraft.block.enums.RailShape.EAST_WEST;
  assertTrue(BlueprintBuilder.transverse(east,false));
  assertFalse(BlueprintBuilder.transverse(east,true));
  assertFalse(BlueprintBuilder.transverse(net.minecraft.block.enums.RailShape.ASCENDING_EAST,false));
  assertFalse(CartRecovery.canAdd(4,4,false));
  assertFalse(CartRecovery.canAdd(1,4,true));
  assertTrue(CartRecovery.canAdd(3,4,false));
 }
 @Test void existingCartCanBeOffCenterWithoutBelongingToNeighboringRail(){
  var rail=new BlockPos(-2,6,12);
  assertTrue(BlueprintBuilder.cartOnRail(rail,new Vec3d(-1.9,6.45,12.1)));
  assertFalse(BlueprintBuilder.cartOnRail(rail,new Vec3d(-1,6.1,12.1)));
  assertFalse(BlueprintBuilder.cartOnRail(rail,new Vec3d(-1.9,7.1,12.1)));
 }
 @Test void caneChannelsWaitForEveryWallEvenOnLegacyAndRotatedPlans(){
  for(boolean longCane:new boolean[]{false,true}){
   var plan=Blueprint.create(Blueprint.Design.CANE,2,Blocks.STONE,BlockPos.ORIGIN,1,true,Blocks.SAND,longCane);
   var water=plan.at(plan.position(1,2,2));
   var boundary=plan.waterBoundary(water.pos());
   assertTrue(boundary.contains(plan.position(1,2,1)));
   assertTrue(boundary.contains(plan.position(1,1,2)));
   assertTrue(boundary.contains(plan.position(0,2,2)));
   for(var wall:boundary){
    assertNotNull(plan.at(wall),wall.toString());
    assertTrue(plan.at(wall).phase()<water.phase(),wall.toString());
   }
  }
 }
 @Test void safeSoilFallbackAndIndependentWork(){
  var plan=Blueprint.create(Blueprint.Design.CANE,2,Blocks.STONE,BlockPos.ORIGIN);
  var bed=plan.at(plan.position(1,2,1));
  assertTrue(bed.matches(Blocks.DIRT.getDefaultState()));
  assertFalse(bed.matches(Blocks.GRAVEL.getDefaultState()));
  var farBed=plan.at(plan.position(7,2,1));
  assertTrue(BlueprintBuilder.hasEarlierNearbyWork(bed,BlueprintBuilder.earliestColumns(java.util.List.of(plan.at(bed.pos().down())))));
  assertFalse(BlueprintBuilder.hasEarlierNearbyWork(farBed,BlueprintBuilder.earliestColumns(java.util.List.of(plan.at(bed.pos().down())))));
 }
 @Test void repairKeepsTheWholeServiceColumnAndWaterPlugUntilTheCartSettles(){
  for(boolean legacy:new boolean[]{false,true}){
   var plan=Blueprint.create(Blueprint.Design.CANE,2,Blocks.STONE,BlockPos.ORIGIN,1,true,Blocks.SAND,!legacy);
   var rail=plan.position(1,1,1);var water=plan.position(1,2,2);
   var repair=plan.cartAccess(rail);
   assertTrue(repair.contains(rail.up()));
   assertTrue(repair.contains(plan.position(1,6,1)));
   assertFalse(repair.contains(water));
   assertEquals(java.util.Set.of(water),plan.irrigationBeside(rail));
   assertFalse(repair.contains(plan.position(3,2,1)));
  }
 }
 @Test void roleReplacementsSurviveRotationAndCoincidentMaterials(){
  var values=java.util.Map.of(BuildPalette.Role.WALL,Blocks.BRICKS,BuildPalette.Role.OUTPUT,Blocks.CHEST);
  var plan=Blueprint.create(Blueprint.Design.CANE,1,Blocks.GLASS,BlockPos.ORIGIN,2,true,Blocks.SAND,true,values);
  assertEquals(Blocks.GLASS,plan.at(plan.position(0,0,0)).block());
  assertEquals(Blocks.BRICKS,plan.at(plan.position(1,1,0)).block());
  assertEquals(Blocks.CHEST,plan.at(plan.position(0,0,1)).block());
  assertEquals(Blocks.PISTON,plan.at(plan.position(1,4,2)).block());
  assertFalse(BuildPalette.Role.OUTPUT.accepts(Blocks.STONE));
  assertTrue(BuildPalette.Role.GATE.accepts(Blocks.BIRCH_FENCE_GATE));
  assertFalse(BuildPalette.Role.GATE.accepts(Blocks.BIRCH_FENCE));
  var open=Blocks.BIRCH_FENCE_GATE.getDefaultState().with(net.minecraft.block.FenceGateBlock.OPEN,true);
  assertTrue(new Blueprint.Cell(BlockPos.ORIGIN,Blocks.BIRCH_FENCE_GATE,null,1).matches(open));
 }
 @Test void bambooWithDirtGetsACollectorBelowEveryBed(){
  var plan=Blueprint.create(Blueprint.Design.BAMBOO,1,Blocks.STONE,BlockPos.ORIGIN,0,false,Blocks.DIRT,true,
      java.util.Map.of(BuildPalette.Role.BAMBOO_SOIL,Blocks.DIRT));
  var bed=plan.at(plan.position(2,2,1));assertEquals(Blocks.DIRT,bed.block());
  assertEquals(Blocks.RAIL,plan.at(bed.pos().down()).block());
  assertEquals(Blocks.HOPPER,plan.at(bed.pos().down(2)).block());
  assertTrue(plan.irrigationBeside(bed.pos().down()).isEmpty());
 }
 @Test void expansionPreservesEveryExistingModule(){
  var small=Blueprint.create(Blueprint.Design.BAMBOO,1,Blocks.STONE,BlockPos.ORIGIN);
  var large=Blueprint.create(Blueprint.Design.BAMBOO,3,Blocks.STONE,BlockPos.ORIGIN);
  assertTrue(large.cells().containsAll(small.cells()));
  assertEquals(12,large.cells().stream().filter(c->c.block()==Blocks.BAMBOO).count());
  for(var c:large.cells())if(c.block()==Blocks.BAMBOO){
   assertEquals(Blocks.MUD,large.at(c.pos().down()).block());
   assertEquals(Direction.WEST,large.at(c.pos().down(2)).facing());
   assertEquals(Direction.NORTH,large.at(c.pos().up().south()).facing());
  }
 }
 @Test void upperStreamEndsBeforeTheTrenchSoItCannotEraseItsSidewaysCurrent(){
  var plan=Blueprint.create(Blueprint.Design.XP,1,Blocks.COBBLESTONE,BlockPos.ORIGIN);
  var source=new BlockPos(2,4,1);
  assertEquals(Blocks.WATER,plan.at(source).block());
  assertEquals(Blocks.COBBLESTONE,plan.at(source.south(7).down()).block());
  assertNull(plan.at(source.south(8).down()));
  assertEquals(Blocks.COBBLESTONE,plan.at(source.south(8).down(2)).block());
 }
 @Test void mobVariantsHaveDifferentKillFloorsAndReachableSpawners(){
  var xp=Blueprint.create(Blueprint.Design.XP,3,Blocks.STONE,BlockPos.ORIGIN);
  var loot=Blueprint.create(Blueprint.Design.LOOT,3,Blocks.STONE,BlockPos.ORIGIN);
  assertNull(xp.at(new BlockPos(5,1,9)));
  assertEquals(Blocks.CAMPFIRE,loot.at(new BlockPos(5,1,9)).block());
  assertEquals(3,xp.cells().stream().filter(c->c.block()==Blocks.SPAWNER&&c.pos().getSquaredDistance(new BlockPos(5,1,10))<256).count());
 }

 @Test void brewingLayoutsKeepAReachableAisleAndStableSupports(){
  for(var d:Blueprint.Design.values())if(d.brewing()&&d!=Blueprint.Design.LINE)for(int turn=0;turn<4;turn++)for(boolean mirror:new boolean[]{false,true}){
   var b=Blueprint.create(d,1,Blocks.STONE,BlockPos.ORIGIN,turn,mirror,Blocks.SAND);
   int expected=d==Blueprint.Design.BREW?1:d==Blueprint.Design.BREW_ROW?3:6;
   assertEquals(expected*2,b.cells().size());
   assertEquals(expected,b.cells().stream().filter(cell->cell.block()==Blocks.BREWING_STAND).count());
   assertNull(b.at(b.position(0,0,1)));
   for(var cell:b.cells())if(cell.block()==Blocks.BREWING_STAND){
    assertEquals(Blocks.STONE,b.at(cell.pos().down()).block());
    assertTrue(cell.pos().getSquaredDistance(b.position(0,1,1))<9);
    assertTrue(b.at(cell.pos().down()).phase()<cell.phase());
   }
  }
 }
}
