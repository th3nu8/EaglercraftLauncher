package panes.net;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.event.weather.WeatherChangeEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Vector;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The hub: a floating island with an NPC for each game, a game menu on the compass, and a sidebar. */
public class Hub implements Listener {
    private final PanesNet pl;
    private World w;
    private Location spawn;
    private final Map<UUID, Board> boards = new HashMap<>();
    private final Set<UUID> hidden = new HashSet<>();
    private final Map<UUID, String> npcs = new HashMap<>();
    private final Map<String, ArmorStand> countHolos = new HashMap<>();

    /** id, Bungee server, colour, title, NPC angle in degrees. */
    private static final Object[][] MODES = {
            {"bedwars", PanesNet.BEDWARS, ChatColor.RED, "BEDWARS", 90.0},
            {"skyblock", PanesNet.SKYBLOCK, ChatColor.AQUA, "SKYBLOCK", 210.0},
            {"survival", PanesNet.SURVIVAL, ChatColor.GREEN, "SURVIVAL", 330.0},
    };

    Hub(PanesNet pl) { this.pl = pl; }

    void enable() {
        w = Bukkit.getWorlds().get(0);
        w.setGameRuleValue("doDaylightCycle", "false");
        w.setGameRuleValue("doMobSpawning", "false");
        w.setGameRuleValue("doWeatherCycle", "false");
        w.setGameRuleValue("announceAdvancements", "false");
        w.setTime(6000); w.setStorm(false); w.setDifficulty(Difficulty.PEACEFUL);
        spawn = new Location(w, 0.5, 101, 0.5, 180, 0);
        w.setSpawnLocation(0, 101, 0);
        File built = new File(pl.getDataFolder(), "hub-built-v1");
        if (!built.exists()) {
            pl.getLogger().info("Building the hub...");
            build();
            try { built.createNewFile(); } catch (Exception ignored) {}
        }
        for (Entity e : w.getEntities()) if (e instanceof ArmorStand || e instanceof Villager) e.remove();
        spawnNpcs();
        Bukkit.getPluginManager().registerEvents(this, pl);
        Bukkit.getScheduler().runTaskTimer(pl, this::tick, 20, 20);
        for (Player p : Bukkit.getOnlinePlayers()) setup(p);
    }

    void disable() {
        for (Entity e : w.getEntities()) if (e instanceof ArmorStand || e instanceof Villager) e.remove();
    }

    // ---------------------------------------------------------------- building

    private void build() {
        B.island(w, 0, 100, 0, 40, Material.GRASS, 0, Material.STONE, 0, 1234);
        // plaza: stone bricks with a quartz ring and chiseled accents
        for (int x = -14; x <= 14; x++)
            for (int z = -14; z <= 14; z++) {
                double d = Math.sqrt(x * x + z * z);
                if (d <= 14.5) B.set(w, x, 100, z, Material.SMOOTH_BRICK, (x + z) % 5 == 0 ? 3 : 0);
                if (d > 12.5 && d <= 13.6) B.set(w, x, 100, z, Material.QUARTZ_BLOCK, 0);
            }
        // paths out to each game
        for (Object[] m : MODES) {
            double a = Math.toRadians((Double) m[4]);
            for (int r = 14; r <= 28; r++)
                for (int s = -2; s <= 2; s++) {
                    int x = (int) Math.round(Math.cos(a) * r - Math.sin(a) * s), z = (int) Math.round(Math.sin(a) * r + Math.cos(a) * s);
                    B.set(w, x, 100, z, Material.SMOOTH_BRICK, Math.abs(s) == 2 ? 1 : 0);
                }
            int cx = (int) Math.round(Math.cos(a) * 30), cz = (int) Math.round(Math.sin(a) * 30);
            int clay = m[0].equals("bedwars") ? 14 : m[0].equals("skyblock") ? 3 : 5;
            for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
                B.set(w, cx + x, 100, cz + z, Material.STAINED_CLAY, (Math.abs(x) == 4 || Math.abs(z) == 4) ? 0 : clay);
                for (int y = 101; y <= 108; y++) B.set(w, cx + x, y, cz + z, Material.AIR);
            }
            // an arch of glass behind each NPC
            double ox = Math.cos(a), oz = Math.sin(a), px = -oz, pz = ox;
            for (int s = -4; s <= 4; s++)
                for (int y = 101; y <= 107; y++) {
                    boolean frame = Math.abs(s) == 4 || y == 107;
                    if (!frame && Math.abs(s) > 0 && y < 106) continue;
                    if (!frame) continue;
                    int x = (int) Math.round(cx + ox * 4 + px * s), z = (int) Math.round(cz + oz * 4 + pz * s);
                    B.set(w, x, y, z, Material.STAINED_GLASS, clay);
                }
            B.set(w, cx, 101, cz, Material.GOLD_PLATE);
        }
        // fountain
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
            double d = Math.sqrt(x * x + z * z);
            if (d <= 4.4) { B.set(w, x, 100, z, Material.QUARTZ_BLOCK); if (d > 3.4) B.set(w, x, 101, z, Material.QUARTZ_BLOCK, 0); else B.set(w, x, 101, z, Material.STATIONARY_WATER); }
        }
        for (int y = 101; y <= 104; y++) B.set(w, 0, y, 0, Material.QUARTZ_BLOCK, 2);
        B.set(w, 0, 105, 0, Material.SEA_LANTERN);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) B.set(w, d[0], 104, d[1], Material.STATIONARY_WATER);
        // lamps around the plaza
        for (int i = 0; i < 12; i++) {
            double a = i * Math.PI / 6 + 0.26;
            int x = (int) Math.round(Math.cos(a) * 16), z = (int) Math.round(Math.sin(a) * 16);
            for (int y = 101; y <= 103; y++) B.set(w, x, y, z, Material.FENCE);
            B.set(w, x, 104, z, Material.GLOWSTONE);
        }
        // trees and flowers on the grass
        java.util.Random r = new java.util.Random(77);
        for (int i = 0; i < 70; i++) {
            int x = r.nextInt(70) - 35, z = r.nextInt(70) - 35;
            double d = Math.sqrt(x * x + z * z);
            if (d < 19 || d > 34 || nearPath(x, z)) continue;
            if (w.getBlockAt(x, 100, z).getType() != Material.GRASS) continue;
            if (r.nextInt(3) == 0) B.tree(w, x, 101, z, r.nextInt(6), 4 + r.nextInt(3));
            else B.set(w, x, 101, z, r.nextBoolean() ? Material.RED_ROSE : Material.YELLOW_FLOWER, r.nextBoolean() ? 0 : (r.nextInt(8)));
        }
        // welcome sign stones over the spawn
        B.fill(w, -3, 109, -14, 3, 109, -14, Material.AIR, 0);
    }

    private boolean nearPath(int x, int z) {
        for (Object[] m : MODES) {
            double a = Math.toRadians((Double) m[4]);
            double along = x * Math.cos(a) + z * Math.sin(a), side = -x * Math.sin(a) + z * Math.cos(a);
            if (along > 10 && along < 36 && Math.abs(side) < 6) return true;
        }
        return false;
    }

    private void spawnNpcs() {
        Villager.Profession[] prof = {Villager.Profession.BLACKSMITH, Villager.Profession.LIBRARIAN, Villager.Profession.FARMER};
        int i = 0;
        for (Object[] m : MODES) {
            double a = Math.toRadians((Double) m[4]);
            Location l = new Location(w, Math.cos(a) * 30 + 0.5, 101, Math.sin(a) * 30 + 0.5);
            l.setDirection(new Vector(-Math.cos(a), 0, -Math.sin(a)));
            Villager v = (Villager) w.spawnEntity(l, org.bukkit.entity.EntityType.VILLAGER);
            v.setProfession(prof[i++]);
            v.setAI(false); v.setInvulnerable(true); v.setSilent(true); v.setCollidable(false);
            v.setCustomName((ChatColor) m[2] + "" + ChatColor.BOLD + m[3]); v.setCustomNameVisible(true);
            v.setRemoveWhenFarAway(false);
            npcs.put(v.getUniqueId(), (String) m[0]);
            B.holo(l.clone().add(0, 2.35, 0), ChatColor.GRAY + "Click to play");
            countHolos.put((String) m[1], B.holo(l.clone().add(0, 2.65, 0), ChatColor.YELLOW + "0 playing"));
        }
        B.holo(new Location(w, 0.5, 107.4, 0.5), ChatColor.GOLD + "" + ChatColor.BOLD + "PANES NETWORK");
        B.holo(new Location(w, 0.5, 107.0, 0.5), ChatColor.GRAY + "Pick a game with your compass or an NPC");
    }

    // ---------------------------------------------------------------- players

    void spawn(Player p) { p.teleport(spawn); p.setFallDistance(0); }

    private void setup(Player p) {
        p.setGameMode(p.isOp() && p.getGameMode() == GameMode.CREATIVE ? GameMode.CREATIVE : GameMode.ADVENTURE);
        p.setHealth(p.getMaxHealth()); p.setFoodLevel(20); p.setSaturation(20); p.setExp(0); p.setLevel(0);
        p.setAllowFlight(true); p.setFlying(false);
        p.getInventory().clear(); p.getInventory().setArmorContents(null);
        p.getInventory().setItem(0, item(Material.COMPASS, 0, ChatColor.GREEN + "Game Menu " + ChatColor.GRAY + "(Right Click)", ChatColor.GRAY + "Pick a game to play."));
        p.getInventory().setItem(8, hiderItem(hidden.contains(p.getUniqueId())));
        p.getInventory().setHeldItemSlot(0);
        boards.put(p.getUniqueId(), new Board(p, ChatColor.GOLD + "" + ChatColor.BOLD + "PANES NETWORK"));
        for (UUID u : hidden) { Player h = Bukkit.getPlayer(u); if (h != null) h.hidePlayer(pl, p); }
    }

    private static ItemStack item(Material m, int data, String name, String... lore) {
        ItemStack it = new ItemStack(m, 1, (short) data);
        ItemMeta im = it.getItemMeta();
        im.setDisplayName(name); im.setLore(new ArrayList<>(Arrays.asList(lore)));
        im.addItemFlags(ItemFlag.values());
        it.setItemMeta(im);
        return it;
    }

    private static ItemStack hiderItem(boolean hiding) {
        return hiding ? item(Material.INK_SACK, 8, ChatColor.WHITE + "Players: " + ChatColor.RED + "Hidden " + ChatColor.GRAY + "(Right Click)")
                : item(Material.INK_SACK, 10, ChatColor.WHITE + "Players: " + ChatColor.GREEN + "Visible " + ChatColor.GRAY + "(Right Click)");
    }

    private void tick() {
        for (Map.Entry<String, ArmorStand> e : countHolos.entrySet())
            e.getValue().setCustomName(ChatColor.YELLOW + "" + pl.count(e.getKey()) + " playing");
        String date = new SimpleDateFormat("MM/dd/yy").format(new Date());
        for (Player p : Bukkit.getOnlinePlayers()) {
            Board b = boards.get(p.getUniqueId());
            if (b == null) continue;
            List<String> l = new ArrayList<>();
            l.add(ChatColor.GRAY + date);
            l.add(" ");
            l.add(ChatColor.WHITE + "Player: " + ChatColor.GREEN + p.getName());
            l.add("  ");
            l.add(ChatColor.RED + "Bedwars: " + ChatColor.WHITE + pl.count(PanesNet.BEDWARS));
            l.add(ChatColor.AQUA + "SkyBlock: " + ChatColor.WHITE + pl.count(PanesNet.SKYBLOCK));
            l.add(ChatColor.GREEN + "Survival: " + ChatColor.WHITE + pl.count(PanesNet.SURVIVAL));
            l.add("   ");
            l.add(ChatColor.WHITE + "Online: " + ChatColor.GREEN + Math.max(pl.count("ALL"), Bukkit.getOnlinePlayers().size()));
            l.add("    ");
            l.add(ChatColor.YELLOW + "Panes Minecraft");
            b.lines(l);
            if (p.getLocation().getY() < 60) spawn(p);
        }
    }

    // ---------------------------------------------------------------- menus

    private static class Menu implements InventoryHolder {
        final String id; Inventory inv;
        Menu(String id) { this.id = id; }
        public Inventory getInventory() { return inv; }
    }

    private void openGames(Player p) {
        Menu m = new Menu("games");
        Inventory inv = Bukkit.createInventory(m, 27, "Game Menu");
        m.inv = inv;
        ItemStack pane = item(Material.STAINED_GLASS_PANE, 15, " ");
        for (int i = 0; i < 27; i++) inv.setItem(i, pane);
        inv.setItem(11, item(Material.BED, 14, ChatColor.RED + "" + ChatColor.BOLD + "Bedwars",
                ChatColor.GRAY + "Protect your bed, destroy the", ChatColor.GRAY + "others, be the last team standing.", "",
                ChatColor.GRAY + "Solo, Doubles and Squads.", "", ChatColor.YELLOW + "" + pl.count(PanesNet.BEDWARS) + " playing", ChatColor.GREEN + "Click to pick a mode!"));
        inv.setItem(13, item(Material.GRASS, 0, ChatColor.AQUA + "" + ChatColor.BOLD + "SkyBlock",
                ChatColor.GRAY + "Grow your own island, level skills,", ChatColor.GRAY + "fight bosses, run dungeons and", ChatColor.GRAY + "trade on the Bazaar.", "",
                ChatColor.YELLOW + "" + pl.count(PanesNet.SKYBLOCK) + " playing", ChatColor.GREEN + "Click to play!"));
        inv.setItem(15, item(Material.DIAMOND_PICKAXE, 0, ChatColor.GREEN + "" + ChatColor.BOLD + "Survival",
                ChatColor.GRAY + "The Panes survival world, with", ChatColor.GRAY + "land claims and Mist achievements.", "",
                ChatColor.YELLOW + "" + pl.count(PanesNet.SURVIVAL) + " playing", ChatColor.GREEN + "Click to play!"));
        p.openInventory(inv);
    }

    private void openBedwars(Player p) {
        Menu m = new Menu("bedwars");
        Inventory inv = Bukkit.createInventory(m, 27, "Bedwars");
        m.inv = inv;
        ItemStack pane = item(Material.STAINED_GLASS_PANE, 14, " ");
        for (int i = 0; i < 27; i++) inv.setItem(i, pane);
        inv.setItem(10, item(Material.BED, 14, ChatColor.GREEN + "Solo", ChatColor.GRAY + "8 teams of 1.", "", ChatColor.YELLOW + "Click to play!"));
        inv.setItem(12, item(Material.BED, 11, ChatColor.GREEN + "Doubles", ChatColor.GRAY + "8 teams of 2.", "", ChatColor.YELLOW + "Click to play!"));
        inv.setItem(14, item(Material.BED, 5, ChatColor.GREEN + "Squads", ChatColor.GRAY + "4 teams of 4.", "", ChatColor.YELLOW + "Click to play!"));
        inv.setItem(16, item(Material.ENDER_PEARL, 0, ChatColor.AQUA + "Bedwars Lobby", ChatColor.GRAY + "Browse every map and stats.", "", ChatColor.YELLOW + "Click to go!"));
        inv.setItem(22, item(Material.ARROW, 0, ChatColor.GRAY + "Back"));
        p.openInventory(inv);
    }

    private void pick(Player p, String mode) {
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 1, 1);
        switch (mode) {
            case "bedwars": openBedwars(p); break;
            case "skyblock": p.closeInventory(); pl.send(p, PanesNet.SKYBLOCK, null); break;
            case "survival": p.closeInventory(); pl.send(p, PanesNet.SURVIVAL, null); break;
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player)) return;
        Player p = (Player) e.getWhoClicked();
        if (p.getGameMode() == GameMode.CREATIVE) return;
        e.setCancelled(true);
        InventoryHolder h = e.getInventory().getHolder();
        if (!(h instanceof Menu) || e.getRawSlot() >= e.getInventory().getSize()) return;
        String id = ((Menu) h).id;
        int s = e.getRawSlot();
        if (id.equals("games")) {
            if (s == 11) pick(p, "bedwars"); else if (s == 13) pick(p, "skyblock"); else if (s == 15) pick(p, "survival");
        } else if (id.equals("bedwars")) {
            String g = s == 10 ? "Solo" : s == 12 ? "Doubles" : s == 14 ? "Squads" : null;
            if (g != null || s == 16) { p.closeInventory(); pl.send(p, PanesNet.BEDWARS, g); }
            else if (s == 22) openGames(p);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) { if (e.getWhoClicked().getGameMode() != GameMode.CREATIVE) e.setCancelled(true); }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (e.getAction() == Action.PHYSICAL) {
            if (e.getClickedBlock() != null && e.getClickedBlock().getType() == Material.GOLD_PLATE) {
                e.setCancelled(true);
                Location l = e.getClickedBlock().getLocation();
                for (Object[] m : MODES) {
                    double a = Math.toRadians((Double) m[4]);
                    if (Math.abs(Math.cos(a) * 30 - l.getX()) < 2 && Math.abs(Math.sin(a) * 30 - l.getZ()) < 2 && !p.hasMetadata("panesPlate")) {
                        p.setMetadata("panesPlate", new org.bukkit.metadata.FixedMetadataValue(pl, true));
                        Bukkit.getScheduler().runTaskLater(pl, () -> p.removeMetadata("panesPlate", pl), 40);
                        pick(p, (String) m[0]);
                    }
                }
            }
            return;
        }
        if (p.getGameMode() != GameMode.CREATIVE) e.setCancelled(true);
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack it = e.getItem();
        if (it == null) return;
        if (it.getType() == Material.COMPASS) openGames(p);
        else if (it.getType() == Material.INK_SACK) {
            boolean hide = hidden.add(p.getUniqueId());
            if (!hide) hidden.remove(p.getUniqueId());
            for (Player o : Bukkit.getOnlinePlayers()) if (o != p) { if (hide) p.hidePlayer(pl, o); else p.showPlayer(pl, o); }
            p.getInventory().setItem(8, hiderItem(hide));
            p.sendMessage(hide ? ChatColor.GRAY + "Players hidden." : ChatColor.GREEN + "Players visible.");
        }
    }

    @EventHandler
    public void onEntity(PlayerInteractEntityEvent e) {
        e.setCancelled(true);
        String m = npcs.get(e.getRightClicked().getUniqueId());
        if (m != null) pick(e.getPlayer(), m);
    }

    @EventHandler
    public void onEntityAt(PlayerInteractAtEntityEvent e) { e.setCancelled(true); }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoin(PlayerJoinEvent e) {
        e.setJoinMessage(null);
        Player p = e.getPlayer();
        setup(p);
        spawn(p);
        p.sendTitle(ChatColor.GOLD + "" + ChatColor.BOLD + "PANES", ChatColor.GRAY + "Pick a game with your compass", 10, 50, 15);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { e.setQuitMessage(null); boards.remove(e.getPlayer().getUniqueId()); hidden.remove(e.getPlayer().getUniqueId()); }

    @EventHandler
    public void onFlight(PlayerToggleFlightEvent e) {   // double jump
        Player p = e.getPlayer();
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) return;
        e.setCancelled(true);
        p.setAllowFlight(false); p.setFlying(false);
        p.setVelocity(p.getLocation().getDirection().multiply(1.3).setY(0.9));
        p.playSound(p.getLocation(), Sound.ENTITY_BAT_TAKEOFF, 0.6f, 1.4f);
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        Player p = e.getPlayer();
        if (!p.getAllowFlight() && p.isOnGround() && p.getGameMode() == GameMode.ADVENTURE) p.setAllowFlight(true);
    }

    @EventHandler public void onDamage(EntityDamageEvent e) { e.setCancelled(true); if (e.getCause() == EntityDamageEvent.DamageCause.VOID && e.getEntity() instanceof Player) spawn((Player) e.getEntity()); }
    @EventHandler public void onFood(FoodLevelChangeEvent e) { e.setCancelled(true); }
    @EventHandler public void onDrop(PlayerDropItemEvent e) { if (e.getPlayer().getGameMode() != GameMode.CREATIVE) e.setCancelled(true); }
    @EventHandler public void onSwap(PlayerSwapHandItemsEvent e) { e.setCancelled(true); }
    @EventHandler public void onBreak(BlockBreakEvent e) { if (e.getPlayer().getGameMode() != GameMode.CREATIVE) e.setCancelled(true); }
    @EventHandler public void onPlace(BlockPlaceEvent e) { if (e.getPlayer().getGameMode() != GameMode.CREATIVE) e.setCancelled(true); }
    @EventHandler public void onWeather(WeatherChangeEvent e) { if (e.toWeatherState()) e.setCancelled(true); }
    @EventHandler public void onSpawn(CreatureSpawnEvent e) { if (e.getSpawnReason() != CreatureSpawnEvent.SpawnReason.CUSTOM) e.setCancelled(true); }
}
