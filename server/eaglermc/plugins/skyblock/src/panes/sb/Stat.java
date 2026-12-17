package panes.sb;

import org.bukkit.ChatColor;

/** Player stats. Base values are what a new player has. */
public enum Stat {
    DAMAGE("Damage", ChatColor.RED, "❁", 0, false),
    STRENGTH("Strength", ChatColor.RED, "❁", 0, false),
    CRIT_CHANCE("Crit Chance", ChatColor.BLUE, "☣", 30, true),
    CRIT_DAMAGE("Crit Damage", ChatColor.BLUE, "☠", 50, true),
    HEALTH("Health", ChatColor.RED, "❤", 100, false),
    DEFENSE("Defense", ChatColor.GREEN, "❈", 0, false),
    SPEED("Speed", ChatColor.WHITE, "✦", 100, false),
    INTELLIGENCE("Intelligence", ChatColor.AQUA, "✎", 0, false),
    FEROCITY("Ferocity", ChatColor.RED, "⫽", 0, false),
    MAGIC_FIND("Magic Find", ChatColor.AQUA, "✯", 0, false),
    PET_LUCK("Pet Luck", ChatColor.LIGHT_PURPLE, "♣", 0, false),
    SEA_CREATURE_CHANCE("Sea Creature Chance", ChatColor.DARK_AQUA, "α", 5, true),
    MINING_SPEED("Mining Speed", ChatColor.GOLD, "⸕", 0, false),
    MINING_FORTUNE("Mining Fortune", ChatColor.GOLD, "☘", 0, false),
    FARMING_FORTUNE("Farming Fortune", ChatColor.GOLD, "☘", 0, false),
    FORAGING_FORTUNE("Foraging Fortune", ChatColor.GOLD, "☘", 0, false),
    TRUE_DEFENSE("True Defense", ChatColor.WHITE, "❂", 0, false),
    ABILITY_DAMAGE("Ability Damage", ChatColor.RED, "๑", 0, true),
    HEALTH_REGEN("Health Regen", ChatColor.RED, "❣", 100, false);

    public final String label, sym;
    public final ChatColor color;
    public final double base;
    public final boolean pct;

    Stat(String label, ChatColor color, String sym, double base, boolean pct) {
        this.label = label; this.color = color; this.sym = sym; this.base = base; this.pct = pct;
    }

    /** Lore line, e.g. "Strength: +20" with the value in this stat's colour. */
    public String line(double v) {
        String num = (v >= 0 ? "+" : "") + U.n(v) + (pct ? "%" : "");
        boolean red = this == DAMAGE || this == STRENGTH || this == CRIT_CHANCE || this == CRIT_DAMAGE || this == FEROCITY || this == ABILITY_DAMAGE;
        return ChatColor.GRAY + label + ": " + (red ? ChatColor.RED : ChatColor.GREEN) + num;
    }
    public String fancy(double v) { return color + sym + " " + label + " " + ChatColor.WHITE + U.n(v) + (pct ? "%" : ""); }
}
