package com.example.craftassistant.farm;

import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FarmTemplatesTest {
    @Test void zonesFromPreviousReleasesKeepTheirExistingRows() {
        var zone=new FarmConfig.Zone("s",-8,63,0,0,63,8,FarmRules.Crop.BERRY,true);
        assertFalse(zone.adaptive());
        assertEquals(FarmLayout.Cell.BED,FarmLayout.cell(zone,new BlockPos(-7,63,0)));
        assertEquals(FarmLayout.Cell.AISLE,FarmLayout.cell(zone,new BlockPos(-8,63,0)));
    }

    @Test void adaptiveBerryRowsUseTheFullLengthAndHaveAProtectedAisle() {
        var selection=FarmConfig.Zone.of("s",new BlockPos(-8,63,0),new BlockPos(0,63,16),FarmRules.Crop.BERRY);
        var plan=FarmLayout.plan(selection);
        assertEquals(60,plan.beds());
        var zone=plan.zone();
        assertTrue(zone.adaptive());
        assertEquals(FarmLayout.Cell.POST,FarmLayout.cell(zone,new BlockPos(-7,63,1)));
        assertEquals(FarmLayout.Cell.BED,FarmLayout.cell(zone,new BlockPos(-7,63,16)));
        assertEquals(FarmLayout.Cell.AISLE,FarmLayout.cell(zone,new BlockPos(-7,63,0)));
        assertEquals(FarmLayout.Cell.AISLE,FarmLayout.cell(zone,new BlockPos(-8,63,15)));
        assertEquals(FarmLayout.Cell.LIGHT,FarmLayout.cell(zone,new BlockPos(-8,63,16)));
    }

    @Test void adaptiveWaterSourcesCoverPartialPlotsAndCaneHasAdjacentWater() {
        for(var crop:java.util.List.of(FarmRules.Crop.CARROT,FarmRules.Crop.CANE)) {
            var selection=FarmConfig.Zone.of("s",new BlockPos(-11,63,8),new BlockPos(4,63,20),crop);
            var zone=FarmLayout.plan(selection).zone();
            var water=new java.util.ArrayList<BlockPos>();
            var beds=new java.util.ArrayList<BlockPos>();
            for(int i=0;i<zone.floorSize();i++) {
                var cell=zone.cell(i);
                if(FarmLayout.cell(zone,cell)==FarmLayout.Cell.WATER||FarmLayout.cell(zone,cell)==FarmLayout.Cell.CHANNEL)water.add(cell);
                if(FarmLayout.cell(zone,cell)==FarmLayout.Cell.BED)beds.add(cell);
            }
            assertFalse(beds.isEmpty());
            assertTrue(beds.stream().allMatch(p->water.stream().anyMatch(w->{
                var d=w.subtract(p);
                return crop==FarmRules.Crop.CANE?FarmRules.caneWaterOffset(d.getX(),d.getY(),d.getZ()):
                    FarmRules.hydratedOffset(d.getX(),d.getY(),d.getZ());
            })));
        }
    }

    @Test void expansionRequiresADenserLayoutAndLeavesTheSelectionIntact() {
        var selection=FarmConfig.Zone.of("s",new BlockPos(0,63,0),new BlockPos(2,63,11),FarmRules.Crop.BERRY);
        var original=FarmLayout.plan(selection);
        var wider=FarmConfig.Zone.of("s",new BlockPos(0,63,0),new BlockPos(3,63,11),FarmRules.Crop.BERRY);
        assertTrue(FarmLayout.improves(original,FarmLayout.plan(wider)));
        assertEquals(2,original.zone().maxX());
    }

    @Test void groundDropsAreInsideTheSweepEvenWhenNothingHasBeenHarvested() {
        var tile=java.util.List.of(new BlockPos(10,20,30),new BlockPos(15,20,35));
        var field=FarmAssistant.dropArea(tile,false);
        assertTrue(field.contains(new net.minecraft.util.math.Vec3d(11.5,21,34.5)));
        assertFalse(field.contains(new net.minecraft.util.math.Vec3d(16.1,21,34.5)));
        assertFalse(field.contains(new net.minecraft.util.math.Vec3d(11.5,19,34.5)));
        assertTrue(FarmAssistant.dropArea(tile,true).contains(new net.minecraft.util.math.Vec3d(11.5,24,34.5)));
    }

    @Test void everyCaneBedTouchesWaterAndCactusHasNoAdjacentBedOrTorch() {
        for(int x=0;x<9;x++) for(int z=0;z<9;z++) {
            if(FarmLayout.cell(FarmRules.Crop.CANE,x,z)==FarmLayout.Cell.BED)
                assertTrue(FarmLayout.touchesWater(x,z));
            if(FarmLayout.cell(FarmRules.Crop.CACTUS,x,z)==FarmLayout.Cell.BED)
                for(var d:net.minecraft.util.math.Direction.Type.HORIZONTAL) {
                    var next=FarmLayout.cell(FarmRules.Crop.CACTUS,x+d.getOffsetX(),z+d.getOffsetZ());
                    assertEquals(FarmLayout.Cell.AISLE,next);
                }
        }
    }

    @Test void everySupportedCropHasBedsAndFourLights() {
        for(var crop:FarmRules.Crop.values()) {
            int beds=0,lights=0;
            for(int x=0;x<9;x++) for(int z=0;z<9;z++) {
                var cell=FarmLayout.cell(crop,x,z);
                if(cell==FarmLayout.Cell.BED) beds++;
                if(cell==FarmLayout.Cell.LIGHT) lights++;
            }
            assertTrue(beds>0,crop.name());
            assertEquals(4,lights,crop.name());
        }
    }
}
