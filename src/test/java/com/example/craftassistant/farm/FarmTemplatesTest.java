package com.example.craftassistant.farm;

import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FarmTemplatesTest {
    @Test void modulesUseTenBlockPitchAndLeaveTheGapOutsideBothZones() {
        var selection=FarmConfig.Zone.of("s",new BlockPos(-19,63,0),new BlockPos(-1,63,8),FarmRules.Crop.CANE);
        var modules=FarmLayout.modules(selection);
        assertEquals(2,modules.size());
        var gap=new BlockPos(-10,63,3);
        assertTrue(modules.stream().noneMatch(z->z.contains(gap)));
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
