package panes.sb;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.*;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Custom mobs: definitions, spawning, zone spawners, and boss abilities. */
public final class Mobs {
    private Mobs() {}

    public static final class Drop { final String id; final double chance; final int min, max; Drop(String id, double chance, int min, int max) { this.id = id; this.chance = chance; this.min = min; this.max = max; } }

    public static final class Def {
        public final String id, name; public final EntityType type; public final int level;
        public double hp, dmg; public final double def, xp, coins;   // hp and dmg are set by tune() from the power curve
        public final List<Drop> drops = new ArrayList<>();
        public String family;          // undead, arthropod, ender, cube, animal
        public String slayer;          // ZOMBIE / SPIDER / WOLF / ENDER: kills count towards that slayer quest
        public String[] abilities;     // boss abilities "name:args", each used every few seconds
        public boolean boss, baby;
        public Material helmet, chest, hand;
        public int size = 1;
        public String skill = "COMBAT";
        Def(String id, String name, EntityType type, int level, double hp, double dmg, double xp, double coins, double def) {
            this.id = id; this.name = name; this.type = type; this.level = level; this.hp = hp; this.dmg = dmg; this.xp = xp; this.coins = coins; this.def = def;
        }
        Def drop(String id, double chance, int min, int max) { drops.add(new Drop(id, chance, min, max)); return this; }
        Def fam(String f) { family = f; return this; }
        Def sl(String s) { slayer = s; return this; }
        Def gear(Material h, Material c, Material w) { helmet = h; chest = c; hand = w; return this; }
        Def boss(String... a) { boss = true; abilities = a; return this; }
    }

    public static final class Mob {
        public final Def d; public final LivingEntity e; public double hp, max;
        public final Map<UUID, Double> dmg = new HashMap<>();
        public UUID owner;                 // slayer bosses belong to one player
        public BossBar bar; public Spawner sp; public long spawned = System.currentTimeMillis(), shieldUntil;
        public final Map<String, Long> next = new HashMap<>();
        public String dungeon;             // dungeon run id
        public Runnable onDeath;
        public double dmgMult = 1;
        Mob(Def d, LivingEntity e, double max) { this.d = d; this.e = e; this.hp = max; this.max = max; }
    }

    public static final class Spawner {
        public final String zone, mob; public final Location c; public final double r; public final int max, every;
        int cd; final List<UUID> alive = new ArrayList<>();
        public Spawner(String zone, String mob, Location c, double r, int max, int every) { this.zone = zone; this.mob = mob; this.c = c; this.r = r; this.max = max; this.every = every; }
    }

    public static final Map<String, Def> DEFS = new LinkedHashMap<>();
    public static final Map<UUID, Mob> LIVE = new HashMap<>();
    public static final List<Spawner> SPAWNERS = new ArrayList<>();

    static Def def(String id, String name, EntityType t, int lvl, double hp, double dmg, double xp, double coins) {
        Def d = new Def(id, name, t, lvl, hp, dmg, xp, coins, 0);
        DEFS.put(id, d);
        return d;
    }
    static Def def(String id, String name, EntityType t, int lvl, double hp, double dmg, double xp, double coins, double defense) {
        Def d = new Def(id, name, t, lvl, hp, dmg, xp, coins, defense);
        DEFS.put(id, d);
        return d;
    }

    public static void load() {
        EntityType Z = EntityType.ZOMBIE, SK = EntityType.SKELETON, SP = EntityType.SPIDER, W = EntityType.WOLF;
        // farm animals
        def("chicken", "Chicken", EntityType.CHICKEN, 1, 40, 0, 3, 1).fam("animal").drop("RAW_CHICKEN", 1, 1, 2).drop("FEATHER", 0.8, 1, 2).skill = "FARMING";
        def("cow", "Cow", EntityType.COW, 1, 60, 0, 3, 1).fam("animal").drop("RAW_BEEF", 1, 1, 2).drop("LEATHER", 0.8, 1, 2).skill = "FARMING";
        def("pig", "Pig", EntityType.PIG, 1, 60, 0, 3, 1).fam("animal").drop("PORK", 1, 1, 2).skill = "FARMING";
        def("sheep", "Sheep", EntityType.SHEEP, 1, 60, 0, 3, 1).fam("animal").drop("MUTTON", 1, 1, 2).skill = "FARMING";
        def("rabbit", "Rabbit", EntityType.RABBIT, 1, 30, 0, 3, 1).fam("animal").drop("RABBIT", 1, 1, 1).drop("RABBIT_FOOT", 0.3, 1, 1).drop("RABBIT_HIDE", 0.5, 1, 1).skill = "FARMING";
        // graveyard
        def("zombie", "Zombie", Z, 1, 100, 20, 6, 1).fam("undead").sl("ZOMBIE").drop("ROTTEN_FLESH", 1, 1, 3).drop("GRAVE_DUST", 0.1, 1, 1).drop("POTATO_ITEM", 0.05, 1, 1);
        def("zombie_villager", "Zombie Villager", EntityType.ZOMBIE_VILLAGER, 1, 120, 24, 7, 1).fam("undead").sl("ZOMBIE").drop("ROTTEN_FLESH", 1, 1, 3).drop("GRAVE_DUST", 0.12, 1, 1);
        def("crypt_ghoul", "Crypt Ghoul", Z, 30, 2000, 350, 32, 13).fam("undead").sl("ZOMBIE").gear(Material.CHAINMAIL_HELMET, Material.CHAINMAIL_CHESTPLATE, Material.IRON_SWORD)
                .drop("ROTTEN_FLESH", 1, 2, 4).drop("GRAVE_DUST", 0.4, 1, 2).drop("BOOK_SMITE_4", 0.01, 1, 1).drop("ANCIENT_COIN", 0.01, 1, 1);
        def("grave_lord", "Grave Lord", Z, 60, 60000, 600, 400, 500, 50).fam("undead").gear(Material.GOLD_HELMET, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_SWORD)
                .boss("summon:crypt_ghoul:3", "slam:6:1.5", "heal:5")
                .drop("GRAVE_DUST", 1, 8, 16).drop("BOOK_SMITE_6", 0.08, 1, 1).drop("GRAVEWALKER_KATANA", 0.02, 1, 1).drop("PET_ZOMBIE_EPIC", 0.01, 1, 1);
        // spider's den
        def("splitter_spider", "Splitter Spider", SP, 2, 180, 30, 9, 3).fam("arthropod").sl("SPIDER").drop("STRING", 1, 1, 3).drop("SPIDER_EYE", 0.4, 1, 1);
        def("dasher_spider", "Dasher Spider", SP, 4, 160, 55, 10, 4).fam("arthropod").sl("SPIDER").drop("STRING", 1, 1, 2).drop("SPIDER_EYE", 0.5, 1, 1);
        def("weaver_spider", "Weaver Spider", SP, 3, 160, 35, 9, 3).fam("arthropod").sl("SPIDER").drop("STRING", 1, 2, 4);
        def("cave_spider", "Cave Spider", EntityType.CAVE_SPIDER, 5, 140, 40, 8, 3).fam("arthropod").sl("SPIDER").drop("SPIDER_EYE", 1, 1, 2);
        def("gravel_skeleton", "Gravel Skeleton", SK, 2, 100, 18, 8, 2).fam("undead").drop("BONE", 1, 1, 3).drop("GRAVEL", 0.5, 1, 2);
        def("brood_queen", "Brood Queen", SP, 40, 40000, 300, 300, 400, 30).fam("arthropod").boss("summon:cave_spider:4", "web", "leap", "slam:5:1.2")
                .drop("SPIDER_SILK", 1, 2, 5).drop("TOXIC_VENOM", 0.15, 1, 1).drop("BOOK_BANE_6", 0.1, 1, 1).drop("PET_SPIDER_EPIC", 0.01, 1, 1).drop("PET_SPIDER_LEGENDARY", 0.002, 1, 1);
        // howling woods
        def("howling_wolf", "Howling Wolf", W, 10, 700, 150, 15, 6).fam("animal").sl("WOLF").drop("BONE", 1, 1, 3).drop("WOLF_TOOTH", 0.05, 1, 1);
        def("pack_spirit", "Pack Spirit", W, 20, 2000, 250, 30, 12).fam("animal").sl("WOLF").drop("BONE", 1, 2, 4).drop("WOLF_TOOTH", 0.1, 1, 1);
        def("old_wolf", "Old Wolf", W, 50, 15000, 800, 200, 100, 20).fam("animal").sl("WOLF").drop("WOLF_TOOTH", 0.6, 1, 3).drop("PET_WOLF_RARE", 0.02, 1, 1).drop("BOOK_CRITICAL_5", 0.05, 1, 1);
        def("alpha_wolf", "Alpha Wolf", W, 75, 120000, 900, 800, 1000, 40).fam("animal").boss("summon:pack_spirit:3", "leap", "slam:6:1.3")
                .drop("WOLF_TOOTH", 1, 5, 10).drop("GOLDEN_FANG", 0.2, 1, 1).drop("PET_WOLF_EPIC", 0.05, 1, 1).drop("PET_WOLF_LEGENDARY", 0.01, 1, 1);
        // mines
        def("sneaky_creeper", "Sneaky Creeper", EntityType.CREEPER, 3, 120, 80, 8, 2).fam("cube").drop("SULPHUR", 1, 1, 3);
        def("lapis_zombie", "Lapis Zombie", Z, 7, 200, 50, 12, 4).fam("undead").sl("ZOMBIE").gear(Material.LEATHER_HELMET, Material.LEATHER_CHESTPLATE, null).drop("ROTTEN_FLESH", 1, 1, 2).drop("INK_SACK:4", 0.5, 2, 6);
        def("redstone_pigman", "Redstone Pigman", EntityType.PIG_ZOMBIE, 10, 250, 75, 13, 4).fam("undead").drop("REDSTONE", 0.8, 2, 6).drop("GOLD_INGOT", 0.3, 1, 2);
        def("emerald_slime", "Emerald Slime", EntityType.SLIME, 15, 150, 150, 15, 6).fam("cube").drop("SLIME_BALL", 1, 1, 3).drop("EMERALD", 0.5, 1, 2);
        def("diamond_zombie", "Diamond Zombie", Z, 20, 300, 250, 20, 8).fam("undead").sl("ZOMBIE").gear(Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_SWORD).drop("ROTTEN_FLESH", 1, 1, 3).drop("DIAMOND", 0.3, 1, 2).drop("STARFALL", 0.05, 1, 1);
        def("diamond_skeleton", "Diamond Skeleton", SK, 20, 300, 200, 20, 8).fam("undead").gear(Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE, Material.BOW).drop("BONE", 1, 1, 3).drop("DIAMOND", 0.3, 1, 2).drop("TITANIUM_SHARD", 0.01, 1, 1);
        // blazing fortress
        def("blaze", "Blaze", EntityType.BLAZE, 12, 2400, 230, 30, 10).drop("BLAZE_ROD", 1, 1, 2).drop("EMBER_CORE", 0.03, 1, 1);
        def("magma_cube", "Magma Cube", EntityType.MAGMA_CUBE, 10, 1600, 175, 25, 8).fam("cube").drop("MAGMA_CREAM", 1, 1, 2);
        def("ghast", "Ghast", EntityType.GHAST, 17, 2500, 260, 30, 10).drop("GHAST_TEAR", 1, 1, 2);
        def("wither_skeleton", "Wither Skeleton", EntityType.WITHER_SKELETON, 35, 5000, 400, 40, 15).fam("undead").gear(null, null, Material.STONE_SWORD).drop("COAL", 1, 1, 3).drop("BLIGHTED_BONE", 0.05, 1, 1);
        def("magma_warden", "Magma Warden", EntityType.MAGMA_CUBE, 80, 250000, 1200, 1500, 2000, 60).fam("cube").boss("fireball", "slam:7:1.5", "summon:magma_cube:3", "leap")
                .drop("MAGMA_CREAM", 1, 16, 32).drop("MAGMA_HEART", 0.25, 1, 1).drop("EMBER_CORE", 1, 2, 5).drop("PET_MAGMA_CUBE_LEGENDARY", 0.01, 1, 1).drop("STONE_FABLED", 0.03, 1, 1);
        DEFS.get("magma_warden").size = 6;
        // the end
        def("enderman", "Enderman", EntityType.ENDERMAN, 42, 4500, 500, 40, 15).fam("ender").sl("ENDER").drop("ENDER_PEARL", 1, 1, 3).drop("VOID_SHARD", 0.08, 1, 1).drop("SUMMONING_EYE", 0.01, 1, 1);
        def("void_acolyte", "Void Acolyte", EntityType.ENDERMAN, 55, 13000, 1250, 60, 25).fam("ender").sl("ENDER").drop("ENDER_PEARL", 1, 2, 4).drop("VOID_SHARD", 0.2, 1, 2).drop("SUMMONING_EYE", 0.02, 1, 1).drop("NULL_SPHERE", 0.02, 1, 1);
        def("endermite", "Endermite", EntityType.ENDERMITE, 37, 2000, 400, 30, 10).fam("ender").drop("ENDER_STONE", 1, 1, 4);
        def("obsidian_defender", "Obsidian Defender", EntityType.WITHER_SKELETON, 55, 10000, 1000, 50, 20, 30).fam("undead").gear(null, null, Material.STONE_SWORD).drop("OBSIDIAN", 1, 2, 6);
        def("void_dragon", "Void Dragon", EntityType.ENDER_DRAGON, 100, 600000, 1500, 5000, 0, 50).fam("ender").boss("fireball", "lightning:4", "slam:8:2", "summon:void_acolyte:2")
                .drop("DRAGON_SCALE", 1, 6, 12).drop("DRAGON_CLAW", 0.25, 1, 1).drop("DRAGON_HORN", 0.15, 1, 1).drop("DRACONIC_ESSENCE", 0.3, 1, 2).drop("PET_DRAGON_EPIC", 0.02, 1, 1).drop("PET_DRAGON_LEGENDARY", 0.005, 1, 1);
        // sea creatures (from fishing)
        def("squid", "Squid", EntityType.SQUID, 1, 120, 0, 10, 3).drop("INK_SACK", 1, 1, 3).skill = "FISHING";
        def("sea_walker", "Sea Walker", Z, 4, 1500, 100, 40, 10).fam("undead").drop("ROTTEN_FLESH", 1, 2, 4).drop("RAW_FISH", 1, 1, 3).skill = "FISHING";
        def("night_squid", "Night Squid", EntityType.SQUID, 6, 2000, 0, 50, 12).drop("INK_SACK", 1, 3, 6).drop("ABYSSAL_INK", 0.02, 1, 1).skill = "FISHING";
        def("sea_guardian", "Sea Guardian", EntityType.GUARDIAN, 10, 5000, 250, 80, 15).drop("PRISMARINE_SHARD", 1, 2, 4).drop("PRISMARINE_CRYSTALS", 1, 1, 3).skill = "FISHING";
        def("sea_witch", "Sea Witch", EntityType.WITCH, 15, 2500, 300, 90, 18).drop("RAW_FISH:3", 1, 1, 3).drop("SPONGE", 0.3, 1, 1).skill = "FISHING";
        def("sea_archer", "Sea Archer", SK, 15, 3000, 250, 90, 18).fam("undead").drop("BONE", 1, 2, 4).drop("SPONGE", 0.2, 1, 1).skill = "FISHING";
        def("great_white_shark", "Great White Shark", EntityType.GUARDIAN, 60, 60000, 900, 500, 200, 20).drop("SHARK_FIN", 1, 1, 3).drop("TIDAL_PEARL", 0.04, 1, 1).skill = "FISHING";
        def("sea_serpent", "Sea Serpent", EntityType.ELDER_GUARDIAN, 80, 150000, 1200, 1500, 500, 40).boss("slam:6:1.2", "summon:sea_guardian:2")
                .drop("SERPENT_SCALE", 1, 2, 5).drop("TIDAL_PEARL", 0.2, 1, 1).drop("PET_ELDER_GUARDIAN_EPIC", 0.02, 1, 1).drop("PET_SQUID_LEGENDARY", 0.01, 1, 1).skill = "FISHING";
        // slayer bosses (tiers 1-4)
        double[][] rev = {{500, 15}, {20000, 50}, {400000, 120}, {1500000, 400}}, tar = {{750, 35}, {30000, 110}, {900000, 400}, {2400000, 700}},
                sv = {{2000, 60}, {40000, 200}, {750000, 450}, {2000000, 1100}}, vg = {{150000, 1200}, {900000, 2500}, {3000000, 4000}, {8000000, 6000}};
        for (int t = 1; t <= 4; t++) {
            def("revenant_" + t, "Revenant Horror", Z, new int[]{10, 60, 180, 400}[t - 1], rev[t - 1][0], rev[t - 1][1], 0, 0, t * 20).fam("undead")
                    .gear(Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_HOE).boss(t >= 2 ? new String[]{"lifedrain", "summon:zombie:" + t, "slam:4:1"} : new String[]{"lifedrain"})
                    .drop("REVENANT_FLESH", 1, t * 2, t * 6).drop("FOUL_FLESH", t >= 2 ? 0.2 * t : 0, 1, 2).drop("UNDEAD_CATALYST", t >= 3 ? 0.02 * t : 0, 1, 1)
                    .drop("BOOK_SMITE_7", t >= 3 ? 0.02 : 0, 1, 1).drop("STONE_WITHERED", t >= 4 ? 0.02 : 0, 1, 1).drop("PET_ZOMBIE_LEGENDARY", t >= 4 ? 0.005 : 0, 1, 1);
            def("tarantula_" + t, "Tarantula Broodfather", SP, new int[]{50, 140, 280, 500}[t - 1], tar[t - 1][0], tar[t - 1][1], 0, 0, t * 15).fam("arthropod")
                    .boss(t >= 2 ? new String[]{"leap", "web", "summon:cave_spider:" + t} : new String[]{"leap"})
                    .drop("TARANTULA_WEB", 1, t * 2, t * 6).drop("TOXIC_VENOM", t >= 2 ? 0.1 * t : 0, 1, 1).drop("BOOK_BANE_7", t >= 3 ? 0.03 : 0, 1, 1).drop("PET_SPIDER_LEGENDARY", t >= 4 ? 0.008 : 0, 1, 1);
            def("sven_" + t, "Sven Packmaster", W, new int[]{60, 200, 380, 600}[t - 1], sv[t - 1][0], sv[t - 1][1], 0, 0, t * 25).fam("animal")
                    .boss(t >= 2 ? new String[]{"pups:" + (t + 1), "leap", "slam:4:1"} : new String[]{"leap"})
                    .drop("WOLF_TOOTH", 1, t * 2, t * 6).drop("GOLDEN_FANG", t >= 2 ? 0.08 * t : 0, 1, 1).drop("FERAL_PELT", t >= 3 ? 0.02 * t : 0, 1, 1).drop("PET_WOLF_LEGENDARY", t >= 4 ? 0.01 : 0, 1, 1);
            def("voidgloom_" + t, "Voidgloom Seraph", EntityType.ENDERMAN, new int[]{190, 340, 500, 700}[t - 1], vg[t - 1][0], vg[t - 1][1], 0, 0, t * 30).fam("ender")
                    .boss(t >= 2 ? new String[]{"teleport", "shield:6", "lightning:" + t, "summon:void_acolyte:" + (t - 1)} : new String[]{"teleport", "shield:4"})
                    .drop("NULL_SPHERE", 1, t * 2, t * 6).drop("NULL_OVOID", 0.08 * t, 1, 1).drop("VOID_CRYSTAL", t >= 3 ? 0.01 * t : 0, 1, 1).drop("PET_ENDERMAN_LEGENDARY", t >= 4 ? 0.006 : 0, 1, 1);
        }
        for (Def d : DEFS.values()) {
            if (d.id.startsWith("revenant")) d.slayer = null;
            d.drops.removeIf(x -> x.chance <= 0);
        }
        balance();
    }

    // ---------------------------------------------------------------- balance

    /**
     * How strong a player is at each gear tier (1-10): melee damage per second and effective health (Health x (1 + Defense/100)),
     * for a player with that tier's best regular weapon, a full set of that tier's armour, and skills to match
     * (Combat about 4 per tier, other skills about 3). Worked out from the item data; reforges, enchants other than
     * Sharpness, talismans, pets and potions aren't counted, so a geared player is somewhat stronger than this.
     */
    static final double[] DPS = {149, 325, 570, 990, 1532, 2272, 3170, 4374, 5804, 6953};
    static final double[] EHP = {200, 292, 399, 522, 661, 816, 987, 1161, 1349, 1551};
    static double curve(double[] a, double t) {
        t = Math.max(1, Math.min(10, t));
        int i = (int) Math.floor(t);
        if (i >= 10) return a[9];
        return a[i - 1] * Math.pow(a[i] / a[i - 1], t - i);
    }
    public static double dpsAt(double tier) { return curve(DPS, tier); }
    public static double ehpAt(double tier) { return curve(EHP, tier); }
    static double nice(double v) { if (v < 100) return Math.round(v); double p = Math.pow(10, Math.floor(Math.log10(v)) - 1); return Math.round(v / p) * p; }

    /** Set a mob's Health and damage for players on gear tier {@code tier}: dies in about {@code ttk} seconds, kills in about {@code hits} hits. */
    static void tune(String id, double tier, double ttk, double hits) {
        Def d = DEFS.get(id);
        if (d == null) return;
        d.hp = nice(ttk * dpsAt(tier) / (1 + d.def / 100));
        if (d.dmg > 0) d.dmg = nice(ehpAt(tier) / hits);
    }

    static void balance() {
        // Graveyard and Spider's Den: tier 1-2 gear. Elites take a few seconds; zone bosses about a minute solo.
        tune("zombie", 1, 0.7, 10); tune("zombie_villager", 1, 0.8, 9); tune("crypt_ghoul", 3, 4, 7); tune("grave_lord", 4, 60, 5);
        tune("splitter_spider", 1.5, 1.2, 10); tune("dasher_spider", 1.8, 1, 8); tune("weaver_spider", 1.5, 1.1, 10); tune("cave_spider", 2, 0.8, 10);
        tune("gravel_skeleton", 1, 0.8, 12); tune("brood_queen", 3, 60, 5);
        // Howling Woods (Combat 5)
        tune("howling_wolf", 3, 1.5, 10); tune("pack_spirit", 4, 2, 9); tune("old_wolf", 5, 6, 7); tune("alpha_wolf", 6, 60, 5);
        // mines
        tune("sneaky_creeper", 1, 0.8, 4); tune("lapis_zombie", 2, 1, 10); tune("redstone_pigman", 2.5, 1.2, 10); tune("emerald_slime", 3, 1.2, 10);
        tune("diamond_zombie", 4, 1.5, 9); tune("diamond_skeleton", 4, 1.5, 11);
        // Blazing Fortress (Combat 10)
        tune("blaze", 5, 2, 12); tune("magma_cube", 5, 1.5, 10); tune("ghast", 5, 2, 10); tune("wither_skeleton", 6, 2, 9); tune("magma_warden", 7, 60, 5);
        // The End (Combat 12). The dragon is a group fight: about 4 minutes solo on tier 9 gear, a minute with four players.
        tune("enderman", 7, 2, 10); tune("void_acolyte", 8, 2.5, 9); tune("endermite", 6.5, 1, 12); tune("obsidian_defender", 8, 3, 9); tune("void_dragon", 9, 240, 4);
        // sea creatures
        tune("squid", 1, 0.8, 1); tune("night_squid", 2.5, 1.5, 1); tune("sea_walker", 2, 1.5, 10); tune("sea_guardian", 3.5, 2, 10);
        tune("sea_witch", 4, 1.5, 10); tune("sea_archer", 4, 1.5, 11); tune("great_white_shark", 6, 8, 6); tune("sea_serpent", 7, 60, 5);
        // slayer bosses: tiers I-IV take about 15 / 30 / 45 / 60 seconds on the gear their tier expects
        double[] ttk = {15, 30, 45, 60}, hits = {8, 7, 6, 5};
        double[][] gear = {{2, 4, 6, 8}, {3, 5, 7, 8.5}, {4, 6, 8, 9}, {7, 8, 9, 10}};
        String[] boss = {"revenant_", "tarantula_", "sven_", "voidgloom_"};
        for (int b = 0; b < 4; b++) for (int t = 1; t <= 4; t++) tune(boss[b] + t, gear[b][t - 1], ttk[t - 1], hits[t - 1]);
    }

    // ---------------------------------------------------------------- spawning

    @SuppressWarnings("deprecation")
    public static Mob spawn(Def d, Location l, double hpMult, double dmgMult) {
        LivingEntity e = (LivingEntity) l.getWorld().spawnEntity(l, d.type);
        double max = Math.round(d.hp * hpMult);
        Mob m = new Mob(d, e, max);
        m.dmgMult = dmgMult;
        try { e.getAttribute(Attribute.GENERIC_MAX_HEALTH).setBaseValue(1024); e.setHealth(1024); } catch (Exception ignored) {}
        e.setRemoveWhenFarAway(false);
        e.setCanPickupItems(false);
        e.addScoreboardTag("sbmob");
        EntityEquipment eq = e.getEquipment();
        if (eq != null) {
            if (d.helmet != null) eq.setHelmet(new ItemStack(d.helmet));
            if (d.chest != null) eq.setChestplate(new ItemStack(d.chest));
            if (d.hand != null) eq.setItemInMainHand(new ItemStack(d.hand));
            eq.setHelmetDropChance(0); eq.setChestplateDropChance(0); eq.setItemInMainHandDropChance(0);
            if (d.type == EntityType.ZOMBIE || d.type == EntityType.SKELETON) if (eq.getHelmet() == null || eq.getHelmet().getType() == Material.AIR) eq.setHelmet(new ItemStack(Material.STONE_BUTTON));
        }
        if (e instanceof Zombie) ((Zombie) e).setBaby(false);
        if (e instanceof Slime) ((Slime) e).setSize(d.boss ? d.size : 2 + U.R.nextInt(2));
        if (e instanceof Wolf) ((Wolf) e).setAngry(true);
        if (e instanceof PigZombie) ((PigZombie) e).setAngry(true);
        if (e instanceof Ageable && !(e instanceof Zombie)) ((Ageable) e).setAdult();
        if (d.boss) {
            m.bar = Bukkit.createBossBar(ChatColor.RED + d.name, BarColor.RED, BarStyle.SEGMENTED_10);
            e.setGlowing(false);
        }
        LIVE.put(e.getUniqueId(), m);
        name(m);
        return m;
    }

    public static Mob spawn(String id, Location l) { Def d = DEFS.get(id); return d == null ? null : spawn(d, l, 1, 1); }

    public static void name(Mob m) {
        String hp = U.sh(Math.max(0, m.hp)), max = U.sh(m.max);
        String n = ChatColor.DARK_GRAY + "[" + ChatColor.GRAY + "Lv" + m.d.level + ChatColor.DARK_GRAY + "] " + (m.d.boss ? ChatColor.RED : m.d.family != null && m.d.family.equals("animal") && m.d.dmg == 0 ? ChatColor.GREEN : ChatColor.RED) + m.d.name + " "
                + (m.hp / m.max > 0.5 ? ChatColor.GREEN : m.hp / m.max > 0.25 ? ChatColor.YELLOW : ChatColor.RED) + hp + ChatColor.WHITE + "/" + ChatColor.GREEN + max + ChatColor.RED + "❤";
        if (m.shieldUntil > System.currentTimeMillis()) n += ChatColor.LIGHT_PURPLE + " ✦SHIELD";
        m.e.setCustomName(n);
        m.e.setCustomNameVisible(true);
        if (m.bar != null) m.bar.setProgress(Math.max(0, Math.min(1, m.hp / m.max)));
    }

    public static Mob get(Entity e) {
        if (e instanceof ComplexEntityPart) e = ((ComplexEntityPart) e).getParent();
        return e == null ? null : LIVE.get(e.getUniqueId());
    }

    public static void remove(Mob m) {
        LIVE.remove(m.e.getUniqueId());
        if (m.bar != null) m.bar.removeAll();
        if (m.sp != null) m.sp.alive.remove(m.e.getUniqueId());
        if (!m.e.isDead()) m.e.remove();
    }

    /** Find a standing spot near c (within r), or null. */
    public static Location ground(Location c, double r) {
        World w = c.getWorld();
        for (int tries = 0; tries < 8; tries++) {
            double a = U.R.nextDouble() * Math.PI * 2, d = Math.sqrt(U.R.nextDouble()) * r;
            int x = (int) Math.floor(c.getX() + Math.cos(a) * d), z = (int) Math.floor(c.getZ() + Math.sin(a) * d);
            int up = Dungeons.isDungeonWorld(w) ? 3 : World2.scanUp(c), down = up == 3 ? 3 : 10;
            for (int y = (int) c.getY() + up; y >= c.getY() - down; y--) {
                Material b = w.getBlockAt(x, y, z).getType(), a1 = w.getBlockAt(x, y + 1, z).getType(), a2 = w.getBlockAt(x, y + 2, z).getType();
                if (b == Material.LEAVES || b == Material.LEAVES_2 || b == Material.LOG || b == Material.LOG_2 || b == Material.BEDROCK) continue;
                if (b.isSolid() && !a1.isSolid() && !a2.isSolid() && a1 != Material.WATER && a1 != Material.STATIONARY_WATER && a1 != Material.LAVA && a1 != Material.STATIONARY_LAVA)
                    return new Location(w, x + 0.5, y + 1, z + 0.5, U.R.nextFloat() * 360, 0);
            }
        }
        return null;
    }

    static int tick;
    public static void tick() {
        tick++;
        // zone spawners
        for (Spawner s : SPAWNERS) {
            s.alive.removeIf(u -> !LIVE.containsKey(u));
            if (s.alive.size() >= s.max || --s.cd > 0) continue;
            boolean near = false;
            for (Player p : s.c.getWorld().getPlayers()) if (p.getLocation().distanceSquared(s.c) < 60 * 60) { near = true; break; }
            if (!near) continue;
            s.cd = s.every;
            Location l = ground(s.c, s.r);
            if (l == null) continue;
            Mob m = spawn(DEFS.get(s.mob), l, 1, 1);
            m.sp = s;
            s.alive.add(m.e.getUniqueId());
        }
        // aggro, cleanup, bosses
        long now = System.currentTimeMillis();
        for (Iterator<Mob> it = new ArrayList<>(LIVE.values()).iterator(); it.hasNext(); ) {
            Mob m = it.next();
            if (m.e.isDead() || !m.e.isValid()) { remove(m); continue; }
            if (m.d.dmg > 0 && m.e instanceof Creature && ((Creature) m.e).getTarget() == null) {
                Player t = nearest(m.e.getLocation(), m.d.boss ? 30 : 14);
                if (t != null) ((Creature) m.e).setTarget(t);
            }
            if (m.sp != null && m.e.getLocation().distanceSquared(m.sp.c) > (m.sp.r + 25) * (m.sp.r + 25)) m.e.teleport(m.sp.c);
            if (m.owner != null) {
                Player o = Bukkit.getPlayer(m.owner);
                if (o == null || now - m.spawned > 4 * 60_000 || !o.getWorld().equals(m.e.getWorld())) { Slayers.failed(m); remove(m); continue; }
            }
            if (m.bar != null) {
                for (Player p : m.e.getWorld().getPlayers()) {
                    boolean in = p.getLocation().distanceSquared(m.e.getLocation()) < 50 * 50;
                    if (in && !m.bar.getPlayers().contains(p)) m.bar.addPlayer(p);
                    if (!in && m.bar.getPlayers().contains(p)) m.bar.removePlayer(p);
                }
            }
            if (m.d.abilities != null && tick % 2 == 0) boss(m, now);
        }
    }

    public static Player nearest(Location l, double r) {
        Player best = null; double bd = r * r;
        for (Player p : l.getWorld().getPlayers()) {
            if (p.getGameMode() == org.bukkit.GameMode.SPECTATOR || p.getGameMode() == org.bukkit.GameMode.CREATIVE) continue;
            double d = p.getLocation().distanceSquared(l);
            if (d < bd) { bd = d; best = p; }
        }
        return best;
    }

    static List<Player> near(Location l, double r) {
        List<Player> out = new ArrayList<>();
        for (Player p : l.getWorld().getPlayers()) if (p.getGameMode() != org.bukkit.GameMode.SPECTATOR && p.getLocation().distanceSquared(l) < r * r) out.add(p);
        return out;
    }

    private static void boss(Mob m, long now) {
        Location l = m.e.getLocation();
        Player t = nearest(l, 40);
        if (t == null) return;
        int i = 0;
        for (String a : m.d.abilities) {
            i++;
            String key = a.split(":")[0];
            Long nx = m.next.get(a);
            if (nx == null) { m.next.put(a, now + 3000 + i * 2500); continue; }
            if (now < nx) continue;
            m.next.put(a, now + 6000 + U.R.nextInt(5000));
            String[] p = a.split(":");
            double dmg = m.d.dmg * m.dmgMult;
            switch (key) {
                case "summon": {
                    Def d = DEFS.get(p[1]);
                    int n = Integer.parseInt(p[2]), alive = 0;
                    for (Mob o : LIVE.values()) if (o.d == d && o.e.getWorld() == l.getWorld() && o.e.getLocation().distanceSquared(l) < 30 * 30) alive++;
                    if (alive >= n * 2) break;   // don't let adds pile up
                    for (int k = 0; k < n; k++) {
                        Location sl = ground(l, 4);
                        if (sl == null) sl = l;
                        Mob s = spawn(d, sl, 1, 1);
                        s.dungeon = m.dungeon;
                        s.e.getWorld().spawnParticle(Particle.SMOKE_LARGE, sl, 10, 0.3, 0.5, 0.3, 0.02);
                    }
                    say(m, "summons help!");
                    break;
                }
                case "pups": {
                    int n = Integer.parseInt(p[1]);
                    for (int k = 0; k < n; k++) {
                        Mob s = spawn(new Def("pup", "Sven Pup", EntityType.WOLF, 1, m.max * 0.02, m.d.dmg * 0.3, 0, 0, 0), l, 1, 1);
                        if (s.e instanceof Wolf) ((Wolf) s.e).setTarget(t);
                    }
                    say(m, "calls its pups!");
                    break;
                }
                case "slam": {
                    double r = Double.parseDouble(p[1]), k = Double.parseDouble(p[2]);
                    l.getWorld().spawnParticle(Particle.EXPLOSION_LARGE, l, 6, r / 2, 0.5, r / 2, 0);
                    l.getWorld().playSound(l, Sound.ENTITY_GENERIC_EXPLODE, 1, 0.8f);
                    for (Player pl : near(l, r)) { Combat.hurt(pl, dmg * k, m, false); pl.setVelocity(pl.getVelocity().add(new Vector(0, 0.9, 0))); }
                    break;
                }
                case "leap": {
                    Vector v = t.getLocation().toVector().subtract(l.toVector());
                    if (v.lengthSquared() > 1) m.e.setVelocity(v.normalize().multiply(1.2).setY(0.6));
                    break;
                }
                case "web":
                    for (Player pl : near(l, 12)) { pl.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, 80, 2)); pl.sendMessage(ChatColor.RED + m.d.name + " webs you!"); }
                    break;
                case "heal":
                    m.hp = Math.min(m.max, m.hp + m.max * Double.parseDouble(p[1]) / 100);
                    l.getWorld().spawnParticle(Particle.HEART, l.clone().add(0, 2, 0), 8, 0.5, 0.5, 0.5, 0);
                    name(m);
                    break;
                case "shield":
                    m.shieldUntil = now + Long.parseLong(p[1]) * 1000;
                    say(m, "raises a shield! Hits do 75% less for a few seconds.");
                    break;
                case "fireball":
                    for (Player pl : near(l, 30)) {
                        Location from = l.clone().add(0, m.d.type == EntityType.ENDER_DRAGON ? 0 : 1.5, 0);
                        Vector dir = pl.getEyeLocation().toVector().subtract(from.toVector()).normalize();
                        SmallFireball f = l.getWorld().spawn(from.add(dir.clone().multiply(2)), SmallFireball.class);
                        f.setDirection(dir); f.setShooter(m.e); f.setIsIncendiary(false);
                        f.addScoreboardTag("sbfire");
                    }
                    break;
                case "lightning": {
                    int n = Integer.parseInt(p[1]);
                    List<Player> ps = near(l, 40);
                    java.util.Collections.shuffle(ps);
                    for (int k = 0; k < n && k < ps.size(); k++) {   // one strike per player, so a solo player isn't hit n times
                        Player pl = ps.get(k);
                        pl.getWorld().strikeLightningEffect(pl.getLocation());
                        Combat.hurt(pl, dmg * 0.8, m, false);
                    }
                    break;
                }
                case "teleport": {
                    Location behind = t.getLocation().clone().subtract(t.getLocation().getDirection().setY(0).normalize().multiply(2));
                    if (!behind.getBlock().getType().isSolid()) { m.e.teleport(behind); l.getWorld().playSound(behind, Sound.ENTITY_ENDERMEN_TELEPORT, 1, 1); }
                    break;
                }
                case "lifedrain":
                    if (t.getLocation().distanceSquared(l) < 64) {
                        Combat.hurt(t, dmg * 0.5, m, true);
                        m.hp = Math.min(m.max, m.hp + dmg * 2);
                        name(m);
                        t.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, t.getLocation().add(0, 1, 0), 6, 0.3, 0.5, 0.3, 0);
                    }
                    break;
                case "pull":
                    for (Player pl : near(l, 15)) pl.setVelocity(l.toVector().subtract(pl.getLocation().toVector()).normalize().multiply(1.2).setY(0.3));
                    break;
            }
        }
    }

    static void say(Mob m, String s) {
        for (Player p : near(m.e.getLocation(), 40)) p.sendMessage(ChatColor.RED + "" + ChatColor.BOLD + m.d.name + ChatColor.RED + " " + s);
    }
}
