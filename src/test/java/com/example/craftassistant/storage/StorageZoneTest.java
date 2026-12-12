package com.example.craftassistant.storage;

import java.util.List;
import com.google.gson.Gson;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StorageZoneTest {
    private StorageConfig.Zone zone(int x,int y,int z,int endX,int endY,int endZ) {
        return new StorageConfig.Zone("world",x,y,z,endX,endY,endZ,null,false,true);
    }
    @Test void loggedWarehousesStaySeparateAndLatestWinsTies() {
        var old=zone(2075,19,-2161,2103,25,-2129);
        var other=zone(-1883,23,1004,-1874,27,1014);
        var earlier=zone(-1945,5,-1830,-1920,7,-1810);
        var here=zone(-1947,4,-1830,-1920,7,-1810);
        var player=new BlockPos(-1919,5,-1827);
        var zones=List.of(old,other,earlier,here);
        assertEquals(here,StorageConfig.nearest(zones,player));
        assertEquals(1,here.distanceSquared(player));
        assertTrue(old.distanceSquared(player)>4096);
    }
    @Test void legacyConfigAndIrregularEditsRoundTrip() {
        var gson=new Gson();
        var legacy=gson.fromJson("{\"scope\":\"world\",\"maxX\":4,\"automatic\":true}",StorageConfig.Zone.class);
        var hole=new BlockPos(2,0,0);
        var extra=new BlockPos(4,1,1);
        var edited=legacy.withBlock(hole,false).withBlock(extra,true);
        var copy=gson.fromJson(gson.toJson(edited),StorageConfig.Zone.class);
        assertFalse(copy.contains(hole));
        assertTrue(copy.contains(extra));
        assertTrue(copy.contains(hole.east()));
        assertEquals(legacy,copy.withBlock(hole,true).withBlock(extra,false));
        assertFalse(copy.bounds(0,0,0,6,0,0).contains(hole));
    }
}
