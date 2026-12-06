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

    @Test void distantSiteUsesShortHorizontalLegsBeforeFinalApproach() {
        var from=new BlockPos(-4000,59,-3100);
        var site=new BlockPos(-3817,55,-3060);
        var waypoint=FarmBuilder.travelWaypoint(from,site);
        assertEquals(from.getY(),waypoint.getY());
        assertTrue(waypoint.getSquaredDistance(from)<32*32);
        assertTrue(waypoint.getSquaredDistance(site)<from.getSquaredDistance(site));
        assertEquals(site,FarmBuilder.travelWaypoint(site.up(4),site));
    }

    @Test void descentClearsFromAboveAndLeavesTheLandingSupport() {
        var landing=new BlockPos(-3817,55,-3060);
        assertEquals(java.util.List.of(landing.up(2),landing.up(),landing),FarmBuilder.descentClearance(landing));
        assertFalse(FarmBuilder.descentClearance(landing).contains(landing.down()));
    }

    @Test void hydrationIsHorizontalAndNeverUsesWaterBelowTheBed() {
        var p=new BlockPos(10,63,-20);
        assertTrue(FarmBuilder.hasIrrigation(p,p.add(4,1,-4)::equals));
        assertTrue(FarmBuilder.hasIrrigation(p,p.add(-4,0,4)::equals));
        assertFalse(FarmBuilder.hasIrrigation(p,p.add(5,0,0)::equals));
        assertFalse(FarmBuilder.hasIrrigation(p,p.down()::equals));
        assertFalse(FarmBuilder.hasIrrigation(p,p.up(2)::equals));
    }

    @Test void namedServerHoeCanBeUsedUntilItIsNearlyBroken() {
        var hoe=new net.minecraft.item.ItemStack(net.minecraft.item.Items.IRON_HOE);
        hoe.setCustomName(net.minecraft.text.Text.literal("Мотыга 2"));
        assertTrue(FarmAssistant.hoe(hoe));
        hoe.setDamage(hoe.getMaxDamage()-1);
        assertFalse(FarmAssistant.hoe(hoe));
    }

    @Test void lavaIsSealedWithMaterialInsteadOfMined() {
        var p=zone.cell(0);
        set(p,Blocks.LAVA);
        assertEquals(new FarmBuilder.Job(FarmBuilder.Work.SEAL,p),next(p));
        set(p.up(2),Blocks.LAVA);
        assertEquals(new FarmBuilder.Job(FarmBuilder.Work.SEAL,p.up(2)),next(p));
    }

    @Test void expansionRecognizesUnregisteredPlants() {
        assertTrue(FarmBuilder.isCrop(Blocks.POTATOES.getDefaultState()));
        assertTrue(FarmBuilder.isCrop(Blocks.ATTACHED_MELON_STEM.getDefaultState()));
        assertTrue(FarmBuilder.isCrop(Blocks.BAMBOO_SAPLING.getDefaultState()));
        assertFalse(FarmBuilder.isCrop(Blocks.DIRT.getDefaultState()));
    }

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

    @Test void berryRowsBuildTwoFenceSupportsAndPreserveBushesUnderClosedRoofs() {
        var selection=FarmConfig.Zone.of("s",new BlockPos(0,63,0),new BlockPos(3,63,8),FarmRules.Crop.BERRY);
        var berry=FarmLayout.plan(selection).zone();
        var post=new BlockPos(1,63,1);
        var bed=post.south();
        set(post,Blocks.DIRT);set(bed,Blocks.DIRT);set(bed.up(),Blocks.SWEET_BERRY_BUSH);
        java.util.function.Function<BlockPos,BlockState> state=q->blocks.getOrDefault(q,Blocks.AIR.getDefaultState());
        assertEquals(new FarmBuilder.Job(FarmBuilder.Work.FENCE,post.up()),FarmBuilder.nextFor(berry,post,state));
        set(post.up(),Blocks.BIRCH_FENCE);
        assertEquals(new FarmBuilder.Job(FarmBuilder.Work.FENCE,post.up(2)),FarmBuilder.nextFor(berry,post,state));
        set(post.up(2),Blocks.OAK_FENCE);
        assertNull(FarmBuilder.nextFor(berry,post,state));
        assertEquals(new FarmBuilder.Job(FarmBuilder.Work.ROOF,bed.up(2)),FarmBuilder.nextFor(berry,bed,state));
        set(bed.up(2),Blocks.SPRUCE_TRAPDOOR);
        assertNull(FarmBuilder.nextFor(berry,bed,state));
        blocks.put(bed.up(2),Blocks.OAK_TRAPDOOR.getDefaultState().with(TrapdoorBlock.OPEN,true));
        assertEquals(new FarmBuilder.Job(FarmBuilder.Work.CLEAR,bed.up(2)),FarmBuilder.nextFor(berry,bed,state));
    }

    @Test void rebuildKeepsStableExistingAislesAndLampPads() {
        var p=new BlockPos(-6,63,-6);
        set(p,Blocks.COBBLESTONE);
        assertEquals(new FarmBuilder.Job(FarmBuilder.Work.LIGHT,p.up()),next(p));
        set(p.up(),Blocks.TORCH);
        assertNull(next(p));
    }

    @Test void torchPadsSurviveRepeatedConstruction() {
        var p=new BlockPos(-6,63,-6);set(p,Blocks.GRASS_BLOCK);
        assertEquals(new FarmBuilder.Job(FarmBuilder.Work.LIGHT,p.up()),next(p));set(p.up(),Blocks.TORCH);
        assertNull(next(p));
    }
}
