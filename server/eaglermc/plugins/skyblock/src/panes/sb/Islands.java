package panes.sb;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.util.EulerAngle;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Private islands: one per player (friends can be added), with minions that work while you're away. */
public final class Islands implements Listener {
    public static final class MinionData {
        public String type; public int tier; public double x, y, z;
        public Map<String, Long> store = new LinkedHashMap<>();
        public long last; public String fuel; public long fuelUntil; public String upgrade, upgrade2;
        public transient UUID stand; public transient boolean swing;
        public long total() { long t = 0; for (long v : store.values()) t += v; return t; }
    }
    public static final class Isl {
        public int idx; public String owner, ownerName; public List<String> members = new ArrayList<>();
        public double sx, sy, sz; public float yaw;
        public List<MinionData> minions = new ArrayList<>();
        public boolean visitors = true; public long created;
    }

    public static World world;
    static final int SPACING = 800, HALF = 160;
    static final Map<Integer, Isl> LOADED = new HashMap<>();

    public static void init() {
        world = Bukkit.getWorld("sb_islands");
        if (world == null) world = Bukkit.createWorld(new WorldCreator("sb_islands").generator(new EmptyGen()).generateStructures(false));
        world.setGameRuleValue("doMobSpawning", "false");
        world.setGameRuleValue("keepInventory", "true");
        world.setGameRuleValue("announceAdvancements", "false");
        world.setSpawnLocation(0, 100, 0);
        for (Entity e : world.getEntities()) if (e.getScoreboardTags().contains("sbminion") || e.getScoreboardTags().contains("sbholo")) e.remove();
        Bukkit.getScheduler().runTaskTimer(SB.p, Islands::tickMinions, 100, 100);
    }

    static Location center(int idx) { return new Location(world, (idx % 64) * SPACING + 0.5, 100, (idx / 64) * SPACING + 0.5); }

    static File file(int idx) { return new File(Data.dir, "islands/" + idx + ".json"); }

    public static Isl get(int idx) {
        if (idx < 0) return null;
        Isl i = LOADED.get(idx);
        if (i != null) return i;
        i = Data.read(file(idx), Isl.class);
        if (i == null) return null;
        LOADED.put(idx, i);
        spawnMinions(i);
        return i;
    }

    public static void save(Isl i) { Data.write(file(i.idx), i); }
    public static void saveAll() { for (Isl i : LOADED.values()) save(i); }

    /** Island whose area contains l (null outside any island). */
    public static Isl at(Location l) {
        if (l.getWorld() != world) return null;
        int gx = (int) Math.floor((l.getX() + SPACING / 2.0) / SPACING), gz = (int) Math.floor((l.getZ() + SPACING / 2.0) / SPACING);
        if (gx < 0 || gx >= 64 || gz < 0) return null;
        Location c = center(gz * 64 + gx);
        if (Math.abs(l.getX() - c.getX()) > HALF || Math.abs(l.getZ() - c.getZ()) > HALF) return null;
        return get(gz * 64 + gx);
    }

    public static boolean member(Isl i, Player p) { return i != null && (p.getUniqueId().toString().equals(i.owner) || i.members.contains(p.getUniqueId().toString()) || p.hasPermission("panes.sb.admin") && p.getGameMode() == org.bukkit.GameMode.CREATIVE); }
    public static boolean onOwnIsland(Player p) { return member(at(p.getLocation()), p); }

    public static Isl mine(Player p, boolean create) {
        Profile pr = Data.get(p);
        Isl i = get(pr.island);
        if (i == null && create) i = create(p);
        return i;
    }

    static synchronized int nextIndex() {
        File f = new File(Data.dir, "islands/next.txt");
        int n = 0;
        try { if (f.exists()) n = Integer.parseInt(new String(java.nio.file.Files.readAllBytes(f.toPath())).trim()); } catch (Exception ignored) {}
        while (file(n).exists()) n++;
        try { java.nio.file.Files.write(f.toPath(), String.valueOf(n + 1).getBytes()); } catch (Exception ignored) {}
        return n;
    }

    static Isl create(Player p) {
        Isl i = new Isl();
        i.idx = nextIndex(); i.owner = p.getUniqueId().toString(); i.ownerName = p.getName(); i.created = System.currentTimeMillis();
        Location c = center(i.idx);
        int cx = c.getBlockX(), cz = c.getBlockZ(), y = 99;
        World2.island(world, cx, y, cz, 9, Material.GRASS, 0, Material.DIRT, 0, i.idx * 31L);
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int k = 1; k <= 3; k++) world.getBlockAt(cx + dx, y - k - 3, cz + dz).setType(Material.STONE);
        world.getBlockAt(cx, y - 7, cz).setType(Material.BEDROCK);
        World2.tree(world, cx - 4, y + 1, cz - 3, 0, 5);
        // portal back to the hub: a gold plate in a purple frame
        int px = cx + 5, pz = cz;
        for (int dz = -2; dz <= 2; dz++) for (int dy = 0; dy <= 4; dy++) if (Math.abs(dz) == 2 || dy == 4) world.getBlockAt(px + 1, y + 1 + dy, pz + dz).setType(Material.STAINED_GLASS);
        for (int dz = -2; dz <= 2; dz++) for (int dy = 0; dy <= 4; dy++) { Block b = world.getBlockAt(px + 1, y + 1 + dy, pz + dz); if (b.getType() == Material.STAINED_GLASS) b.setData((byte) 10); }
        world.getBlockAt(px, y + 1, pz).setType(Material.GOLD_PLATE);
        // starter chest
        Block chest = world.getBlockAt(cx + 2, y + 1, cz - 3);
        chest.setType(Material.CHEST);
        if (chest.getState() instanceof Chest) {
            Chest ch = (Chest) chest.getState();
            String[] start = {"ROOKIE_PICKAXE", "ROOKIE_AXE", "BASIC_WHEAT_HOE", "ROOKIE_ROD", "ROTTING_SWORD"};
            for (String s : start) ch.getBlockInventory().addItem(Items.make(s, 1));
            ch.getBlockInventory().addItem(new ItemStack(Material.SAPLING, 4), new ItemStack(Material.SEEDS, 8), new ItemStack(Material.MELON_SEEDS, 2),
                    new ItemStack(Material.PUMPKIN_SEEDS, 2), new ItemStack(Material.SUGAR_CANE, 3), new ItemStack(Material.WATER_BUCKET), new ItemStack(Material.LAVA_BUCKET),
                    new ItemStack(Material.BREAD, 16), Items.make("COBBLESTONE_MINION_1", 1));
        }
        i.sx = cx + 0.5; i.sy = y + 1; i.sz = cz + 2.5; i.yaw = 180;
        LOADED.put(i.idx, i);
        save(i);
        Data.get(p).island = i.idx;
        U.holo(new Location(world, px + 0.5, y + 3.2, pz + 0.5), "&b&lTo the Hub");
        U.holo(new Location(world, px + 0.5, y + 2.8, pz + 0.5), "&7Step on the plate");
        p.sendMessage(ChatColor.GREEN + "Your island is ready! Check the chest for your starter tools.");
        return i;
    }

    public static void home(Player p) {
        Isl i = mine(p, true);
        Location l = new Location(world, i.sx, i.sy, i.sz, i.yaw, 0);
        l.getChunk().load();
        p.teleport(l);
        p.setFallDistance(0);
    }

    public static boolean visit(Player p, String name) {
        Player o = Bukkit.getPlayer(name);
        Profile pr = o != null ? Data.get(o) : null;
        if (pr == null) { for (Profile x : Data.loaded()) if (x.name != null && x.name.equalsIgnoreCase(name)) pr = x; }
        if (pr == null || pr.island < 0) { U.no(p, "That player doesn't have an island (or isn't online)."); return false; }
        Isl i = get(pr.island);
        if (i == null) return false;
        if (!i.visitors && !member(i, p)) { U.no(p, i.ownerName + "'s island is closed to visitors."); return false; }
        p.teleport(new Location(world, i.sx, i.sy, i.sz, i.yaw, 0));
        p.sendMessage(ChatColor.GRAY + "Visiting " + ChatColor.AQUA + i.ownerName + ChatColor.GRAY + "'s island.");
        Quests.event(p, "VISIT", "ISLAND", 1);
        return true;
    }

    // ---------------------------------------------------------------- protection

    boolean denied(Player p, Location l) {
        if (l.getWorld() != world) return false;
        Isl i = at(l);
        if (member(i, p)) return false;
        Stats.flash(p, ChatColor.RED + "You can't do that here.");
        return true;
    }

    public static boolean isInteractive(Material m) {
        switch (m) { case CHEST: case TRAPPED_CHEST: case FURNACE: case BURNING_FURNACE: case WORKBENCH: case ENCHANTMENT_TABLE: case ANVIL: case BREWING_STAND:
            case WOODEN_DOOR: case TRAP_DOOR: case LEVER: case STONE_BUTTON: case WOOD_BUTTON: case DISPENSER: case DROPPER: case HOPPER: case BED_BLOCK: case ENDER_CHEST: return true;
            default: return false; }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (e.getBlock().getWorld() != world) return;
        if (denied(e.getPlayer(), e.getBlock().getLocation())) { e.setCancelled(true); return; }
        Gather.islandBreak(e);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (e.getBlock().getWorld() != world) return;
        if (denied(e.getPlayer(), e.getBlock().getLocation())) e.setCancelled(true);
        Inst x = Inst.of(e.getItemInHand());
        if (x != null && x.def() != null && x.def().vanilla == null) e.setCancelled(true);   // SkyBlock items (enchanted materials, minions...) can't be placed as blocks
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (p.getWorld() != world) return;
        if (e.getAction() == Action.PHYSICAL && e.getClickedBlock() != null && e.getClickedBlock().getType() == Material.GOLD_PLATE) {
            if (!p.hasMetadata("sbPlate")) {
                p.setMetadata("sbPlate", new org.bukkit.metadata.FixedMetadataValue(SB.p, true));
                Bukkit.getScheduler().runTaskLater(SB.p, () -> p.removeMetadata("sbPlate", SB.p), 60);
                World2.spawn(p);
            }
            e.setCancelled(true);
            return;
        }
        if (e.getClickedBlock() == null || e.getHand() != EquipmentSlot.HAND) return;
        Inst x = Inst.of(e.getItem());
        if (x != null && x.def() != null && x.def().cat == ItemDef.Cat.MINION && e.getAction() == Action.RIGHT_CLICK_BLOCK) {
            e.setCancelled(true);
            placeMinion(p, x.def(), e.getClickedBlock().getLocation().add(0.5, 1, 0.5));
            return;
        }
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && isInteractive(e.getClickedBlock().getType()) && denied(p, e.getClickedBlock().getLocation())) e.setCancelled(true);
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (e.getTo().getWorld() != world || e.getFrom().getBlockX() == e.getTo().getBlockX() && e.getFrom().getBlockZ() == e.getTo().getBlockZ() && e.getFrom().getBlockY() == e.getTo().getBlockY()) return;
        if (e.getTo().getY() < 0) { e.getPlayer().setFallDistance(0); Isl i = at(e.getTo()); if (i != null) e.getPlayer().teleport(new Location(world, i.sx, i.sy, i.sz, i.yaw, 0)); else home(e.getPlayer()); return; }
        if (at(e.getTo()) == null) { e.setCancelled(true); Stats.flash(e.getPlayer(), ChatColor.RED + "You've reached the edge of the island."); }
    }

    /** Items players drop don't count towards collections when picked up again. */
    @EventHandler public void onDrop(PlayerDropItemEvent e) { e.getItemDrop().addScoreboardTag("sbdropped"); }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player) || !SB.inSkyBlock(e.getEntity().getWorld())) return;
        Item it = e.getItem();
        if (it.getScoreboardTags().contains("sbdropped")) return;
        String id = Inst.id(it.getItemStack());
        ItemDef d = Items.get(id);
        if (d != null && d.collection != null) Coll.add((Player) e.getEntity(), d.collection, (long) it.getItemStack().getAmount() * d.collAmount);
    }

    // ---------------------------------------------------------------- minions

    void placeMinion(Player p, ItemDef d, Location l) {
        Isl i = at(l);
        if (!member(i, p)) { U.no(p, "You can only place minions on your own island."); return; }
        int max = 5 + Math.min(20, (int) (Data.get(p).coll.size() / 3));
        if (i.minions.size() >= max) { U.no(p, "Your island can hold " + max + " minions. Unlock more collections to place more."); return; }
        if (l.getBlock().getType().isSolid()) { U.no(p, "There's no room for a minion there."); return; }
        MinionData m = new MinionData();
        m.type = d.minion; m.tier = d.tier; m.x = l.getX(); m.y = l.getY(); m.z = l.getZ(); m.last = System.currentTimeMillis();
        i.minions.add(m);
        Abilities.take(p);
        spawnStand(m);
        save(i);
        p.playSound(l, Sound.BLOCK_ANVIL_PLACE, 0.5f, 1.6f);
        p.sendMessage(ChatColor.AQUA + "You placed a minion! " + ChatColor.GRAY + "(" + i.minions.size() + "/" + max + ")");
        Quests.event(p, "MINION", d.minion, 1);
    }

    static void spawnMinions(Isl i) { for (MinionData m : i.minions) spawnStand(m); }

    static void spawnStand(MinionData m) {
        Location l = new Location(world, m.x, m.y, m.z);
        if (!l.getChunk().isLoaded()) l.getChunk().load();
        Items.MinionType mt = Items.MINIONS.get(m.type);
        if (mt == null) return;
        ArmorStand a = (ArmorStand) world.spawnEntity(l, EntityType.ARMOR_STAND);
        a.setSmall(true); a.setArms(true); a.setBasePlate(false); a.setGravity(false); a.setInvulnerable(true);
        a.addScoreboardTag("sbminion");
        a.setHelmet(new ItemStack(mt.icon, 1, (short) mt.iconData));
        ItemStack chest = new ItemStack(Material.LEATHER_CHESTPLATE), legs = new ItemStack(Material.LEATHER_LEGGINGS), boots = new ItemStack(Material.LEATHER_BOOTS);
        Color col = mt.cat.equals("FARMING") ? Color.fromRGB(0x8BC34A) : mt.cat.equals("MINING") ? Color.fromRGB(0x9E9E9E) : mt.cat.equals("FORAGING") ? Color.fromRGB(0x795548) : mt.cat.equals("COMBAT") ? Color.fromRGB(0xC62828) : Color.fromRGB(0x1E88E5);
        for (ItemStack s : new ItemStack[]{chest, legs, boots}) { LeatherArmorMeta lm = (LeatherArmorMeta) s.getItemMeta(); lm.setColor(col); s.setItemMeta(lm); }
        a.setChestplate(chest); a.setLeggings(legs); a.setBoots(boots);
        a.setItemInHand(new ItemStack(mt.cat.equals("FARMING") ? Material.WOOD_HOE : mt.cat.equals("FORAGING") ? Material.WOOD_AXE : mt.cat.equals("COMBAT") ? Material.WOOD_SWORD : mt.cat.equals("FISHING") ? Material.FISHING_ROD : Material.WOOD_PICKAXE));
        a.setCustomName(ChatColor.AQUA + mt.name + " Minion " + U.roman(m.tier));
        a.setCustomNameVisible(true);
        m.stand = a.getUniqueId();
    }

    static Isl islandOf(MinionData md) { return at(new Location(world, md.x, md.y, md.z)); }

    static int slots(MinionData m) { return Items.minionSlots(m.tier) + ("MINION_EXPANDER".equals(m.upgrade) || "MINION_EXPANDER".equals(m.upgrade2) ? 3 : 0); }

    static boolean has(MinionData m, String up) { return up.equals(m.upgrade) || up.equals(m.upgrade2); }

    /** Catch a minion up to now (works for time spent offline too). */
    static void work(MinionData m, Isl isl) {
        Items.MinionType mt = Items.MINIONS.get(m.type);
        if (mt == null) return;
        long now = System.currentTimeMillis();
        double speed = 1;
        if (m.fuel != null) {
            ItemDef f = Items.get(m.fuel);
            if (f != null && (m.fuelUntil == 0 || m.fuelUntil > now)) speed += f.tier / 100.0; else m.fuel = null;
        }
        double delay = Items.minionDelay(mt, m.tier) * 2000 / speed;   // one item every two actions
        long n = (long) ((now - m.last) / delay);
        if (n <= 0) return;
        m.last += (long) (n * delay);
        long cap = slots(m) * 64L;
        for (long k = 0; k < n; k++) {
            if (m.total() >= cap) {
                if (has(m, "AUTO_SHIPPING")) { sell(m, isl); continue; }
                m.last = now; break;
            }
            m.store.merge(mt.output, 1L, Long::sum);
            if (has(m, "DIAMOND_SPREADING") && U.chance(0.1)) m.store.merge("DIAMOND", 1L, Long::sum);
        }
        if (has(m, "SUPER_COMPACTOR_3000") || has(m, "COMPACTOR")) compact(m, has(m, "SUPER_COMPACTOR_3000") ? 160 : 320);
    }

    static void compact(MinionData m, int per) {
        for (String id : new ArrayList<>(m.store.keySet())) {
            String[] e = Items.RES.get(id);
            if (e == null) continue;
            long have = m.store.get(id);
            if (have >= per) { m.store.put(id, have % per); m.store.merge(e[0], have / per, Long::sum); }
        }
        m.store.values().removeIf(v -> v == 0);
    }

    static void sell(MinionData m, Isl isl) {
        double coins = 0;
        for (Map.Entry<String, Long> e : m.store.entrySet()) { ItemDef d = Items.get(e.getKey()); coins += (d == null ? 1 : d.price) * e.getValue() * 0.5; }
        m.store.clear();
        Profile pr = Data.offline(UUID.fromString(isl.owner));
        if (pr != null) { pr.bank += coins; Data.saveOffline(pr); }
    }

    static void tickMinions() {
        for (Isl i : new ArrayList<>(LOADED.values()))
            for (MinionData m : i.minions) {
                work(m, i);
                Entity s = m.stand == null ? null : Bukkit.getEntity(m.stand);
                if (s instanceof ArmorStand) {
                    m.swing = !m.swing;
                    ((ArmorStand) s).setRightArmPose(m.swing ? new EulerAngle(Math.toRadians(-60), 0, 0) : new EulerAngle(0, 0, 0));
                }
            }
    }

    /** Unload islands nobody who belongs to them is on. */
    public static void cleanup() {
        for (Isl i : new ArrayList<>(LOADED.values())) {
            boolean any = false;
            for (Player p : Bukkit.getOnlinePlayers()) if (member(i, p) || at(p.getLocation()) == i) { any = true; break; }
            if (!any) {
                save(i);
                for (MinionData m : i.minions) { Entity s = m.stand == null ? null : Bukkit.getEntity(m.stand); if (s != null) s.remove(); }
                LOADED.remove(i.idx);
            }
        }
    }

    @EventHandler
    public void onMinion(PlayerInteractAtEntityEvent e) {
        if (!e.getRightClicked().getScoreboardTags().contains("sbminion")) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        Isl i = at(e.getRightClicked().getLocation());
        if (!member(i, p)) { U.no(p, "That isn't your minion."); return; }
        for (MinionData m : i.minions) if (e.getRightClicked().getUniqueId().equals(m.stand)) { menu(p, i, m); return; }
    }

    static void menu(Player p, Isl i, MinionData m) {
        work(m, i);
        Items.MinionType mt = Items.MINIONS.get(m.type);
        Gui g = new Gui(mt.name + " Minion " + U.roman(m.tier), 6);
        g.border();
        int slot = 10;
        for (Map.Entry<String, Long> e : m.store.entrySet()) {
            if (slot > 43) break;
            if (slot % 9 == 8) slot += 2;
            ItemStack it = Items.make(e.getKey(), (int) Math.min(64, e.getValue()));
            org.bukkit.inventory.meta.ItemMeta im = it.getItemMeta();
            List<String> lore = im.hasLore() ? im.getLore() : new ArrayList<>();
            lore.add(0, ChatColor.GRAY + "Stored: " + ChatColor.YELLOW + U.n(e.getValue()));
            im.setLore(lore); it.setItemMeta(im);
            g.set(slot++, it);
        }
        g.set(4, U.icon(mt.icon, mt.iconData, "&a" + mt.name + " Minion " + U.roman(m.tier), "&7Storage: &e" + m.total() + "/" + (slots(m) * 64),
                "&7Time between actions: &a" + U.n(Items.minionDelay(mt, m.tier)) + "s"));
        g.set(48, U.icon(Material.CHEST, "&aCollect All", "&7Take everything the minion has made."), e -> {
            work(m, i);
            for (Map.Entry<String, Long> en : new ArrayList<>(m.store.entrySet())) {
                long left = en.getValue();
                while (left > 0) {
                    int n = (int) Math.min(64, left);
                    if (U.countFree(p) == 0) break;
                    Gui.give(p, Items.make(en.getKey(), n));
                    ItemDef d = Items.get(en.getKey());
                    if (d != null && d.collection != null) Coll.add(p, d.collection, (long) n * d.collAmount);
                    left -= n;
                }
                if (left > 0) m.store.put(en.getKey(), left); else m.store.remove(en.getKey());
            }
            if (!m.store.isEmpty()) U.no(p, "Your inventory is full.");
            save(i);
            menu(p, i, m);
        });
        g.set(45, fuelIcon(m), e -> {
            if (m.fuel != null) { U.no(p, "This minion already has fuel."); return; }
            U.click(p); p.sendMessage(ChatColor.YELLOW + "Click a fuel item in your inventory to add it.");
        });
        g.set(46, upIcon(m.upgrade, 1), e -> { if (m.upgrade != null) { Gui.give(p, Items.make(m.upgrade, 1)); m.upgrade = null; save(i); menu(p, i, m); } });
        g.set(47, upIcon(m.upgrade2, 2), e -> { if (m.upgrade2 != null) { Gui.give(p, Items.make(m.upgrade2, 1)); m.upgrade2 = null; save(i); menu(p, i, m); } });
        g.set(53, U.icon(Material.BEDROCK, "&aPick Up Minion", "&7Puts the minion (and what it holds) in your inventory."), e -> {
            if (U.countFree(p) < 1) { U.no(p, "Your inventory is full."); return; }
            for (Map.Entry<String, Long> en : m.store.entrySet()) { long left = en.getValue(); while (left > 0) { int n = (int) Math.min(64, left); Gui.give(p, Items.make(en.getKey(), n)); left -= n; } }
            Gui.give(p, Items.make(m.type + "_MINION_" + m.tier, 1));
            if (m.upgrade != null) Gui.give(p, Items.make(m.upgrade, 1));
            if (m.upgrade2 != null) Gui.give(p, Items.make(m.upgrade2, 1));
            Entity s = m.stand == null ? null : Bukkit.getEntity(m.stand);
            if (s != null) s.remove();
            i.minions.remove(m);
            save(i);
            p.closeInventory();
        });
        g.close(49);
        g.bottom = e -> {
            Inst x = Inst.of(e.getCurrentItem());
            ItemDef d = x == null ? null : x.def();
            if (d == null) return;
            if (d.cat == ItemDef.Cat.FUEL && m.fuel == null) {
                m.fuel = d.id; m.fuelUntil = d.enchLvl == 0 ? 0 : System.currentTimeMillis() + d.enchLvl * 3600_000L;
                ItemStack c = e.getCurrentItem(); if (c.getAmount() > 1) c.setAmount(c.getAmount() - 1); else e.setCurrentItem(null);
                save(i); menu(p, i, m);
            } else if (d.cat == ItemDef.Cat.UPGRADE && (m.upgrade == null || m.upgrade2 == null)) {
                if (m.upgrade == null) m.upgrade = d.id; else m.upgrade2 = d.id;
                ItemStack c = e.getCurrentItem(); if (c.getAmount() > 1) c.setAmount(c.getAmount() - 1); else e.setCurrentItem(null);
                save(i); menu(p, i, m);
            }
        };
        g.fill();
        g.open(p);
    }

    static ItemStack fuelIcon(MinionData m) {
        if (m.fuel == null) return U.icon(Material.COAL, "&aFuel", "&7Click fuel (like an Enchanted Lava", "&7Bucket) in your inventory to add it.");
        ItemDef d = Items.get(m.fuel);
        return U.icon(d.mat, "&aFuel: " + d.rarity.color + d.name, "&7+" + d.tier + "% speed", m.fuelUntil == 0 ? "&7Lasts forever." : "&7Time left: &e" + U.time(m.fuelUntil - System.currentTimeMillis()));
    }
    static ItemStack upIcon(String up, int n) {
        if (up == null) return U.icon(Material.STAINED_GLASS_PANE, 5, "&aUpgrade Slot " + n, "&7Click a minion upgrade in your", "&7inventory to add it.");
        ItemDef d = Items.get(up);
        return U.icon(d.mat, d.rarity.color + d.name, "&7" + d.desc, "", "&eClick to take it out.");
    }
}
