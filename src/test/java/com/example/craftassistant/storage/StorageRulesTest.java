package com.example.craftassistant.storage;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class StorageRulesTest {
    @Test void categoryRouting(){
        assertEquals(StorageRules.Category.PLANTS,StorageRules.classify("wheat_seeds"));
        assertEquals(StorageRules.Category.PLANTS,StorageRules.classify("oak_sapling"));
        assertEquals(StorageRules.Category.STONE,StorageRules.classify("andesite"));
        assertEquals(StorageRules.Category.WOOD,StorageRules.classify("oak_planks"));
        assertEquals(StorageRules.Category.SMELT,StorageRules.classify("raw_iron"));
        assertEquals(StorageRules.Category.SMELT,StorageRules.classify("deepslate_gold_ore"));
        assertEquals(StorageRules.Category.REDSTONE,StorageRules.classify("redstone_block"));
        assertEquals(StorageRules.Category.OTHER,StorageRules.classify("unclassified"));
        assertEquals(StorageRules.Category.TOOLS,StorageRules.classify("iron_pickaxe"));
        assertEquals(StorageRules.Category.WEAPONS,StorageRules.classify("diamond_sword"));
        assertEquals(StorageRules.Category.ARMOR,StorageRules.classify("iron_chestplate"));
        assertEquals(StorageRules.Category.PRECIOUS,StorageRules.classify("diamond_block"));
    }
    @Test void brewingIngredientsHaveDedicatedCategory(){
        assertEquals(StorageRules.Category.ALCHEMY,StorageRules.classify("nether_wart"));
        assertEquals(StorageRules.Category.ALCHEMY,StorageRules.classify("blaze_powder"));
        assertEquals(StorageRules.Category.ALCHEMY,StorageRules.classify("fermented_spider_eye"));
        assertEquals(StorageRules.Category.ALCHEMY,StorageRules.classify("glass_bottle"));
    }
    @Test void highVolumeGroupsAndLegacyFallback(){
        assertEquals(StorageRules.Category.FISH,StorageRules.classify("cod"));
        assertEquals(StorageRules.Category.ALCHEMY,StorageRules.classify("pufferfish"));
        assertEquals(StorageRules.Category.EXPLOSIVES,StorageRules.classify("gunpowder"));
        assertEquals(StorageRules.Category.NETHER,StorageRules.classify("netherrack"));
        assertEquals(StorageRules.Category.GLASS,StorageRules.classify("glass"));
        assertEquals(StorageRules.Category.FUEL,StorageRules.classify("coal_block"));
        assertEquals(StorageRules.Category.UTILITY,StorageRules.classify("anvil"));
        assertEquals(StorageRules.Category.MOB,StorageRules.legacy(StorageRules.Category.EXPLOSIVES,"gunpowder"));
    }
    @Test void onlyKnownReversibleCompression(){
        assertEquals("coal_block",StorageRules.compressed("coal"));
        assertEquals("redstone_block",StorageRules.compressed("redstone"));
        assertEquals("iron_block",StorageRules.compressed("iron_ingot"));
        assertNull(StorageRules.compressed("raw_iron"));
        assertNull(StorageRules.compressed("quartz"));
        assertEquals("iron_ingot",StorageRules.compressed("iron_nugget"));
        assertEquals("gold_ingot",StorageRules.compressed("gold_nugget"));
    }
}
