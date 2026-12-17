package panes.sb;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The SkyBlock Menu (Nether Star) and its pages, plus the bank and fairy menus. */
public final class Menus {
    private Menus() {}

    public static ItemStack menuItem() {
        return U.icon(Material.NETHER_STAR, "&aSkyBlock Menu &7(Right Click)", "&7View your skills, collections,", "&7recipes, quests, pets and more!");
    }
    public static boolean isMenuItem(ItemStack it) { return it != null && it.getType() == Material.NETHER_STAR && it.hasItemMeta() && it.getItemMeta().getDisplayName().contains("SkyBlock Menu"); }

    static List<String> bar(double have, double need) {
        List<String> l = new ArrayList<>();
        double f = need <= 0 ? 1 : Math.max(0, Math.min(1, have / need));
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 20; i++) b.append(i < f * 20 ? ChatColor.DARK_GREEN : ChatColor.WHITE).append("-");
        l.add(b + " " + ChatColor.YELLOW + U.sh(have) + ChatColor.GOLD + "/" + ChatColor.YELLOW + U.sh(need));
        return l;
    }

    public static void main(Player p) {
        Profile pr = Data.get(p);
        Stats.St st = Stats.of(p);
        Gui g = new Gui("SkyBlock Menu", 6);
        ItemStack head = new ItemStack(Material.SKULL_ITEM, 1, (short) 3);
        SkullMeta sm = (SkullMeta) head.getItemMeta();
        sm.setOwner(p.getName());
        sm.setDisplayName(ChatColor.GREEN + "Your SkyBlock Profile");
        List<String> lore = new ArrayList<>();
        for (Stat s : new Stat[]{Stat.HEALTH, Stat.DEFENSE, Stat.STRENGTH, Stat.SPEED, Stat.CRIT_CHANCE, Stat.CRIT_DAMAGE, Stat.INTELLIGENCE, Stat.FEROCITY, Stat.MAGIC_FIND,
                Stat.PET_LUCK, Stat.SEA_CREATURE_CHANCE, Stat.TRUE_DEFENSE, Stat.ABILITY_DAMAGE, Stat.MINING_SPEED, Stat.MINING_FORTUNE, Stat.FARMING_FORTUNE, Stat.FORAGING_FORTUNE})
            lore.add(" " + s.fancy(st.get(s)));
        sm.setLore(lore);
        head.setItemMeta(sm);
        g.set(13, head);
        double avg = 0;
        for (String s : Skills.ALL) avg += pr.skill(s);
        g.set(19, U.icon(Material.DIAMOND_SWORD, "&aYour Skills", "&7Skill Average: &6" + U.n(avg / Skills.ALL.length), "", "&eClick to view!"), e -> skills(p));
        g.set(20, U.icon(Material.PAINTING, "&aCollections", "&7Collect resources to unlock", "&7recipes and minions.", "", "&eClick to view!"), e -> collections(p, null));
        g.set(21, U.icon(Material.BOOK, "&aRecipe Book", "&7Every recipe you've unlocked.", "&7Click one to craft it.", "", "&eClick to view!"), e -> Crafting.book(p, null, 0));
        g.set(22, U.icon(Material.EMERALD, "&aTrades & Shops", "&7Bazaar, Auction House and", "&7your coins.", "", "&7Purse: &6" + U.n(pr.purse), "&7Bank: &6" + U.n(pr.bank), "", "&eClick to open the Bazaar!"), e -> Bazaar.open(p));
        g.set(23, U.icon(Material.BOOK_AND_QUILL, "&aQuest Log", "&7Your quests and today's dailies.", "", "&eClick to view!"), e -> quests(p));
        g.set(24, U.icon(Material.BONE, "&aPets", "&7Summon and manage your pets.", "", "&eClick to view!"), e -> Pets.menu(p));
        g.set(25, U.icon(Material.WORKBENCH, "&aCrafting Table", "&7Opens a crafting grid.", "", "&eClick to open!"), e -> Crafting.open(p));
        g.set(29, U.icon(Material.ENDER_PEARL, "&bFast Travel", "&7Warp to any zone you've unlocked.", "", "&eClick to view!"), e -> warps(p));
        g.set(30, U.icon(Material.GRASS, "&aYour Island", "&7Go to your island.", "", "&eClick to go!"), e -> { p.closeInventory(); Islands.home(p); });
        g.set(31, U.icon(Material.ENDER_CHEST, "&aStorage", "&7Your ender chest.", "", "&eClick to open!"), e -> p.openInventory(p.getEnderChest()));
        g.set(32, U.icon(Material.SKULL_ITEM, 2, "&aSlayers", "&7Slayer levels and quests.", "", "&eClick to view!"), e -> Slayers.menu(p));
        g.set(33, U.icon(Material.SKULL_ITEM, 0, "&cThe Catacombs", "&7Catacombs Level: &c" + pr.cata(), "", "&eClick to view!"), e -> Dungeons.menu(p));
        g.set(39, U.icon(Material.GOLD_INGOT, "&6Bank", "&7Balance: &6" + U.n(pr.bank), "&7Use it at Banker Mara in the Village.", "&7(Viewing only here.)"));
        g.set(40, U.icon(Material.REDSTONE_TORCH_ON, "&aSettings", "&7Island visitors: " + (pr.visitors ? "&aallowed" : "&cnot allowed"), "", "&eClick to toggle!"), e -> {
            pr.visitors = !pr.visitors;
            Islands.Isl i = Islands.mine(p, false);
            if (i != null) i.visitors = pr.visitors;
            main(p);
        });
        g.set(41, U.icon(Material.COMPASS, "&aBack to the Panes Hub", "&7Leave SkyBlock for the network hub.", "", "&eClick to go!"), e -> { p.closeInventory(); p.performCommand("hub"); });
        g.close(49);
        g.fill();
        g.open(p);
    }

    public static void skills(Player p) {
        Profile pr = Data.get(p);
        Gui g = new Gui("Your Skills", 6);
        Material[] icons = {Material.GOLD_HOE, Material.STONE_PICKAXE, Material.STONE_SWORD, Material.SAPLING, Material.FISHING_ROD, Material.ENCHANTMENT_TABLE, Material.BREWING_STAND_ITEM, Material.MONSTER_EGG};
        int[] slots = {19, 20, 21, 22, 23, 24, 25, 31};
        for (int i = 0; i < Skills.ALL.length; i++) {
            String s = Skills.ALL[i];
            int lvl = pr.skill(s);
            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.GRAY + "Level " + ChatColor.YELLOW + lvl);
            lore.add("");
            if (lvl < 50) { lore.add(ChatColor.GRAY + "Progress to Level " + (lvl + 1) + ":"); lore.addAll(bar(pr.skillXp(s) - Skills.xpAt(lvl), Skills.need(lvl))); }
            else lore.add(ChatColor.GOLD + "MAX LEVEL");
            lore.add("");
            lore.add(ChatColor.YELLOW + Skills.perk(s));
            for (Map.Entry<Stat, Double> e : Skills.perLevel(s).entrySet()) lore.add(ChatColor.GRAY + " +" + e.getKey().color + U.n(e.getValue()) + " " + e.getKey().label + ChatColor.GRAY + " per level");
            g.set(slots[i], U.icon(icons[i], 0, "&a" + U.title(s) + " " + U.roman(Math.max(1, lvl)), lore));
        }
        g.set(13, U.icon(Material.SKULL_ITEM, 0, "&cCatacombs " + pr.cata(), bar(pr.cataXp - Skills.cataAt(pr.cata()), Skills.cataNeed(pr.cata()))));
        g.back(48, () -> main(p));
        g.close(49);
        g.fill();
        g.open(p);
    }

    public static void collections(Player p, String cat) {
        Profile pr = Data.get(p);
        if (cat == null) {
            Gui g = new Gui("Collections", 6);
            Material[] icons = {Material.GOLD_HOE, Material.STONE_PICKAXE, Material.STONE_SWORD, Material.SAPLING, Material.FISHING_ROD};
            int i = 0;
            for (String c : Colls.CATS) {
                int total = 0, maxed = 0;
                for (Colls.C x : Colls.ALL.values()) if (x.cat.equals(c)) { total++; if (x.tier(pr.coll(x.id)) >= x.tiers.length) maxed++; }
                final String cc = c;
                g.set(20 + i, U.icon(icons[i], 0, "&a" + U.title(c) + " Collections", "&7Maxed: &e" + maxed + "/" + total, "", "&eClick to view!"), e -> collections(p, cc));
                i++;
            }
            g.back(48, () -> main(p)); g.close(49); g.fill(); g.open(p);
            return;
        }
        Gui g = new Gui(U.title(cat) + " Collections", 6);
        int slot = 10;
        for (Colls.C c : Colls.ALL.values()) {
            if (!c.cat.equals(cat)) continue;
            if (slot % 9 == 8) slot += 2;
            if (slot > 43) break;
            long have = pr.coll(c.id);
            int t = c.tier(have);
            List<String> lore = new ArrayList<>();
            if (have == 0) { lore.add(ChatColor.GRAY + "Find this item to start this collection."); }
            else {
                lore.add(ChatColor.GRAY + "Total collected: " + ChatColor.YELLOW + U.n(have));
                lore.add("");
                if (t < c.tiers.length) { lore.add(ChatColor.GRAY + "Progress to " + c.name + " " + U.roman(t + 1) + ":"); lore.addAll(bar(have, c.tiers[t])); lore.add(""); lore.add(ChatColor.GRAY + "Unlocks at " + U.roman(t + 1) + ":"); int n = 0; for (String u : c.unlocks) if (Integer.parseInt(u.substring(0, u.indexOf('|'))) == t + 1 && n++ < 5) { ItemDef d = Items.get(u.substring(u.indexOf('|') + 1)); if (d != null) lore.add("  " + d.rarity.color + d.name + ChatColor.GRAY + " Recipe"); } }
                else lore.add(ChatColor.GOLD + "MAXED OUT");
            }
            ItemDef d = Items.get(c.id);
            g.set(slot++, U.icon(have == 0 ? Material.INK_SACK : d.mat, have == 0 ? 8 : d.data, (have == 0 ? "&c" : "&e") + c.name + " " + (t > 0 ? U.roman(t) : ""), lore));
        }
        g.back(48, () -> collections(p, null)); g.close(49); g.fill(); g.open(p);
    }

    public static void quests(Player p) {
        Profile pr = Data.get(p);
        Quests.rollDailies(pr);
        Gui g = new Gui("Quest Log", 6);
        int slot = 10;
        for (String id : pr.questsActive) {
            Quests.Q q = Quests.ALL.get(id);
            if (q == null || slot > 34) continue;
            if (slot % 9 == 8) slot += 2;
            Npcs.Npc n = Npcs.ALL.get(q.giver);
            g.set(slot++, U.icon(Material.PAPER, "&e" + q.title, "&7" + q.objective(), "&7Progress: &e" + Math.min(q.amount, pr.questProgress.getOrDefault(id, 0)) + "/" + q.amount, "", "&7From: &a" + (n == null ? q.giver : n.name)));
        }
        if (pr.questsActive.isEmpty()) g.set(13, U.icon(Material.BOOK, "&7No active quests", "&7Talk to NPCs with &e&lTALK &7over", "&7their heads to get quests."));
        int i = 0;
        for (String id : pr.dailies) {
            Quests.Q q = Quests.daily(id);
            if (q == null) continue;
            Integer prog = pr.questProgress.get("daily:" + id);
            boolean done = prog != null && prog < 0;
            g.set(39 + i++, U.icon(done ? Material.EMPTY_MAP : Material.MAP, done ? "&a✔ " + q.title : "&b" + q.title, "&7" + q.objective(), done ? "&aDone for today!" : "&7Progress: &e" + (prog == null ? 0 : prog) + "/" + q.amount, "&7Reward: &6" + q.reward.replace("coins:", "") + " coins"));
        }
        g.set(37, U.icon(Material.WATCH, "&bDaily Quests", "&7Three new ones every day.", "&7Done: &e" + pr.questsDone.size() + " &7quests in total."));
        g.back(48, () -> main(p)); g.close(49); g.fill(); g.open(p);
    }

    public static void warps(Player p) {
        Profile pr = Data.get(p);
        Gui g = new Gui("Fast Travel", 6);
        Material[] icons = {Material.SMOOTH_BRICK, Material.WHEAT, Material.SAPLING, Material.COAL_ORE, Material.GOLD_ORE, Material.LAPIS_ORE, Material.REDSTONE_ORE, Material.EMERALD_ORE,
                Material.DIAMOND_ORE, Material.OBSIDIAN, Material.SKULL_ITEM, Material.WEB, Material.BONE, Material.NETHER_BRICK, Material.ENDER_STONE};
        int slot = 10, i = 0;
        for (World2.Zone z : World2.ZONES.values()) {
            if (slot % 9 == 8) slot += 2;
            boolean ok = z.req == null || Reqs.ok(pr, z.req);
            final String n = z.name;
            g.set(slot++, U.icon(ok ? icons[i % icons.length] : Material.BARRIER, 0, (ok ? z.color : ChatColor.RED) + z.name, ok ? "&eClick to warp!" : "&cRequires " + Reqs.label(z.req)), e -> { if (World2.warp(p, n)) p.closeInventory(); });
            i++;
        }
        g.set(slot, U.icon(Material.GRASS, "&aYour Island", "&eClick to warp!"), e -> { p.closeInventory(); Islands.home(p); });
        g.back(48, () -> main(p)); g.close(49); g.fill(); g.open(p);
    }

    public static void bank(Player p) {
        Profile pr = Data.get(p);
        Gui g = new Gui("Bank", 4);
        long next = pr.bankInterestAt - System.currentTimeMillis();
        g.set(4, U.icon(Material.GOLD_BLOCK, "&6Bank Account", "&7Balance: &6" + U.n(pr.bank), "&7Purse: &6" + U.n(pr.purse), "", "&7Interest: &a2% &7every 12 hours", "&7(up to 250,000 coins each time)", next > 0 ? "&7Next in &e" + U.time(next) : "&7Paid out soon."));
        Object[][] dep = {{11, "&aDeposit All", 1.0}, {12, "&aDeposit Half", 0.5}};
        for (Object[] d : dep) g.set((Integer) d[0], U.icon(Material.CHEST, (String) d[1], "&7Purse: &6" + U.n(pr.purse)), e -> {
            double v = Math.floor(pr.purse * (Double) d[2]);
            if (v <= 0) { U.no(p, "You have no coins in your purse."); return; }
            pr.purse -= v; pr.bank += v;
            p.sendMessage(ChatColor.GREEN + "Deposited " + ChatColor.GOLD + U.n(v) + " coins" + ChatColor.GREEN + ". Balance: " + ChatColor.GOLD + U.n(pr.bank));
            U.ding(p);
            Quests.event(p, "DEPOSIT", "*", (int) Math.min(Integer.MAX_VALUE, v));
            bank(p);
        });
        Object[][] wd = {{14, "&aWithdraw All", 1.0}, {15, "&aWithdraw Half", 0.5}, {16, "&aWithdraw 20%", 0.2}};
        for (Object[] d : wd) g.set((Integer) d[0], U.icon(Material.DROPPER, (String) d[1], "&7Balance: &6" + U.n(pr.bank)), e -> {
            double v = Math.floor(pr.bank * (Double) d[2]);
            if (v <= 0) { U.no(p, "Your bank is empty."); return; }
            pr.bank -= v; pr.purse += v;
            p.sendMessage(ChatColor.GREEN + "Withdrew " + ChatColor.GOLD + U.n(v) + " coins" + ChatColor.GREEN + ".");
            U.ding(p);
            bank(p);
        });
        g.close(31);
        g.fill();
        g.open(p);
    }

    public static void interest(Player p) {
        Profile pr = Data.get(p);
        long now = System.currentTimeMillis();
        if (pr.bankInterestAt == 0) { pr.bankInterestAt = now + 12 * 3600_000L; return; }
        if (now < pr.bankInterestAt) return;
        double v = Math.min(250000, Math.floor(pr.bank * 0.02));
        pr.bankInterestAt = now + 12 * 3600_000L;
        if (v > 0) { pr.bank += v; p.sendMessage(ChatColor.GOLD + "You earned " + U.n(v) + " coins of bank interest!"); }
    }

    public static void fairy(Player p) {
        Profile pr = Data.get(p);
        int spare = pr.souls.size() - pr.soulsExchanged * 5;
        if (spare >= 5) {
            pr.soulsExchanged++;
            Npcs.say(p, "fairy", "Thank you for the souls! Here is your reward.");
            p.sendMessage(ChatColor.LIGHT_PURPLE + "  +3 ❤ Health, +1 ❈ Defense, +1 ❁ Strength" + (pr.soulsExchanged % 5 == 0 ? ", +1 ✦ Speed" : ""));
            p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_LEVELUP, 1, 2);
            Stats.refresh(p);
        } else Npcs.say(p, "fairy", "Bring me 5 Fairy Souls and I'll make you stronger. You have " + Math.max(0, spare) + " (found " + pr.souls.size() + "/" + World2.souls.size() + ").");
    }

    public static void guide(Player p) {
        Npcs.say(p, "guide", "Open the " + ChatColor.GREEN + "SkyBlock Menu" + ChatColor.WHITE + " (the Nether Star) for skills, collections, recipes and travel.");
        Npcs.say(p, "guide", "Use " + ChatColor.YELLOW + "/is" + ChatColor.WHITE + " to go to your island, " + ChatColor.YELLOW + "/warp" + ChatColor.WHITE + " to travel, " + ChatColor.YELLOW + "/hub" + ChatColor.WHITE + " to leave SkyBlock.");
    }

    /** Lore helper for showing an item with extra lines underneath. */
    public static ItemStack withLore(ItemStack it, String... extra) {
        ItemMeta im = it.getItemMeta();
        List<String> l = im.hasLore() ? new ArrayList<>(im.getLore()) : new ArrayList<>();
        for (String s : extra) l.add(U.c(s));
        im.setLore(l); it.setItemMeta(im);
        return it;
    }
}
