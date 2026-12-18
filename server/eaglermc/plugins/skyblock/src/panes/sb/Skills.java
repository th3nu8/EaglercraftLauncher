package panes.sb;

import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.EnumMap;
import java.util.Map;

/** Skill, Catacombs and Slayer levels; XP and level-up rewards. */
public final class Skills {
    private Skills() {}

    public static final String[] ALL = {"FARMING", "MINING", "COMBAT", "FORAGING", "FISHING", "ENCHANTING", "ALCHEMY", "TAMING"};
    private static final double[] PER = {50, 125, 200, 300, 500, 750, 1000, 1500, 2000, 3500, 5000, 7500, 10000, 15000, 20000, 30000, 50000, 75000, 100000,
            200000, 300000, 400000, 500000, 600000, 700000, 800000, 900000, 1000000, 1100000, 1200000, 1300000, 1400000, 1500000, 1600000, 1700000, 1800000,
            1900000, 2000000, 2100000, 2200000, 2300000, 2400000, 2500000, 2600000, 2750000, 2900000, 3100000, 3400000, 3700000, 4000000};
    private static final double[] CATA = {50, 75, 110, 160, 230, 330, 470, 670, 950, 1340, 1890, 2665, 3760, 5260, 7380, 10300, 14400, 20000, 27600, 38000, 52500,
            71500, 97000, 132000,
            // from level 24 (Floor VII) the steps grow slowly: level 50 is about 9.3M XP, some 800 Floor VII runs
            150000, 160000, 170000, 180000, 190000, 200000, 210000, 230000, 240000, 250000, 270000, 280000, 300000, 320000, 340000, 360000, 380000,
            400000, 430000, 450000, 480000, 510000, 540000, 570000, 610000, 640000};
    public static final double[] SLAYER = {5, 15, 200, 1000, 5000, 20000, 60000, 150000, 300000};   // level 9: about 200 tier IV bosses

    public static int level(double xp) { double t = 0; for (int i = 0; i < PER.length; i++) { t += PER[i]; if (xp < t) return i; } return PER.length; }
    public static double xpAt(int lvl) { double t = 0; for (int i = 0; i < lvl && i < PER.length; i++) t += PER[i]; return t; }
    public static double need(int lvl) { return lvl < PER.length ? PER[lvl] : 0; }
    public static int cataLevel(double xp) { double t = 0; for (int i = 0; i < CATA.length; i++) { t += CATA[i]; if (xp < t) return i; } return CATA.length; }
    public static double cataAt(int lvl) { double t = 0; for (int i = 0; i < lvl && i < CATA.length; i++) t += CATA[i]; return t; }
    public static double cataNeed(int lvl) { return lvl < CATA.length ? CATA[lvl] : 0; }
    public static int slayerLevel(double xp) { int l = 0; for (double v : SLAYER) if (xp >= v) l++; return l; }

    /** Stats a skill gives per level. */
    public static Map<Stat, Double> perLevel(String skill) {
        Map<Stat, Double> m = new EnumMap<>(Stat.class);
        switch (skill) {
            case "FARMING": m.put(Stat.HEALTH, 2.0); m.put(Stat.FARMING_FORTUNE, 4.0); break;
            case "MINING": m.put(Stat.DEFENSE, 1.0); m.put(Stat.MINING_FORTUNE, 4.0); break;
            case "COMBAT": m.put(Stat.CRIT_CHANCE, 0.5); break;
            case "FORAGING": m.put(Stat.STRENGTH, 1.0); m.put(Stat.FORAGING_FORTUNE, 4.0); break;
            case "FISHING": m.put(Stat.HEALTH, 2.0); break;
            case "ENCHANTING": case "ALCHEMY": m.put(Stat.INTELLIGENCE, 1.0); break;
            case "TAMING": m.put(Stat.PET_LUCK, 1.0); break;
        }
        return m;
    }

    public static String perk(String skill) {
        switch (skill) {
            case "FARMING": return "Farmhand"; case "MINING": return "Spelunker"; case "COMBAT": return "Warrior (+4% damage per level)";
            case "FORAGING": return "Logger"; case "FISHING": return "Treasure Hunter"; case "ENCHANTING": return "Conjurer";
            case "ALCHEMY": return "Brewer"; case "TAMING": return "Zoologist"; default: return "";
        }
    }

    public static void add(Player p, String skill, double xp) {
        if (xp <= 0 || p == null) return;
        Profile pr = Data.get(p);
        // pets take a share of every skill's XP (all of it for their own skill)
        Profile.PetData pd = pr.activePet();
        if (pd != null) {
            ItemDef d = Items.get(pd.id);
            Items.PetType pt = d == null ? null : Items.PETS.get(d.pet);
            if (pt != null) {
                double share = pt.skill.equals(skill) ? 1 : skill.equals("ALCHEMY") || skill.equals("ENCHANTING") ? 0.12 : 0.25;
                int before = Items.petLevel(pd.xp, d.rarity);
                pd.xp += xp * share;
                int after = Items.petLevel(pd.xp, d.rarity);
                if (after > before) { p.sendMessage(ChatColor.GREEN + "Your " + d.rarity.color + d.name + ChatColor.GREEN + " levelled up to level " + ChatColor.BLUE + after + ChatColor.GREEN + "!"); Pets.refresh(p); }
                add(p, "TAMING", xp * share * 0.1);
            }
        }
        int before = pr.skill(skill);
        pr.skills.merge(skill, xp, Double::sum);
        int after = pr.skill(skill);
        U.bar(p, ChatColor.DARK_AQUA + "+" + U.n(xp) + " " + U.title(skill) + " (" + U.sh(pr.skillXp(skill) - xpAt(after)) + "/" + U.sh(need(after)) + ")");
        if (after > before) {
            long coins = 0;
            for (int l = before + 1; l <= after; l++) coins += (long) l * l * 25;
            pr.purse += coins;
            p.sendMessage(ChatColor.DARK_AQUA + "" + ChatColor.BOLD + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
            p.sendMessage(ChatColor.AQUA + "" + ChatColor.BOLD + "  SKILL LEVEL UP " + ChatColor.DARK_AQUA + U.title(skill) + " " + ChatColor.DARK_GRAY + U.roman(before) + "➜" + ChatColor.DARK_AQUA + U.roman(after));
            p.sendMessage("");
            p.sendMessage(ChatColor.GREEN + "  " + ChatColor.BOLD + "REWARDS");
            p.sendMessage(ChatColor.YELLOW + "   " + perk(skill));
            for (Map.Entry<Stat, Double> e : perLevel(skill).entrySet())
                p.sendMessage(ChatColor.DARK_GRAY + "   +" + e.getKey().color + U.n(e.getValue() * (after - before)) + " " + e.getKey().sym + " " + e.getKey().label);
            p.sendMessage(ChatColor.DARK_GRAY + "   +" + ChatColor.GOLD + U.n(coins) + ChatColor.GRAY + " Coins");
            p.sendMessage(ChatColor.DARK_AQUA + "" + ChatColor.BOLD + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1, 1);
            Stats.refresh(p);
            Quests.event(p, "SKILL", skill, after);
        }
    }

    public static void addCata(Player p, double xp) {
        Profile pr = Data.get(p);
        int before = pr.cata();
        pr.cataXp += xp;
        if (pr.cata() > before) {
            p.sendMessage(ChatColor.RED + "" + ChatColor.BOLD + "CATACOMBS LEVEL UP " + ChatColor.DARK_GRAY + before + "➜" + ChatColor.RED + pr.cata());
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1, 0.8f);
            Stats.refresh(p);
        }
    }
}
