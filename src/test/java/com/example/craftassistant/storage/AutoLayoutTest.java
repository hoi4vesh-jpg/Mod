package com.example.craftassistant.storage;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class AutoLayoutTest {
    private static final StorageRules.Category STONE=StorageRules.Category.STONE,WOOD=StorageRules.Category.WOOD;
    @Test void keepsDominantStockAndAddsNearbyOverflow(){
        var result=AutoLayout.plan(List.of(new AutoLayout.Chest("stone",0,0,0,27,Map.of(STONE,25),null,false),
            new AutoLayout.Chest("wood",10,0,0,27,Map.of(WOOD,20,STONE,7),null,false),
            new AutoLayout.Chest("near",1,0,0,27,Map.of(),null,false),
            new AutoLayout.Chest("far",20,0,0,27,Map.of(),null,false)));
        assertEquals(STONE,result.get("stone"));assertEquals(WOOD,result.get("wood"));assertEquals(STONE,result.get("near"));assertFalse(result.containsKey("far"));
    }
    @Test void weakCategoryDoesNotStealStronglyAssignedStock(){
        var chests=List.of(new AutoLayout.Chest("mixed",0,0,0,27,Map.of(STONE,20,WOOD,1),null,false),
            new AutoLayout.Chest("empty",1,0,0,27,Map.of(),null,false));
        var result=AutoLayout.plan(chests,Map.of(STONE,10,WOOD,30));
        assertEquals(WOOD,result.get("empty"));assertEquals(STONE,result.get("mixed"));
        assertEquals(Map.of(WOOD,3),AutoLayout.shortages(chests,Map.of(STONE,10,WOOD,30),result));
    }
    @Test void preservesExplicitAndNeverAssignsSources(){
        var result=AutoLayout.plan(List.of(new AutoLayout.Chest("dirty",0,0,0,27,Map.of(STONE,12),null,true),
            new AutoLayout.Chest("fixed",1,0,0,27,Map.of(),WOOD,false),
            new AutoLayout.Chest("free",2,0,0,27,Map.of(),null,false)));
        assertEquals(WOOD,result.get("fixed"));assertEquals(STONE,result.get("free"));assertFalse(result.containsKey("dirty"));
    }
}
