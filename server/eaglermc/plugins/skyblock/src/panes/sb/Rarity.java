package panes.sb;

import org.bukkit.ChatColor;

public enum Rarity {
    COMMON(ChatColor.WHITE), UNCOMMON(ChatColor.GREEN), RARE(ChatColor.BLUE), EPIC(ChatColor.DARK_PURPLE),
    LEGENDARY(ChatColor.GOLD), MYTHIC(ChatColor.LIGHT_PURPLE), SPECIAL(ChatColor.RED);

    public final ChatColor color;
    Rarity(ChatColor c) { color = c; }

    public Rarity up() { return this == SPECIAL ? SPECIAL : values()[ordinal() + 1]; }
    public static Rarity of(int i) { return values()[Math.max(0, Math.min(values().length - 1, i))]; }
    public String label() { return color + "" + ChatColor.BOLD + name(); }
}
