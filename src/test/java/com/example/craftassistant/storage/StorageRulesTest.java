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
        assertEquals(StorageRules.Category.FISH,StorageRules.classify("pufferfish"));
        assertEquals(StorageRules.Category.EXPLOSIVES,StorageRules.classify("gunpowder"));
        assertEquals(StorageRules.Category.NETHER,StorageRules.classify("netherrack"));
        assertEquals(StorageRules.Category.GLASS,StorageRules.classify("glass"));
        assertEquals(StorageRules.Category.FUEL,StorageRules.classify("coal_block"));
        assertEquals(StorageRules.Category.UTILITY,StorageRules.classify("anvil"));
        assertEquals(StorageRules.Category.MOB,StorageRules.legacy(StorageRules.Category.EXPLOSIVES,"gunpowder"));
    }
    @Test void confirmedWarehousePreferences(){
        for(String id:java.util.List.of("carrot","potato","wheat","beetroot","pumpkin","melon","melon_slice"))
            assertEquals(StorageRules.Category.HARVEST,StorageRules.classify(id),id);
        for(String id:java.util.List.of("bone","bone_meal"))
            assertEquals(StorageRules.Category.FERTILIZERS,StorageRules.classify(id),id);
        for(String id:java.util.List.of("diamond","emerald","diamond_block","emerald_block"))
            assertEquals(StorageRules.Category.PRECIOUS,StorageRules.classify(id),id);
        for(String id:java.util.List.of("skeleton_skull","wither_skeleton_skull","zombie_head","creeper_head","dragon_head","piglin_head","player_head"))
            assertEquals(StorageRules.Category.TROPHIES,StorageRules.classify(id),id);
        for(String id:java.util.List.of("name_tag","saddle","iron_horse_armor","music_disc_13","netherite_upgrade_smithing_template","heart_of_the_sea","echo_shard","totem_of_undying","enchanted_golden_apple"))
            assertEquals(StorageRules.Category.RARE,StorageRules.classify(id),id);
        for(String id:java.util.List.of("obsidian","crying_obsidian"))
            assertEquals(StorageRules.Category.OBSIDIAN,StorageRules.classify(id),id);
        assertEquals(StorageRules.Category.MINERALS,StorageRules.classify("glowstone_dust"));
        assertEquals(StorageRules.Category.PLANTS,StorageRules.classify("pumpkin_seeds"));
        assertEquals(StorageRules.Category.PLANTS,StorageRules.classify("wheat_seeds"));
        assertEquals(StorageRules.Category.PLANTS,StorageRules.classify("oak_sapling"));
        assertEquals(StorageRules.Category.ALCHEMY,StorageRules.classify("golden_carrot"));
        assertEquals(StorageRules.Category.FISH,StorageRules.legacy(StorageRules.Category.FISH,"pufferfish"));
        for(var cat:java.util.List.of(StorageRules.Category.HARVEST,StorageRules.Category.FERTILIZERS,StorageRules.Category.TROPHIES,StorageRules.Category.RARE,StorageRules.Category.OBSIDIAN,StorageRules.Category.PRECIOUS))
            assertEquals(cat,StorageRules.legacy(cat,"example"));
    }
    @Test void onlyExplicitUnstackableCategoriesAllowed(){
        assertTrue(StorageRules.allowsUnstackable(StorageRules.Category.RARE));
        assertTrue(StorageRules.allowsUnstackable(StorageRules.Category.TROPHIES));
        assertFalse(StorageRules.allowsUnstackable(StorageRules.Category.OTHER));
        assertFalse(StorageRules.allowsUnstackable(StorageRules.Category.UTILITY));
    }
    @Test void taggedItemsOverrideVanillaAndNeverCompressOrUseReserve(){
        var nbt=StorageRules.Category.SERVER_NBT;
        for(String id:java.util.List.of("furnace","iron_ingot","gold_nugget","diamond_pickaxe","potion","unknown")){
            assertEquals(nbt,StorageRules.classify(id,true));
            assertNull(StorageRules.compressed(id,true));
            assertEquals(nbt,StorageRules.legacy(nbt,id));
        }
        assertEquals(StorageRules.Category.METALS,StorageRules.classify("iron_ingot",false));
        assertEquals("iron_block",StorageRules.compressed("iron_ingot",false));
        assertTrue(StorageRules.allowsUnstackable(nbt));
        assertTrue(StorageRules.protectHotbar(nbt));
        assertFalse(StorageRules.protectHotbar(StorageRules.Category.STONE));
        assertFalse(StorageRules.allowsReserve(nbt));
        assertTrue(StorageRules.allowsReserve(StorageRules.Category.STONE));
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
