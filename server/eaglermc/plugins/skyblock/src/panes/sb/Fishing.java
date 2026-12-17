package panes.sb;

import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.inventory.ItemStack;

/** Fishing: SkyBlock catches, treasure, and sea creatures. */
public final class Fishing implements Listener {
    static final Object[][] FISH = {{"RAW_FISH", 60}, {"RAW_FISH:1", 25}, {"RAW_FISH:2", 5}, {"RAW_FISH:3", 10}, {"PRISMARINE_SHARD", 6}, {"PRISMARINE_CRYSTALS", 5}, {"INK_SACK", 6}, {"WATER_LILY", 4}, {"SPONGE", 2}};
    static final Object[][] TREASURE = {{"ENCHANTED_RAW_FISH", 30}, {"BOOK_ANGLER_3", 10}, {"BOOK_LURE_3", 10}, {"SHARK_FIN", 8}, {"TIDAL_PEARL", 2}, {"ANCIENT_COIN", 15}, {"SEA_TALISMAN", 4}, {"STONE_SUBMERGED", 2}};
    /** creature, fishing level needed, weight */
    static final Object[][] SEA = {{"squid", 0, 40}, {"sea_walker", 2, 30}, {"night_squid", 6, 15}, {"sea_guardian", 10, 15}, {"sea_witch", 15, 10}, {"sea_archer", 15, 10}, {"great_white_shark", 22, 5}, {"sea_serpent", 30, 2}};

    static String pick(Object[][] table) {
        int total = 0; for (Object[] r : table) total += (Integer) r[r.length - 1];
        int k = U.R.nextInt(total);
        for (Object[] r : table) { k -= (Integer) r[r.length - 1]; if (k < 0) return (String) r[0]; }
        return (String) table[0][0];
    }

    @EventHandler
    public void onFish(PlayerFishEvent e) {
        if (e.getState() != PlayerFishEvent.State.CAUGHT_FISH || !SB.inSkyBlock(e.getPlayer())) return;
        Player p = e.getPlayer();
        Profile pr = Data.get(p);
        Inst rod = Inst.of(p.getInventory().getItemInMainHand());
        if (e.getCaught() instanceof Item) e.getCaught().remove();
        e.setExpToDrop(1 + U.R.nextInt(3) + (rod == null ? 0 : rod.ench("magnet")));
        Location at = e.getHook().getLocation();
        double scc = Stats.get(p, Stat.SEA_CREATURE_CHANCE) / 100;
        int lvl = pr.skill("FISHING");
        Quests.event(p, "FISH", "*", 1);
        if (U.chance(scc)) {
            int total = 0;
            for (Object[] s : SEA) if (lvl >= (Integer) s[1]) total += (Integer) s[2];
            int k = U.R.nextInt(Math.max(1, total));
            String id = "squid";
            for (Object[] s : SEA) { if (lvl < (Integer) s[1]) continue; k -= (Integer) s[2]; if (k < 0) { id = (String) s[0]; break; } }
            Mobs.Def d = Mobs.DEFS.get(id);
            double frail = rod == null ? 1 : 1 - 0.05 * rod.ench("frail");
            Mobs.Mob m = Mobs.spawn(d, at.clone().add(0, 0.5, 0), frail, 1);
            m.e.setVelocity(p.getLocation().toVector().subtract(at.toVector()).normalize().multiply(0.6).setY(0.5));
            p.sendMessage(ChatColor.AQUA + "A " + d.name + " rose from the water!");
            p.playSound(at, Sound.ENTITY_GUARDIAN_FLOP, 1, 0.8f);
            Skills.add(p, "FISHING", 10 + d.level * 2);
            return;
        }
        double treasure = 0.02 + (rod == null ? 0 : rod.ench("luck_of_the_sea") * 0.01) + Stats.get(p, Stat.MAGIC_FIND) / 2000;
        String id = U.chance(treasure) ? pick(TREASURE) : pick(FISH);
        ItemStack it = Items.make(id, 1);
        Gui.give(p, it);
        ItemDef d = Items.get(id);
        if (d != null && d.collection != null) Coll.add(p, d.collection, d.collAmount);
        if (d != null && d.vanilla == null) { p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "GOOD CATCH! " + d.rarity.color + d.name); p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1, 1.5f); }
        Skills.add(p, "FISHING", 8 + U.R.nextInt(6));
    }
}
