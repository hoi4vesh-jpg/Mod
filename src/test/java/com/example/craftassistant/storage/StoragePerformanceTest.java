package com.example.craftassistant.storage;

import java.util.*;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class StoragePerformanceTest {
    @Test void scopeIndexHandles176MarksAndManualChanges(@TempDir java.nio.file.Path dir) {
        var path=dir.resolve("warehouse.json");
        var cfg=new StorageConfig(path);
        String sc="server|world";
        var points=new HashMap<BlockPos,StorageRules.Category>();
        for(int i=0;i<176;i++)points.put(new BlockPos(i,5,0),StorageRules.Category.STONE);
        cfg.applyAssignments(sc,points,Set.of(),points.keySet());
        var first=cfg.points(sc);
        assertEquals(176,first.size());
        for(var pos:points.keySet()){
            assertSame(first,cfg.points(sc));
            assertEquals(StorageRules.Category.STONE,cfg.destination(sc,pos));
            assertNull(cfg.destination("another",pos));
        }
        var p=new BlockPos(130,5,0);
        cfg.bind(sc,p,StorageRules.Category.WOOD,false);
        cfg.applyAssignments(sc,points,Set.of(),points.keySet());
        assertEquals(StorageRules.Category.WOOD,cfg.destination(sc,p));
        cfg.protect(sc,p);assertTrue(cfg.excluded(sc,p));assertNull(cfg.destination(sc,p));
        cfg.unprotect(sc,p);assertFalse(cfg.excluded(sc,p));
        cfg.bind(sc,p,null,true);assertTrue(cfg.dirty(sc,p));
        var reloaded=new StorageConfig(path);reloaded.load();
        assertTrue(reloaded.dirty(sc,p));assertNull(reloaded.destination(sc,p));
    }

    @Test void auditEvaluatesEachOf39InventoriesOnlyOnceAcrossTicks(){
        var inputs=new ArrayList<Integer>();for(int i=0;i<39;i++)inputs.add(i);
        var pass=new AuditPass<Integer>(inputs);
        int[] calls=new int[39];
        int slices=0;
        do {
            slices++;
            if(slices>39)fail("audit stopped making progress");
        }while(!pass.advance(i->{calls[i]++;return i==38?-1:i%7;},()->0L));
        assertEquals(5,slices);
        var order=pass.ordered(Set.of(),Comparator.naturalOrder());
        assertEquals(38,order.size());
        assertEquals(6,order.get(0));
        for(int count:calls)assertEquals(1,count);
    }

    @Test void permanentChestsPrecedeTemporaryAndEmptyAuditIsValid(){
        var pass=new AuditPass<Integer>(List.of(1,2,3,4));
        assertTrue(pass.ordered(Set.of(),Comparator.naturalOrder()).isEmpty());
        assertTrue(pass.advance(i->i==2?1:i,()->0));
        assertEquals(List.of(3,1,2,4),pass.ordered(Set.of(4),Comparator.naturalOrder()));
    }

    @Test void slowScoringYieldsEvenBeforeCountLimit(){
        var pass=new AuditPass<>(List.of(1,2,3));
        long[] time={0};
        assertFalse(pass.advance(i->{time[0]+=10_000_000L;return 1;},()->time[0]));
        assertEquals(1,pass.processed());
    }
}
