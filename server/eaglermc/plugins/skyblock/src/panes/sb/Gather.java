package panes.sb;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Breaking blocks: skill XP, fortune, collections, and the hub's regrowing resources. */
public final class Gather {
    private Gather() {}

    /** {skill, xp, drop id, min, max, fortune stat}; null if the block gives nothing special. */
    @SuppressWarnings("deprecation")
    static Object[] info(Block b) {
        Material m = b.getType();
        int d = b.getData();
        switch (m) {
            case CROPS: return d >= 7 ? new Object[]{"FARMING", 4.0, "WHEAT", 1, 1, Stat.FARMING_FORTUNE} : null;
            case CARROT: return d >= 7 ? new Object[]{"FARMING", 4.0, "CARROT_ITEM", 1, 3, Stat.FARMING_FORTUNE} : null;
            case POTATO: return d >= 7 ? new Object[]{"FARMING", 4.0, "POTATO_ITEM", 1, 3, Stat.FARMING_FORTUNE} : null;
            case NETHER_WARTS: return d >= 3 ? new Object[]{"FARMING", 4.0, "NETHER_STALK", 2, 4, Stat.FARMING_FORTUNE} : null;
            case COCOA: return (d >> 2) >= 2 ? new Object[]{"FARMING", 4.0, "INK_SACK:3", 2, 3, Stat.FARMING_FORTUNE} : null;
            case PUMPKIN: return new Object[]{"FARMING", 4.5, "PUMPKIN", 1, 1, Stat.FARMING_FORTUNE};
            case MELON_BLOCK: return new Object[]{"FARMING", 4.0, "MELON", 3, 7, Stat.FARMING_FORTUNE};
            case SUGAR_CANE_BLOCK: return new Object[]{"FARMING", 2.0, "SUGAR_CANE", 1, 1, Stat.FARMING_FORTUNE};
            case CACTUS: return new Object[]{"FARMING", 2.0, "CACTUS", 1, 1, Stat.FARMING_FORTUNE};
            case RED_MUSHROOM: return new Object[]{"FARMING", 6.0, "RED_MUSHROOM", 1, 1, Stat.FARMING_FORTUNE};
            case BROWN_MUSHROOM: return new Object[]{"FARMING", 6.0, "BROWN_MUSHROOM", 1, 1, Stat.FARMING_FORTUNE};
            case LOG: return new Object[]{"FORAGING", 6.0, d % 4 == 0 ? "LOG" : "LOG:" + (d % 4), 1, 1, Stat.FORAGING_FORTUNE};
            case LOG_2: return new Object[]{"FORAGING", 6.0, d % 4 == 0 ? "LOG_2" : "LOG_2:1", 1, 1, Stat.FORAGING_FORTUNE};
            case STONE: return new Object[]{"MINING", 1.0, "COBBLESTONE", 1, 1, Stat.MINING_FORTUNE};
            case COBBLESTONE: return new Object[]{"MINING", 1.0, "COBBLESTONE", 1, 1, Stat.MINING_FORTUNE};
            case COAL_ORE: return new Object[]{"MINING", 5.0, "COAL", 1, 1, Stat.MINING_FORTUNE};
            case IRON_ORE: return new Object[]{"MINING", 5.0, "IRON_INGOT", 1, 1, Stat.MINING_FORTUNE};
            case GOLD_ORE: return new Object[]{"MINING", 6.0, "GOLD_INGOT", 1, 1, Stat.MINING_FORTUNE};
            case LAPIS_ORE: return new Object[]{"MINING", 7.0, "INK_SACK:4", 4, 8, Stat.MINING_FORTUNE};
            case REDSTONE_ORE: case GLOWING_REDSTONE_ORE: return new Object[]{"MINING", 7.0, "REDSTONE", 4, 5, Stat.MINING_FORTUNE};
            case EMERALD_ORE: return new Object[]{"MINING", 9.0, "EMERALD", 1, 1, Stat.MINING_FORTUNE};
            case DIAMOND_ORE: return new Object[]{"MINING", 10.0, "DIAMOND", 1, 1, Stat.MINING_FORTUNE};
            case DIAMOND_BLOCK: return new Object[]{"MINING", 15.0, "DIAMOND", 2, 4, Stat.MINING_FORTUNE};
            case OBSIDIAN: return new Object[]{"MINING", 20.0, "OBSIDIAN", 1, 1, Stat.MINING_FORTUNE};
            case QUARTZ_ORE: return new Object[]{"MINING", 5.0, "QUARTZ", 1, 2, Stat.MINING_FORTUNE};
            case GLOWSTONE: return new Object[]{"MINING", 6.0, "GLOWSTONE_DUST", 2, 4, Stat.MINING_FORTUNE};
            case ENDER_STONE: return new Object[]{"MINING", 3.0, "ENDER_STONE", 1, 1, Stat.MINING_FORTUNE};
            case NETHERRACK: return new Object[]{"MINING", 1.0, "NETHERRACK", 1, 1, Stat.MINING_FORTUNE};
            case GRAVEL: return new Object[]{"MINING", 3.0, "GRAVEL", 1, 1, Stat.MINING_FORTUNE};
            case SAND: return new Object[]{"MINING", 3.0, "SAND", 1, 1, Stat.MINING_FORTUNE};
            case ICE: case PACKED_ICE: return new Object[]{"MINING", 4.0, "ICE", 1, 1, Stat.MINING_FORTUNE};
            case SNOW_BLOCK: return new Object[]{"MINING", 3.0, "SNOW_BALL", 4, 4, Stat.MINING_FORTUNE};
            case CLAY: return new Object[]{"MINING", 3.0, "CLAY_BALL", 4, 4, Stat.MINING_FORTUNE};
            case MYCEL: return new Object[]{"MINING", 4.0, "MYCEL", 1, 1, Stat.MINING_FORTUNE};
            default: return null;
        }
    }

    static int fortuneCount(Player p, Stat s, int base) {
        double f = Stats.get(p, s);
        int extra = (int) (f / 100) + (U.chance((f % 100) / 100) ? 1 : 0);
        return base * (1 + extra);
    }

    /** Block broken on a private island: vanilla drops plus fortune extras and skill XP. */
    static void islandBreak(BlockBreakEvent e) {
        Object[] in = info(e.getBlock());
        if (in == null) return;
        Player p = e.getPlayer();
        Skills.add(p, (String) in[0], (Double) in[1]);
        Quests.event(p, "BREAK", (String) in[2], 1);
        int extra = fortuneCount(p, (Stat) in[5], 1) - 1;
        if (extra > 0) {
            ItemStack drop = Items.make((String) in[2], extra * U.rint((Integer) in[3], (Integer) in[4]));
            e.getBlock().getWorld().dropItemNaturally(e.getBlock().getLocation().add(0.5, 0.5, 0.5), drop);
        }
        if (e.getBlock().getType().name().startsWith("LOG") && treeAxe(p)) {
            Bukkit.getScheduler().runTask(SB.p, () -> {
                for (Block b : tree(e.getBlock())) { Object[] i2 = info(b); b.breakNaturally(); if (i2 != null) Skills.add(p, "FORAGING", 6); }
            });
        }
    }

    static boolean treeAxe(Player p) {
        Inst x = Inst.of(p.getInventory().getItemInMainHand());
        return x != null && (x.id.equals("TIMBERFALL_AXE") || x.id.equals("WORLDTREE_AXE"));
    }

    static List<Block> tree(Block start) {
        List<Block> out = new ArrayList<>();
        Set<Block> seen = new HashSet<>();
        ArrayDeque<Block> q = new ArrayDeque<>();
        q.add(start); seen.add(start);
        while (!q.isEmpty() && out.size() < 40) {
            Block b = q.poll();
            for (int dx = -1; dx <= 1; dx++) for (int dy = 0; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                Block n = b.getRelative(dx, dy, dz);
                if (seen.add(n) && (n.getType() == Material.LOG || n.getType() == Material.LOG_2)) { out.add(n); q.add(n); }
            }
        }
        return out;
    }

    /** Block broken in the SkyBlock hub: only zone resources break; they go straight to the inventory and grow back. */
    @SuppressWarnings("deprecation")
    static void hubBreak(BlockBreakEvent e) {
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (p.getGameMode() == org.bukkit.GameMode.CREATIVE && p.isOp()) { e.setCancelled(false); return; }
        Block b = e.getBlock();
        Object[] in = info(b);
        String zone = World2.zoneAt(b.getLocation());
        if (in == null || !World2.canBreak(zone, b.getType())) {
            if (b.getType().name().contains("CROPS") || b.getType() == Material.CARROT || b.getType() == Material.POTATO) Stats.flash(p, ChatColor.RED + "This crop isn't ready yet.");
            return;
        }
        List<Block> blocks = new ArrayList<>();
        blocks.add(b);
        if (b.getType().name().startsWith("LOG") && treeAxe(p)) blocks.addAll(tree(b));
        if (b.getType() == Material.SUGAR_CANE_BLOCK || b.getType() == Material.CACTUS) {
            Block up = b.getRelative(BlockFace.UP);
            while (up.getType() == b.getType()) { blocks.add(up); up = up.getRelative(BlockFace.UP); }
        }
        for (Block x : blocks) {
            Object[] i = info(x);
            if (i == null) continue;
            int n = fortuneCount(p, (Stat) i[5], U.rint((Integer) i[3], (Integer) i[4]));
            String id = (String) i[2];
            Inst tool = Inst.of(p.getInventory().getItemInMainHand());
            Gui.give(p, Items.make(id, n));
            ItemDef d = Items.get(id);
            if (d != null && d.collection != null) Coll.add(p, d.collection, n);
            Skills.add(p, (String) i[0], (Double) i[1]);
            Quests.event(p, "BREAK", id, n);
            p.giveExp(tool != null && tool.ench("experience") > 0 ? 2 : 1);
            // rare finds while mining in the hub
            if (i[0].equals("MINING") && zone.startsWith("Deep")) {
                double mf = 1 + Stats.get(p, Stat.MAGIC_FIND) / 100;
                if (U.chance(0.004 * mf)) { Gui.give(p, Items.make("STARFALL", 1)); p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "RARE FIND! " + ChatColor.GREEN + "Starfall"); }
                if (U.chance(0.0006 * mf)) { Gui.give(p, Items.make("TITANIUM_SHARD", 1)); p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "RARE FIND! " + ChatColor.BLUE + "Titanium Shard"); }
                if (U.chance(0.0004 * mf)) { Gui.give(p, Items.make("ROUGH_GEMSTONE", 1)); p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + "RARE FIND! " + ChatColor.BLUE + "Rough Gemstone"); }
                if (U.chance(0.0002 * mf)) { String s = U.R.nextBoolean() ? "STONE_REFINED" : "STONE_FLEET"; Gui.give(p, Items.make(s, 1)); p.sendMessage(ChatColor.LIGHT_PURPLE + "" + ChatColor.BOLD + "CRAZY RARE FIND! " + Items.get(s).rarity.color + Items.get(s).name); }
            }
            if (i[0].equals("FARMING") && U.chance(0.0003 * (1 + Stats.get(p, Stat.MAGIC_FIND) / 100))) { Gui.give(p, Items.make("STONE_BLESSED", 1)); p.sendMessage(ChatColor.LIGHT_PURPLE + "" + ChatColor.BOLD + "CRAZY RARE FIND! " + ChatColor.GOLD + "Blessed Reforge Stone"); }
            World2.regrow(x);
        }
        p.playSound(b.getLocation(), Sound.BLOCK_STONE_BREAK, 0.6f, 1);
    }

    public static Location mid(Block b) { return b.getLocation().add(0.5, 0.5, 0.5); }
}
