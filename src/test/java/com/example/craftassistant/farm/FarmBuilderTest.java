package com.example.craftassistant.farm;

import net.minecraft.block.*;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class FarmBuilderTest {
    @org.junit.jupiter.api.BeforeAll static void bootstrap() {
        net.minecraft.SharedConstants.createGameVersion();
        net.minecraft.Bootstrap.initialize();
    }
    private final FarmConfig.Zone zone=FarmConfig.Zone.of("s",new BlockPos(-8,63,-8),new BlockPos(0,63,0),FarmRules.Crop.CARROT);
    private final Map<BlockPos,BlockState> blocks=new HashMap<>();
    private FarmBuilder.Job next(BlockPos p) {
        return FarmBuilder.nextFor(zone,p,q->blocks.getOrDefault(q,Blocks.AIR.getDefaultState()));
    }
    private void set(BlockPos p, Block block) {blocks.put(p,block.getDefaultState());}

    @Test void removesOverheadWoodThenStoneAndRestoresSoil() {
        var p=zone.cell(0);set(p.up(2),Blocks.OAK_LOG);set(p,Blocks.STONE);
        assertEquals(new FarmBuilder.Job(FarmBuilder.Work.CLEAR,p.up(2)),next(p));blocks.remove(p.up(2));
        assertEquals(new FarmBuilder.Job(FarmBuilder.Work.CLEAR,p),next(p));blocks.remove(p);
        assertEquals(new FarmBuilder.Job(FarmBuilder.Work.DIRT,p),next(p));set(p,Blocks.DIRT);
        assertEquals(new FarmBuilder.Job(FarmBuilder.Work.TILL,p),next(p));set(p,Blocks.FARMLAND);
        set(p.up(),Blocks.CARROTS);assertNull(next(p));
    }

    @Test void fillsCentralFloorBeforePouringAndRetainsExistingSource() {
        var p=new BlockPos(-4,63,-4);set(p,Blocks.STONE);
        assertEquals(new FarmBuilder.Job(FarmBuilder.Work.CLEAR,p),next(p));blocks.remove(p);
        assertEquals(new FarmBuilder.Job(FarmBuilder.Work.DIRT,p.down()),next(p));set(p.down(),Blocks.DIRT);
        assertEquals(new FarmBuilder.Job(FarmBuilder.Work.WATER,p),next(p));set(p,Blocks.WATER);
        assertNull(next(p));
    }

    @Test void torchPadsSurviveRepeatedConstruction() {
        var p=new BlockPos(-6,63,-6);set(p,Blocks.GRASS_BLOCK);
        assertEquals(new FarmBuilder.Job(FarmBuilder.Work.LIGHT,p.up()),next(p));set(p.up(),Blocks.TORCH);
        assertNull(next(p));
    }
}
