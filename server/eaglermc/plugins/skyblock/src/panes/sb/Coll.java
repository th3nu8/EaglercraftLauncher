package panes.sb;

import org.bukkit.ChatColor;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

/** Adding to a player's collections, with tier-up messages listing what was unlocked. */
public final class Coll {
    private Coll() {}

    public static void add(Player p, String id, long n) {
        Colls.C c = Colls.ALL.get(id);
        if (c == null || n <= 0) return;
        Profile pr = Data.get(p);
        long before = pr.coll(id);
        pr.coll.put(id, before + n);
        int t0 = c.tier(before), t1 = c.tier(before + n);
        if (t1 > t0) {
            p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
            p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "  COLLECTION LEVEL UP " + ChatColor.YELLOW + c.name + " " + ChatColor.DARK_GRAY + (t0 == 0 ? "" : U.roman(t0) + "➜") + ChatColor.YELLOW + U.roman(t1));
            p.sendMessage("");
            p.sendMessage(ChatColor.GREEN + "  " + ChatColor.BOLD + "REWARDS");
            int shown = 0;
            for (String u : c.unlocks) {
                int t = Integer.parseInt(u.substring(0, u.indexOf('|')));
                if (t <= t0 || t > t1) continue;
                ItemDef d = Items.get(u.substring(u.indexOf('|') + 1));
                if (d == null) continue;
                if (shown++ < 8) p.sendMessage(ChatColor.GRAY + "   " + d.rarity.color + d.name + ChatColor.GRAY + " Recipe");
            }
            if (shown > 8) p.sendMessage(ChatColor.GRAY + "   ...and " + (shown - 8) + " more recipes");
            pr.purse += 100L * t1 * t1;
            p.sendMessage(ChatColor.DARK_GRAY + "   +" + ChatColor.GOLD + U.n(100L * t1 * t1) + ChatColor.GRAY + " Coins");
            p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬");
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1, 1.2f);
        }
        Quests.event(p, "COLLECT", id, (int) Math.min(Integer.MAX_VALUE, n));
    }
}
