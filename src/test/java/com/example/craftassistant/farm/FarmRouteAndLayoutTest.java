package com.example.craftassistant.farm;

import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import java.util.HashSet;
import static org.junit.jupiter.api.Assertions.*;

class FarmRouteAndLayoutTest {
    @Test void sweepStartsNearPlayerAndCoversEveryCellOnce() {
        var zone = FarmConfig.Zone.of("s", new BlockPos(-22,60,-17), new BlockPos(18,65,21), FarmRules.Crop.CANE);
        var player = new BlockPos(15,64,16);
        var sweep = new FarmSweep(zone, player);
        var seen = new HashSet<BlockPos>();
        while (sweep.nextTile(player)) {
            var cells = sweep.cells();
            if (seen.isEmpty()) assertTrue(cells.contains(player));
            assertTrue(cells.size() <= 144);
            for (var p : cells) assertTrue(zone.contains(p) && seen.add(p));
        }
        assertEquals(zone.size(), seen.size());
    }

    @Test void manualBerrySweepFollowsActualRowsInsteadOfSelectionShape() {
        var zone=FarmConfig.Zone.of("s",new BlockPos(0,55,0),new BlockPos(8,55,23),FarmRules.Crop.BERRY);
        var player=new BlockPos(6,56,19);
        boolean alongX=FarmSweep.berryRunsAlongX(zone,player,p->p.getZ()%2==1);
        assertTrue(alongX);
        assertFalse(FarmSweep.berryRunsAlongX(zone,player,p->p.getX()%2==1));
        var sweep=new FarmSweep(zone,player,alongX);
        var seen=new HashSet<BlockPos>();
        while(sweep.nextTile(player)){
            assertEquals(1,sweep.cells().stream().mapToInt(BlockPos::getZ).distinct().count());
            assertTrue(sweep.cells().stream().allMatch(seen::add));
        }
        assertEquals(zone.size(),seen.size());
    }

    @Test void berryRowDirectionKeepsTheStartingEndUntilTheRowIsFinished() {
        var ends=java.util.List.of(new BlockPos(1,55,3),new BlockPos(8,55,3),new BlockPos(12,55,3));
        assertEquals(-1,FarmSweep.berryDirection(ends,new BlockPos(11,55,2),true));
        assertEquals(1,FarmSweep.berryDirection(ends,new BlockPos(3,55,2),true));
    }

    @Test void newWartFieldsKeepBedsNearLitAisles() {
        var selection=FarmConfig.Zone.of("s",new BlockPos(0,20,0),new BlockPos(18,20,25),FarmRules.Crop.WART);
        var plan=FarmLayout.plan(selection);
        var beds=new java.util.ArrayList<BlockPos>();
        var lights=new java.util.ArrayList<BlockPos>();
        for(int i=0;i<plan.zone().size();i++){
            var pos=plan.zone().cell(i);
            switch(FarmLayout.cell(plan.zone(),pos)){
                case BED -> beds.add(pos);
                case LIGHT -> lights.add(pos);
                default -> {}
            }
        }
        assertFalse(beds.isEmpty());
        assertFalse(lights.isEmpty());
        assertTrue(beds.stream().allMatch(b->lights.stream().anyMatch(a->a.getManhattanDistance(b)<=6)));
        assertEquals(0,plan.water());
        var old=new FarmConfig.Zone("s",0,20,0,18,20,25,FarmRules.Crop.WART,true,1);
        assertEquals(FarmLayout.Cell.BED,FarmLayout.cell(old,new BlockPos(0,20,2)));
    }

    @Test void layoutLightsEveryPlantAndHasOneSource() {
        int water = 0, lights = 0, beds = 0;
        for (int x=0; x<9; x++) for (int z=0; z<9; z++) {
            var cell = FarmLayout.cell(x,z);
            if (cell==FarmLayout.Cell.WATER) {assertEquals(4,x);assertEquals(4,z);water++;continue;}
            if (cell==FarmLayout.Cell.LIGHT) {lights++;continue;}
            beds++;
            int distance = 99;
            for (int i=0; i<9; i++) for (int j=0; j<9; j++)
                if (FarmLayout.cell(i,j)==FarmLayout.Cell.LIGHT) distance=Math.min(distance,Math.abs(i-x)+Math.abs(j-z));
            assertTrue(14-distance>=9);
            assertTrue(FarmRules.hydratedOffset(4-x,0,4-z));
        }
        assertEquals(1,water);assertEquals(4,lights);assertEquals(76,beds);
    }

    @Test void swimsAroundObstacleAndChoosesTheIntendedBankAtACrossing() {
        var start=new BlockPos(0,63,0);
        var shore=start.east(2).south();
        var pool=java.util.Set.of(start,start.south(),start.south().east());
        assertEquals(java.util.List.of(start.south(),start.south().east(),shore),
                FarmWaterExit.findExit(start,null,pool::contains,shore::equals));
        var banks=java.util.Set.of(start.west(),start.east());
        assertEquals(java.util.List.of(start.east()),FarmWaterExit.findExit(start,start.east(),p->false,banks::contains));
        assertTrue(FarmWaterExit.findExit(start,null,pool::contains,p->false).isEmpty());
    }

    @Test void pickupAcceptsAdjacentBankButRejectsDiagonalTooFarAndDeepItems() {
        assertTrue(com.example.craftassistant.storage.PickupReach.overlaps(.5,63,.5,1.51,63.1,.5));
        assertFalse(com.example.craftassistant.storage.PickupReach.overlaps(.5,63,.5,1.99,63.1,1.99));
        assertFalse(com.example.craftassistant.storage.PickupReach.overlaps(.5,64,.5,.5,62,.5));
    }
}
