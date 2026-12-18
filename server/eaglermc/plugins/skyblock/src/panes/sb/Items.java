package panes.sb;

import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.inventory.meta.SpawnEggMeta;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static panes.sb.ItemDef.Cat;
import static panes.sb.Rarity.*;

/**
 * Every SkyBlock item. Most are generated from the tables below (resources x enchanted forms, weapon themes x
 * weapon types, armour themes x pieces, minion types x tiers, pet types x rarities, enchantments x levels,
 * potion effects x levels...), which together come to a couple of thousand unique items, each with its own
 * stats, rarity and, for gear, recipe.
 */
public final class Items {
    private Items() {}

    public static final Map<String, ItemDef> ALL = new LinkedHashMap<>();
    /** Resource base id -> {enchanted id, enchanted block id or null}. */
    public static final Map<String, String[]> RES = new LinkedHashMap<>();

    public static ItemDef get(String id) { return id == null ? null : ALL.get(id); }

    static ItemDef reg(ItemDef d) {
        if (ALL.containsKey(d.id)) throw new IllegalStateException("Duplicate item " + d.id);
        ALL.put(d.id, d);
        return d;
    }

    public static String idOf(String name) { return name.toUpperCase().replace("'", "").replaceAll("[^A-Z0-9]+", "_").replaceAll("^_|_$", ""); }

    private static final double[] TIER_MULT = {1, 1.6, 2.2, 2.8, 3.4, 4, 4.6, 5.2, 5.8, 6.4, 7};
    static double tm(int t) { return TIER_MULT[Math.max(0, Math.min(10, t - 1))]; }
    static Rarity tierRarity(int t) { return Rarity.of((t - 1) / 2); }
    static final int[] COUNT = {8, 16, 24, 32, 32, 48, 48, 64, 64, 64};
    static int count(int t) { return COUNT[Math.max(0, Math.min(9, t - 1))]; }

    // ================================================================== resources

    private static void res(String id, Material m, int d, String name, String cat, long price,
                            String eName, Material eMat, int eData, String bName, Material bMat, int bData) {
        ItemDef base = reg(new ItemDef(id, name, m, d).price(price));
        base.vanilla = id; base.collection = id;
        Colls.add(id, name, cat, price);
        String eid = idOf(eName);
        ItemDef e = reg(new ItemDef(eid, eName, eMat == null ? m : eMat, eMat == null ? d : eData).r(UNCOMMON).price(price * 160).glow());
        e.collection = id; e.collAmount = 160;
        Recipes.Recipe r = Recipes.shaped(eid, 1, "COLL:" + id + "#3", new String[]{" X ", "XXX", " X "}, 'X', id, 32);
        Colls.noteUnlock(r.unlock, eid);
        String bid = null;
        if (bName != null) {
            bid = idOf(bName);
            ItemDef b = reg(new ItemDef(bid, bName, bMat, bData).r(RARE).price(price * 25600).glow());
            b.collection = id; b.collAmount = 25600;
            Recipes.Recipe rb = Recipes.shaped(bid, 1, "COLL:" + id + "#7", new String[]{" X ", "XXX", " X "}, 'X', eid, 32);
            Colls.noteUnlock(rb.unlock, bid);
        }
        RES.put(id, new String[]{eid, bid});
    }

    private static void resources() {
        Material M = null;
        // farming
        res("WHEAT", Material.WHEAT, 0, "Wheat", "FARMING", 1, "Enchanted Wheat", M, 0, "Enchanted Hay Bale", Material.HAY_BLOCK, 0);
        res("CARROT_ITEM", Material.CARROT_ITEM, 0, "Carrot", "FARMING", 1, "Enchanted Carrot", M, 0, "Enchanted Golden Carrot", Material.GOLDEN_CARROT, 0);
        res("POTATO_ITEM", Material.POTATO_ITEM, 0, "Potato", "FARMING", 1, "Enchanted Potato", M, 0, "Enchanted Baked Potato", Material.BAKED_POTATO, 0);
        res("PUMPKIN", Material.PUMPKIN, 0, "Pumpkin", "FARMING", 3, "Enchanted Pumpkin", M, 0, "Polished Pumpkin", Material.JACK_O_LANTERN, 0);
        res("MELON", Material.MELON, 0, "Melon", "FARMING", 1, "Enchanted Melon", M, 0, "Enchanted Melon Block", Material.MELON_BLOCK, 0);
        res("SUGAR_CANE", Material.SUGAR_CANE, 0, "Sugar Cane", "FARMING", 2, "Enchanted Sugar", Material.SUGAR, 0, "Enchanted Paper", Material.PAPER, 0);
        res("CACTUS", Material.CACTUS, 0, "Cactus", "FARMING", 2, "Enchanted Cactus Green", Material.INK_SACK, 2, "Enchanted Cactus", Material.CACTUS, 0);
        res("INK_SACK:3", Material.INK_SACK, 3, "Cocoa Beans", "FARMING", 3, "Enchanted Cocoa Beans", M, 0, "Enchanted Cookie", Material.COOKIE, 0);
        res("NETHER_STALK", Material.NETHER_STALK, 0, "Nether Wart", "FARMING", 3, "Enchanted Nether Wart", M, 0, "Mutant Nether Wart", Material.NETHER_WART_BLOCK, 0);
        res("SEEDS", Material.SEEDS, 0, "Seeds", "FARMING", 1, "Enchanted Seeds", M, 0, null, null, 0);
        res("RED_MUSHROOM", Material.RED_MUSHROOM, 0, "Red Mushroom", "FARMING", 2, "Enchanted Red Mushroom", M, 0, "Enchanted Red Mushroom Block", Material.HUGE_MUSHROOM_2, 0);
        res("BROWN_MUSHROOM", Material.BROWN_MUSHROOM, 0, "Brown Mushroom", "FARMING", 2, "Enchanted Brown Mushroom", M, 0, "Enchanted Brown Mushroom Block", Material.HUGE_MUSHROOM_1, 0);
        res("RAW_CHICKEN", Material.RAW_CHICKEN, 0, "Raw Chicken", "FARMING", 4, "Enchanted Raw Chicken", M, 0, "Enchanted Cooked Chicken", Material.COOKED_CHICKEN, 0);
        res("FEATHER", Material.FEATHER, 0, "Feather", "FARMING", 3, "Enchanted Feather", M, 0, null, null, 0);
        res("PORK", Material.PORK, 0, "Raw Porkchop", "FARMING", 5, "Enchanted Pork", M, 0, "Enchanted Grilled Pork", Material.GRILLED_PORK, 0);
        res("RAW_BEEF", Material.RAW_BEEF, 0, "Raw Beef", "FARMING", 4, "Enchanted Raw Beef", M, 0, "Enchanted Steak", Material.COOKED_BEEF, 0);
        res("LEATHER", Material.LEATHER, 0, "Leather", "FARMING", 5, "Enchanted Leather", M, 0, null, null, 0);
        res("MUTTON", Material.MUTTON, 0, "Mutton", "FARMING", 5, "Enchanted Mutton", M, 0, "Enchanted Cooked Mutton", Material.COOKED_MUTTON, 0);
        res("RABBIT", Material.RABBIT, 0, "Raw Rabbit", "FARMING", 4, "Enchanted Raw Rabbit", M, 0, null, null, 0);
        res("RABBIT_FOOT", Material.RABBIT_FOOT, 0, "Rabbit's Foot", "FARMING", 5, "Enchanted Rabbit Foot", M, 0, null, null, 0);
        res("RABBIT_HIDE", Material.RABBIT_HIDE, 0, "Rabbit Hide", "FARMING", 5, "Enchanted Rabbit Hide", M, 0, null, null, 0);
        // mining
        res("COBBLESTONE", Material.COBBLESTONE, 0, "Cobblestone", "MINING", 1, "Enchanted Cobblestone", M, 0, "Compressed Cobblestone", Material.MOSSY_COBBLESTONE, 0);
        res("COAL", Material.COAL, 0, "Coal", "MINING", 2, "Enchanted Coal", M, 0, "Enchanted Block of Coal", Material.COAL_BLOCK, 0);
        res("IRON_INGOT", Material.IRON_INGOT, 0, "Iron Ingot", "MINING", 3, "Enchanted Iron", M, 0, "Enchanted Iron Block", Material.IRON_BLOCK, 0);
        res("GOLD_INGOT", Material.GOLD_INGOT, 0, "Gold Ingot", "MINING", 4, "Enchanted Gold", M, 0, "Enchanted Gold Block", Material.GOLD_BLOCK, 0);
        res("DIAMOND", Material.DIAMOND, 0, "Diamond", "MINING", 8, "Enchanted Diamond", M, 0, "Enchanted Diamond Block", Material.DIAMOND_BLOCK, 0);
        res("INK_SACK:4", Material.INK_SACK, 4, "Lapis Lazuli", "MINING", 1, "Enchanted Lapis Lazuli", M, 0, "Enchanted Lapis Block", Material.LAPIS_BLOCK, 0);
        res("REDSTONE", Material.REDSTONE, 0, "Redstone", "MINING", 1, "Enchanted Redstone", M, 0, "Enchanted Redstone Block", Material.REDSTONE_BLOCK, 0);
        res("EMERALD", Material.EMERALD, 0, "Emerald", "MINING", 6, "Enchanted Emerald", M, 0, "Enchanted Emerald Block", Material.EMERALD_BLOCK, 0);
        res("QUARTZ", Material.QUARTZ, 0, "Nether Quartz", "MINING", 4, "Enchanted Quartz", M, 0, "Enchanted Quartz Block", Material.QUARTZ_BLOCK, 0);
        res("OBSIDIAN", Material.OBSIDIAN, 0, "Obsidian", "MINING", 9, "Enchanted Obsidian", M, 0, null, null, 0);
        res("GLOWSTONE_DUST", Material.GLOWSTONE_DUST, 0, "Glowstone Dust", "MINING", 2, "Enchanted Glowstone Dust", M, 0, "Enchanted Glowstone", Material.GLOWSTONE, 0);
        res("GRAVEL", Material.GRAVEL, 0, "Gravel", "MINING", 3, "Enchanted Flint", Material.FLINT, 0, null, null, 0);
        res("SAND", Material.SAND, 0, "Sand", "MINING", 2, "Enchanted Sand", M, 0, null, null, 0);
        res("ENDER_STONE", Material.ENDER_STONE, 0, "End Stone", "MINING", 2, "Enchanted End Stone", M, 0, null, null, 0);
        res("NETHERRACK", Material.NETHERRACK, 0, "Netherrack", "MINING", 1, "Enchanted Netherrack", M, 0, null, null, 0);
        res("ICE", Material.ICE, 0, "Ice", "MINING", 1, "Enchanted Ice", M, 0, "Enchanted Packed Ice", Material.PACKED_ICE, 0);
        res("SNOW_BALL", Material.SNOW_BALL, 0, "Snowball", "MINING", 1, "Enchanted Snow Block", Material.SNOW_BLOCK, 0, null, null, 0);
        res("CLAY_BALL", Material.CLAY_BALL, 0, "Clay", "MINING", 3, "Enchanted Clay", M, 0, null, null, 0);
        res("MYCEL", Material.MYCEL, 0, "Mycelium", "MINING", 5, "Enchanted Mycelium", M, 0, null, null, 0);
        // combat
        res("ROTTEN_FLESH", Material.ROTTEN_FLESH, 0, "Rotten Flesh", "COMBAT", 2, "Enchanted Rotten Flesh", M, 0, null, null, 0);
        res("BONE", Material.BONE, 0, "Bone", "COMBAT", 2, "Enchanted Bone", M, 0, "Enchanted Bone Block", Material.BONE_BLOCK, 0);
        res("STRING", Material.STRING, 0, "String", "COMBAT", 3, "Enchanted String", M, 0, null, null, 0);
        res("SPIDER_EYE", Material.SPIDER_EYE, 0, "Spider Eye", "COMBAT", 3, "Enchanted Spider Eye", M, 0, "Enchanted Fermented Spider Eye", Material.FERMENTED_SPIDER_EYE, 0);
        res("SULPHUR", Material.SULPHUR, 0, "Gunpowder", "COMBAT", 4, "Enchanted Gunpowder", M, 0, "Enchanted Firework Rocket", Material.FIREWORK, 0);
        res("ENDER_PEARL", Material.ENDER_PEARL, 0, "Ender Pearl", "COMBAT", 7, "Enchanted Ender Pearl", M, 0, "Enchanted Eye of Ender", Material.EYE_OF_ENDER, 0);
        res("GHAST_TEAR", Material.GHAST_TEAR, 0, "Ghast Tear", "COMBAT", 16, "Enchanted Ghast Tear", M, 0, null, null, 0);
        res("SLIME_BALL", Material.SLIME_BALL, 0, "Slimeball", "COMBAT", 5, "Enchanted Slimeball", M, 0, "Enchanted Slime Block", Material.SLIME_BLOCK, 0);
        res("BLAZE_ROD", Material.BLAZE_ROD, 0, "Blaze Rod", "COMBAT", 9, "Enchanted Blaze Powder", Material.BLAZE_POWDER, 0, "Enchanted Blaze Rod", Material.BLAZE_ROD, 0);
        res("MAGMA_CREAM", Material.MAGMA_CREAM, 0, "Magma Cream", "COMBAT", 8, "Enchanted Magma Cream", M, 0, null, null, 0);
        // foraging
        res("LOG", Material.LOG, 0, "Oak Wood", "FORAGING", 2, "Enchanted Oak Wood", M, 0, null, null, 0);
        res("LOG:1", Material.LOG, 1, "Spruce Wood", "FORAGING", 2, "Enchanted Spruce Wood", M, 0, null, null, 0);
        res("LOG:2", Material.LOG, 2, "Birch Wood", "FORAGING", 2, "Enchanted Birch Wood", M, 0, null, null, 0);
        res("LOG:3", Material.LOG, 3, "Jungle Wood", "FORAGING", 2, "Enchanted Jungle Wood", M, 0, null, null, 0);
        res("LOG_2", Material.LOG_2, 0, "Acacia Wood", "FORAGING", 2, "Enchanted Acacia Wood", M, 0, null, null, 0);
        res("LOG_2:1", Material.LOG_2, 1, "Dark Oak Wood", "FORAGING", 2, "Enchanted Dark Oak Wood", M, 0, null, null, 0);
        // fishing
        res("RAW_FISH", Material.RAW_FISH, 0, "Raw Fish", "FISHING", 6, "Enchanted Raw Fish", M, 0, "Enchanted Cooked Fish", Material.COOKED_FISH, 0);
        res("RAW_FISH:1", Material.RAW_FISH, 1, "Raw Salmon", "FISHING", 10, "Enchanted Raw Salmon", M, 0, "Enchanted Cooked Salmon", Material.COOKED_FISH, 1);
        res("RAW_FISH:2", Material.RAW_FISH, 2, "Clownfish", "FISHING", 20, "Enchanted Clownfish", M, 0, null, null, 0);
        res("RAW_FISH:3", Material.RAW_FISH, 3, "Pufferfish", "FISHING", 15, "Enchanted Pufferfish", M, 0, null, null, 0);
        res("PRISMARINE_SHARD", Material.PRISMARINE_SHARD, 0, "Prismarine Shard", "FISHING", 5, "Enchanted Prismarine Shard", M, 0, null, null, 0);
        res("PRISMARINE_CRYSTALS", Material.PRISMARINE_CRYSTALS, 0, "Prismarine Crystals", "FISHING", 5, "Enchanted Prismarine Crystals", M, 0, null, null, 0);
        res("INK_SACK", Material.INK_SACK, 0, "Ink Sac", "FISHING", 2, "Enchanted Ink Sac", M, 0, null, null, 0);
        res("SPONGE", Material.SPONGE, 0, "Sponge", "FISHING", 50, "Enchanted Sponge", M, 0, "Enchanted Wet Sponge", Material.SPONGE, 1);
        res("WATER_LILY", Material.WATER_LILY, 0, "Lily Pad", "FISHING", 10, "Enchanted Lily Pad", M, 0, null, null, 0);
    }

    // ================================================================== drops & materials

    private static ItemDef mat(String name, Material m, int d, Rarity r, long price, String desc) {
        return reg(new ItemDef(idOf(name), name, m, d).r(r).price(price).desc(desc));
    }

    private static void drops() {
        mat("Revenant Flesh", Material.ROTTEN_FLESH, 0, UNCOMMON, 50, "Torn from a Revenant Horror.").glow();
        mat("Foul Flesh", Material.COAL, 1, RARE, 2000, "Smells as bad as it looks.");
        mat("Undead Catalyst", Material.FERMENTED_SPIDER_EYE, 0, EPIC, 25000, "Pulses with a cold, dead light.").glow();
        mat("Grave Dust", Material.SUGAR, 0, UNCOMMON, 30, "Swept off the graves of the Graveyard.");
        mat("Tarantula Web", Material.WEB, 0, UNCOMMON, 60, "Dropped by Tarantula Broodfathers.");
        mat("Toxic Venom", Material.INK_SACK, 10, RARE, 3000, "Do not drink.").glow();
        mat("Spider Silk", Material.STRING, 0, RARE, 800, "Spun by the Brood Queen.").glow();
        mat("Wolf Tooth", Material.GHAST_TEAR, 0, UNCOMMON, 60, "Pulled from a Sven Packmaster.");
        mat("Golden Fang", Material.GOLD_NUGGET, 0, RARE, 2500, "Gleams in the moonlight.").glow();
        mat("Feral Pelt", Material.LEATHER, 0, EPIC, 20000, "Still warm.").glow();
        mat("Null Sphere", Material.FIREWORK_CHARGE, 0, UNCOMMON, 80, "Dropped by Voidgloom Seraphs.");
        mat("Null Ovoid", Material.EGG, 0, RARE, 4000, "Hums with nothing at all.").glow();
        mat("Void Crystal", Material.NETHER_STAR, 0, EPIC, 40000, "A crystal of pure emptiness.");
        mat("Ember Core", Material.FIREBALL, 0, RARE, 1500, "The burning heart of a Blazing Fortress blaze.");
        mat("Magma Heart", Material.MAGMA_CREAM, 0, EPIC, 30000, "Dropped by the Magma Warden.").glow();
        mat("Blighted Bone", Material.BONE, 0, RARE, 1200, "Blackened by wither.").glow();
        mat("Void Shard", Material.PRISMARINE_SHARD, 0, UNCOMMON, 100, "A sliver of The End.").glow();
        mat("Summoning Eye", Material.EYE_OF_ENDER, 0, EPIC, 10000, "Place on the altar in The End. Eight of them summon the Void Dragon.").glow();
        mat("Dragon Scale", Material.PRISMARINE_CRYSTALS, 0, EPIC, 50000, "Shed by the Void Dragon.").glow();
        mat("Dragon Claw", Material.FLINT, 0, LEGENDARY, 150000, "Sharper than any blade.").glow();
        mat("Dragon Horn", Material.END_CRYSTAL, 0, LEGENDARY, 200000, "Only the top fighters of a dragon fight find one.");
        mat("Draconic Essence", Material.DRAGONS_BREATH, 0, LEGENDARY, 100000, "Distilled from dragon's breath.");
        mat("Shark Fin", Material.PRISMARINE_SHARD, 0, RARE, 1000, "Caught from a Great White Shark.");
        mat("Tidal Pearl", Material.ENDER_PEARL, 0, EPIC, 15000, "The sea gives it up rarely.").glow();
        mat("Serpent Scale", Material.PRISMARINE_CRYSTALS, 0, RARE, 2500, "From the Sea Serpent.");
        mat("Abyssal Ink", Material.INK_SACK, 0, EPIC, 12000, "Darker than any squid's.").glow();
        mat("Starfall", Material.NETHER_STAR, 0, UNCOMMON, 400, "Found deep in the Deep Caverns.");
        mat("Titanium Shard", Material.QUARTZ, 0, RARE, 3000, "Rare ore from the bottom of the Deep Caverns.").glow();
        mat("Rough Gemstone", Material.INK_SACK, 1, RARE, 2000, "Glitters in the dark.").glow();
        mat("Undead Essence", Material.SKULL_ITEM, 1, RARE, 100, "Used to star dungeon items.");
        mat("Wither Essence", Material.SKULL_ITEM, 1, EPIC, 500, "Used to star the strongest dungeon items.").glow();
        mat("Ancient Rose", Material.RED_ROSE, 0, RARE, 2000, "Grown in the Thornwarden's garden.");
        mat("Clockwork Gear", Material.WATCH, 0, RARE, 3000, "Ticks even when stopped.");
        mat("Hollow Shard", Material.QUARTZ, 0, EPIC, 8000, "Cold to the touch.");
        mat("Giant Fragment", Material.CLAY_BALL, 0, EPIC, 15000, "A piece of the Colossus.").glow();
        mat("Withered Heart", Material.NETHER_STAR, 0, LEGENDARY, 200000, "Taken from the Withered King.").glow();
        mat("Ancient Coin", Material.GOLD_NUGGET, 0, UNCOMMON, 500, "Old money from a dungeon chest.");
    }

    // ================================================================== weapons

    /** name, tier, element, main ingredient, second ingredient (or null), requirement (or null). */
    private static final Object[][] THEMES = {
            {"Rotting", 1, Ability.Element.VENOM, "ROTTEN_FLESH", null, null},
            {"Bonecarved", 1, Ability.Element.EARTH, "BONE", null, null},
            {"Oakheart", 1, Ability.Element.NATURE, "LOG", null, null},
            {"Thornwood", 2, Ability.Element.NATURE, "CACTUS", null, null},
            {"Silkweave", 2, Ability.Element.VENOM, "STRING", null, null},
            {"Quarry", 2, Ability.Element.EARTH, "COBBLESTONE", null, null},
            {"Tidecaller", 3, Ability.Element.WATER, "RAW_FISH", "INK_SACK", null},
            {"Gilded", 3, Ability.Element.HOLY, "GOLD_INGOT", null, null},
            {"Ironclad", 3, Ability.Element.EARTH, "IRON_INGOT", null, null},
            {"Frostbite", 4, Ability.Element.FROST, "ICE", "SNOW_BALL", null},
            {"Venomfang", 4, Ability.Element.VENOM, "SPIDER_EYE", "STRING", null},
            {"Stormcaller", 4, Ability.Element.STORM, "FEATHER", "REDSTONE", null},
            {"Ember", 5, Ability.Element.FIRE, "BLAZE_ROD", "COAL", null},
            {"Azure", 5, Ability.Element.ARCANE, "INK_SACK:4", "GLOWSTONE_DUST", null},
            {"Gravewalker", 5, Ability.Element.SHADOW, "GRAVE_DUST", "BONE", null},
            {"Shadowstep", 6, Ability.Element.SHADOW, "ENDER_PEARL", "OBSIDIAN", null},
            {"Crystalline", 6, Ability.Element.ARCANE, "QUARTZ", "DIAMOND", null},
            {"Feral", 6, Ability.Element.BLOOD, "WOLF_TOOTH", "LEATHER", null},
            {"Magmaforged", 7, Ability.Element.FIRE, "MAGMA_CREAM", "EMBER_CORE", null},
            {"Abyssal", 7, Ability.Element.WATER, "PRISMARINE_SHARD", "SHARK_FIN", null},
            {"Radiant", 7, Ability.Element.HOLY, "GLOWSTONE_DUST", "GOLD_INGOT", null},
            {"Voidborn", 8, Ability.Element.VOID, "OBSIDIAN", "VOID_SHARD", null},
            {"Celestial", 8, Ability.Element.STORM, "DIAMOND", "STARFALL", null},
            {"Blighted", 8, Ability.Element.VENOM, "UNDEAD_CATALYST", "BLIGHTED_BONE", null},
            {"Draconic", 9, Ability.Element.FIRE, "DRAGON_SCALE", "ENDER_PEARL", null},
            {"Verdant Crown", 9, Ability.Element.NATURE, "EMERALD", "TITANIUM_SHARD", null},
            {"Astral", 10, Ability.Element.ARCANE, "VOID_CRYSTAL", "DRAGON_SCALE", null},
            {"Eternal", 10, Ability.Element.HOLY, "DRAGON_HORN", "DRAGON_CLAW", null},
            // slayer themes (fewer weapon types, gated by slayer level)
            {"Revenant", 6, Ability.Element.SHADOW, "REVENANT_FLESH", "ROTTEN_FLESH", "SLAYER_ZOMBIE:3"},
            {"Reaper", 9, Ability.Element.BLOOD, "FOUL_FLESH", "UNDEAD_CATALYST", "SLAYER_ZOMBIE:7"},
            {"Tarantula", 6, Ability.Element.VENOM, "TARANTULA_WEB", "SPIDER_EYE", "SLAYER_SPIDER:3"},
            {"Recluse", 8, Ability.Element.VENOM, "TOXIC_VENOM", "SPIDER_SILK", "SLAYER_SPIDER:6"},
            {"Packmaster", 7, Ability.Element.BLOOD, "GOLDEN_FANG", "WOLF_TOOTH", "SLAYER_WOLF:4"},
            {"Voidgloom", 9, Ability.Element.VOID, "NULL_OVOID", "NULL_SPHERE", "SLAYER_ENDER:5"},
            // dungeon themes (found in dungeon chests only)
            {"Cryptkeeper", 3, Ability.Element.SHADOW, null, null, "CATACOMBS:1"},
            {"Scarlet", 4, Ability.Element.BLOOD, null, null, "CATACOMBS:4"},
            {"Clockwork", 5, Ability.Element.STORM, null, null, "CATACOMBS:8"},
            {"Thornwarden", 6, Ability.Element.NATURE, null, null, "CATACOMBS:12"},
            {"Hollow", 7, Ability.Element.VOID, null, null, "CATACOMBS:16"},
            {"Colossus", 8, Ability.Element.EARTH, null, null, "CATACOMBS:20"},
            {"Withered", 10, Ability.Element.SHADOW, null, null, "CATACOMBS:26"},
    };

    /** name, category, shape, damage, strength, crit chance, crit damage, intelligence, speed, ferocity, ability kind, ability from tier. */
    private static final Object[][] TYPES = {
            {"Sword", Cat.SWORD, new String[]{" M ", " M ", " S "}, 20, 10, 0, 0, 0, 0, 0, Ability.Kind.DASH, 4},
            {"Saber", Cat.SWORD, new String[]{"  M", " M ", "S  "}, 18, 8, 5, 0, 0, 5, 0, null, 0},
            {"Katana", Cat.SWORD, new String[]{" M ", " M ", "SX "}, 22, 0, 4, 15, 0, 0, 0, Ability.Kind.SURGE, 4},
            {"Cleaver", Cat.SWORD, new String[]{"MM ", "MM ", " S "}, 26, 18, 0, 0, 0, -5, 0, null, 0},
            {"Rapier", Cat.SWORD, new String[]{"  M", " M ", "X  "}, 16, 0, 10, 10, 0, 8, 0, null, 0},
            {"Dagger", Cat.SWORD, new String[]{" M ", " S "}, 14, 0, 6, 0, 0, 10, 8, Ability.Kind.WARP, 3},
            {"Scythe", Cat.SWORD, new String[]{"MMM", "  S", "  S"}, 24, 15, 0, 20, 0, 0, 0, Ability.Kind.DRAIN, 3},
            {"Greatsword", Cat.SWORD, new String[]{" M ", "MMM", " S "}, 30, 22, 0, 0, 0, -8, 0, Ability.Kind.SLAM, 5},
            {"Battleaxe", Cat.SWORD, new String[]{"MM ", "MS ", " S "}, 28, 12, 0, 12, 0, 0, 0, null, 0},
            {"Warhammer", Cat.SWORD, new String[]{"MMM", "MSM", " S "}, 32, 25, 0, 0, 0, -10, 0, Ability.Kind.SLAM, 6},
            {"Shortbow", Cat.BOW, new String[]{" MW", "M W", " MW"}, 18, 0, 0, 10, 0, 0, 0, null, 0},
            {"Longbow", Cat.BOW, new String[]{"MMW", "M W", "MMW"}, 26, 10, 0, 0, 0, 0, 0, Ability.Kind.VOLLEY, 5},
            {"Recurve", Cat.BOW, new String[]{" MW", "X W", " MW"}, 22, 0, 8, 0, 0, 0, 0, Ability.Kind.VOLLEY, 7},
            {"Wand", Cat.WAND, new String[]{"  M", " S ", "S  "}, 10, 0, 0, 0, 60, 0, 0, Ability.Kind.BOLT, 1},
            {"Staff", Cat.WAND, new String[]{" MX", " SM", "S  "}, 14, 0, 0, 0, 90, 0, 0, Ability.Kind.NOVA, 1},
            {"Scepter", Cat.WAND, new String[]{" XM", " SX", "S  "}, 16, 0, 0, 0, 50, 0, 0, Ability.Kind.BEAM, 1},
    };

    static Material swordMat(int t) { return t <= 1 ? Material.WOOD_SWORD : t == 2 ? Material.STONE_SWORD : t <= 4 ? Material.IRON_SWORD : t == 5 ? Material.GOLD_SWORD : Material.DIAMOND_SWORD; }
    static Material axeMat(int t) { return t <= 1 ? Material.WOOD_AXE : t == 2 ? Material.STONE_AXE : t <= 4 ? Material.IRON_AXE : t == 5 ? Material.GOLD_AXE : Material.DIAMOND_AXE; }
    static Material hoeMat(int t) { return t <= 1 ? Material.WOOD_HOE : t == 2 ? Material.STONE_HOE : t <= 4 ? Material.IRON_HOE : t == 5 ? Material.GOLD_HOE : Material.DIAMOND_HOE; }
    static Material pickMat(int t) { return t <= 1 ? Material.WOOD_PICKAXE : t == 2 ? Material.STONE_PICKAXE : t <= 4 ? Material.IRON_PICKAXE : t == 5 ? Material.GOLD_PICKAXE : Material.DIAMOND_PICKAXE; }

    static Stat bias(Ability.Element el) {
        switch (el) {
            case FIRE: return Stat.STRENGTH; case FROST: return Stat.INTELLIGENCE; case STORM: return Stat.CRIT_DAMAGE;
            case VOID: return Stat.FEROCITY; case VENOM: return Stat.CRIT_CHANCE; case HOLY: return Stat.HEALTH;
            case SHADOW: return Stat.SPEED; case NATURE: return Stat.DEFENSE; case EARTH: return Stat.DEFENSE;
            case ARCANE: return Stat.ABILITY_DAMAGE; case WATER: return Stat.MAGIC_FIND; default: return Stat.STRENGTH;
        }
    }
    static double biasAmount(Stat s, int t) {
        switch (s) {
            case STRENGTH: return 3 * t; case INTELLIGENCE: return 6 * t; case CRIT_DAMAGE: return 3 * t; case FEROCITY: return t;
            case CRIT_CHANCE: return t; case HEALTH: return 8 * t; case SPEED: return 2 * t; case DEFENSE: return 4 * t;
            case ABILITY_DAMAGE: return 2 * t; case MAGIC_FIND: return 0.5 * t; default: return t;
        }
    }

    /** The ingredient a theme uses at its tier: base resource, enchanted form, or enchanted block. */
    static String ingredient(String base, int t) {
        String[] e = RES.get(base);
        if (e == null) return base;
        if (t <= 2) return base;
        if (t <= 6 || e[1] == null) return e[0];
        return e[1];
    }
    static int ingredientCount(String id, int t) {
        ItemDef d = RES.containsKey(id) ? null : get(id);
        if (d != null && d.vanilla == null && d.collection == null) {
            // mob and boss drops: the rarer the drop, the fewer per slot (a tier 10 set of Dragon Claws is 24, not 480)
            switch (d.rarity) {
                case COMMON: return Math.max(1, Math.min(32, t * 2));
                case UNCOMMON: return Math.max(1, Math.min(12, t + 2));
                case RARE: return Math.max(1, t / 2);
                case EPIC: return Math.max(1, t / 3);
                default: return 1;
            }
        }
        return count(t);
    }

    private static void weapons() {
        for (Object[] th : THEMES) {
            String tn = (String) th[0]; int t = (Integer) th[1]; Ability.Element el = (Ability.Element) th[2];
            String main = (String) th[3], second = (String) th[4], req = (String) th[5];
            boolean dungeon = req != null && req.startsWith("CATACOMBS"), slayer = req != null && req.startsWith("SLAYER");
            for (Object[] ty : TYPES) {
                String type = (String) ty[0];
                if (slayer && !(type.equals("Sword") || type.equals("Katana") || type.equals("Cleaver") || type.equals("Scythe"))) continue;
                if (dungeon && !(type.equals("Sword") || type.equals("Katana") || type.equals("Shortbow") || type.equals("Staff") || type.equals("Scythe") || type.equals("Dagger"))) continue;
                Cat cat = (Cat) ty[1];
                Material icon;
                switch (type) {
                    case "Cleaver": case "Battleaxe": case "Warhammer": icon = axeMat(t); break;
                    case "Scythe": icon = hoeMat(t); break;
                    case "Shortbow": case "Longbow": case "Recurve": icon = Material.BOW; break;
                    case "Wand": icon = t < 5 ? Material.STICK : Material.BLAZE_ROD; break;
                    case "Staff": icon = t < 5 ? Material.BONE : Material.END_ROD; break;
                    case "Scepter": icon = t < 5 ? Material.GOLD_SPADE : Material.DIAMOND_SPADE; break;
                    default: icon = swordMat(t);
                }
                double m = tm(t) * (dungeon ? 1.1 : slayer ? 1.15 : 1);
                ItemDef d = reg(new ItemDef(idOf(tn + " " + type), tn + " " + type, icon, 0).cat(cat).r(tierRarity(t)));
                d.stat(Stat.DAMAGE, Math.round((Integer) ty[3] * m)).stat(Stat.STRENGTH, Math.round((Integer) ty[4] * m))
                        .stat(Stat.CRIT_CHANCE, (Integer) ty[5] == 0 ? 0 : (Integer) ty[5] + t).stat(Stat.CRIT_DAMAGE, Math.round((Integer) ty[6] * m))
                        .stat(Stat.INTELLIGENCE, Math.round((Integer) ty[7] * m)).stat(Stat.SPEED, (Integer) ty[8])
                        .stat(Stat.FEROCITY, (Integer) ty[9] == 0 ? 0 : (Integer) ty[9] + t);
                Stat b = bias(el);
                d.stat(b, d.stat(b) + biasAmount(b, t));
                d.dungeon = dungeon;
                d.req = req != null ? req : t >= 7 ? "COMBAT:" + (t * 3) : null;
                d.price = (long) (Math.pow(t, 3) * 40);
                Ability.Kind k = (Ability.Kind) ty[10];
                if (k != null && t >= (Integer) ty[11]) {
                    double pw = k == Ability.Kind.SURGE ? 10 + 6 * t : k == Ability.Kind.MEND ? 30 * tm(t) : (Integer) ty[3] * m * 3;
                    int mana = k == Ability.Kind.VOLLEY ? 0 : 20 + 8 * t, cd = k == Ability.Kind.SURGE || k == Ability.Kind.MEND ? 400 : k == Ability.Kind.VOLLEY ? 60 : k == Ability.Kind.WARP || k == Ability.Kind.DASH ? 10 : 20;
                    if (type.equals("Scepter") && (el == Ability.Element.HOLY || el == Ability.Element.NATURE)) k = Ability.Kind.MEND;
                    if (type.equals("Staff") && el == Ability.Element.STORM) k = Ability.Kind.STORM;
                    if (type.equals("Wand") && (el == Ability.Element.SHADOW || el == Ability.Element.VOID)) k = Ability.Kind.WARP;
                    d.ability = new Ability(el.word + " " + k.word, k, el, Math.round(pw), mana, cd);
                }
                if (main != null) {
                    String mi = ingredient(main, t), si = second == null ? mi : ingredient(second, t);
                    if (si.equals(mi)) switch (type) { case "Katana": si = "FLINT"; break; case "Rapier": si = "FEATHER"; break; case "Recurve": si = "STICK"; break; case "Staff": si = "GLOWSTONE_DUST"; break; case "Scepter": si = "REDSTONE"; break; default: break; }
                    String unlock = req != null ? req : RES.containsKey(main) ? "COLL:" + main + "#" + Math.max(1, Math.min(11, t)) : null;
                    Recipes.Recipe r = Recipes.shaped(d.id, 1, unlock, (String[]) ty[2], 'M', mi, ingredientCount(mi, t), 'S', "STICK", 1, 'W', "STRING", 4, 'X', si, Math.max(1, ingredientCount(si, t) / 2));
                    Colls.noteUnlock(r.unlock, d.id);
                }
            }
        }
        // the basic vanilla weapons count as SkyBlock items too
        Object[][] basic = {{"WOOD_SWORD", "Wooden Sword", 20}, {"STONE_SWORD", "Stone Sword", 25}, {"IRON_SWORD", "Iron Sword", 30}, {"GOLD_SWORD", "Golden Sword", 20}, {"DIAMOND_SWORD", "Diamond Sword", 35}, {"BOW", "Bow", 30}};
        for (Object[] b : basic) {
            ItemDef d = reg(new ItemDef((String) b[0], (String) b[1], Material.valueOf((String) b[0]), 0).cat(b[0].equals("BOW") ? Cat.BOW : Cat.SWORD).stat(Stat.DAMAGE, (Integer) b[2]));
            d.vanilla = (String) b[0];
            d.rarity = b[0].equals("DIAMOND_SWORD") ? UNCOMMON : COMMON;
        }
    }

    // ================================================================== armour

    public static final class SetB {
        public final String name, text, special; public final Map<Stat, Double> stats = new EnumMap<>(Stat.class);
        SetB(String name, String text, String special) { this.name = name; this.text = text; this.special = special; }
    }
    public static final Map<String, SetB> SETS = new LinkedHashMap<>();

    /** name, tier, armour kind ("LEATHER:rrggbb", "CHAINMAIL", "IRON", "GOLD", "DIAMOND"), ingredient, profile, special, requirement. */
    private static final Object[][] ARMOR = {
            {"Farmhand", 1, "LEATHER:E8C35A", "WHEAT", "FARM", null, null},
            {"Harvester", 3, "LEATHER:D4A017", "WHEAT", "FARM", null, null},
            {"Gourdkeeper", 4, "LEATHER:E07B00", "PUMPKIN", "FARM", null, null},
            {"Cane Cutter", 5, "LEATHER:8ED16E", "SUGAR_CANE", "FARM", null, null},
            {"Cultivator", 7, "LEATHER:4FA34A", "MELON", "FARM", null, null},
            {"Prospector", 1, "CHAINMAIL", "COBBLESTONE", "MINE", null, null},
            {"Coalminer", 2, "LEATHER:333333", "COAL", "MINE", null, null},
            {"Ironvein", 3, "IRON", "IRON_INGOT", "MINE", null, null},
            {"Goldrush", 4, "GOLD", "GOLD_INGOT", "MINE", null, null},
            {"Lapis Delver", 5, "LEATHER:2E4BBF", "INK_SACK:4", "MINE", null, null},
            {"Redstone Engineer", 6, "LEATHER:B02E26", "REDSTONE", "MINE", null, null},
            {"Gemcutter", 7, "DIAMOND", "EMERALD", "MINE", null, null},
            {"Deepcore", 8, "DIAMOND", "DIAMOND", "MINE", null, null},
            {"Woodsman", 1, "LEATHER:7A5230", "LOG", "FORAGE", null, null},
            {"Sprucewarden", 3, "LEATHER:3F2A14", "LOG:1", "FORAGE", null, null},
            {"Birchrunner", 4, "LEATHER:D8D3B0", "LOG:2", "SPEED", null, null},
            {"Junglestrider", 5, "LEATHER:5B8731", "LOG:3", "FORAGE", null, null},
            {"Canopy Lord", 7, "LEATHER:2F4F1F", "LOG_2:1", "FORAGE", null, null},
            {"Angler", 1, "LEATHER:3A86FF", "RAW_FISH", "FISH", null, null},
            {"Saltwater", 3, "LEATHER:2EC4B6", "RAW_FISH:1", "FISH", null, null},
            {"Reefdiver", 5, "LEATHER:FF9F1C", "RAW_FISH:2", "FISH", null, null},
            {"Leviathan", 8, "LEATHER:1B4965", "SERPENT_SCALE", "FISH", null, null},
            {"Rugged Leather", 1, "LEATHER:8B5A2B", "LEATHER", "BALANCED", null, null},
            {"Knight's", 2, "IRON", "IRON_INGOT", "BALANCED", null, null},
            {"Zombie Knight", 2, "CHAINMAIL", "ROTTEN_FLESH", "TANK", null, null},
            {"Bonewarden", 2, "LEATHER:EDEDED", "BONE", "DPS", null, null},
            {"Spiderweaver", 3, "LEATHER:1A1A1A", "STRING", "SPEED", null, null},
            {"Blastproof", 3, "LEATHER:4CAF50", "SULPHUR", "TANK", null, null},
            {"Slimecoat", 4, "LEATHER:7CFC00", "SLIME_BALL", "TANK", null, null},
            {"Frostguard", 4, "LEATHER:A0E7FF", "ICE", "TANK", "FROST", null},
            {"Emberplate", 5, "LEATHER:FF5722", "BLAZE_ROD", "DPS", "BURN", null},
            {"Ender Shroud", 6, "LEATHER:2D0A4E", "ENDER_PEARL", "MAGE", null, null},
            {"Magmaguard", 6, "LEATHER:B7410E", "MAGMA_CREAM", "TANK", "BURN", null},
            {"Ghastweave", 6, "LEATHER:F5F5F5", "GHAST_TEAR", "MAGE", null, null},
            {"Crystal Sentinel", 7, "DIAMOND", "QUARTZ", "TANK", "THORNS", null},
            {"Prismatic", 7, "LEATHER:45B8AC", "PRISMARINE_SHARD", "MAGE", null, null},
            {"Obsidian Bulwark", 8, "LEATHER:14101C", "OBSIDIAN", "TANK", "THORNS", null},
            {"Starlit", 8, "LEATHER:FFD700", "GLOWSTONE_DUST", "MAGE", null, null},
            {"Void Stalker", 9, "LEATHER:120024", "NULL_OVOID", "DPS", "LIFESTEAL", "SLAYER_ENDER:4"},
            {"Dragonscale", 9, "LEATHER:7B1FA2", "DRAGON_SCALE", "BALANCED", null, null},
            {"Dragon Wrath", 10, "LEATHER:C62828", "DRAGON_CLAW", "DPS", "BURN", null},
            {"Dragon Ward", 10, "LEATHER:0D47A1", "DRAGON_HORN", "TANK", "THORNS", null},
            {"Dragon Sage", 10, "LEATHER:6A1B9A", "DRACONIC_ESSENCE", "MAGE", null, null},
            {"Revenant", 5, "LEATHER:2E7D32", "REVENANT_FLESH", "TANK", "REGEN", "SLAYER_ZOMBIE:2"},
            {"Reaper", 8, "LEATHER:B71C1C", "UNDEAD_CATALYST", "DPS", "LIFESTEAL", "SLAYER_ZOMBIE:6"},
            {"Tarantula", 5, "LEATHER:000000", "TARANTULA_WEB", "DPS", null, "SLAYER_SPIDER:2"},
            {"Broodmother", 7, "LEATHER:4A148C", "TOXIC_VENOM", "SPEED", null, "SLAYER_SPIDER:5"},
            {"Packleader", 6, "LEATHER:9E9E9E", "WOLF_TOOTH", "DPS", "LIFESTEAL", "SLAYER_WOLF:3"},
            {"Voidgloom", 8, "LEATHER:311B92", "NULL_SPHERE", "MAGE", null, "SLAYER_ENDER:3"},
            {"Cryptkeeper", 3, "LEATHER:5D4037", null, "TANK", null, "CATACOMBS:1"},
            {"Scarlet", 4, "LEATHER:D50000", null, "DPS", "LIFESTEAL", "CATACOMBS:4"},
            {"Clockwork", 5, "LEATHER:B8860B", null, "SPEED", null, "CATACOMBS:8"},
            {"Thornwarden", 6, "LEATHER:33691E", null, "TANK", "THORNS", "CATACOMBS:12"},
            {"Hollow", 7, "LEATHER:263238", null, "MAGE", null, "CATACOMBS:16"},
            {"Colossus", 8, "LEATHER:795548", null, "TANK", "REGEN", "CATACOMBS:20"},
            {"Withered", 10, "LEATHER:212121", null, "DPS", "LIFESTEAL", "CATACOMBS:26"},
    };

    private static void armor() {
        String[] piece = {"Helmet", "Chestplate", "Leggings", "Boots"};
        Cat[] cats = {Cat.HELMET, Cat.CHESTPLATE, Cat.LEGGINGS, Cat.BOOTS};
        double[] split = {0.2, 0.35, 0.3, 0.15};
        String[][] shapes = {{"MMM", "M M"}, {"M M", "MMM", "MMM"}, {"MMM", "M M", "M M"}, {"M M", "M M"}};
        for (Object[] a : ARMOR) {
            String tn = (String) a[0]; int t = (Integer) a[1]; String kind = (String) a[2], main = (String) a[3], prof = (String) a[4], special = (String) a[5], req = (String) a[6];
            boolean dungeon = req != null && req.startsWith("CATACOMBS");
            double m = tm(t);
            double hp = 40 * m, def = 30 * m;
            Map<Stat, Double> extra = new EnumMap<>(Stat.class);
            SetB sb;
            switch (prof) {
                case "TANK": hp *= 1.6; def *= 1.8; sb = new SetB("Bulwark", "+" + (10 * t) + " Defense while wearing the full set.", special); sb.stats.put(Stat.DEFENSE, 10.0 * t); break;
                case "DPS": hp *= 0.7; def *= 0.6; extra.put(Stat.STRENGTH, 15 * m); extra.put(Stat.CRIT_DAMAGE, 20 * m); sb = new SetB("Bloodlust", "+" + (5 * t) + " Strength while wearing the full set.", special); sb.stats.put(Stat.STRENGTH, 5.0 * t); break;
                case "MAGE": hp *= 0.8; def *= 0.5; extra.put(Stat.INTELLIGENCE, 80 * m); sb = new SetB("Arcane Flow", "+" + (25 * t) + " Intelligence and +" + (2 * t) + "% Ability Damage.", special); sb.stats.put(Stat.INTELLIGENCE, 25.0 * t); sb.stats.put(Stat.ABILITY_DAMAGE, 2.0 * t); break;
                case "SPEED": hp *= 0.7; def *= 0.6; extra.put(Stat.SPEED, 10.0 * t); sb = new SetB("Swiftness", "+" + (3 * t) + " Speed while wearing the full set.", special); sb.stats.put(Stat.SPEED, 3.0 * t); break;
                case "FARM": hp *= 0.6; def *= 0.5; extra.put(Stat.FARMING_FORTUNE, 25.0 * t); sb = new SetB("Harvest Bounty", "+" + (10 * t) + " Farming Fortune.", special); sb.stats.put(Stat.FARMING_FORTUNE, 10.0 * t); break;
                case "MINE": hp *= 0.6; def *= 0.8; extra.put(Stat.MINING_FORTUNE, 25.0 * t); extra.put(Stat.MINING_SPEED, 30.0 * t); sb = new SetB("Deep Pockets", "+" + (20 * t) + " Mining Speed.", special); sb.stats.put(Stat.MINING_SPEED, 20.0 * t); break;
                case "FORAGE": hp *= 0.6; def *= 0.5; extra.put(Stat.FORAGING_FORTUNE, 25.0 * t); extra.put(Stat.STRENGTH, 3.0 * t); sb = new SetB("Timberwolf", "+" + (10 * t) + " Foraging Fortune.", special); sb.stats.put(Stat.FORAGING_FORTUNE, 10.0 * t); break;
                case "FISH": hp *= 0.8; def *= 0.5; extra.put(Stat.SEA_CREATURE_CHANCE, 1.5 * t); sb = new SetB("Tidecaller", "+" + U.n(0.5 * t) + "% Sea Creature Chance.", special); sb.stats.put(Stat.SEA_CREATURE_CHANCE, 0.5 * t); break;
                default: sb = new SetB("Harmony", "+" + (15 * t) + " Health while wearing the full set.", special); sb.stats.put(Stat.HEALTH, 15.0 * t);
            }
            if (special != null) {
                String txt;
                switch (special) {
                    case "BURN": txt = " Your hits set enemies on fire."; break;
                    case "FROST": txt = " Enemies that hit you are slowed."; break;
                    case "THORNS": txt = " Reflect 15% of damage taken."; break;
                    case "LIFESTEAL": txt = " Heal 3% of the damage you deal."; break;
                    default: txt = " Health regeneration is 50% faster.";
                }
                SetB nb = new SetB(sb.name, sb.text + txt, special);
                nb.stats.putAll(sb.stats);
                sb = nb;
            }
            String setId = idOf(tn);
            SETS.put(setId, sb);
            for (int i = 0; i < 4; i++) {
                Material mat;
                if (kind.startsWith("LEATHER")) mat = Material.valueOf("LEATHER_" + piece[i].toUpperCase());
                else mat = Material.valueOf(kind + "_" + piece[i].toUpperCase());
                ItemDef d = reg(new ItemDef(idOf(tn + " " + piece[i]), tn + " " + piece[i], mat, 0).cat(cats[i]).r(tierRarity(t)));
                d.stat(Stat.HEALTH, Math.round(hp * split[i])).stat(Stat.DEFENSE, Math.round(def * split[i]));
                for (Map.Entry<Stat, Double> e : extra.entrySet()) d.stat(e.getKey(), Math.round(e.getValue() * split[i] * 10) / 10.0);
                if (kind.startsWith("LEATHER:")) d.color = Integer.parseInt(kind.substring(8), 16);
                d.set = setId; d.dungeon = dungeon;
                d.req = req != null ? req : t >= 7 ? "COMBAT:" + (t * 3) : null;
                d.price = (long) (Math.pow(t, 3) * 30);
                if (main != null) {
                    String mi = ingredient(main, t);
                    String unlock = req != null ? req : RES.containsKey(main) ? "COLL:" + main + "#" + Math.max(1, Math.min(11, t)) : null;
                    Recipes.Recipe r = Recipes.shaped(d.id, 1, unlock, shapes[i], 'M', mi, ingredientCount(mi, t));
                    Colls.noteUnlock(r.unlock, d.id);
                }
            }
        }
    }

    private static Map<Stat, Double> statsOfProfile(String prof, int t) {
        Map<Stat, Double> m = new EnumMap<>(Stat.class);
        switch (prof) {
            case "TANK": m.put(Stat.DEFENSE, 10.0 * t); break;
            case "DPS": m.put(Stat.STRENGTH, 5.0 * t); break;
            case "MAGE": m.put(Stat.INTELLIGENCE, 25.0 * t); m.put(Stat.ABILITY_DAMAGE, 2.0 * t); break;
            case "SPEED": m.put(Stat.SPEED, 3.0 * t); break;
            case "FARM": m.put(Stat.FARMING_FORTUNE, 10.0 * t); break;
            case "MINE": m.put(Stat.MINING_SPEED, 20.0 * t); break;
            case "FORAGE": m.put(Stat.FORAGING_FORTUNE, 10.0 * t); break;
            case "FISH": m.put(Stat.SEA_CREATURE_CHANCE, 0.5 * t); break;
            default: m.put(Stat.HEALTH, 15.0 * t);
        }
        return m;
    }

    // ================================================================== tools

    private static void tools() {
        String[] picks = {"Rookie", "Prospector's", "Excavator's", "Gilded", "Stonebreaker", "Lapis", "Deepdelver", "Gemsplitter", "Titan", "Starfall"};
        String[] pickMats = {"COBBLESTONE", "COAL", "IRON_INGOT", "GOLD_INGOT", "COBBLESTONE", "INK_SACK:4", "REDSTONE", "EMERALD", "DIAMOND", "STARFALL"};
        for (int i = 0; i < picks.length; i++) {
            int t = i + 1;
            ItemDef d = reg(new ItemDef(idOf(picks[i] + " Pickaxe"), picks[i] + " Pickaxe", pickMat(t), 0).cat(Cat.PICKAXE).r(tierRarity(t)));
            d.stat(Stat.MINING_SPEED, 50 * t).stat(Stat.MINING_FORTUNE, 10 * t).stat(Stat.DAMAGE, 10 + 5 * t);
            d.price = 20L * t * t; d.req = t >= 5 ? "MINING:" + (t * 2) : null;
            String mi = ingredient(pickMats[i], t);
            Colls.noteUnlock(Recipes.shaped(d.id, 1, RES.containsKey(pickMats[i]) ? "COLL:" + pickMats[i] + "#" + t : null, new String[]{"MMM", " S ", " S "}, 'M', mi, ingredientCount(mi, t), 'S', "STICK", 1).unlock, d.id);
        }
        String[] drills = {"Copper", "Mithril", "Titanium", "Gemstone", "Monarch"};
        for (int i = 0; i < drills.length; i++) {
            int t = 6 + i;
            ItemDef d = reg(new ItemDef(idOf(drills[i] + " Drill"), drills[i] + " Drill", Material.PRISMARINE_SHARD, 0).cat(Cat.DRILL).r(Rarity.of(2 + i / 2)).glow());
            d.stat(Stat.MINING_SPEED, 300 + 250 * i).stat(Stat.MINING_FORTUNE, 50 + 30 * i).stat(Stat.DAMAGE, 40 + 10 * i);
            d.price = 5000L * (i + 1); d.req = "MINING:" + (12 + 6 * i);
            String core = new String[]{"ENCHANTED_IRON_BLOCK", "ENCHANTED_GOLD_BLOCK", "TITANIUM_SHARD", "ROUGH_GEMSTONE", "STARFALL"}[i];
            Colls.noteUnlock(Recipes.shaped(d.id, 1, "COLL:IRON_INGOT#" + (6 + i), new String[]{"MMM", "MCM", "MMM"}, 'M', "ENCHANTED_IRON", 32, 'C', core, i < 2 ? 4 : 8).unlock, d.id);
        }
        String[] axes = {"Rookie", "Woodcutter's", "Sweet", "Efficient", "Jungle", "Timberfall", "Ancestral", "Worldtree"};
        String[] axeMats = {"LOG", "LOG:1", "LOG:2", "LOG:3", "LOG_2", "LOG_2:1", "LOG", "LOG:1"};
        for (int i = 0; i < axes.length; i++) {
            int t = i + 1;
            ItemDef d = reg(new ItemDef(idOf(axes[i] + " Axe"), axes[i] + " Axe", axeMat(t), 0).cat(Cat.AXE).r(tierRarity(t)));
            d.stat(Stat.FORAGING_FORTUNE, 15 * t).stat(Stat.DAMAGE, 10 + 6 * t).stat(Stat.STRENGTH, 2 * t);
            if (axes[i].equals("Timberfall") || axes[i].equals("Worldtree")) d.desc = "Breaks a whole tree at once.";
            d.price = 20L * t * t;
            String mi = ingredient(axeMats[i], t);
            Colls.noteUnlock(Recipes.shaped(d.id, 1, "COLL:" + axeMats[i] + "#" + t, new String[]{" MM", " SM", " S "}, 'M', mi, ingredientCount(mi, t), 'S', "STICK", 1).unlock, d.id);
        }
        String[][] crops = {{"Wheat", "WHEAT"}, {"Carrot", "CARROT_ITEM"}, {"Potato", "POTATO_ITEM"}, {"Sugar Cane", "SUGAR_CANE"}, {"Melon", "MELON"}, {"Pumpkin", "PUMPKIN"}, {"Cocoa", "INK_SACK:3"}, {"Nether Wart", "NETHER_STALK"}};
        String[] hoeTiers = {"Basic", "Advanced", "Master"};
        for (String[] c : crops)
            for (int i = 0; i < 3; i++) {
                int t = 2 + i * 3;
                ItemDef d = reg(new ItemDef(idOf(hoeTiers[i] + " " + c[0] + " Hoe"), hoeTiers[i] + " " + c[0] + " Hoe", hoeMat(t), 0).cat(Cat.HOE).r(Rarity.of(i + 1)));
                d.stat(Stat.FARMING_FORTUNE, i == 0 ? 15 : i == 1 ? 50 : 120);
                d.desc = "Best for " + c[0] + ".";
                d.price = 100L * (i + 1) * (i + 1);
                String mi = ingredient(c[1], t);
                Colls.noteUnlock(Recipes.shaped(d.id, 1, "COLL:" + c[1] + "#" + (3 + i * 3), new String[]{"MM ", " S ", " S "}, 'M', mi, ingredientCount(mi, t), 'S', "STICK", 1).unlock, d.id);
            }
        String[] rods = {"Rookie Rod", "Sponge Rod", "Speedster Rod", "Prismarine Rod", "Challenging Rod", "Rod of Champions", "Rod of Legends", "Leviathan Rod"};
        String[] rodMats = {"STRING", "SPONGE", "SUGAR_CANE", "PRISMARINE_SHARD", "RAW_FISH:1", "RAW_FISH:2", "SHARK_FIN", "SERPENT_SCALE"};
        for (int i = 0; i < rods.length; i++) {
            int t = i + 1;
            ItemDef d = reg(new ItemDef(idOf(rods[i]), rods[i], Material.FISHING_ROD, 0).cat(Cat.ROD).r(tierRarity(t + 1)));
            d.stat(Stat.SEA_CREATURE_CHANCE, t).stat(Stat.DAMAGE, 10 + 10 * t).stat(Stat.STRENGTH, 5 * t);
            d.price = 25L * t * t; d.req = t >= 5 ? "FISHING:" + (t * 3) : null;
            String mi = ingredient(rodMats[i], t);
            Colls.noteUnlock(Recipes.shaped(d.id, 1, RES.containsKey(rodMats[i]) ? "COLL:" + rodMats[i] + "#" + Math.min(11, t + 1) : null, new String[]{"  S", " SW", "S M"}, 'S', "STICK", 1, 'W', "STRING", 2, 'M', mi, ingredientCount(mi, t)).unlock, d.id);
        }
        String[] shovels = {"Rookie", "Excavator's", "Burrowing"};
        for (int i = 0; i < 3; i++) {
            int t = 1 + i * 3;
            ItemDef d = reg(new ItemDef(idOf(shovels[i] + " Shovel"), shovels[i] + " Shovel", i == 0 ? Material.STONE_SPADE : i == 1 ? Material.IRON_SPADE : Material.DIAMOND_SPADE, 0).cat(Cat.SHOVEL).r(Rarity.of(i)));
            d.stat(Stat.MINING_SPEED, 80 * t).stat(Stat.MINING_FORTUNE, 8 * t);
            d.price = 30L * t;
            String mi = ingredient("GRAVEL", t);
            Colls.noteUnlock(Recipes.shaped(d.id, 1, "COLL:GRAVEL#" + (1 + i * 3), i == 0 ? new String[]{" M ", " S ", " S "} : i == 1 ? new String[]{"MM ", " S ", " S "} : new String[]{"MMM", " S ", " S "}, 'M', mi, ingredientCount(mi, t), 'S', "STICK", 1).unlock, d.id);
        }
    }

    // ================================================================== accessories

    /** family, icon, data, stat, per tier, starting rarity, tiers, ingredient, requirement. */
    private static final Object[][] ACC = {
            {"Speed", Material.SUGAR, 0, Stat.SPEED, 2.0, 0, 3, "SUGAR_CANE", null},
            {"Feather", Material.FEATHER, 0, Stat.DEFENSE, 3.0, 0, 3, "FEATHER", null},
            {"Healing", Material.SPECKLED_MELON, 0, Stat.HEALTH, 10.0, 0, 3, "MELON", null},
            {"Brawler", Material.BLAZE_POWDER, 0, Stat.STRENGTH, 3.0, 1, 3, "BLAZE_ROD", null},
            {"Hunter", Material.SPIDER_EYE, 0, Stat.CRIT_CHANCE, 1.0, 1, 3, "SPIDER_EYE", null},
            {"Fang", Material.BONE, 0, Stat.CRIT_DAMAGE, 3.0, 2, 3, "BONE", null},
            {"Scholar", Material.BOOK, 0, Stat.INTELLIGENCE, 10.0, 1, 3, "INK_SACK:4", null},
            {"Iron", Material.IRON_INGOT, 0, Stat.DEFENSE, 5.0, 0, 3, "IRON_INGOT", null},
            {"Lucky", Material.RABBIT_FOOT, 0, Stat.MAGIC_FIND, 1.0, 2, 3, "RABBIT_FOOT", null},
            {"Beastmaster", Material.LEASH, 0, Stat.PET_LUCK, 2.0, 1, 3, "LEATHER", null},
            {"Berserker", Material.REDSTONE, 0, Stat.FEROCITY, 1.0, 3, 2, "REDSTONE", null},
            {"Sea", Material.PRISMARINE_CRYSTALS, 0, Stat.SEA_CREATURE_CHANCE, 0.5, 2, 3, "PRISMARINE_CRYSTALS", null},
            {"Miner", Material.GOLD_NUGGET, 0, Stat.MINING_FORTUNE, 5.0, 1, 3, "GOLD_INGOT", null},
            {"Farmer", Material.WHEAT, 0, Stat.FARMING_FORTUNE, 5.0, 1, 3, "WHEAT", null},
            {"Woodland", Material.SAPLING, 0, Stat.FORAGING_FORTUNE, 5.0, 1, 3, "LOG", null},
            {"Haste", Material.QUARTZ, 0, Stat.MINING_SPEED, 15.0, 1, 3, "QUARTZ", null},
            {"Warden", Material.NETHER_BRICK_ITEM, 0, Stat.TRUE_DEFENSE, 2.0, 3, 3, "ENDER_STONE", null},
            {"Zombie", Material.ROTTEN_FLESH, 0, Stat.HEALTH, 6.0, 0, 3, "ROTTEN_FLESH", null},
            {"Spider", Material.STRING, 0, Stat.CRIT_DAMAGE, 2.0, 0, 3, "STRING", null},
            {"Wolf", Material.BONE, 0, Stat.STRENGTH, 2.0, 1, 3, "WOLF_TOOTH", null},
            {"Ender", Material.ENDER_PEARL, 0, Stat.HEALTH, 8.0, 1, 3, "ENDER_PEARL", null},
            {"Night Owl", Material.INK_SACK, 0, Stat.INTELLIGENCE, 6.0, 0, 3, "INK_SACK", null},
            {"Bouncy", Material.SLIME_BALL, 0, Stat.DEFENSE, 4.0, 1, 3, "SLIME_BALL", null},
            {"Molten", Material.MAGMA_CREAM, 0, Stat.STRENGTH, 3.0, 2, 3, "MAGMA_CREAM", null},
            {"Ember", Material.BLAZE_ROD, 0, Stat.CRIT_DAMAGE, 4.0, 2, 3, "EMBER_CORE", null},
            {"Wailing", Material.GHAST_TEAR, 0, Stat.INTELLIGENCE, 15.0, 2, 3, "GHAST_TEAR", null},
            {"Prickly", Material.CACTUS, 0, Stat.DEFENSE, 3.0, 0, 3, "CACTUS", null},
            {"Spore", Material.RED_MUSHROOM, 0, Stat.HEALTH, 5.0, 0, 3, "RED_MUSHROOM", null},
            {"Glowing", Material.GLOWSTONE_DUST, 0, Stat.INTELLIGENCE, 8.0, 1, 3, "GLOWSTONE_DUST", null},
            {"Merchant", Material.EMERALD, 0, Stat.MAGIC_FIND, 0.5, 2, 3, "EMERALD", null},
            {"Gem", Material.DIAMOND, 0, Stat.CRIT_CHANCE, 1.0, 2, 3, "DIAMOND", null},
            {"Obsidian", Material.OBSIDIAN, 0, Stat.DEFENSE, 8.0, 2, 3, "OBSIDIAN", null},
            {"Grave", Material.SKULL_ITEM, 2, Stat.HEALTH, 15.0, 2, 3, "REVENANT_FLESH", "SLAYER_ZOMBIE:1"},
            {"Venom", Material.FERMENTED_SPIDER_EYE, 0, Stat.CRIT_DAMAGE, 5.0, 2, 3, "TARANTULA_WEB", "SLAYER_SPIDER:1"},
            {"Packmate", Material.GOLD_NUGGET, 0, Stat.STRENGTH, 4.0, 2, 3, "GOLDEN_FANG", "SLAYER_WOLF:2"},
            {"Null", Material.FIREWORK_CHARGE, 0, Stat.INTELLIGENCE, 12.0, 2, 3, "NULL_SPHERE", "SLAYER_ENDER:1"},
            {"Draconic", Material.DRAGON_EGG, 0, Stat.STRENGTH, 6.0, 3, 3, "DRAGON_SCALE", null},
            {"Catacomb", Material.SKULL_ITEM, 0, Stat.HEALTH, 12.0, 2, 3, "UNDEAD_ESSENCE", "CATACOMBS:3"},
            {"Fisherman", Material.RAW_FISH, 0, Stat.SEA_CREATURE_CHANCE, 0.3, 0, 3, "RAW_FISH", null},
            {"Bat", Material.COAL, 0, Stat.SPEED, 1.5, 1, 3, "COAL", null},
            {"Treasure", Material.CHEST, 0, Stat.MAGIC_FIND, 1.5, 3, 2, "ANCIENT_COIN", null},
            {"Titan", Material.IRON_BLOCK, 0, Stat.DEFENSE, 12.0, 3, 2, "TITANIUM_SHARD", null},
    };

    private static void accessories() {
        String[] word = {"Talisman", "Ring", "Artifact", "Relic"};
        for (Object[] a : ACC) {
            String fam = (String) a[0]; Material icon = (Material) a[1]; int data = (Integer) a[2]; Stat s = (Stat) a[3];
            double per = (Double) a[4]; int start = (Integer) a[5], tiers = (Integer) a[6]; String mat = (String) a[7], req = (String) a[8];
            String prev = null;
            for (int i = 0; i < tiers; i++) {
                ItemDef d = reg(new ItemDef(idOf(fam + " " + word[i]), fam + " " + word[i], icon, data).cat(Cat.ACCESSORY).r(Rarity.of(start + i)));
                d.stat(s, per * (i + 1) * (1 + start * 0.5));
                d.family = idOf(fam); d.req = req; d.price = (long) (Math.pow(start + i + 1, 3) * 50);
                if (i > 0) d.glow = true;
                int t = 2 + i * 3 + start;
                String mi = ingredient(mat, t);
                String unlock = req != null ? req : RES.containsKey(mat) ? "COLL:" + mat + "#" + Math.min(11, 2 + i * 3) : null;
                Recipes.Recipe r = prev == null
                        ? Recipes.shaped(d.id, 1, unlock, new String[]{"MMM", "MGM", "MMM"}, 'M', mi, ingredientCount(mi, t), 'G', "GOLD_NUGGET", 1)
                        : Recipes.shaped(d.id, 1, unlock, new String[]{"MMM", "MPM", "MMM"}, 'M', mi, ingredientCount(mi, t), 'P', prev, 1);
                Colls.noteUnlock(r.unlock, d.id);
                prev = d.id;
            }
        }
    }

    // ================================================================== minions

    public static final class MinionType {
        public final String key, name, output, cat; public final Material icon; public final int iconData; public final double delay;
        MinionType(String key, String name, String output, String cat, Material icon, int iconData, double delay) { this.key = key; this.name = name; this.output = output; this.cat = cat; this.icon = icon; this.iconData = iconData; this.delay = delay; }
    }
    public static final Map<String, MinionType> MINIONS = new LinkedHashMap<>();
    static final int[] MINION_SLOTS = {1, 2, 3, 3, 4, 5, 6, 7, 8, 9, 12};

    private static void minions() {
        Object[][] m = {
                {"Wheat", "WHEAT", "FARMING", Material.HAY_BLOCK, 0, 15}, {"Carrot", "CARROT_ITEM", "FARMING", Material.CARROT_ITEM, 0, 20},
                {"Potato", "POTATO_ITEM", "FARMING", Material.POTATO_ITEM, 0, 20}, {"Pumpkin", "PUMPKIN", "FARMING", Material.PUMPKIN, 0, 32},
                {"Melon", "MELON", "FARMING", Material.MELON_BLOCK, 0, 24}, {"Sugar Cane", "SUGAR_CANE", "FARMING", Material.SUGAR_CANE, 0, 22},
                {"Cactus", "CACTUS", "FARMING", Material.CACTUS, 0, 27}, {"Cocoa", "INK_SACK:3", "FARMING", Material.INK_SACK, 3, 27},
                {"Nether Wart", "NETHER_STALK", "FARMING", Material.NETHER_WART_BLOCK, 0, 50}, {"Mushroom", "RED_MUSHROOM", "FARMING", Material.HUGE_MUSHROOM_2, 0, 30},
                {"Chicken", "RAW_CHICKEN", "FARMING", Material.RAW_CHICKEN, 0, 26}, {"Cow", "RAW_BEEF", "FARMING", Material.LEATHER, 0, 26},
                {"Pig", "PORK", "FARMING", Material.PORK, 0, 26}, {"Sheep", "MUTTON", "FARMING", Material.WOOL, 0, 24},
                {"Rabbit", "RABBIT", "FARMING", Material.RABBIT_FOOT, 0, 26},
                {"Cobblestone", "COBBLESTONE", "MINING", Material.COBBLESTONE, 0, 14}, {"Coal", "COAL", "MINING", Material.COAL_ORE, 0, 15},
                {"Iron", "IRON_INGOT", "MINING", Material.IRON_ORE, 0, 17}, {"Gold", "GOLD_INGOT", "MINING", Material.GOLD_ORE, 0, 22},
                {"Diamond", "DIAMOND", "MINING", Material.DIAMOND_ORE, 0, 29}, {"Lapis", "INK_SACK:4", "MINING", Material.LAPIS_ORE, 0, 29},
                {"Redstone", "REDSTONE", "MINING", Material.REDSTONE_ORE, 0, 29}, {"Emerald", "EMERALD", "MINING", Material.EMERALD_ORE, 0, 28},
                {"Quartz", "QUARTZ", "MINING", Material.QUARTZ_ORE, 0, 22}, {"Obsidian", "OBSIDIAN", "MINING", Material.OBSIDIAN, 0, 45},
                {"Glowstone", "GLOWSTONE_DUST", "MINING", Material.GLOWSTONE, 0, 25}, {"Gravel", "GRAVEL", "MINING", Material.GRAVEL, 0, 26},
                {"Sand", "SAND", "MINING", Material.SAND, 0, 26}, {"Clay", "CLAY_BALL", "MINING", Material.CLAY, 0, 32},
                {"Ice", "ICE", "MINING", Material.ICE, 0, 14}, {"Snow", "SNOW_BALL", "MINING", Material.SNOW_BLOCK, 0, 13},
                {"End Stone", "ENDER_STONE", "MINING", Material.ENDER_STONE, 0, 26}, {"Mycelium", "MYCEL", "MINING", Material.MYCEL, 0, 26},
                {"Oak", "LOG", "FORAGING", Material.LOG, 0, 48}, {"Spruce", "LOG:1", "FORAGING", Material.LOG, 1, 48},
                {"Birch", "LOG:2", "FORAGING", Material.LOG, 2, 48}, {"Jungle", "LOG:3", "FORAGING", Material.LOG, 3, 48},
                {"Acacia", "LOG_2", "FORAGING", Material.LOG_2, 0, 48}, {"Dark Oak", "LOG_2:1", "FORAGING", Material.LOG_2, 1, 48},
                {"Zombie", "ROTTEN_FLESH", "COMBAT", Material.ROTTEN_FLESH, 0, 26}, {"Skeleton", "BONE", "COMBAT", Material.BONE, 0, 26},
                {"Spider", "STRING", "COMBAT", Material.STRING, 0, 26}, {"Creeper", "SULPHUR", "COMBAT", Material.SULPHUR, 0, 27},
                {"Enderman", "ENDER_PEARL", "COMBAT", Material.ENDER_PEARL, 0, 32}, {"Blaze", "BLAZE_ROD", "COMBAT", Material.BLAZE_ROD, 0, 33},
                {"Magma Cube", "MAGMA_CREAM", "COMBAT", Material.MAGMA_CREAM, 0, 32}, {"Slime", "SLIME_BALL", "COMBAT", Material.SLIME_BLOCK, 0, 26},
                {"Ghast", "GHAST_TEAR", "COMBAT", Material.GHAST_TEAR, 0, 50}, {"Fishing", "RAW_FISH", "FISHING", Material.RAW_FISH, 0, 78},
        };
        for (Object[] r : m) {
            String name = (String) r[0], out = (String) r[1];
            MinionType mt = new MinionType(idOf(name), name, out, (String) r[2], (Material) r[3], (Integer) r[4], ((Integer) r[5]).doubleValue());
            MINIONS.put(mt.key, mt);
            String tool = mt.cat.equals("FARMING") ? "WOOD_HOE" : mt.cat.equals("FORAGING") ? "WOOD_AXE" : mt.cat.equals("COMBAT") ? "WOOD_SWORD" : mt.cat.equals("FISHING") ? "FISHING_ROD" : "WOOD_PICKAXE";
            String prev = null;
            String[] e = RES.get(out);
            for (int t = 1; t <= 11; t++) {
                ItemDef d = reg(new ItemDef(mt.key + "_MINION_" + t, name + " Minion " + U.roman(t), mt.icon, mt.iconData).cat(Cat.MINION).r(t <= 4 ? RARE : t <= 8 ? EPIC : LEGENDARY).glow());
                d.minion = mt.key; d.tier = t; d.price = 0;
                d.desc = "Place this minion on your island and it will gather " + get(out).name + " for you, even while you're offline.";
                String ing; int amt;
                if (t == 1) { ing = out; amt = 10; }
                else if (t <= 4) { ing = out; amt = t == 2 ? 20 : t == 3 ? 40 : 64; }
                else if (t <= 9 || e[1] == null) { ing = e[0]; amt = Math.min(64, (int) Math.pow(2, t - 5)); }
                else { ing = e[1]; amt = t == 10 ? 1 : 2; }
                String unlock = "COLL:" + out + "#" + Math.max(1, Math.min(11, t));
                Recipes.Recipe rc = Recipes.shaped(d.id, 1, unlock, new String[]{"MMM", "MCM", "MMM"}, 'M', ing, amt, 'C', prev == null ? tool : prev, 1);
                Colls.noteUnlock(rc.unlock, d.id);
                prev = d.id;
            }
        }
    }
    public static double minionDelay(MinionType t, int tier) { return Math.max(4, t.delay * (1 - 0.055 * (tier - 1))); }
    public static int minionSlots(int tier) { return MINION_SLOTS[Math.max(0, Math.min(10, tier - 1))]; }

    // ================================================================== pets

    public static final class PetType {
        public final String key, name, skill, perk; public final EntityType egg; public final Material icon;
        public final Map<Stat, Double> perLevel = new EnumMap<>(Stat.class);
        PetType(String key, String name, String skill, EntityType egg, Material icon, String perk) { this.key = key; this.name = name; this.skill = skill; this.egg = egg; this.icon = icon; this.perk = perk; }
    }
    public static final Map<String, PetType> PETS = new LinkedHashMap<>();
    static final double[] PET_RARITY = {0.4, 0.55, 0.7, 0.85, 1.0};

    private static void pets() {
        Object[][] p = {
                {"Wolf", "COMBAT", EntityType.WOLF, "Pack Leader: more damage for every player nearby.", Stat.STRENGTH, 0.3, Stat.CRIT_DAMAGE, 0.3, Stat.SPEED, 0.2},
                {"Ocelot", "FORAGING", EntityType.OCELOT, "Tree Hugger: extra logs when chopping.", Stat.FORAGING_FORTUNE, 0.4, Stat.SPEED, 0.3},
                {"Rabbit", "FARMING", EntityType.RABBIT, "Happy Feet: jump higher and run faster.", Stat.FARMING_FORTUNE, 0.3, Stat.SPEED, 0.2, Stat.HEALTH, 1},
                {"Chicken", "FARMING", EntityType.CHICKEN, "Light Feet: no fall damage.", Stat.HEALTH, 2, Stat.FARMING_FORTUNE, 0.2},
                {"Pig", "FARMING", EntityType.PIG, "Ridable: more speed.", Stat.SPEED, 0.25, Stat.HEALTH, 1},
                {"Sheep", "ALCHEMY", EntityType.SHEEP, "Mana Saver: abilities cost less mana.", Stat.INTELLIGENCE, 1, Stat.ABILITY_DAMAGE, 0.1},
                {"Silverfish", "MINING", EntityType.SILVERFISH, "True Defense Boost.", Stat.DEFENSE, 0.3, Stat.MINING_SPEED, 0.5, Stat.TRUE_DEFENSE, 0.05},
                {"Endermite", "MINING", EntityType.ENDERMITE, "More Stonks: mine faster.", Stat.INTELLIGENCE, 0.5, Stat.PET_LUCK, 0.1, Stat.MINING_SPEED, 0.4},
                {"Spider", "COMBAT", EntityType.SPIDER, "One With The Spider: more strength near spiders.", Stat.STRENGTH, 0.2, Stat.CRIT_CHANCE, 0.1},
                {"Skeleton", "COMBAT", EntityType.SKELETON, "Bone Arrows: arrows deal more damage.", Stat.CRIT_CHANCE, 0.15, Stat.CRIT_DAMAGE, 0.3},
                {"Zombie", "COMBAT", EntityType.ZOMBIE, "Chomp: heal when you kill zombies.", Stat.HEALTH, 1, Stat.DEFENSE, 0.3},
                {"Enderman", "COMBAT", EntityType.ENDERMAN, "Enderian: take less damage from End monsters.", Stat.CRIT_DAMAGE, 0.75},
                {"Blaze", "COMBAT", EntityType.BLAZE, "Nether Embodiment: stronger in the Blazing Fortress.", Stat.INTELLIGENCE, 1, Stat.DEFENSE, 0.2},
                {"Magma Cube", "COMBAT", EntityType.MAGMA_CUBE, "Slimy Minions: slime minions work faster.", Stat.HEALTH, 0.5, Stat.DEFENSE, 0.33, Stat.STRENGTH, 0.2},
                {"Squid", "FISHING", EntityType.SQUID, "More Ink: more ink when fishing.", Stat.HEALTH, 0.5, Stat.SEA_CREATURE_CHANCE, 0.05},
                {"Guardian", "ENCHANTING", EntityType.GUARDIAN, "Lazerbeam: deal more damage the more Intelligence you have.", Stat.INTELLIGENCE, 1, Stat.DEFENSE, 0.5},
                {"Horse", "COMBAT", EntityType.HORSE, "Ride Into Battle: more speed.", Stat.SPEED, 0.5, Stat.INTELLIGENCE, 0.5},
                {"Bat", "MINING", EntityType.BAT, "Candy Lover: more speed at night.", Stat.SPEED, 0.05, Stat.INTELLIGENCE, 1},
                {"Mooshroom", "FARMING", EntityType.MUSHROOM_COW, "Mushroom Eater: heal over time.", Stat.HEALTH, 1, Stat.FARMING_FORTUNE, 0.2},
                {"Witch", "ALCHEMY", EntityType.WITCH, "Potion Brewer: potions last longer.", Stat.INTELLIGENCE, 1},
                {"Villager", "ENCHANTING", EntityType.VILLAGER, "Merchant: NPCs pay more for your items.", Stat.INTELLIGENCE, 0.8, Stat.MAGIC_FIND, 0.05},
                {"Polar Bear", "COMBAT", EntityType.POLAR_BEAR, "Arctic Warrior: more defense in cold places.", Stat.HEALTH, 1, Stat.DEFENSE, 0.5},
                {"Llama", "FORAGING", EntityType.LLAMA, "Pack Animal: more foraging fortune.", Stat.FORAGING_FORTUNE, 0.3, Stat.HEALTH, 0.8},
                {"Parrot", "ALCHEMY", EntityType.PARROT, "Flamboyant: abilities deal more damage.", Stat.INTELLIGENCE, 0.5, Stat.CRIT_DAMAGE, 0.2},
                {"Vindicator", "COMBAT", EntityType.VINDICATOR, "Axe Master: more strength with axes.", Stat.STRENGTH, 0.4},
                {"Evoker", "ENCHANTING", EntityType.EVOKER, "Fangs: abilities summon fangs.", Stat.INTELLIGENCE, 1.5},
                {"Vex", "COMBAT", EntityType.VEX, "Haunt: more ferocity.", Stat.FEROCITY, 0.1, Stat.SPEED, 0.2},
                {"Shulker", "MINING", EntityType.SHULKER, "Shell: more defense.", Stat.DEFENSE, 1},
                {"Stray", "COMBAT", EntityType.STRAY, "Frost Arrows: arrows slow enemies.", Stat.CRIT_DAMAGE, 0.4},
                {"Husk", "COMBAT", EntityType.HUSK, "Desert Born: more health.", Stat.HEALTH, 1.5},
                {"Wither Skeleton", "COMBAT", EntityType.WITHER_SKELETON, "Stronger Bones: more damage to skeletons.", Stat.STRENGTH, 0.25, Stat.CRIT_DAMAGE, 0.25, Stat.DEFENSE, 0.25},
                {"Zombie Pigman", "COMBAT", EntityType.PIG_ZOMBIE, "Golden Sword: more magic find.", Stat.STRENGTH, 0.3, Stat.MAGIC_FIND, 0.05},
                {"Elder Guardian", "FISHING", EntityType.ELDER_GUARDIAN, "Deep Sea Diver: more sea creatures.", Stat.SEA_CREATURE_CHANCE, 0.1, Stat.DEFENSE, 0.5},
                {"Cave Spider", "COMBAT", EntityType.CAVE_SPIDER, "Poison Bite.", Stat.CRIT_CHANCE, 0.15, Stat.SPEED, 0.2},
                {"Slime", "COMBAT", EntityType.SLIME, "Bouncy: less fall damage.", Stat.DEFENSE, 0.5, Stat.HEALTH, 0.5},
                {"Ghast", "COMBAT", EntityType.GHAST, "Fireball: abilities burn enemies.", Stat.INTELLIGENCE, 1, Stat.STRENGTH, 0.2},
                {"Cow", "FARMING", EntityType.COW, "Milk: more health regen.", Stat.HEALTH, 1, Stat.HEALTH_REGEN, 0.5},
                {"Creeper", "COMBAT", EntityType.CREEPER, "Explosive: occasional blast on hit.", Stat.CRIT_DAMAGE, 0.5, Stat.HEALTH, 0.5},
                {"Dragon", "COMBAT", null, "Superior Blood: more of every stat.", Stat.STRENGTH, 0.5, Stat.CRIT_DAMAGE, 0.5, Stat.HEALTH, 1, Stat.DEFENSE, 0.3},
                {"Phoenix", "COMBAT", null, "Rekindle: survive a deadly hit once a minute.", Stat.STRENGTH, 0.5, Stat.INTELLIGENCE, 1},
        };
        for (Object[] r : p) {
            String name = (String) r[0];
            PetType pt = new PetType(idOf(name), name, (String) r[1], (EntityType) r[2], r[2] == null ? (name.equals("Dragon") ? Material.DRAGON_EGG : Material.BLAZE_POWDER) : Material.MONSTER_EGG, (String) r[3]);
            for (int i = 4; i < r.length; i += 2) pt.perLevel.put((Stat) r[i], ((Number) r[i + 1]).doubleValue());
            PETS.put(pt.key, pt);
            int maxR = r[2] == null ? 4 : 4;
            int minR = r[2] == null ? 3 : 0;
            for (int ra = minR; ra <= maxR; ra++) {
                ItemDef d = reg(new ItemDef("PET_" + pt.key + "_" + Rarity.of(ra).name(), name, pt.icon, 0).cat(Cat.PET).r(Rarity.of(ra)));
                d.pet = pt.key; d.egg = pt.egg; d.price = (long) (Math.pow(ra + 1, 4) * 500);
                d.desc = pt.perk;
            }
        }
    }

    private static final double[] PET_LEVEL_XP = new double[101];
    static {
        double total = 0;
        for (int l = 1; l <= 100; l++) { PET_LEVEL_XP[l] = total; total += 100 * Math.pow(1.07, l - 1); }
    }
    public static int petLevel(double xp, Rarity r) {
        double k = 1 + r.ordinal() * 0.35;
        int l = 1;
        while (l < 100 && xp >= PET_LEVEL_XP[l + 1] * k) l++;
        return l;
    }
    public static double petXpFor(int level, Rarity r) { return PET_LEVEL_XP[Math.max(1, Math.min(100, level))] * (1 + r.ordinal() * 0.35); }
    public static Map<Stat, Double> petStats(PetType pt, Rarity r, int level) {
        Map<Stat, Double> m = new EnumMap<>(Stat.class);
        double k = PET_RARITY[Math.min(4, r.ordinal())] * (r.ordinal() >= 5 ? 1.2 : 1);
        for (Map.Entry<Stat, Double> e : pt.perLevel.entrySet()) m.put(e.getKey(), Math.round(e.getValue() * level * k * 10) / 10.0);
        return m;
    }

    // ================================================================== enchanted books, potions, reforge stones, misc

    private static void books() {
        for (Enchants.E e : Enchants.ALL.values())
            for (int l = 1; l <= e.max; l++) {
                ItemDef d = reg(new ItemDef("BOOK_" + e.id.toUpperCase() + "_" + l, e.name + " " + U.roman(l), Material.ENCHANTED_BOOK, 0).cat(Cat.BOOK)
                        .r(l <= 3 ? COMMON : l == 4 ? UNCOMMON : l == 5 ? RARE : l == 6 ? EPIC : l <= 8 ? LEGENDARY : MYTHIC));
                d.ench = e.id; d.enchLvl = l; d.price = (long) (Math.pow(2, l) * 25);
            }
    }

    /** name, stat, per level, colour. */
    private static final Object[][] POTIONS = {
            {"Strength", Stat.STRENGTH, 5.0, 0x932423}, {"Speed", Stat.SPEED, 5.0, 0x7CAFC6}, {"Critical", Stat.CRIT_CHANCE, 3.0, 0xFFAA00},
            {"Deadly", Stat.CRIT_DAMAGE, 6.0, 0xAA0000}, {"Regeneration", Stat.HEALTH_REGEN, 15.0, 0xCD5CAB}, {"Resistance", Stat.DEFENSE, 8.0, 0x99453A},
            {"Mana", Stat.INTELLIGENCE, 10.0, 0x2E5299}, {"Fortune", Stat.MAGIC_FIND, 2.0, 0x55FFFF}, {"Pet Luck", Stat.PET_LUCK, 3.0, 0xFF55FF},
            {"Spelunker", Stat.MINING_FORTUNE, 5.0, 0xFFD700}, {"Harvest", Stat.FARMING_FORTUNE, 5.0, 0x55AA00}, {"Forestry", Stat.FORAGING_FORTUNE, 5.0, 0x00AA00},
            {"Fishing", Stat.SEA_CREATURE_CHANCE, 1.0, 0x0000AA}, {"Haste", Stat.MINING_SPEED, 20.0, 0xD9C043}, {"Fury", Stat.FEROCITY, 2.0, 0xFF5555},
            {"Absorption", Stat.HEALTH, 20.0, 0x2552A5}, {"True Resistance", Stat.TRUE_DEFENSE, 5.0, 0xFFFFFF}, {"Spirit", Stat.ABILITY_DAMAGE, 2.0, 0x8800FF},
    };
    public static final Map<String, Integer> POTION_COLOR = new LinkedHashMap<>();

    private static void potions() {
        String[] brew = {"NETHER_STALK", "SUGAR_CANE", "INK_SACK:4", "SPIDER_EYE", "GHAST_TEAR", "IRON_INGOT", "GLOWSTONE_DUST", "RABBIT_FOOT", "BONE",
                "GOLD_INGOT", "WHEAT", "LOG", "RAW_FISH", "COAL", "BLAZE_ROD", "MELON", "OBSIDIAN", "ENDER_PEARL"};
        for (int i = 0; i < POTIONS.length; i++) {
            Object[] p = POTIONS[i];
            String prev = null;
            for (int l = 1; l <= 8; l++) {
                ItemDef d = reg(new ItemDef(idOf(p[0] + " Potion " + l), p[0] + " Potion " + U.roman(l), Material.POTION, 0).cat(Cat.POTION).r(Rarity.of(Math.min(5, (l - 1) / 2 + (l == 8 ? 1 : 0)))));
                d.stat((Stat) p[1], (Double) p[2] * l);
                d.tier = l; d.price = 20L * l * l;
                d.desc = "Drink to gain the stats above for " + (3 + l * 2) + " minutes.";
                POTION_COLOR.put(d.id, (Integer) p[3]);
                String ing = ingredient(brew[i], Math.min(10, 1 + l));
                Recipes.Recipe r = prev == null
                        ? Recipes.shaped(d.id, 1, "ALCHEMY:" + (l * 2), new String[]{" M ", " G "}, 'M', ing, 8, 'G', "GLASS_BOTTLE", 1)
                        : Recipes.shaped(d.id, 1, "ALCHEMY:" + (l * 3), new String[]{" M ", " P "}, 'M', ing, Math.min(64, 4 * l), 'P', prev, 1);
                prev = d.id;
            }
        }
    }

    private static void stones() {
        Material[] icons = {Material.REDSTONE, Material.FLINT, Material.SPIDER_EYE, Material.CLAY_BALL, Material.ARROW, Material.FEATHER, Material.FIREWORK_CHARGE,
                Material.QUARTZ, Material.SKULL_ITEM, Material.GOLD_NUGGET, Material.IRON_INGOT, Material.PRISMARINE_SHARD, Material.APPLE, Material.OBSIDIAN,
                Material.NETHER_STAR, Material.EMERALD, Material.DIAMOND, Material.SUGAR, Material.GOLDEN_CARROT, Material.WHEAT, Material.STRING,
                Material.REDSTONE, Material.GLOWSTONE_DUST, Material.RAW_FISH};
        int i = 0;
        for (Reforges.Rf rf : Reforges.ALL.values()) {
            if (!rf.stone) continue;
            ItemDef d = reg(new ItemDef("STONE_" + rf.id.toUpperCase(), rf.name + " Reforge Stone", icons[i++ % icons.length], 0).cat(Cat.STONE).r(i % 3 == 0 ? LEGENDARY : i % 2 == 0 ? EPIC : RARE).glow());
            d.reforge = rf.id; d.price = 5000L * (d.rarity.ordinal() + 1);
            d.desc = "Use at the Blacksmith to give an item the " + rf.name + " reforge.";
        }
    }

    private static void misc() {
        reg(new ItemDef("RECOMBOBULATOR_3000", "Recombobulator 3000", Material.SKULL_ITEM, 3).cat(Cat.MISC).r(LEGENDARY).price(100000).glow()
                .desc("Use at the Blacksmith's anvil to raise an item's rarity by one."));
        reg(new ItemDef("HOT_POTATO_BOOK", "Hot Potato Book", Material.BOOK, 0).cat(Cat.MISC).r(EPIC).price(10000).glow()
                .desc("Use at the anvil on a weapon (+2 Damage, +2 Strength) or armour (+4 Health, +2 Defense). Up to 10 per item."));
        Recipes.shaped("HOT_POTATO_BOOK", 1, "COLL:POTATO_ITEM#8", new String[]{" P ", "PBP", " P "}, 'P', "ENCHANTED_BAKED_POTATO", 1, 'B', "BOOK", 1);
        Colls.noteUnlock("COLL:POTATO_ITEM#8", "HOT_POTATO_BOOK");
        reg(new ItemDef("BOOSTER_COOKIE", "Booster Cookie", Material.COOKIE, 0).cat(Cat.CONSUMABLE).r(LEGENDARY).price(50000).glow()
                .desc("Eat for 1 hour of +20 Magic Find, +25 Strength, +25 Intelligence and +10 Speed."));
        reg(new ItemDef("GOD_POTION", "God Potion", Material.POTION, 0).cat(Cat.POTION).r(SPECIAL).price(80000).glow()
                .desc("Drink for 30 minutes of every potion's effect at level IV."));
        POTION_COLOR.put("GOD_POTION", 0xFF5555);
        reg(new ItemDef("EXPERIENCE_BOTTLE", "Experience Bottle", Material.EXP_BOTTLE, 0).cat(Cat.CONSUMABLE).r(COMMON).price(5).desc("Throw for some experience."));
        reg(new ItemDef("GRAND_EXPERIENCE_BOTTLE", "Grand Experience Bottle", Material.EXP_BOTTLE, 0).cat(Cat.CONSUMABLE).r(UNCOMMON).price(80).glow().desc("Right click for 1,000 experience."));
        reg(new ItemDef("TITANIC_EXPERIENCE_BOTTLE", "Titanic Experience Bottle", Material.EXP_BOTTLE, 0).cat(Cat.CONSUMABLE).r(RARE).price(1000).glow().desc("Right click for 10,000 experience."));
        Recipes.shaped("GRAND_EXPERIENCE_BOTTLE", 1, "COLL:INK_SACK:4#5", new String[]{"LLL", "LBL", "LLL"}, 'L', "ENCHANTED_LAPIS_LAZULI", 1, 'B', "GLASS_BOTTLE", 1);
        Recipes.shaped("TITANIC_EXPERIENCE_BOTTLE", 1, "COLL:INK_SACK:4#9", new String[]{"LLL", "LBL", "LLL"}, 'L', "ENCHANTED_LAPIS_BLOCK", 1, 'B', "GRAND_EXPERIENCE_BOTTLE", 1);
        Colls.noteUnlock("COLL:INK_SACK:4#5", "GRAND_EXPERIENCE_BOTTLE");
        Colls.noteUnlock("COLL:INK_SACK:4#9", "TITANIC_EXPERIENCE_BOTTLE");
        // minion fuel and upgrades
        Object[][] fuel = {{"Enchanted Lava Bucket", Material.LAVA_BUCKET, 25, 0, EPIC}, {"Magma Bucket", Material.LAVA_BUCKET, 30, 0, RARE}, {"Plasma Bucket", Material.LAVA_BUCKET, 35, 0, LEGENDARY},
                {"Hamster Wheel", Material.WOOD_PLATE, 50, 24, RARE}, {"Foul Flesh Fuel", Material.COAL, 90, 5, RARE}, {"Catalyst", Material.NETHER_STAR, 200, 3, RARE}};
        for (Object[] f : fuel) {
            ItemDef d = reg(new ItemDef(idOf((String) f[0]), (String) f[0], (Material) f[1], 0).cat(Cat.FUEL).r((Rarity) f[4]).glow());
            d.tier = (Integer) f[2]; d.enchLvl = (Integer) f[3];
            d.desc = "Minion fuel: +" + f[2] + "% speed" + ((Integer) f[3] == 0 ? " forever." : " for " + f[3] + " hours.");
            d.price = 1000L * (Integer) f[2];
        }
        Recipes.shaped("ENCHANTED_LAVA_BUCKET", 1, "COLL:COAL#5", new String[]{" C ", "CLC", " C "}, 'C', "ENCHANTED_BLOCK_OF_COAL", 1, 'L', "LAVA_BUCKET", 1);
        Colls.noteUnlock("COLL:COAL#5", "ENCHANTED_LAVA_BUCKET");
        Recipes.shaped("MAGMA_BUCKET", 1, "COLL:MAGMA_CREAM#6", new String[]{" C ", "CLC", " C "}, 'C', "ENCHANTED_MAGMA_CREAM", 16, 'L', "ENCHANTED_LAVA_BUCKET", 1);
        Recipes.shaped("PLASMA_BUCKET", 1, "COLL:MAGMA_CREAM#9", new String[]{" C ", "CLC", " C "}, 'C', "MAGMA_HEART", 1, 'L', "MAGMA_BUCKET", 1);
        Recipes.shaped("HAMSTER_WHEEL", 1, "COLL:LOG#5", new String[]{"WWW", "WIW", "WWW"}, 'W', "ENCHANTED_OAK_WOOD", 4, 'I', "IRON_INGOT", 1);
        Object[][] up = {{"Compactor", Material.DROPPER, RARE, "Turns resources in the minion into their block form."},
                {"Super Compactor 3000", Material.DROPPER, EPIC, "Turns resources in the minion into their enchanted form."},
                {"Diamond Spreading", Material.DIAMOND, RARE, "Gives the minion a 10% chance to also make a diamond."},
                {"Minion Expander", Material.CHEST, UNCOMMON, "Adds 3 more storage slots to the minion."},
                {"Auto Shipping", Material.HOPPER, RARE, "Sells items to the NPC when the minion is full."}};
        for (Object[] u : up) reg(new ItemDef(idOf((String) u[0]), (String) u[0], (Material) u[1], 0).cat(Cat.UPGRADE).r((Rarity) u[2]).desc((String) u[3]).price(2000).glow());
        Recipes.shaped("COMPACTOR", 1, "COLL:COBBLESTONE#4", new String[]{"CCC", "CRC", "CCC"}, 'C', "ENCHANTED_COBBLESTONE", 1, 'R', "REDSTONE", 1);
        Recipes.shaped("SUPER_COMPACTOR_3000", 1, "COLL:COBBLESTONE#9", new String[]{"CCC", "CRC", "CCC"}, 'C', "ENCHANTED_COBBLESTONE", 64, 'R', "ENCHANTED_REDSTONE_BLOCK", 1);
        Recipes.shaped("DIAMOND_SPREADING", 1, "COLL:DIAMOND#5", new String[]{"VVV", "VDV", "VVV"}, 'V', "VINE", 1, 'D', "ENCHANTED_DIAMOND", 1);
        Recipes.shaped("MINION_EXPANDER", 1, "COLL:COBBLESTONE#6", new String[]{"CCC", "CHC", "CCC"}, 'C', "ENCHANTED_COBBLESTONE", 2, 'H', "CHEST", 1);
        Recipes.shaped("AUTO_SHIPPING", 1, "COLL:IRON_INGOT#7", new String[]{"III", "IHI", "III"}, 'I', "ENCHANTED_IRON", 4, 'H', "HOPPER", 1);
        for (String[] u : new String[][]{{"COBBLESTONE#4", "COMPACTOR"}, {"COBBLESTONE#9", "SUPER_COMPACTOR_3000"}, {"DIAMOND#5", "DIAMOND_SPREADING"}, {"COBBLESTONE#6", "MINION_EXPANDER"}, {"IRON_INGOT#7", "AUTO_SHIPPING"}, {"MAGMA_CREAM#6", "MAGMA_BUCKET"}, {"MAGMA_CREAM#9", "PLASMA_BUCKET"}, {"LOG#5", "HAMSTER_WHEEL"}})
            Colls.noteUnlock("COLL:" + u[0], u[1]);
        // a few vanilla things recipes need, so they count as items
        for (String v : new String[]{"STICK", "FLINT", "GOLD_NUGGET", "GLASS_BOTTLE", "BOOK", "CHEST", "HOPPER", "LAVA_BUCKET", "VINE", "WOOD_HOE", "WOOD_AXE", "WOOD_PICKAXE", "FISHING_ROD"}) {
            if (ALL.containsKey(v)) continue;
            ItemDef d = reg(new ItemDef(v, U.title(v), Material.valueOf(v), 0).price(1));
            d.vanilla = v;
            if (v.startsWith("WOOD_")) { d.cat = v.endsWith("HOE") ? Cat.HOE : v.endsWith("AXE") && !v.endsWith("PICKAXE") ? Cat.AXE : Cat.PICKAXE; }
            if (v.equals("FISHING_ROD")) { d.cat = Cat.ROD; d.stat(Stat.DAMAGE, 5); }
        }
    }

    // ================================================================== build everything

    public static int sizeAtStart;
    public static void load() {
        if (!ALL.isEmpty()) return;
        resources(); drops(); weapons(); armor(); tools(); accessories(); minions(); pets(); books(); potions(); stones(); misc();
        sizeAtStart = ALL.size();
    }

    /** Ingredient ids no item exists for (should be empty). */
    public static List<String> missing() {
        List<String> l = new ArrayList<>();
        for (Recipes.Recipe r : Recipes.ALL) {
            if (!ALL.containsKey(r.result)) l.add("result " + r.result);
            for (String s : r.ids) if (s != null && !ALL.containsKey(s)) l.add(s + " (in " + r.result + ")");
        }
        return l;
    }

    // ================================================================== making item stacks

    public static ItemStack make(String id, int amount) { return make(new Inst(id), amount); }

    @SuppressWarnings("deprecation")
    public static ItemStack make(Inst x, int amount) {
        ItemDef d = get(x.id);
        if (d == null) {
            Material m = Material.matchMaterial(x.id.split(":")[0]);
            if (m == null) return U.icon(Material.BARRIER, ChatColor.RED + "Unknown item " + x.id);
            return new ItemStack(m, amount, x.id.contains(":") ? Short.parseShort(x.id.split(":")[1]) : 0);
        }
        if (d.vanilla != null && x.ench.isEmpty() && x.reforge == null && !d.cat.gear()) return new ItemStack(d.mat, amount, d.data);
        ItemStack it = new ItemStack(d.mat, Math.max(1, amount), d.data);
        ItemMeta im = it.getItemMeta();
        Rarity r = x.rarity();
        String name = r.color + (x.reforge != null && Reforges.ALL.containsKey(x.reforge) ? Reforges.ALL.get(x.reforge).name + " " : "") + d.name;
        if (d.cat == Cat.PET) name = ChatColor.GRAY + "[Lvl " + petLevel(x.petXp, r) + "] " + r.color + d.name;
        if (x.stars > 0) name += " " + ChatColor.GOLD + repeat("✪", x.stars);
        im.setDisplayName(name);
        im.setLore(lore(x, d));
        im.addItemFlags(ItemFlag.values());
        try { im.setUnbreakable(true); } catch (Throwable ignored) {}
        if (im instanceof LeatherArmorMeta && d.color >= 0) ((LeatherArmorMeta) im).setColor(Color.fromRGB(d.color));
        if (im instanceof PotionMeta) { Integer c = POTION_COLOR.get(d.id); if (c != null) ((PotionMeta) im).setColor(Color.fromRGB(c)); }
        if (im instanceof SpawnEggMeta && d.egg != null) ((SpawnEggMeta) im).setSpawnedType(d.egg);
        if (d.glow || !x.ench.isEmpty()) im.addEnchant(org.bukkit.enchantments.Enchantment.LURE, 1, true);
        int eff = x.ench("efficiency") + (int) (d.stat(Stat.MINING_SPEED) / 150);
        if (d.cat.tool() && eff > 0) im.addEnchant(org.bukkit.enchantments.Enchantment.DIG_SPEED, Math.min(10, eff), true);
        it.setItemMeta(im);
        return x.write(it);
    }

    /** Rebuild a SkyBlock item's name and lore from its data (after enchanting, reforging...). */
    public static ItemStack refresh(ItemStack it) {
        Inst x = Inst.of(it);
        if (x == null || get(x.id) == null) return it;
        return make(x, it.getAmount());
    }

    static String repeat(String s, int n) { StringBuilder b = new StringBuilder(); for (int i = 0; i < n; i++) b.append(s); return b.toString(); }

    /** Total stats an item gives (its own, reforge, hot potato books, enchant stats, stars). */
    public static Map<Stat, Double> stats(Inst x, ItemDef d) {
        Map<Stat, Double> m = new EnumMap<>(Stat.class);
        for (Map.Entry<Stat, Double> e : d.stats.entrySet()) m.merge(e.getKey(), e.getValue(), Double::sum);
        if (x.reforge != null) for (Map.Entry<Stat, Double> e : Reforges.stats(x.reforge, x.rarity()).entrySet()) m.merge(e.getKey(), e.getValue(), Double::sum);
        if (x.hpb > 0) {
            if (d.cat.weapon()) { m.merge(Stat.DAMAGE, 2.0 * x.hpb, Double::sum); m.merge(Stat.STRENGTH, 2.0 * x.hpb, Double::sum); }
            else if (d.cat.armor()) { m.merge(Stat.HEALTH, 4.0 * x.hpb, Double::sum); m.merge(Stat.DEFENSE, 2.0 * x.hpb, Double::sum); }
        }
        if (d.cat.armor()) {
            if (x.ench("protection") > 0) m.merge(Stat.DEFENSE, (double) Enchants.value("protection", x.ench("protection")), Double::sum);
            if (x.ench("growth") > 0) m.merge(Stat.HEALTH, (double) Enchants.value("growth", x.ench("growth")), Double::sum);
            if (x.ench("rejuvenate") > 0) m.merge(Stat.HEALTH_REGEN, (double) Enchants.value("rejuvenate", x.ench("rejuvenate")), Double::sum);
            if (x.ench("true_protection") > 0) m.merge(Stat.TRUE_DEFENSE, 5.0, Double::sum);
            if (x.ench("smarty_pants") > 0) m.merge(Stat.INTELLIGENCE, (double) Enchants.value("smarty_pants", x.ench("smarty_pants")), Double::sum);
            if (x.ench("sugar_rush") > 0) m.merge(Stat.SPEED, (double) Enchants.value("sugar_rush", x.ench("sugar_rush")), Double::sum);
        }
        if (x.ench("critical") > 0) m.merge(Stat.CRIT_DAMAGE, (double) Enchants.value("critical", x.ench("critical")), Double::sum);
        if (x.ench("fortune") > 0) m.merge(Stat.MINING_FORTUNE, (double) Enchants.value("fortune", x.ench("fortune")), Double::sum);
        if (x.ench("harvesting") > 0) m.merge(Stat.FARMING_FORTUNE, (double) Enchants.value("harvesting", x.ench("harvesting")), Double::sum);
        if (x.ench("cultivating") > 0) m.merge(Stat.FARMING_FORTUNE, (double) Enchants.value("cultivating", x.ench("cultivating")), Double::sum);
        if (x.ench("timber") > 0) m.merge(Stat.FORAGING_FORTUNE, (double) Enchants.value("timber", x.ench("timber")), Double::sum);
        if (x.ench("angler") > 0) m.merge(Stat.SEA_CREATURE_CHANCE, (double) x.ench("angler"), Double::sum);
        if (x.stars > 0) for (Map.Entry<Stat, Double> e : m.entrySet()) e.setValue(Math.round(e.getValue() * (1 + 0.1 * x.stars) * 10) / 10.0);
        return m;
    }

    private static List<String> lore(Inst x, ItemDef d) {
        List<String> l = new ArrayList<>();
        Rarity r = x.rarity();
        if (d.cat == Cat.PET) {
            PetType pt = PETS.get(d.pet);
            int lvl = petLevel(x.petXp, r);
            l.add(ChatColor.DARK_GRAY + U.title(pt.skill) + " Pet");
            l.add("");
            for (Map.Entry<Stat, Double> e : petStats(pt, r, lvl).entrySet()) l.add(e.getKey().line(e.getValue()));
            l.add("");
            l.addAll(U.wrap(d.desc, ChatColor.GOLD.toString()));
            l.add("");
            if (lvl < 100) {
                double need = petXpFor(lvl + 1, r) - petXpFor(lvl, r), have = x.petXp - petXpFor(lvl, r);
                l.add(ChatColor.GRAY + "Progress to Level " + (lvl + 1) + ": " + ChatColor.YELLOW + U.n(Math.max(0, have / need * 100)) + "%");
                l.add(ChatColor.GRAY + U.sh(have) + "/" + U.sh(need) + " XP");
            } else l.add(ChatColor.AQUA + "" + ChatColor.BOLD + "MAX LEVEL");
            l.add("");
            l.add(ChatColor.YELLOW + "Right click to add this pet to your pet menu!");
            l.add("");
            l.add(r.label() + " PET");
            return l;
        }
        if (d.cat.gear()) {
            Map<Stat, Double> base = new EnumMap<>(d.stats), ref = x.reforge != null ? Reforges.stats(x.reforge, r) : new EnumMap<>(Stat.class), all = stats(x, d);
            for (Stat s : Stat.values()) {
                double v = all.containsKey(s) ? all.get(s) : 0;
                if (v == 0) continue;
                String line = s.line(v);
                if (x.hpb > 0 && (s == Stat.DAMAGE || s == Stat.STRENGTH || s == Stat.HEALTH || s == Stat.DEFENSE) && v != (base.containsKey(s) ? base.get(s) : 0))
                    line += " " + ChatColor.YELLOW + "(+" + (s == Stat.HEALTH ? 4 * x.hpb : 2 * x.hpb) + ")";
                if (ref.containsKey(s)) line += " " + ChatColor.BLUE + "(" + (ref.get(s) >= 0 ? "+" : "") + U.n(ref.get(s)) + ")";
                l.add(line);
            }
            if (!l.isEmpty()) l.add("");
        }
        if (d.cat == Cat.BOOK) {
            l.add(ChatColor.BLUE + Enchants.ALL.get(d.ench).name + " " + U.roman(d.enchLvl));
            l.addAll(U.wrap(Enchants.describe(d.ench, d.enchLvl), ChatColor.GRAY.toString()));
            l.add("");
            l.add(ChatColor.GRAY + "Apply it to an item in an Anvil.");
            l.add("");
        }
        if (!x.ench.isEmpty()) {
            StringBuilder line = new StringBuilder();
            for (Map.Entry<String, Integer> e : x.ench.entrySet()) {
                Enchants.E en = Enchants.ALL.get(e.getKey());
                String s = (en == null ? e.getKey() : en.name) + " " + U.roman(e.getValue());
                if (line.length() + s.length() > 34 && line.length() > 0) { l.add(ChatColor.BLUE + line.toString()); line.setLength(0); }
                if (line.length() > 0) line.append(", ");
                line.append(s);
            }
            if (line.length() > 0) l.add(ChatColor.BLUE + line.toString());
            l.add("");
        }
        if (d.ability != null) {
            Ability a = d.ability;
            l.add(ChatColor.GOLD + "Ability: " + a.name + " " + ChatColor.YELLOW + ChatColor.BOLD + "RIGHT CLICK");
            String txt = a.kind.text.replace("%s", ChatColor.RED + U.n(a.power) + ChatColor.GRAY);   // not String.format: texts like "25% of it" have a bare %
            l.addAll(U.wrap(txt + " It " + a.el.effect + ".", ChatColor.GRAY.toString()));
            if (a.mana > 0) l.add(ChatColor.DARK_GRAY + "Mana Cost: " + ChatColor.DARK_AQUA + a.mana);
            if (a.cd >= 20) l.add(ChatColor.DARK_GRAY + "Cooldown: " + ChatColor.GREEN + (a.cd / 20) + "s");
            l.add("");
        }
        if (d.cat == Cat.MINION) {
            MinionType mt = MINIONS.get(d.minion);
            l.add(ChatColor.GRAY + "Time between actions: " + ChatColor.GREEN + U.n(minionDelay(mt, d.tier)) + "s");
            l.add(ChatColor.GRAY + "Max storage: " + ChatColor.YELLOW + (minionSlots(d.tier) * 64));
            l.add("");
        }
        if (d.desc != null) { l.addAll(U.wrap(d.desc, ChatColor.GRAY.toString())); l.add(""); }
        if (d.set != null && SETS.containsKey(d.set)) {
            SetB sb = SETS.get(d.set);
            l.add(ChatColor.GOLD + "Full Set Bonus: " + sb.name);
            l.addAll(U.wrap(sb.text, ChatColor.GRAY.toString()));
            l.add("");
        }
        if (d.dungeon) { l.add(ChatColor.DARK_GRAY + "Stronger inside dungeons; can be starred with essence."); l.add(""); }
        if (d.req != null) l.add(ChatColor.RED + "❣ Requires " + Reqs.label(d.req) + ".");
        String rl = r.label() + (d.dungeon ? " DUNGEON" : "") + (d.cat.label.isEmpty() ? "" : " " + d.cat.label);
        if (x.recomb) rl = r.color + "" + ChatColor.BOLD + ChatColor.MAGIC + "a" + ChatColor.RESET + " " + rl + " " + r.color + ChatColor.BOLD + ChatColor.MAGIC + "a";
        l.add(rl);
        return l;
    }
}
