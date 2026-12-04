package com.example.craftassistant.storage;

import java.util.Map;
import java.util.Set;

public final class StorageRules {
    private StorageRules() {}
    public enum Category {
        PLANTS("Растения и семена"), STONE("Камень и шахтные блоки"),
        WOOD("Дерево"), SMELT("На переплавку"), METALS("Металлы"),
        REDSTONE("Редстоун"), MINERALS("Уголь и минералы"), BUILDING("Строительные"),
        MOB("Добыча с мобов"), FOOD("Еда"), OTHER("Прочее");
        public final String label;
        Category(String label) { this.label=label; }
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
        Map.entry("netherite_ingot","netherite_block"));
    public static String compressed(String id) { return COMPRESS.get(id); }
    public static Category classify(String path) {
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
