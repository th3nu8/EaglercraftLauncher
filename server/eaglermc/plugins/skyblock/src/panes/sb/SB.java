package panes.sb;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.*;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** PanesSkyBlock: a Hypixel-style SkyBlock for the Panes network's SkyBlock server. */
public class SB extends JavaPlugin implements Listener {
    public static SB p;
    public static void log(String s) { if (p != null) p.getLogger().info(s); }

    public static boolean inSkyBlock(World w) { return w != null && (w == World2.w || w == Islands.world || w == Dungeons.w); }
    public static boolean inSkyBlock(Player pl) { return inSkyBlock(pl.getWorld()); }

    final Map<UUID, Board> boards = new HashMap<>();

    @Override
    public ChunkGenerator getDefaultWorldGenerator(String world, String id) { return new EmptyGen(); }

    @Override
    public void onEnable() {
        p = this;
        getDataFolder().mkdirs();
        Data.init(getDataFolder());
        Items.load();
        Mobs.load();
        List<String> missing = Items.missing();
        log("Loaded " + Items.ALL.size() + " items, " + Recipes.ALL.size() + " recipes, " + Colls.ALL.size() + " collections, " + Mobs.DEFS.size() + " mobs, " + Quests.ALL.size() + " quests.");
        if (!missing.isEmpty()) log("Recipes refer to unknown items: " + missing.subList(0, Math.min(20, missing.size())));
        World2.init();
        Islands.init();
        Dungeons.init();
        Bazaar.load();
        Auction.load();
        for (Listener l : new Listener[]{this, new Gui.L(), new Combat(), new Abilities(), new Islands(), new World2(), new Npcs(), new Crafting(), new Smithing(), new Fishing(), new Dungeons(), new PlayerNpcs()})
            getServer().getPluginManager().registerEvents(l, this);
        Bukkit.getScheduler().runTaskTimer(this, Stats::tick, 10, 10);
        Bukkit.getScheduler().runTaskTimer(this, Mobs::tick, 20, 20);
        Bukkit.getScheduler().runTaskTimer(this, Pets::tick, 2, 2);
        Bukkit.getScheduler().runTaskTimer(this, PlayerNpcs::tick, 10, 5);
        Bukkit.getScheduler().runTaskTimer(this, this::sidebar, 20, 20);
        Bukkit.getScheduler().runTaskTimer(this, () -> { Data.saveAll(); Islands.saveAll(); Bazaar.save(); Auction.tidy(); Auction.save(); }, 6000, 6000);
        Bukkit.getScheduler().runTaskTimer(this, () -> { for (Player pl : Bukkit.getOnlinePlayers()) Menus.interest(pl); Islands.cleanup(); }, 1200, 1200);
        Bukkit.getScheduler().runTaskTimer(this, Bazaar::relax, 12000, 12000);
        for (Player pl : Bukkit.getOnlinePlayers()) { join(pl); PlayerNpcs.inject(pl); }
    }

    @Override
    public void onDisable() {
        for (Player pl : Bukkit.getOnlinePlayers()) { Pets.remove(pl); PlayerNpcs.uninject(pl); }
        PlayerNpcs.clear();
        for (Mobs.Mob m : new ArrayList<>(Mobs.LIVE.values())) Mobs.remove(m);
        World2.restoreAll();
        Data.saveAll();
        Islands.saveAll();
        Bazaar.save();
        Auction.save();
    }

    // ---------------------------------------------------------------- players

    void join(Player pl) {
        Profile pr = Data.get(pl);
        boolean first = pr.island < 0;
        Quests.rollDailies(pr);
        pl.setGameMode(GameMode.SURVIVAL);
        if (first) {
            Islands.create(pl);
            pl.getInventory().clear();
            pl.sendTitle(ChatColor.AQUA + "" + ChatColor.BOLD + "SKYBLOCK", ChatColor.GRAY + "Welcome to your island!", 10, 70, 20);
            pl.sendMessage(ChatColor.AQUA + "Welcome to SkyBlock! " + ChatColor.GRAY + "Open the " + ChatColor.GREEN + "SkyBlock Menu" + ChatColor.GRAY + " (Nether Star) for everything. Step on the gold plate to visit the hub.");
            pr.purse = 500;
        }
        pl.getInventory().setItem(8, Menus.menuItem());
        Stats.St st = Stats.of(pl);
        Stats.refresh(pl);
        st.hp = st.maxHp(); st.mana = st.maxMana();
        Stats.syncHearts(pl);
        Board board = new Board(pl, ChatColor.YELLOW + "" + ChatColor.BOLD + "SKYBLOCK");
        board.hideNames(PlayerNpcs.names());
        boards.put(pl.getUniqueId(), board);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!pl.isOnline()) return;
            if (first || pl.getWorld() == Islands.world) Islands.home(pl);
            else if (!inSkyBlock(pl) || pl.getWorld() == Dungeons.w) World2.spawn(pl);
            Pets.refresh(pl);
            if (pr.claimCoins > 0) pl.sendMessage(ChatColor.GOLD + "You have " + U.n(pr.claimCoins) + " coins waiting at the Auction House.");
        }, 5);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoin(PlayerJoinEvent e) { e.setJoinMessage(null); join(e.getPlayer()); }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        e.setQuitMessage(null);
        Player pl = e.getPlayer();
        Pets.remove(pl);
        for (Mobs.Mob m : new ArrayList<>(Mobs.LIVE.values())) if (pl.getUniqueId().equals(m.owner)) { Slayers.failed(m); Mobs.remove(m); }
        Data.unload(pl.getUniqueId());
        Stats.forget(pl);
        boards.remove(pl.getUniqueId());
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) { Bukkit.getScheduler().runTaskLater(this, () -> Pets.refresh(e.getPlayer()), 5); }

    @EventHandler
    public void onHeld(PlayerItemHeldEvent e) { Bukkit.getScheduler().runTask(this, () -> Stats.refresh(e.getPlayer())); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onMenuUse(PlayerInteractEvent e) {
        if (e.getAction() == Action.PHYSICAL) return;
        if (Menus.isMenuItem(e.getItem())) { e.setCancelled(true); if (e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) Menus.main(e.getPlayer()); }
    }

    @EventHandler
    public void onMenuMove(InventoryClickEvent e) {
        if (Menus.isMenuItem(e.getCurrentItem()) || Menus.isMenuItem(e.getCursor()) || e.getHotbarButton() == 8 && e.getWhoClicked() instanceof Player) {
            if (Menus.isMenuItem(e.getCurrentItem()) && e.getClick().isRightClick() && !(e.getInventory().getHolder() instanceof Gui)) Bukkit.getScheduler().runTask(this, () -> Menus.main((Player) e.getWhoClicked()));
            e.setCancelled(true);
        }
    }

    @EventHandler public void onMenuDrop(PlayerDropItemEvent e) { if (Menus.isMenuItem(e.getItemDrop().getItemStack())) e.setCancelled(true); }
    @EventHandler public void onSwap(PlayerSwapHandItemsEvent e) { if (Menus.isMenuItem(e.getOffHandItem()) || Menus.isMenuItem(e.getMainHandItem())) e.setCancelled(true); }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent e) {
        Profile pr = Data.get(e.getPlayer());
        int lvl = 0; for (String s : Skills.ALL) lvl += pr.skill(s);
        e.setFormat(ChatColor.DARK_GRAY + "[" + ChatColor.AQUA + (lvl / Skills.ALL.length) + ChatColor.DARK_GRAY + "] " + ChatColor.WHITE + "%s" + ChatColor.GRAY + ": " + ChatColor.WHITE + "%s");
    }

    void npcTeams() { for (Board b : boards.values()) b.hideNames(PlayerNpcs.names()); }

    void sidebar() {
        String date = new SimpleDateFormat("MM/dd/yy").format(new Date());
        for (Player pl : Bukkit.getOnlinePlayers()) {
            Board b = boards.get(pl.getUniqueId());
            if (b == null) continue;
            Profile pr = Data.get(pl);
            List<String> l = new ArrayList<>();
            l.add(ChatColor.GRAY + date);
            l.add(" ");
            String zone = World2.zoneAt(pl.getLocation());
            l.add(ChatColor.GRAY + " ⏣ " + (zone.equals("Your Island") ? ChatColor.GREEN : ChatColor.AQUA) + zone.replace("Deep Caverns: ", ""));
            l.add("  ");
            l.add(ChatColor.WHITE + "Purse: " + ChatColor.GOLD + U.nInt(pr.purse));
            l.add(ChatColor.WHITE + "Bank: " + ChatColor.GOLD + U.sh(pr.bank));
            l.add("   ");
            if (Dungeons.inDungeon(pl)) {
                Dungeons.Run r = Dungeons.IN.get(pl.getUniqueId());
                l.add(ChatColor.RED + "Floor " + U.roman(r.floor));
                l.add(ChatColor.GRAY + "Keys: " + ChatColor.WHITE + r.keys + (r.bloodKey ? ChatColor.RED + " +Blood" : ""));
                l.add(ChatColor.GRAY + "Secrets: " + ChatColor.WHITE + r.secrets + "/" + r.secretsTotal);
                l.add(ChatColor.GRAY + "Time: " + ChatColor.WHITE + U.time(System.currentTimeMillis() - r.start));
            } else if (pr.slayerQuest != null) {
                String[] q = pr.slayerQuest.split(":");
                l.add(ChatColor.WHITE + "Slayer Quest");
                l.add(ChatColor.RED + Reqs.slayerName(q[0]) + " " + U.roman(Integer.parseInt(q[1])));
                l.add(pr.slayerBossUp ? ChatColor.YELLOW + "Slay the boss!" : ChatColor.GRAY + "(" + ChatColor.YELLOW + U.n(pr.slayerProgress) + ChatColor.GRAY + "/" + ChatColor.RED + Slayers.NEED[Integer.parseInt(q[1]) - 1] + ChatColor.GRAY + ") XP");
            } else {
                String obj = Quests.current(pr);
                if (obj != null) {
                    l.add(ChatColor.WHITE + "Objective");
                    for (String s : U.wrap(obj, ChatColor.YELLOW.toString())) if (l.size() < 13) l.add(s.length() > 32 ? s.substring(0, 32) : s);
                }
            }
            l.add("    ");
            l.add(ChatColor.YELLOW + "Panes SkyBlock");
            b.lines(l);
        }
    }

    // ---------------------------------------------------------------- commands

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        String c = cmd.getName().toLowerCase();
        if (c.equals("sbadmin")) return admin(s, a);
        if (!(s instanceof Player)) { s.sendMessage("Players only."); return true; }
        Player pl = (Player) s;
        switch (c) {
            case "sbmenu": Menus.main(pl); return true;
            case "is":
                if (a.length == 0 || a[0].equalsIgnoreCase("home") || a[0].equalsIgnoreCase("go")) { Islands.home(pl); return true; }
                switch (a[0].toLowerCase()) {
                    case "visit": if (a.length > 1) Islands.visit(pl, a[1]); return true;
                    case "sethome": {
                        Islands.Isl i = Islands.at(pl.getLocation());
                        if (!Islands.member(i, pl)) { U.no(pl, "Stand on your island first."); return true; }
                        i.sx = pl.getLocation().getX(); i.sy = pl.getLocation().getY(); i.sz = pl.getLocation().getZ(); i.yaw = pl.getLocation().getYaw();
                        pl.sendMessage(ChatColor.GREEN + "Island spawn set."); return true;
                    }
                    case "invite": {
                        if (a.length < 2) return true;
                        Player o = Bukkit.getPlayer(a[1]);
                        if (o == null) { U.no(pl, "That player isn't online."); return true; }
                        Islands.Isl i = Islands.mine(pl, true);
                        if (!pl.getUniqueId().toString().equals(i.owner)) { U.no(pl, "Only the island owner can invite."); return true; }
                        INVITE.put(o.getUniqueId(), i.idx);
                        o.sendMessage(ChatColor.AQUA + pl.getName() + " invited you to build on their island. Type " + ChatColor.GREEN + "/is accept");
                        pl.sendMessage(ChatColor.GREEN + "Invite sent.");
                        return true;
                    }
                    case "accept": {
                        Integer idx = INVITE.remove(pl.getUniqueId());
                        Islands.Isl i = idx == null ? null : Islands.get(idx);
                        if (i == null) { U.no(pl, "You don't have an island invite."); return true; }
                        if (!i.members.contains(pl.getUniqueId().toString())) i.members.add(pl.getUniqueId().toString());
                        Islands.save(i);
                        pl.sendMessage(ChatColor.GREEN + "You can now build on " + i.ownerName + "'s island. " + ChatColor.GRAY + "/is visit " + i.ownerName);
                        return true;
                    }
                    case "kick": {
                        if (a.length < 2) return true;
                        Islands.Isl i = Islands.mine(pl, true);
                        Player o = Bukkit.getPlayer(a[1]);
                        if (o != null) i.members.remove(o.getUniqueId().toString());
                        Islands.save(i);
                        pl.sendMessage(ChatColor.YELLOW + "Removed " + a[1] + " from your island.");
                        return true;
                    }
                }
                pl.sendMessage(ChatColor.YELLOW + "/is, /is visit <player>, /is invite <player>, /is accept, /is kick <player>, /is sethome");
                return true;
            case "warp": {
                if (a.length == 0) { Menus.warps(pl); return true; }
                String q = String.join(" ", a).toLowerCase();
                if (q.equals("hub") || q.equals("village")) { World2.spawn(pl); return true; }
                if (q.equals("home") || q.equals("island")) { Islands.home(pl); return true; }
                for (String z : World2.ZONES.keySet()) if (z.toLowerCase().contains(q)) { World2.warp(pl, z); return true; }
                U.no(pl, "There's no warp called " + q + ".");
                return true;
            }
            case "visit": if (a.length > 0) Islands.visit(pl, a[0]); return true;
            case "party": Dungeons.partyCmd(pl, a); return true;
            case "pets": Pets.menu(pl); return true;
            case "craft": Crafting.open(pl); return true;
            case "recipes": Crafting.book(pl, null, 0); return true;
            case "skills": Menus.skills(pl); return true;
            case "collections": Menus.collections(pl, null); return true;
            case "quests": Menus.quests(pl); return true;
            case "dungeon": if (a.length > 0 && a[0].equalsIgnoreCase("leave")) Dungeons.leaveRun(pl); else Dungeons.menu(pl); return true;
        }
        return false;
    }

    static final Map<UUID, Integer> INVITE = new HashMap<>();

    boolean admin(CommandSender s, String[] a) {
        if (!s.isOp()) { s.sendMessage(ChatColor.RED + "Ops only."); return true; }
        if (a.length == 0) { s.sendMessage(ChatColor.YELLOW + "/sbadmin give <player> <item> [amount] | coins <player> <amount> | xp <player> <skill> <amount> | items [search] | spawn <mob> | reloadhub"); return true; }
        switch (a[0].toLowerCase()) {
            case "give": {
                if (a.length < 3) return true;
                Player t = Bukkit.getPlayer(a[1]);
                String id = a[2].toUpperCase();
                if (t == null || Items.get(id) == null) { s.sendMessage(ChatColor.RED + "Unknown player or item. Try /sbadmin items <search>."); return true; }
                Gui.give(t, Items.make(id, a.length > 3 ? Integer.parseInt(a[3]) : 1));
                s.sendMessage(ChatColor.GREEN + "Gave " + id + " to " + t.getName() + ".");
                return true;
            }
            case "coins": { Player t = Bukkit.getPlayer(a[1]); if (t != null) { Data.get(t).purse += Double.parseDouble(a[2]); s.sendMessage(ChatColor.GREEN + "Done."); } return true; }
            case "xp": { Player t = Bukkit.getPlayer(a[1]); if (t != null) { Skills.add(t, a[2].toUpperCase(), Double.parseDouble(a[3])); s.sendMessage(ChatColor.GREEN + "Done."); } return true; }
            case "items": {
                String q = a.length > 1 ? a[1].toUpperCase() : "";
                List<String> l = new ArrayList<>();
                for (String id : Items.ALL.keySet()) if (id.contains(q) && l.size() < 60) l.add(id);
                s.sendMessage(ChatColor.YELLOW + "" + Items.ALL.size() + " items. " + ChatColor.GRAY + String.join(", ", l));
                return true;
            }
            case "spawn": { if (s instanceof Player && a.length > 1) Mobs.spawn(a[1], ((Player) s).getLocation()); return true; }
            case "reloadhub": { World2.populate(); s.sendMessage(ChatColor.GREEN + "NPCs and spawners respawned."); return true; }
        }
        return true;
    }

    /** Items that should never be lost (menu item) stay in slot 9 after respawn. */
    @EventHandler public void onRespawn(PlayerRespawnEvent e) { Bukkit.getScheduler().runTask(this, () -> e.getPlayer().getInventory().setItem(8, Menus.menuItem())); }

    public static ItemStack menuItem() { return Menus.menuItem(); }
}
