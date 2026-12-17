package panes.sb;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** SkyBlock enchantments. Their effects are applied in Stats (stat bonuses) and Combat (damage, on-hit). */
public final class Enchants {
    private Enchants() {}

    public static final class E {
        public final String id, name, applies, desc;
        public final int max;
        E(String id, String name, int max, String applies, String desc) { this.id = id; this.name = name; this.max = max; this.applies = applies; this.desc = desc; }
        public boolean fits(ItemDef d) {
            if (d == null) return false;
            String c = d.cat.name();
            for (String a : applies.split(",")) {
                if (a.equals(c)) return true;
                if (a.equals("WEAPON") && (d.cat == ItemDef.Cat.SWORD || d.cat == ItemDef.Cat.WAND)) return true;
                if (a.equals("ARMOR") && d.cat.armor()) return true;
                if (a.equals("TOOL") && d.cat.tool() && d.cat != ItemDef.Cat.ROD) return true;
                if (a.equals("BOOK") && d.cat == ItemDef.Cat.BOOK) return true;
            }
            return false;
        }
        /** Enchanting-table cost in experience levels. */
        public int cost(int lvl) { return 4 + lvl * (lvl + 2) * 2; }
    }

    public static final Map<String, E> ALL = new LinkedHashMap<>();

    private static void add(String id, String name, int max, String applies, String desc) { ALL.put(id, new E(id, name, max, applies, desc)); }

    static {
        add("sharpness", "Sharpness", 7, "WEAPON", "Increases melee damage dealt by %d%%.");
        add("smite", "Smite", 7, "WEAPON", "Increases damage dealt to Zombies, Skeletons and Withers by %d%%.");
        add("bane", "Bane of Arthropods", 7, "WEAPON", "Increases damage dealt to Spiders and Silverfish by %d%%.");
        add("ender_slayer", "Ender Slayer", 7, "WEAPON", "Increases damage dealt to Endermen and Dragons by %d%%.");
        add("cubism", "Cubism", 6, "WEAPON,BOW", "Increases damage dealt to Slimes, Magma Cubes and Creepers by %d%%.");
        add("critical", "Critical", 6, "WEAPON", "Increases Crit Damage by %d%%.");
        add("first_strike", "First Strike", 5, "WEAPON", "Increases melee damage dealt by %d%% for the first hit on a mob.");
        add("giant_killer", "Giant Killer", 6, "WEAPON", "Deals extra damage the more max health your target has than you.");
        add("execute", "Execute", 6, "WEAPON", "Deals more damage the less health your target has left.");
        add("life_steal", "Life Steal", 5, "WEAPON", "Heals you for a little of your max health on every hit.");
        add("vampirism", "Vampirism", 6, "WEAPON", "Heals you for some of your missing health whenever you kill an enemy.");
        add("fire_aspect", "Fire Aspect", 3, "WEAPON", "Sets your target on fire.");
        add("knockback", "Knockback", 2, "WEAPON", "Knocks enemies back further.");
        add("looting", "Looting", 5, "WEAPON", "Increases the chance of a mob dropping loot by %d%%.");
        add("scavenger", "Scavenger", 5, "WEAPON", "Mobs drop more coins when killed.");
        add("thunderlord", "Thunderlord", 6, "WEAPON", "Strikes a monster with lightning every 3 hits.");
        add("venomous", "Venomous", 6, "WEAPON", "Slows and poisons your target.");
        add("experience", "Experience", 4, "WEAPON,PICKAXE,DRILL,AXE,HOE", "Gives a chance to drop more experience.");
        add("power", "Power", 7, "BOW", "Increases bow damage by %d%%.");
        add("punch", "Punch", 2, "BOW", "Increases knockback by %d blocks.");
        add("flame", "Flame", 1, "BOW", "Arrows set your target on fire.");
        add("snipe", "Snipe", 4, "BOW", "Arrows deal more damage the further they travel.");
        add("infinite_quiver", "Infinite Quiver", 10, "BOW", "Saves arrows %d%% of the time.");
        add("protection", "Protection", 7, "ARMOR", "Grants +%d Defense.");
        add("growth", "Growth", 7, "ARMOR", "Grants +%d Health.");
        add("thorns", "Thorns", 3, "ARMOR", "Reflects some damage back at attackers.");
        add("rejuvenate", "Rejuvenate", 5, "ARMOR", "Grants +%d Health Regen.");
        add("true_protection", "True Protection", 1, "CHESTPLATE", "Grants +5 True Defense.");
        add("smarty_pants", "Smarty Pants", 5, "LEGGINGS", "Grants +%d Intelligence.");
        add("respiration", "Respiration", 3, "HELMET", "Extends your underwater breathing time.");
        add("aqua_affinity", "Aqua Affinity", 1, "HELMET", "Increases your underwater mining speed.");
        add("feather_falling", "Feather Falling", 10, "BOOTS", "Reduces fall damage by %d%%.");
        add("depth_strider", "Depth Strider", 3, "BOOTS", "Increases your underwater movement speed.");
        add("sugar_rush", "Sugar Rush", 3, "BOOTS", "Grants +%d Speed.");
        add("efficiency", "Efficiency", 10, "TOOL", "Increases how quickly your tool breaks blocks.");
        add("fortune", "Fortune", 4, "PICKAXE,DRILL", "Grants +%d Mining Fortune.");
        add("smelting_touch", "Smelting Touch", 1, "PICKAXE,DRILL", "Automatically smelts broken blocks into their smelted form.");
        add("harvesting", "Harvesting", 6, "HOE", "Grants +%d Farming Fortune.");
        add("cultivating", "Cultivating", 5, "HOE", "Grants +%d Farming Fortune and more Farming XP.");
        add("timber", "Timber", 5, "AXE", "Grants +%d Foraging Fortune.");
        add("angler", "Angler", 6, "ROD", "Increases Sea Creature Chance by %d%%.");
        add("luck_of_the_sea", "Luck of the Sea", 6, "ROD", "Increases the chance of catching treasure by %d%%.");
        add("lure", "Lure", 6, "ROD", "Fish bite %d%% faster.");
        add("magnet", "Magnet", 6, "ROD", "Grants more experience when fishing.");
        add("spiked_hook", "Spiked Hook", 6, "ROD", "Increases damage dealt with a rod by %d%%.");
        add("frail", "Frail", 6, "ROD", "Sea creatures spawn with %d%% less health.");
    }

    /** The number shown in a description, per level. */
    public static int value(String id, int lvl) {
        switch (id) {
            case "sharpness": return lvl * 5;
            case "smite": case "bane": return lvl * 8;
            case "ender_slayer": return lvl * 12;
            case "cubism": case "critical": return lvl * 10;
            case "first_strike": return lvl * 25;
            case "looting": return lvl * 15;
            case "power": return lvl * 8;
            case "punch": return lvl * 3;
            case "infinite_quiver": return lvl * 3;
            case "protection": return lvl * 4;
            case "growth": return lvl * 15;
            case "rejuvenate": return lvl * 2;
            case "smarty_pants": return lvl * 5;
            case "feather_falling": return lvl * 5;
            case "sugar_rush": return lvl * 2;
            case "fortune": return lvl * 10;
            case "harvesting": return (int) (lvl * 12.5);
            case "cultivating": return lvl * 2;
            case "timber": return lvl * 10;
            case "angler": case "luck_of_the_sea": return lvl;
            case "lure": return lvl * 5;
            case "spiked_hook": return lvl * 5;
            case "frail": return lvl * 5;
            default: return lvl;
        }
    }

    public static String describe(String id, int lvl) {
        E e = ALL.get(id);
        if (e == null) return "";
        return e.desc.contains("%d") ? String.format(e.desc, value(id, lvl)) : e.desc;
    }

    public static List<E> fitting(ItemDef d) {
        List<E> l = new ArrayList<>();
        for (E e : ALL.values()) if (e.fits(d)) l.add(e);
        return l;
    }

    /** Enchants that can't share an item. */
    public static boolean clashes(String a, String b) {
        String[][] groups = {{"sharpness", "smite", "bane", "ender_slayer", "cubism"}, {"protection", "growth"}, {"giant_killer", "execute"}, {"life_steal", "vampirism"}};
        for (String[] g : groups) { boolean ia = false, ib = false; for (String s : g) { if (s.equals(a)) ia = true; if (s.equals(b)) ib = true; } if (ia && ib && !a.equals(b)) return true; }
        return false;
    }
}
