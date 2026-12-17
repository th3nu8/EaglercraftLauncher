package panes.sb;

import org.bukkit.Material;
import org.bukkit.entity.EntityType;

import java.util.EnumMap;
import java.util.Map;

/** One kind of SkyBlock item. Instances carry extra data (reforge, enchants, stars, pet XP) in their NBT. */
public final class ItemDef {
    public enum Cat {
        SWORD("SWORD"), BOW("BOW"), WAND("WAND"), HELMET("HELMET"), CHESTPLATE("CHESTPLATE"), LEGGINGS("LEGGINGS"), BOOTS("BOOTS"),
        PICKAXE("PICKAXE"), DRILL("DRILL"), AXE("AXE"), HOE("HOE"), SHOVEL("SHOVEL"), ROD("FISHING ROD"),
        ACCESSORY("ACCESSORY"), MATERIAL(""), MINION("MINION"), PET("PET"), BOOK("BOOK"), STONE("REFORGE STONE"),
        CONSUMABLE("CONSUMABLE"), POTION("POTION"), MISC(""), UPGRADE("MINION UPGRADE"), FUEL("MINION FUEL");
        public final String label;
        Cat(String l) { label = l; }
        public boolean weapon() { return this == SWORD || this == BOW || this == WAND; }
        public boolean armor() { return this == HELMET || this == CHESTPLATE || this == LEGGINGS || this == BOOTS; }
        public boolean tool() { return this == PICKAXE || this == DRILL || this == AXE || this == HOE || this == SHOVEL || this == ROD; }
        public boolean gear() { return weapon() || armor() || tool() || this == ACCESSORY; }
        public boolean stackable() { return !gear() && this != PET && this != MINION; }
    }

    public final String id;
    public String name;
    public Material mat;
    public short data;
    public Rarity rarity = Rarity.COMMON;
    public Cat cat = Cat.MATERIAL;
    public final Map<Stat, Double> stats = new EnumMap<>(Stat.class);
    public String desc;            // grey description under the stats
    public Ability ability;
    public long price;             // NPC sell price
    public boolean glow;
    public int color = -1;         // leather armour colour
    public String set;             // armour set id
    public String family;          // accessory family (only the best of a family counts)
    public String req;             // e.g. "COMBAT:12", "SLAYER_ZOMBIE:3", "CATACOMBS:5"
    public boolean dungeon;        // can be starred, and is stronger inside dungeons
    public EntityType egg;         // spawn-egg icon (pets)
    public String minion; public int tier;   // minions
    public String pet;             // pets
    public String ench; public int enchLvl;  // enchanted books
    public String reforge;         // reforge stones
    public String vanilla;         // the vanilla item this counts as, for base resources
    public String collection;      // collection it belongs to (base resources and their enchanted forms count towards it)
    public int collAmount = 1;     // how many base items one of these is worth

    public ItemDef(String id, String name, Material mat, int data) { this.id = id; this.name = name; this.mat = mat; this.data = (short) data; }

    public ItemDef stat(Stat s, double v) { if (v != 0) stats.put(s, Math.round(v * 10) / 10.0); return this; }
    public double stat(Stat s) { Double v = stats.get(s); return v == null ? 0 : v; }
    public ItemDef r(Rarity r) { rarity = r; return this; }
    public ItemDef cat(Cat c) { cat = c; return this; }
    public ItemDef desc(String d) { desc = d; return this; }
    public ItemDef price(long p) { price = p; return this; }
    public ItemDef glow() { glow = true; return this; }
}
