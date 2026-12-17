package panes.sb;

import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Villager NPCs in the SkyBlock hub: shops, services and quest givers. */
public final class Npcs implements Listener {
    public static final class Npc {
        public final String id, name, zone, roles; public final int dx, dz; public final Villager.Profession prof;
        Npc(String id, String name, String zone, int dx, int dz, Villager.Profession prof, String roles) { this.id = id; this.name = name; this.zone = zone; this.dx = dx; this.dz = dz; this.prof = prof; this.roles = roles; }
    }
    public static final Map<String, Npc> ALL = new LinkedHashMap<>();
    static final Map<UUID, Npc> LIVE = new HashMap<>();

    static void n(String id, String name, String zone, int dx, int dz, Villager.Profession p, String roles) { ALL.put(id, new Npc(id, name, zone, dx, dz, p, roles)); }

    static {
        Villager.Profession F = Villager.Profession.FARMER, L = Villager.Profession.LIBRARIAN, P = Villager.Profession.PRIEST, B = Villager.Profession.BLACKSMITH, BU = Villager.Profession.BUTCHER, N = Villager.Profession.NITWIT;
        n("guide", "Pip the Guide", "Village", 0, 14, L, "quest:guide,guide");
        n("banker", "Banker Mara", "Village", -20, -45, L, "quest:banker,bank");
        n("bazaar", "Bazaar Agent", "Village", 7, -44, F, "bazaar");
        n("auction", "Auction Master", "Village", 20, -45, P, "quest:auction,auction");
        n("blacksmith", "Blacksmith Doran", "Village", 39, -30, B, "quest:blacksmith,blacksmith");
        n("enchanter", "Enchantress Lyra", "Village", 42, -17, P, "quest:enchanter,enchanter");
        n("alchemist", "Alchemist Sorrel", "Village", 39, 18, P, "quest:alchemist,shop:alchemist");
        n("weaponsmith", "Weaponsmith Hale", "Village", 11, 38, B, "shop:weapons");
        n("armorsmith", "Armorsmith Brann", "Village", -11, 38, B, "shop:armor");
        n("adventurer", "Adventurer Quill", "Village", -25, 38, BU, "shop:adventurer");
        n("builder", "Builder Mae", "Village", -43, 12, F, "shop:builder");
        n("petshop", "Petkeeper Juno", "Village", -43, -6, BU, "quest:pets,shop:pets");
        n("fisherman", "Fisherman Otto", "Village", -32, 50, F, "quest:fisherman,shop:fish");
        n("slayer", "Rook the Hunter", "Village", -16, 6, BU, "quest:slayer,slayer");
        n("dungeon", "Gatekeeper Morrow", "Village", 60, 3, P, "quest:dungeon,dungeon");
        n("fairy", "Willow the Fairy", "Village", -10, -14, N, "fairy");
        n("cookie", "Elise the Confectioner", "Village", -40, -26, F, "shop:cookie");
        n("librarian", "Librarian Ives", "Village", 45, -13, L, "shop:library");
        n("farmer", "Farmer Rhett", "Farm", 18, 16, F, "quest:farmer,shop:farm");
        n("lumberjack", "Lumberjack Bram", "Forest", 0, 0, F, "quest:lumberjack,shop:lumber");
        n("miner", "Miner Grimm", "Coal Mine", 6, 52, B, "quest:miner,shop:mine");
        n("goldforger", "Gold Forger Vex", "Gold Mine", -6, 10, B, "quest:goldforger,shop:gold");
        n("deepwalker", "Deep Walker Ada", "Deep Caverns: Lapis Quarry", -10, 0, L, "quest:deep,shop:deep");
        n("gravekeeper", "Gravekeeper Ash", "Graveyard", -20, -20, P, "quest:gravekeeper,shop:grave");
        n("arachnologist", "Arachnologist Vee", "Spider's Den", 40, 0, L, "quest:spider");
        n("ranger", "Ranger Fen", "Howling Woods", 5, 0, BU, "quest:ranger");
        n("firewarden", "Fire Warden Kael", "Blazing Fortress", -20, 15, B, "quest:fortress,shop:fortress");
        n("voidseeker", "Void Seeker Nyx", "The End", 0, -12, P, "quest:end,shop:end");
    }

    public static void spawnAll() {
        LIVE.clear();
        PlayerNpcs.clear();
        for (Npc n : ALL.values()) {
            World2.Zone z = World2.ZONES.get(n.zone);
            double[] a = HubMap.ANCHORS.get("npc:" + n.id);
            Location l;
            if (a != null) l = new Location(World2.w, a[0], a[1], a[2], (float) a[3], 0);
            else {
                int x = z.x + n.dx, zz = z.z + n.dz, y = z.under ? z.y - 2 : HubMap.height(x, zz) - 4, lim = y + 40;
                while (y < lim && !(World2.w.getBlockAt(x, y, zz).getType().isSolid() && !World2.w.getBlockAt(x, y + 1, zz).getType().isSolid() && !World2.w.getBlockAt(x, y + 2, zz).getType().isSolid())) y++;
                l = new Location(World2.w, x + 0.5, y + 1, zz + 0.5);
                l.setYaw((float) Math.toDegrees(Math.atan2(-(z.x + z.wx - x), z.z + z.wz - zz)));
            }
            if (!PlayerNpcs.spawn(n, l)) {
                Villager v = (Villager) World2.w.spawnEntity(l, EntityType.VILLAGER);
                v.setProfession(n.prof);
                v.setAI(false); v.setInvulnerable(true); v.setSilent(true); v.setCollidable(false); v.setRemoveWhenFarAway(false);
                v.setCustomName(ChatColor.YELLOW + n.name); v.setCustomNameVisible(true);
                v.addScoreboardTag("sbnpc");
                LIVE.put(v.getUniqueId(), n);
            } else World2.OURS.add(U.holo(l.clone().add(0, 2.05, 0), "&e" + n.name).getUniqueId());
            String role = n.roles.contains("shop:") || n.roles.contains("bank") || n.roles.contains("bazaar") || n.roles.contains("auction") || n.roles.contains("blacksmith") || n.roles.contains("enchanter") || n.roles.contains("slayer") || n.roles.contains("dungeon") ? "&e&lCLICK" : "&7&lTALK";
            World2.OURS.add(U.holo(l.clone().add(0, 2.4, 0), role).getUniqueId());
        }
        SB.p.npcTeams();
    }

    public static boolean isOurs(Entity e) { return LIVE.containsKey(e.getUniqueId()); }

    public static Location where(String id) {
        for (Map.Entry<UUID, Npc> e : LIVE.entrySet()) if (e.getValue().id.equals(id)) { Entity en = org.bukkit.Bukkit.getEntity(e.getKey()); if (en != null) return en.getLocation(); }
        return null;
    }

    @EventHandler
    public void onClick(PlayerInteractEntityEvent e) {
        Npc n = LIVE.get(e.getRightClicked().getUniqueId());
        if (n == null) { if (e.getRightClicked().getScoreboardTags().contains("sbnpc")) e.setCancelled(true); return; }
        e.setCancelled(true);
        talk(e.getPlayer(), n);
    }

    @EventHandler
    public void onClickAt(PlayerInteractAtEntityEvent e) { if (LIVE.containsKey(e.getRightClicked().getUniqueId())) e.setCancelled(true); }

    static final Map<UUID, Long> LAST = new HashMap<>();

    static void talk(Player p, Npc n) {
        Long last = LAST.get(p.getUniqueId());
        if (last != null && System.currentTimeMillis() - last < 400) return;
        LAST.put(p.getUniqueId(), System.currentTimeMillis());
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_AMBIENT, 0.6f, 1);
        Quests.event(p, "TALK", n.id, 1);
        String service = null;
        for (String r : n.roles.split(",")) {
            if (r.startsWith("quest:")) { if (Quests.talk(p, r.substring(6), n)) return; }
            else if (service == null) service = r;
        }
        if (service == null) { p.sendMessage(ChatColor.YELLOW + "[NPC] " + n.name + ChatColor.WHITE + ": Come back later, I might have something for you."); return; }
        if (service.startsWith("shop:")) { Shops.open(p, service.substring(5)); return; }
        switch (service) {
            case "bank": Menus.bank(p); break;
            case "bazaar": Bazaar.open(p); break;
            case "auction": Auction.open(p); break;
            case "blacksmith": Smithing.blacksmith(p); break;
            case "enchanter": Smithing.enchantTable(p); break;
            case "slayer": Slayers.menu(p); break;
            case "dungeon": Dungeons.menu(p); break;
            case "fairy": Menus.fairy(p); break;
            case "guide": Menus.guide(p); break;
        }
    }

    public static void say(Player p, String npcId, String line) {
        Npc n = ALL.get(npcId);
        p.sendMessage(ChatColor.YELLOW + "[NPC] " + (n == null ? npcId : n.name) + ChatColor.WHITE + ": " + line);
    }

    public static Material icon(String id) { return Material.EMERALD; }
}
