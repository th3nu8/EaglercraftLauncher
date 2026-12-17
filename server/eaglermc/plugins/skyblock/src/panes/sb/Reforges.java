package panes.sb;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reforges: a name prefix and extra stats that grow with the item's rarity. Some need a reforge stone. */
public final class Reforges {
    private Reforges() {}

    public static final class Rf {
        public final String id, name, applies; public final boolean stone;
        public final Map<Stat, Double> base = new EnumMap<>(Stat.class);
        Rf(String id, String name, String applies, boolean stone) { this.id = id; this.name = name; this.applies = applies; this.stone = stone; }
        public boolean fits(ItemDef d) {
            if (d == null) return false;
            switch (applies) {
                case "MELEE": return d.cat == ItemDef.Cat.SWORD || d.cat == ItemDef.Cat.WAND;
                case "BOW": return d.cat == ItemDef.Cat.BOW;
                case "ARMOR": return d.cat.armor();
                case "ACCESSORY": return d.cat == ItemDef.Cat.ACCESSORY;
                case "PICKAXE": return d.cat == ItemDef.Cat.PICKAXE || d.cat == ItemDef.Cat.DRILL;
                case "FARM": return d.cat == ItemDef.Cat.HOE || d.cat == ItemDef.Cat.AXE;
                case "ROD": return d.cat == ItemDef.Cat.ROD;
                default: return false;
            }
        }
    }

    public static final Map<String, Rf> ALL = new LinkedHashMap<>();
    private static final double[] MULT = {1, 1.5, 2.2, 3, 4, 5.2, 6.5};

    private static void add(String name, String applies, boolean stone, Object... kv) {
        Rf r = new Rf(name.toLowerCase().replace(' ', '_').replace("'", ""), name, applies, stone);
        for (int i = 0; i < kv.length; i += 2) r.base.put((Stat) kv[i], ((Number) kv[i + 1]).doubleValue());
        ALL.put(r.id, r);
    }

    static {
        Stat S = Stat.STRENGTH, CC = Stat.CRIT_CHANCE, CD = Stat.CRIT_DAMAGE, H = Stat.HEALTH, D = Stat.DEFENSE, SP = Stat.SPEED,
                I = Stat.INTELLIGENCE, F = Stat.FEROCITY, MF = Stat.MAGIC_FIND, MS = Stat.MINING_SPEED, MFo = Stat.MINING_FORTUNE,
                FF = Stat.FARMING_FORTUNE, FO = Stat.FORAGING_FORTUNE, SCC = Stat.SEA_CREATURE_CHANCE, TD = Stat.TRUE_DEFENSE, DMG = Stat.DAMAGE;
        // melee (random at the blacksmith)
        add("Gentle", "MELEE", false, S, 3, SP, 2);
        add("Odd", "MELEE", false, CC, 6, CD, 5, I, -3);
        add("Fast", "MELEE", false, F, 2, SP, 1);
        add("Fair", "MELEE", false, S, 2, CC, 2, CD, 2, I, 2);
        add("Epic", "MELEE", false, S, 7, CD, 5);
        add("Sharp", "MELEE", false, CC, 5, CD, 10);
        add("Heroic", "MELEE", false, S, 7, I, 20);
        add("Spicy", "MELEE", false, S, 2, CC, 1, CD, 12);
        add("Legendary", "MELEE", false, S, 3, CC, 4, CD, 4, I, 4);
        // bows
        add("Deadly", "BOW", false, CC, 4, CD, 5);
        add("Fine", "BOW", false, S, 3, CC, 3, CD, 2);
        add("Grand", "BOW", false, S, 10);
        add("Hasty", "BOW", false, CC, 10);
        add("Neat", "BOW", false, CC, 6, CD, 2, I, 3);
        add("Rapid", "BOW", false, S, 2, CD, 15);
        add("Unreal", "BOW", false, S, 3, CC, 4, CD, 5, F, 1);
        add("Rich", "BOW", false, S, 2, CC, 6, CD, 1, I, 6);
        // armour
        add("Clean", "ARMOR", false, H, 5, D, 5, CC, 1);
        add("Fierce", "ARMOR", false, S, 2, CC, 2, CD, 4);
        add("Heavy", "ARMOR", false, D, 25, SP, -1, CD, -1);
        add("Light", "ARMOR", false, H, 5, D, 1, SP, 1, CC, 1, CD, 1);
        add("Mythic", "ARMOR", false, H, 2, D, 2, S, 2, SP, 2, I, 10);
        add("Pure", "ARMOR", false, H, 2, D, 2, S, 2, SP, 1, CC, 2, CD, 2, I, 2);
        add("Smart", "ARMOR", false, H, 4, D, 4, I, 20);
        add("Titanic", "ARMOR", false, H, 10, D, 10);
        add("Wise", "ARMOR", false, H, 6, SP, 1, I, 25);
        // accessories
        add("Bizarre", "ACCESSORY", false, S, 1, CD, -1, I, 6);
        add("Itchy", "ACCESSORY", false, S, 1, CD, 3);
        add("Ominous", "ACCESSORY", false, S, 1, H, 1, CD, 1, I, 1);
        add("Pleasant", "ACCESSORY", false, D, 4);
        add("Pretty", "ACCESSORY", false, H, 1, S, 1, I, 3);
        add("Shiny", "ACCESSORY", false, H, 4, I, 1);
        add("Simple", "ACCESSORY", false, S, 1, H, 1, D, 1, CD, 1, I, 1);
        add("Strange", "ACCESSORY", false, S, 2, D, -1, SP, 1, CC, 1, I, 2);
        add("Vivid", "ACCESSORY", false, H, 1, SP, 1);
        add("Godly", "ACCESSORY", false, S, 1, CC, 1, CD, 2, I, 1);
        add("Demonic", "ACCESSORY", false, S, 1, I, 5);
        add("Forceful", "ACCESSORY", false, S, 4);
        add("Hurtful", "ACCESSORY", false, CD, 4);
        add("Keen", "ACCESSORY", false, H, 3, D, 3, I, 1);
        add("Strong", "ACCESSORY", false, S, 3, CD, 3);
        add("Superior", "ACCESSORY", false, S, 2, CD, 2);
        add("Zealous", "ACCESSORY", false, S, 1, CC, 1, CD, 1, SP, 1, I, 1);
        // tools
        add("Unyielding", "PICKAXE", false, MS, 10, SP, 1);
        add("Excellent", "PICKAXE", false, MS, 8, MFo, 3);
        add("Sturdy", "PICKAXE", false, MS, 4, D, 5);
        add("Fortunate", "PICKAXE", false, MFo, 8);
        add("Green Thumb", "FARM", false, FF, 6);
        add("Robust", "FARM", false, FF, 4, FO, 4);
        add("Lucky Rod", "ROD", false, SCC, 1, MF, 1);
        add("Salty", "ROD", false, SCC, 2);
        // stone reforges (need the matching reforge stone)
        add("Withered", "MELEE", true, S, 25, I, 5);
        add("Fabled", "MELEE", true, S, 10, CD, 15);
        add("Suspicious", "MELEE", true, DMG, 15, CC, 2, CD, 10);
        add("Dirty", "MELEE", true, S, 3, F, 3, SP, 2);
        add("Precise", "BOW", true, S, 4, CC, 8, CD, 10);
        add("Spiritual", "BOW", true, S, 4, CC, 7, CD, 10);
        add("Headstrong", "BOW", true, S, 6, CD, 12);
        add("Ancient", "ARMOR", true, S, 4, CC, 3, H, 7, D, 7, CD, 3);
        add("Necrotic", "ARMOR", true, I, 30);
        add("Renowned", "ARMOR", true, S, 3, CC, 2, CD, 3, H, 2, D, 2, SP, 1, I, 3);
        add("Giant", "ARMOR", true, H, 25);
        add("Submerged", "ARMOR", true, CC, 2, SCC, 1, D, 5);
        add("Loving", "ARMOR", true, H, 4, D, 4, I, 6);
        add("Reinforced", "ARMOR", true, D, 30);
        add("Empowered", "ARMOR", true, H, 10, D, 10, TD, 1);
        add("Bountiful", "MELEE", true, S, 3, CC, 2, MF, 1);
        add("Refined", "PICKAXE", true, MS, 25, MFo, 5);
        add("Fleet", "PICKAXE", true, MS, 30);
        add("Blessed", "FARM", true, FF, 12);
        add("Bustling", "FARM", true, FF, 8, FO, 8);
        add("Silky", "ACCESSORY", true, CD, 5);
        add("Bloody", "ACCESSORY", true, S, 2, F, 1);
        add("Glistening", "ACCESSORY", true, I, 8, MF, 1);
        add("Treacherous", "ROD", true, S, 5, SCC, 2);
    }

    public static Map<Stat, Double> stats(String id, Rarity r) {
        Map<Stat, Double> m = new EnumMap<>(Stat.class);
        Rf rf = ALL.get(id);
        if (rf == null) return m;
        double k = MULT[Math.min(MULT.length - 1, r.ordinal())];
        for (Map.Entry<Stat, Double> e : rf.base.entrySet()) m.put(e.getKey(), Math.round(e.getValue() * k * 10) / 10.0);
        return m;
    }

    public static List<Rf> randomPool(ItemDef d) {
        List<Rf> l = new ArrayList<>();
        for (Rf r : ALL.values()) if (!r.stone && r.fits(d)) l.add(r);
        return l;
    }
}
