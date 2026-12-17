package panes.sb;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Pets: kept in a pet menu, one summoned at a time; it floats beside you and levels up from your skill XP. */
public final class Pets {
    private Pets() {}
    static final Map<UUID, ArmorStand> STANDS = new HashMap<>();

    public static void add(Player p, Inst x) {
        Profile pr = Data.get(p);
        if (pr.pets.size() >= 54) { U.no(p, "Your pet menu is full."); return; }
        pr.pets.add(new Profile.PetData(x.id, x.petXp));
        ItemDef d = x.def();
        p.sendMessage(ChatColor.GREEN + "Added " + d.rarity.color + d.name + ChatColor.GREEN + " to your pet menu!");
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1, 2);
    }

    public static void menu(Player p) {
        Profile pr = Data.get(p);
        Gui g = new Gui("Pets", 6);
        int slot = 10;
        for (Profile.PetData pd : new ArrayList<>(pr.pets)) {
            if (slot % 9 == 8) slot += 2;
            if (slot > 43) break;
            Inst x = new Inst(pd.id); x.petXp = pd.xp;
            ItemStack it = Items.make(x, 1);
            it = Menus.withLore(it, "", pd.active ? "&cClick to despawn!" : "&eClick to summon!", "&7Shift click to take it out as an item.");
            if (pd.active) it = U.glow(it);
            g.set(slot++, it, e -> {
                if (e.isShiftClick()) {
                    if (U.countFree(p) == 0) { U.no(p, "Your inventory is full."); return; }
                    pr.pets.remove(pd);
                    Inst ix = new Inst(pd.id); ix.petXp = pd.xp;
                    Gui.give(p, Items.make(ix, 1));
                } else {
                    boolean was = pd.active;
                    for (Profile.PetData o : pr.pets) o.active = false;
                    pd.active = !was;
                    ItemDef d = Items.get(pd.id);
                    p.sendMessage(pd.active ? ChatColor.GREEN + "You summoned your " + d.rarity.color + d.name + ChatColor.GREEN + "!" : ChatColor.GRAY + "You despawned your " + d.name + ".");
                    if (pd.active) Quests.event(p, "PET", d.pet, 1);
                }
                refresh(p);
                Stats.refresh(p);
                menu(p);
            });
        }
        if (pr.pets.isEmpty()) g.set(22, U.icon(Material.BONE, "&7No pets yet", "&7Right click a pet item to add it here.", "&7Pets drop from bosses and mobs, or", "&7come from the Pet Shop in the Village."));
        g.back(48, () -> Menus.main(p));
        g.close(49);
        g.fill();
        g.open(p);
    }

    public static void refresh(Player p) {
        ArmorStand old = STANDS.remove(p.getUniqueId());
        if (old != null) old.remove();
        Profile.PetData pd = Data.get(p).activePet();
        if (pd == null || !SB.inSkyBlock(p)) return;
        ItemDef d = Items.get(pd.id);
        if (d == null) return;
        ArmorStand a = (ArmorStand) p.getWorld().spawnEntity(p.getLocation().add(1, 1, 1), EntityType.ARMOR_STAND);
        a.setVisible(false); a.setGravity(false); a.setSmall(true); a.setInvulnerable(true); a.setMarker(true);
        a.addScoreboardTag("sbpet");
        ItemStack head = d.egg != null ? new ItemStack(Material.MONSTER_EGG) : new ItemStack(d.mat);
        if (d.egg != null) { org.bukkit.inventory.meta.SpawnEggMeta m = (org.bukkit.inventory.meta.SpawnEggMeta) head.getItemMeta(); m.setSpawnedType(d.egg); head.setItemMeta(m); }
        a.setHelmet(head);
        a.setCustomName(ChatColor.GRAY + "[Lv" + Items.petLevel(pd.xp, d.rarity) + "] " + d.rarity.color + p.getName() + "'s " + d.name);
        a.setCustomNameVisible(true);
        STANDS.put(p.getUniqueId(), a);
    }

    public static void remove(Player p) { ArmorStand a = STANDS.remove(p.getUniqueId()); if (a != null) a.remove(); }

    static int t;
    public static void tick() {
        t++;
        for (Map.Entry<UUID, ArmorStand> e : new ArrayList<>(STANDS.entrySet())) {
            Player p = Bukkit.getPlayer(e.getKey());
            ArmorStand a = e.getValue();
            if (p == null || !a.isValid()) { a.remove(); STANDS.remove(e.getKey()); if (p != null) refresh(p); continue; }
            Location l = p.getLocation();
            Vector back = l.getDirection().setY(0);
            if (back.lengthSquared() < 0.01) back = new Vector(0, 0, 1);
            back.normalize();
            Vector side = new Vector(-back.getZ(), 0, back.getX());
            Location want = l.clone().subtract(back.multiply(1.2)).add(side.multiply(0.9)).add(0, 0.9 + Math.sin(t / 6.0) * 0.12, 0);
            want.setYaw(l.getYaw());
            if (a.getWorld() != want.getWorld() || a.getLocation().distanceSquared(want) > 400) { a.teleport(want); continue; }
            Location cur = a.getLocation();
            a.teleport(cur.add(want.toVector().subtract(cur.toVector()).multiply(0.35)).setDirection(l.getDirection()));
        }
    }

    /** Recent pets list for other code (e.g. the Dragon pet's perk). */
    public static List<String> active(Player p) { List<String> l = new ArrayList<>(); Profile.PetData pd = Data.get(p).activePet(); if (pd != null) l.add(pd.id); return l; }
}
