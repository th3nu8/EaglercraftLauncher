package panes.sb;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Slayer quests (Revenant, Tarantula, Sven, Voidgloom), and the Void Dragon altar. */
public final class Slayers {
    private Slayers() {}

    static final String[] TYPES = {"ZOMBIE", "SPIDER", "WOLF", "ENDER"};
    static final String[] BOSS = {"revenant_", "tarantula_", "sven_", "voidgloom_"};
    static final String[] ZONE = {"Graveyard", "Spider's Den", "Howling Woods", "The End"};
    static final int[] NEED = {150, 1440, 2400, 4800};
    static final int[] XP = {5, 25, 200, 1500};
    static final long[][] COST = {{2000, 7500, 20000, 50000}, {2000, 7500, 20000, 50000}, {2000, 7500, 20000, 50000}, {10000, 25000, 60000, 150000}};

    static int idx(String type) { for (int i = 0; i < TYPES.length; i++) if (TYPES[i].equals(type)) return i; return -1; }

    public static void menu(Player p) {
        Profile pr = Data.get(p);
        Gui g = new Gui("Slayer", 5);
        Material[] icons = {Material.ROTTEN_FLESH, Material.WEB, Material.MUTTON, Material.ENDER_PEARL};
        for (int i = 0; i < 4; i++) {
            String t = TYPES[i];
            int lvl = pr.slayerLevel(t);
            List<String> lore = new ArrayList<>();
            lore.add("&7Level: &e" + lvl);
            lore.add("&7XP: &d" + U.n(pr.slayer(t)) + (lvl < 9 ? "&7/&d" + U.n(Skills.SLAYER[lvl]) : ""));
            lore.add("&7Hunt in: &a" + ZONE[i]);
            lore.add("");
            final int fi = i;
            boolean locked = i == 3 && pr.slayerLevel("ZOMBIE") < 3;
            if (locked) lore.add("&cRequires Revenant Slayer 3.");
            g.set(10 + i * 2, U.icon(icons[i], 0, "&c" + Reqs.slayerName(t) + " Slayer", lore));
            for (int tier = 1; tier <= 4; tier++) {
                final int ft = tier;
                Mobs.Def d = Mobs.DEFS.get(BOSS[i] + tier);
                boolean ok = !locked && (tier == 1 || lvl >= tier - 1);
                g.set(19 + i * 2 + (tier - 1) * 9 - (tier > 1 ? 0 : 0), null);
                int slot = 19 + i * 2 + (tier - 1) * 9;
                if (slot > 44) continue;
                g.set(slot, U.icon(ok ? Material.SKULL_ITEM : Material.BARRIER, ok ? 2 : 0, (ok ? "&a" : "&c") + "Tier " + U.roman(tier),
                        "&7Health: &c" + U.sh(d.hp), "&7Damage: &c" + U.sh(d.dmg) + " &7per hit", "&7Kill XP needed: &d" + NEED[tier - 1], "&7Reward: &d" + XP[tier - 1] + " Slayer XP", "",
                        "&7Cost: &6" + U.n(COST[i][tier - 1]) + " coins", ok ? "&eClick to start!" : "&cRequires " + Reqs.slayerName(t) + " Slayer " + (tier - 1) + "."), e -> {
                    if (!ok) { U.no(p, "You haven't unlocked that tier yet."); return; }
                    start(p, fi, ft);
                });
            }
        }
        if (pr.slayerQuest != null) {
            String[] q = pr.slayerQuest.split(":");
            int i = idx(q[0]), tier = Integer.parseInt(q[1]);
            g.set(40, U.icon(Material.BARRIER, "&cCancel Slayer Quest", "&7Active: &e" + Reqs.slayerName(q[0]) + " " + U.roman(tier),
                    pr.slayerBossUp ? "&cThe boss is up!" : "&7Progress: &d" + U.n(pr.slayerProgress) + "/" + NEED[tier - 1]), e -> {
                pr.slayerQuest = null; pr.slayerProgress = 0; pr.slayerBossUp = false;
                for (Mobs.Mob m : new ArrayList<>(Mobs.LIVE.values())) if (p.getUniqueId().equals(m.owner)) Mobs.remove(m);
                p.sendMessage(ChatColor.RED + "Slayer quest cancelled.");
                p.closeInventory();
            });
        } else g.close(40);
        g.fill();
        g.open(p);
    }

    static void start(Player p, int i, int tier) {
        Profile pr = Data.get(p);
        if (pr.slayerQuest != null) { U.no(p, "You already have a slayer quest. Cancel it first."); return; }
        long cost = COST[i][tier - 1];
        if (pr.purse < cost) { U.no(p, "You need " + U.n(cost) + " coins in your purse."); return; }
        pr.purse -= cost;
        pr.slayerQuest = TYPES[i] + ":" + tier; pr.slayerProgress = 0; pr.slayerBossUp = false;
        p.closeInventory();
        p.sendMessage(ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "  SLAYER QUEST STARTED!");
        p.sendMessage(ChatColor.DARK_PURPLE + "  » " + ChatColor.GRAY + "Slay " + ChatColor.RED + NEED[tier - 1] + " Combat XP" + ChatColor.GRAY + " worth of " + Reqs.slayerName(TYPES[i]) + " mobs in the " + ZONE[i] + ".");
        p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.4f, 1.4f);
    }

    public static void onKill(Player p, Mobs.Mob m) {
        Profile pr = Data.get(p);
        if (pr.slayerQuest == null || pr.slayerBossUp || m.d.slayer == null || m.owner != null) return;
        String[] q = pr.slayerQuest.split(":");
        if (!q[0].equals(m.d.slayer)) return;
        int tier = Integer.parseInt(q[1]);
        pr.slayerProgress += Math.max(1, m.d.xp);
        if (pr.slayerProgress >= NEED[tier - 1]) {
            pr.slayerBossUp = true;
            Location l = Mobs.ground(p.getLocation(), 4);
            if (l == null) l = p.getLocation();
            Mobs.Mob boss = Mobs.spawn(Mobs.DEFS.get(BOSS[idx(q[0])] + tier), l, 1, 1);
            boss.owner = p.getUniqueId();
            boss.e.getWorld().strikeLightningEffect(l);
            p.sendTitle(ChatColor.RED + "" + ChatColor.BOLD + "BOSS SPAWNED", ChatColor.GRAY + "Defeat the " + boss.d.name + "!", 5, 40, 10);
            p.playSound(l, Sound.ENTITY_WITHER_SPAWN, 1, 1);
        } else Stats.flash(p, ChatColor.DARK_PURPLE + Reqs.slayerName(q[0]) + " Slayer: " + ChatColor.LIGHT_PURPLE + U.n(pr.slayerProgress) + "/" + NEED[tier - 1] + " XP");
    }

    public static void bossKilled(Player p, Mobs.Mob m) {
        Profile pr = Data.get(p);
        if (pr.slayerQuest == null) return;
        String[] q = pr.slayerQuest.split(":");
        int tier = Integer.parseInt(q[1]), before = pr.slayerLevel(q[0]);
        pr.slayerXp.merge(q[0], (double) XP[tier - 1], Double::sum);
        pr.slayerQuest = null; pr.slayerProgress = 0; pr.slayerBossUp = false;
        p.sendMessage(ChatColor.GREEN + "" + ChatColor.BOLD + "  SLAYER QUEST COMPLETE!");
        p.sendMessage(ChatColor.DARK_PURPLE + "  » " + ChatColor.GRAY + Reqs.slayerName(q[0]) + " Slayer XP: " + ChatColor.LIGHT_PURPLE + U.n(pr.slayer(q[0])) + ChatColor.GRAY + " (+" + XP[tier - 1] + ")");
        int after = pr.slayerLevel(q[0]);
        if (after > before) { p.sendMessage(ChatColor.LIGHT_PURPLE + "  » " + Reqs.slayerName(q[0]) + " Slayer LEVEL UP " + ChatColor.DARK_GRAY + before + "➜" + ChatColor.LIGHT_PURPLE + after); Stats.refresh(p); }
        p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1, 1);
        Quests.event(p, "SLAYER", q[0], 1);
        Skills.add(p, "COMBAT", m.d.hp / 100);
    }

    public static void failed(Mobs.Mob m) {
        Player p = m.owner == null ? null : Bukkit.getPlayer(m.owner);
        if (p == null) return;
        Profile pr = Data.get(p);
        pr.slayerQuest = null; pr.slayerProgress = 0; pr.slayerBossUp = false;
        p.sendMessage(ChatColor.RED + "" + ChatColor.BOLD + "  SLAYER QUEST FAILED! " + ChatColor.GRAY + "The boss got away.");
    }

    public static void playerDied(Player p) {
        Profile pr = Data.get(p);
        if (!pr.slayerBossUp) return;
        for (Mobs.Mob m : new ArrayList<>(Mobs.LIVE.values())) if (p.getUniqueId().equals(m.owner)) { failed(m); Mobs.remove(m); }
    }
}

/** The Void Dragon altar in The End. */
final class Bosses {
    private Bosses() {}
    static boolean dragonUp;
    static final List<java.util.UUID> placers = new ArrayList<>();   // one entry per eye placed
    static int eyesPlaced(java.util.UUID u) { int n = 0; for (java.util.UUID x : placers) if (x.equals(u)) n++; return n; }

    @SuppressWarnings("deprecation")
    static void altar(Player p, Block b) {
        if (dragonUp) { U.no(p, "The Void Dragon is already here!"); return; }
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!"SUMMONING_EYE".equals(Inst.id(hand))) { p.sendMessage(ChatColor.LIGHT_PURPLE + "Place Summoning Eyes on the altar's frames. Void Acolytes and Endermen drop them."); return; }
        if ((b.getData() & 4) != 0) { U.no(p, "There's already an eye there."); return; }
        b.setData((byte) (b.getData() | 4));
        Abilities.take(p);
        placers.add(p.getUniqueId());
        int eyes = 0;
        World2.Zone z = World2.ZONES.get("The End");
        List<Block> frames = new ArrayList<>();
        // the frames ring the altar; find them around the clicked one (the island's height varies)
        int fy = b.getY();
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) for (int dy = -2; dy <= 2; dy++) {
            Block f = World2.w.getBlockAt(z.x + dx, fy + dy, z.z + dz);
            if (f.getType() == Material.ENDER_PORTAL_FRAME) { frames.add(f); if ((f.getData() & 4) != 0) eyes++; }
        }
        for (Player o : Mobs.near(b.getLocation(), 80)) o.sendMessage(ChatColor.LIGHT_PURPLE + "☬ " + p.getName() + " placed a Summoning Eye! (" + eyes + "/8)");
        p.playSound(b.getLocation(), Sound.BLOCK_END_PORTAL_FRAME_FILL, 1, 1);
        if (eyes < 8) return;
        dragonUp = true;
        for (Player o : Mobs.near(b.getLocation(), 120)) o.sendTitle(ChatColor.DARK_PURPLE + "" + ChatColor.BOLD + "THE VOID DRAGON", ChatColor.GRAY + "has been summoned!", 10, 60, 10);
        Bukkit.getScheduler().runTaskLater(SB.p, () -> {
            Mobs.Mob m = Mobs.spawn(Mobs.DEFS.get("void_dragon"), new Location(World2.w, z.x + 0.5, z.y + 20, z.z + 0.5), 1, 1);
            if (m.e instanceof EnderDragon) ((EnderDragon) m.e).setPhase(EnderDragon.Phase.CIRCLING);
            m.onDeath = () -> {
                dragonUp = false;
                for (Block f : frames) f.setData((byte) (f.getData() & 3));   // the eye placers' loot bonus is applied in Combat.kill, which clears the list
            };
            Bukkit.getScheduler().runTaskLater(SB.p, () -> {
                if (Mobs.LIVE.containsKey(m.e.getUniqueId())) { Mobs.remove(m); dragonUp = false; for (Block f : frames) f.setData((byte) (f.getData() & 3)); placers.clear();
                    for (Player o : Mobs.near(new Location(World2.w, z.x, z.y, z.z), 150)) o.sendMessage(ChatColor.DARK_PURPLE + "The Void Dragon flew away..."); }
            }, 20 * 60 * 10);
        }, 100);
    }
}
