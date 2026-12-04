package com.example.craftassistant.storage;

import java.util.Map;
import java.util.Set;

public final class StorageRules {
    private StorageRules() {}
    public enum Category {
        PLANTS("Растения и семена"), STONE("Камень и шахтные блоки"),
        WOOD("Дерево"), SMELT("На переплавку"), METALS("Металлы"),
        REDSTONE("Редстоун"), MINERALS("Минералы"), BUILDING("Строительные"),
        MOB("Добыча с мобов"), FOOD("Еда"), OTHER("Прочее"), TOOLS("Инструменты"), WEAPONS("Оружие"), ARMOR("Броня"), PRECIOUS("Драгоценности"), ALCHEMY("Алхимия"), FISH("Рыба"), EXPLOSIVES("Порох и взрывчатка"), NETHER("Блоки Нижнего мира"), GLASS("Стекло"), FUEL("Топливо"), UTILITY("Рабочие блоки"), HARVEST("Урожай"), FERTILIZERS("Удобрения"), TROPHIES("Трофеи"), RARE("Редкие предметы"), OBSIDIAN("Обсидиан"), SERVER_NBT("Серверные предметы (NBT)");
        public final String label;
        Category(String label) { this.label=label; }
        public int color() { return switch(this) {
            case PLANTS -> 0x66CC66; case STONE -> 0xA6ADB7; case WOOD -> 0xBF8547;
            case SMELT -> 0xFF9933; case METALS -> 0xD4DBE5; case REDSTONE -> 0xFF4444;
            case MINERALS -> 0x5588DD; case BUILDING -> 0xC19B72; case MOB -> 0xC080D0;
            case FOOD -> 0xD9AA38; case OTHER -> 0xBBBBBB; case TOOLS -> 0x44C4BF;
            case WEAPONS -> 0xF07896; case ARMOR -> 0x8795F5; case PRECIOUS -> 0x20E0A0; case ALCHEMY -> 0xB279F4; case FISH -> 0x46B8DD; case EXPLOSIVES -> 0xDE593A; case NETHER -> 0xA04B55; case GLASS -> 0xA7E6E8; case FUEL -> 0x626878; case UTILITY -> 0xCFAB68; case HARVEST -> 0xE6B953; case FERTILIZERS -> 0xE4DFC6; case TROPHIES -> 0x9567B3; case RARE -> 0xEE81D2; case OBSIDIAN -> 0x51436D; case SERVER_NBT -> 0xF5A7FF; }; }
        public Category next() { return values()[(ordinal()+1)%values().length]; }
    }
    private static final Set<String> STONE=Set.of("stone","cobblestone","granite","diorite","andesite",
        "deepslate","cobbled_deepslate","tuff","calcite","dripstone_block","pointed_dripstone",
        "gravel","sand","red_sand","dirt","coarse_dirt","clay","netherrack","basalt","blackstone","obsidian",
        "crying_obsidian","end_stone","smooth_basalt","bedrock","flint");
    private static final Set<String> PLANTS=Set.of("wheat","carrot","potato","beetroot","sugar_cane","bamboo",
        "cactus","kelp","vine","lily_pad","moss_block","moss_carpet","grass","tall_grass","fern","large_fern",
        "dead_bush","nether_wart","brown_mushroom","red_mushroom","azalea","flowering_azalea","cocoa_beans",
        "sweet_berries","glow_berries","hanging_roots","crimson_roots","warped_roots","nether_sprouts",
        "chorus_flower","chorus_plant","torchflower","pitcher_plant","pitcher_pod");
    private static final Set<String> MOB=Set.of("bone","bone_meal","string","spider_eye","rotten_flesh",
        "gunpowder","slime_ball","magma_cream","ender_pearl","blaze_rod","blaze_powder","feather","leather",
        "rabbit_hide","rabbit_foot","ghast_tear","phantom_membrane","ink_sac","glow_ink_sac","prismarine_shard",
        "prismarine_crystals","shulker_shell","nautilus_shell","scute");
    private static final Map<String,String> COMPRESS=Map.ofEntries(
        Map.entry("coal","coal_block"),Map.entry("redstone","redstone_block"),Map.entry("lapis_lazuli","lapis_block"),
        Map.entry("diamond","diamond_block"),Map.entry("emerald","emerald_block"),Map.entry("iron_ingot","iron_block"),
        Map.entry("gold_ingot","gold_block"),Map.entry("copper_ingot","copper_block"),
        Map.entry("netherite_ingot","netherite_block"),Map.entry("iron_nugget","iron_ingot"),Map.entry("gold_nugget","gold_ingot"));
    public static String compressed(String id) { return compressed(id,false); }
    public static String compressed(String id,boolean tagged) { return tagged?null:COMPRESS.get(id); }
    public static Category classify(String path,boolean tagged){return tagged?Category.SERVER_NBT:classify(path);}
    public static boolean allowsReserve(Category cat){return cat!=Category.SERVER_NBT;}
    public static boolean protectHotbar(Category cat){return cat==Category.SERVER_NBT||cat==Category.TOOLS||cat==Category.WEAPONS||cat==Category.ARMOR;}
    public static Category legacy(Category cat,String id){
        return switch(cat){
            case FISH -> id.equals("pufferfish")?Category.FISH:Category.FOOD;
            case EXPLOSIVES -> id.equals("gunpowder")?Category.MOB:Category.OTHER;
            case NETHER -> STONE.contains(id)?Category.STONE:id.endsWith("_bricks")||id.endsWith("_slab")||id.endsWith("_stairs")||id.endsWith("_wall")?Category.BUILDING:Category.OTHER;
            case GLASS -> Category.BUILDING;
            case FUEL -> Category.MINERALS;
            case UTILITY -> Category.OTHER;
            default -> cat;
        };
    }
    // Explicit user categories must not be silently merged into old broad groups.
    public static boolean allowsUnstackable(Category category) {
        return category==Category.TOOLS||category==Category.WEAPONS||category==Category.ARMOR
            ||category==Category.ALCHEMY||category==Category.RARE||category==Category.TROPHIES||category==Category.SERVER_NBT;
    }
    public static Category classify(String path) {
        if(Set.of("wheat","carrot","potato","beetroot","pumpkin","melon","melon_slice").contains(path))return Category.HARVEST;
        if(Set.of("bone","bone_meal").contains(path))return Category.FERTILIZERS;
        if(Set.of("skeleton_skull","wither_skeleton_skull","zombie_head","creeper_head","dragon_head","piglin_head","player_head").contains(path))return Category.TROPHIES;
        if(Set.of("name_tag","saddle","heart_of_the_sea","echo_shard","totem_of_undying","enchanted_golden_apple").contains(path)
            ||path.endsWith("_horse_armor")||path.startsWith("music_disc_")||path.endsWith("_smithing_template"))return Category.RARE;
        if(Set.of("obsidian","crying_obsidian").contains(path))return Category.OBSIDIAN;
        if(path.equals("glowstone_dust"))return Category.MINERALS;

        if(Set.of("nether_wart","blaze_powder","blaze_rod","ghast_tear","magma_cream","glistering_melon_slice",
            "golden_carrot","spider_eye","fermented_spider_eye","rabbit_foot","phantom_membrane",
            "sugar","dragon_breath","glass_bottle","potion","splash_potion","lingering_potion","brewing_stand",
            "turtle_helmet").contains(path))return Category.ALCHEMY;
        if(Set.of("cod","salmon","tropical_fish","cooked_cod","cooked_salmon","pufferfish").contains(path))return Category.FISH;
        if(Set.of("gunpowder","tnt","firework_rocket","firework_star").contains(path))return Category.EXPLOSIVES;
        if(Set.of("netherrack","basalt","smooth_basalt","polished_basalt","blackstone","polished_blackstone","gilded_blackstone","soul_sand","soul_soil","magma_block","glowstone","nether_brick","nether_bricks","red_nether_bricks").contains(path)||path.contains("blackstone_")||path.contains("nether_brick_"))return Category.NETHER;
        if(path.equals("glass")||path.equals("glass_pane")||path.endsWith("_glass")||path.endsWith("_glass_pane"))return Category.GLASS;
        if(Set.of("coal","charcoal","coal_block").contains(path))return Category.FUEL;
        if(Set.of("chest","trapped_chest","ender_chest","barrel","furnace","blast_furnace","smoker","crafting_table","anvil","chipped_anvil","damaged_anvil","grindstone","smithing_table","stonecutter","cartography_table","loom","fletching_table","composter","hopper","dispenser","dropper","cauldron","lectern","enchanting_table").contains(path))return Category.UTILITY;
        if(Set.of("diamond","emerald","diamond_block","emerald_block","gold_block","netherite_block","lapis_block","amethyst_block").contains(path))return Category.PRECIOUS;
        if(path.endsWith("_sword")||Set.of("bow","crossbow","trident").contains(path))return Category.WEAPONS;
        if(path.endsWith("_pickaxe")||path.endsWith("_axe")||path.endsWith("_shovel")||path.endsWith("_hoe")
                ||Set.of("shears","flint_and_steel","fishing_rod","brush").contains(path))return Category.TOOLS;
        if(path.endsWith("_helmet")||path.endsWith("_chestplate")||path.endsWith("_leggings")||path.endsWith("_boots")
                ||Set.of("shield","elytra","turtle_helmet").contains(path))return Category.ARMOR;
        if (path.startsWith("raw_") && path.endsWith("_block")) return Category.METALS;
        if (path.startsWith("raw_") || path.endsWith("_ore") || path.equals("ancient_debris")) return Category.SMELT;
        if (path.equals("redstone") || path.equals("redstone_block")) return Category.REDSTONE;
        if (path.equals("coal") || path.equals("charcoal") || path.equals("coal_block")
                || path.equals("lapis_lazuli") || path.equals("lapis_block") || path.equals("diamond")
                || path.equals("diamond_block") || path.equals("emerald") || path.equals("emerald_block")
                || path.equals("quartz") || path.equals("amethyst_shard")) return Category.MINERALS;
        if (path.endsWith("_ingot") || path.endsWith("_nugget") || Set.of("iron_block","gold_block","copper_block",
                "netherite_block").contains(path)) return Category.METALS;
        if (PLANTS.contains(path) || path.endsWith("_seeds") || path.endsWith("_sapling") || path.endsWith("_leaves")
                || path.endsWith("_tulip") || path.endsWith("_fungus")) return Category.PLANTS;
        if (path.endsWith("_log") || path.endsWith("_wood") || path.endsWith("_planks") || path.endsWith("_stem")
                || path.endsWith("_hyphae") || path.equals("stick") || path.equals("bamboo_block")
                || path.equals("stripped_bamboo_block")) return Category.WOOD;
        if (STONE.contains(path)) return Category.STONE;
        if (MOB.contains(path)) return Category.MOB;
        if (path.endsWith("_stairs") || path.endsWith("_slab") || path.endsWith("_wall")
                || path.endsWith("_terracotta") || path.endsWith("_concrete") || path.endsWith("_glass")
                || path.endsWith("_glass_pane") || path.endsWith("_wool") || path.endsWith("_bricks")
                || path.equals("glass") || path.equals("bricks") || path.equals("terracotta")) return Category.BUILDING;
        return Category.OTHER;
    }
}
