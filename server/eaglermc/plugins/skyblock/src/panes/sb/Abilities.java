package panes.sb;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Right-click item abilities, and using consumables (potions, cookies, experience bottles, pets). */
public final class Abilities implements Listener {

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !SB.inSkyBlock(e.getPlayer())) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        ItemStack it = e.getItem();
        Inst x = Inst.of(it);
        ItemDef d = x == null ? null : x.def();
        if (d == null) return;
        Profile pr = Data.get(p);
        switch (d.cat) {
            case POTION: e.setCancelled(true); drink(p, d); take(p); return;
            case CONSUMABLE: e.setCancelled(true); consume(p, d); return;
            case PET: e.setCancelled(true); Pets.add(p, x); take(p); return;
            default: break;
        }
        if (d.ability == null) return;
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null && Islands.isInteractive(e.getClickedBlock().getType())) return;
        if (d.cat == ItemDef.Cat.BOW && d.ability.kind != Ability.Kind.VOLLEY) return;
        e.setCancelled(true);
        if (!Reqs.ok(pr, d.req)) { U.no(p, "You need " + Reqs.label(d.req) + " to use this."); return; }
        use(p, d.ability, x);
    }

    @EventHandler
    public void onConsume(PlayerItemConsumeEvent e) {
        Inst x = Inst.of(e.getItem());
        ItemDef d = x == null ? null : x.def();
        if (d != null && (d.cat == ItemDef.Cat.POTION || d.cat == ItemDef.Cat.CONSUMABLE)) e.setCancelled(true);
    }

    static void take(Player p) {
        ItemStack it = p.getInventory().getItemInMainHand();
        if (it.getAmount() > 1) it.setAmount(it.getAmount() - 1); else p.getInventory().setItemInMainHand(null);
    }

    static void drink(Player p, ItemDef d) {
        Profile pr = Data.get(p);
        if (d.id.equals("GOD_POTION")) {
            for (ItemDef o : Items.ALL.values()) if (o.cat == ItemDef.Cat.POTION && o.tier == 4) buff(pr, o.name.replace(" IV", ""), o.stats, 30 * 60_000L);
            p.sendMessage(ChatColor.RED + "" + ChatColor.BOLD + "GOD POTION! " + ChatColor.GRAY + "Every potion effect is yours for 30 minutes.");
        } else {
            long mins = 3 + d.tier * 2L;
            Profile.PetData pd = pr.activePet();
            if (pd != null && pd.id.startsWith("PET_WITCH")) mins = mins * 3 / 2;
            buff(pr, d.name.replaceAll(" [IVX]+$", ""), d.stats, mins * 60_000L);
            p.sendMessage(ChatColor.GREEN + "You drank " + d.rarity.color + d.name + ChatColor.GREEN + " (" + mins + " minutes).");
            Skills.add(p, "ALCHEMY", 5.0 * d.tier);
        }
        p.playSound(p.getLocation(), Sound.ENTITY_GENERIC_DRINK, 1, 1);
        Stats.refresh(p);
    }

    static void buff(Profile pr, String name, Map<Stat, Double> stats, long ms) {
        Profile.Buff b = new Profile.Buff();
        b.name = name; b.until = System.currentTimeMillis() + ms;
        for (Map.Entry<Stat, Double> e : stats.entrySet()) b.stats.put(e.getKey().name(), e.getValue());
        pr.buffs.put(name, b);
    }

    static void consume(Player p, ItemDef d) {
        Profile pr = Data.get(p);
        switch (d.id) {
            case "BOOSTER_COOKIE": {
                Map<Stat, Double> m = new java.util.EnumMap<>(Stat.class);
                m.put(Stat.MAGIC_FIND, 20.0); m.put(Stat.STRENGTH, 25.0); m.put(Stat.INTELLIGENCE, 25.0); m.put(Stat.SPEED, 10.0);
                buff(pr, "Booster Cookie", m, 3600_000L);
                p.sendMessage(ChatColor.GOLD + "You ate a Booster Cookie! " + ChatColor.GRAY + "1 hour of bonus stats.");
                break;
            }
            case "GRAND_EXPERIENCE_BOTTLE": p.giveExp(1000); break;
            case "TITANIC_EXPERIENCE_BOTTLE": p.giveExp(10000); break;
            case "EXPERIENCE_BOTTLE": p.giveExp(50); break;
            default: return;
        }
        take(p);
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_BURP, 1, 1);
        Stats.refresh(p);
    }

    // ---------------------------------------------------------------- abilities

    public static void use(Player p, Ability a, Inst item) {
        Stats.St st = Stats.of(p);
        Long cd = st.cd.get(a.name);
        long now = System.currentTimeMillis();
        if (cd != null && cd > now) { if (a.cd >= 20) Stats.flash(p, ChatColor.RED + "This ability is on cooldown for " + ((cd - now) / 1000 + 1) + "s."); return; }
        if (a.mana > 0 && !Stats.useMana(p, a.mana)) return;
        st.cd.put(a.name, now + a.cd * 50L);
        double dmg = Combat.magic(p, a.power) * (a.el == Ability.Element.ARCANE ? 1.2 : 1);
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection();
        int hits = 0;
        switch (a.kind) {
            case BOLT: {
                Location at = ray(p, 20);
                line(eye, at, a.el);
                at.getWorld().spawnParticle(Particle.EXPLOSION_LARGE, at, 1);
                at.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 1.4f);
                hits = area(p, at, 3.5, dmg, a.el);
                break;
            }
            case NOVA:
                ring(p.getLocation(), 6, a.el);
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WITHER_SHOOT, 0.5f, 1.6f);
                hits = area(p, p.getLocation(), 6, dmg, a.el);
                break;
            case DASH: case WARP: {
                Location from = p.getLocation();
                Location to = ray(p, 8);
                to.setDirection(dir);
                Location dest = to.clone().subtract(dir.clone().multiply(0.6));
                dest.setYaw(from.getYaw()); dest.setPitch(from.getPitch());
                if (dest.getBlock().getType().isSolid()) dest = from;
                line(from.clone().add(0, 1, 0), dest.clone().add(0, 1, 0), a.el);
                p.teleport(dest);
                p.setFallDistance(0);
                p.playSound(dest, Sound.ENTITY_ENDERMEN_TELEPORT, 0.7f, 1.2f);
                if (a.kind == Ability.Kind.DASH) hits = lineHit(p, from.clone().add(0, 1, 0), dest.clone().add(0, 1, 0), 1.6, dmg, a.el);
                else { st.cd.put("warpSpeed", now); timed(p, "Warp", Stat.SPEED, 50, 3); }
                break;
            }
            case BEAM: {
                Location end = ray(p, 20);
                line(eye, end, a.el);
                p.playSound(p.getLocation(), Sound.ENTITY_GUARDIAN_ATTACK, 0.7f, 1.6f);
                hits = lineHit(p, eye, end, 1.2, dmg, a.el);
                break;
            }
            case SLAM:
                p.getWorld().spawnParticle(Particle.EXPLOSION_LARGE, p.getLocation(), 4, 2, 0.3, 2, 0);
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 0.7f);
                hits = area(p, p.getLocation(), 5, dmg, Ability.Element.EARTH);
                break;
            case VOLLEY: {
                double base = Combat.arrowDamage(p, 1);
                for (int i = -2; i <= 2; i++) {
                    double ang = Math.toRadians(i * 6), cs = Math.cos(ang), sn = Math.sin(ang);
                    Vector v = new Vector(dir.getX() * cs + dir.getZ() * sn, dir.getY(), -dir.getX() * sn + dir.getZ() * cs).multiply(3);
                    Arrow ar = p.launchProjectile(Arrow.class, v);
                    ar.setMetadata("sbdmg", new FixedMetadataValue(SB.p, base * 0.6));
                    ar.setPickupStatus(Arrow.PickupStatus.DISALLOWED);
                    Bukkit.getScheduler().runTaskLater(SB.p, ar::remove, 100);
                }
                p.playSound(p.getLocation(), Sound.ENTITY_ARROW_SHOOT, 1, 1);
                return;
            }
            case MEND: {
                double heal = a.power * (1 + st.get(Stat.INTELLIGENCE) / 400);
                for (Player o : Mobs.near(p.getLocation(), 8)) {
                    Stats.heal(o, heal);
                    o.getWorld().spawnParticle(Particle.HEART, o.getLocation().add(0, 2, 0), 5, 0.4, 0.3, 0.4, 0);
                    if (o != p) o.sendMessage(ChatColor.GREEN + p.getName() + " healed you for " + U.nInt(heal) + " ❤.");
                }
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_CHIME, 1, 1.6f);
                Stats.flash(p, ChatColor.GREEN + "Healed for " + U.nInt(heal) + " ❤");
                return;
            }
            case SURGE:
                timed(p, a.name, Stat.STRENGTH, a.power, 10);
                timed(p, a.name + " speed", Stat.SPEED, 40, 10);
                p.getWorld().spawnParticle(Particle.VILLAGER_ANGRY, p.getLocation().add(0, 1, 0), 8, 0.5, 0.5, 0.5, 0);
                p.playSound(p.getLocation(), Sound.ENTITY_ENDERDRAGON_GROWL, 0.4f, 1.8f);
                Stats.flash(p, ChatColor.GOLD + a.name + "! " + ChatColor.RED + "+" + U.n(a.power) + "❁ Strength");
                return;
            case DRAIN: {
                Mobs.Mob t = nearestMob(p.getLocation(), 10);
                if (t == null) { Stats.flash(p, ChatColor.RED + "No enemy close enough."); return; }
                line(eye, t.e.getLocation().add(0, 1, 0), a.el);
                Combat.damage(p, t, dmg, false, "magic");
                effect(p, t, a.el);
                Stats.heal(p, dmg * 0.25);
                hits = 1;
                break;
            }
            case STORM: {
                List<Mobs.Mob> l = mobsNear(p.getLocation(), 8);
                for (int i = 0; i < 6; i++) {
                    final int k = i;
                    Bukkit.getScheduler().runTaskLater(SB.p, () -> {
                        Location at;
                        Mobs.Mob t = l.isEmpty() ? null : l.get(k % l.size());
                        if (t != null && Mobs.LIVE.containsKey(t.e.getUniqueId())) at = t.e.getLocation();
                        else at = p.getLocation().add(U.R.nextInt(13) - 6, 0, U.R.nextInt(13) - 6);
                        at.getWorld().strikeLightningEffect(at);
                        area(p, at, 2.5, dmg, Ability.Element.STORM);
                    }, i * 5L);
                }
                Stats.flash(p, ChatColor.GOLD + "Used " + a.name + "! " + ChatColor.AQUA + "(" + a.mana + " Mana)");
                return;
            }
        }
        Stats.flash(p, ChatColor.GOLD + "Used " + a.name + "! " + ChatColor.AQUA + "(" + a.mana + " Mana)" + (hits > 0 ? ChatColor.GRAY + " Hit " + ChatColor.RED + hits + ChatColor.GRAY + (hits == 1 ? " enemy" : " enemies") + " for " + ChatColor.RED + U.nInt(dmg * hits) + ChatColor.GRAY + " damage." : ""));
    }

    static void timed(Player p, String name, Stat s, double v, int secs) {
        Profile.Buff b = new Profile.Buff();
        b.name = name; b.until = System.currentTimeMillis() + secs * 1000L;
        b.stats.put(s.name(), v);
        Data.get(p).buffs.put(name, b);
        Stats.refresh(p);
    }

    /** First solid block or mob along the player's view, up to range. */
    static Location ray(Player p, double range) {
        Location eye = p.getEyeLocation();
        Vector d = eye.getDirection().normalize();
        Location cur = eye.clone();
        for (double t = 0; t < range; t += 0.5) {
            cur = eye.clone().add(d.clone().multiply(t));
            if (cur.getBlock().getType().isSolid()) return eye.clone().add(d.clone().multiply(Math.max(0, t - 0.5)));
            for (Entity e : cur.getWorld().getNearbyEntities(cur, 0.6, 0.8, 0.6)) if (Mobs.get(e) != null) return cur;
        }
        return cur;
    }

    static Particle particle(Ability.Element el) {
        switch (el) {
            case FIRE: return Particle.FLAME; case FROST: return Particle.SNOW_SHOVEL; case STORM: return Particle.FIREWORKS_SPARK;
            case VOID: return Particle.PORTAL; case VENOM: return Particle.SLIME; case HOLY: return Particle.END_ROD;
            case SHADOW: return Particle.SMOKE_LARGE; case NATURE: return Particle.VILLAGER_HAPPY; case EARTH: return Particle.CLOUD;
            case ARCANE: return Particle.SPELL_WITCH; case WATER: return Particle.WATER_SPLASH; default: return Particle.REDSTONE;
        }
    }

    static void line(Location a, Location b, Ability.Element el) {
        Vector v = b.toVector().subtract(a.toVector());
        double len = v.length();
        if (len < 0.1) return;
        v.normalize();
        Particle pa = particle(el);
        for (double t = 0; t < len; t += 0.4) a.getWorld().spawnParticle(pa, a.clone().add(v.clone().multiply(t)), 1, 0.05, 0.05, 0.05, 0);
    }

    static void ring(Location c, double r, Ability.Element el) {
        Particle pa = particle(el);
        for (int i = 0; i < 48; i++) { double t = i * Math.PI * 2 / 48; c.getWorld().spawnParticle(pa, c.clone().add(Math.cos(t) * r, 0.5, Math.sin(t) * r), 1, 0, 0, 0, 0); }
    }

    static List<Mobs.Mob> mobsNear(Location l, double r) {
        List<Mobs.Mob> out = new ArrayList<>();
        for (Entity e : l.getWorld().getNearbyEntities(l, r, r, r)) { Mobs.Mob m = Mobs.get(e); if (m != null && e.getLocation().distanceSquared(l) <= r * r) out.add(m); }
        return out;
    }
    static Mobs.Mob nearestMob(Location l, double r) {
        Mobs.Mob best = null; double bd = r * r;
        for (Mobs.Mob m : mobsNear(l, r)) { double d = m.e.getLocation().distanceSquared(l); if (d < bd) { bd = d; best = m; } }
        return best;
    }

    static int area(Player p, Location c, double r, double dmg, Ability.Element el) {
        int n = 0;
        for (Mobs.Mob m : mobsNear(c, r)) { Combat.damage(p, m, dmg, false, "magic"); effect(p, m, el); n++; }
        return n;
    }

    static int lineHit(Player p, Location a, Location b, double width, double dmg, Ability.Element el) {
        Vector v = b.toVector().subtract(a.toVector());
        double len = v.length();
        if (len < 0.1) return 0;
        v.normalize();
        Set<Mobs.Mob> hit = new HashSet<>();
        for (double t = 0; t <= len; t += 0.8) hit.addAll(mobsNear(a.clone().add(v.clone().multiply(t)), width));
        for (Mobs.Mob m : hit) { Combat.damage(p, m, dmg, false, "magic"); effect(p, m, el); }
        return hit.size();
    }

    static void effect(Player p, Mobs.Mob m, Ability.Element el) {
        if (!Mobs.LIVE.containsKey(m.e.getUniqueId())) return;
        switch (el) {
            case FIRE: m.e.setFireTicks(60); break;
            case FROST: m.e.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, 60, 2)); break;
            case STORM: m.e.getWorld().strikeLightningEffect(m.e.getLocation()); break;
            case VOID: Combat.knock(m.e, m.e.getLocation().clone().add(m.e.getLocation().toVector().subtract(p.getLocation().toVector()).normalize()), -0.8, 0.2); break;
            case VENOM: m.e.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 60, 0)); break;
            case HOLY: Stats.heal(p, Stats.of(p).maxHp() * 0.02); break;
            case SHADOW: m.e.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 60, 0)); break;
            case NATURE: Stats.heal(p, Stats.of(p).maxHp() * 0.01); break;
            case EARTH: m.e.setVelocity(new Vector(0, 0.8, 0)); break;
            case WATER: Combat.knock(m.e, p.getLocation(), 1.2, 0.3); break;
            case BLOOD: Stats.heal(p, Stats.of(p).maxHp() * 0.015); break;
            default: break;
        }
    }

    public static boolean isWeapon(Material m) { return m.name().endsWith("_SWORD") || m == Material.BOW; }
}
