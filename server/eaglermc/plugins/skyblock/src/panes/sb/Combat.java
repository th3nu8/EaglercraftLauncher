package panes.sb;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Damage between players and SkyBlock mobs, death, kill rewards and damage numbers. */
public final class Combat implements Listener {

    /** Melee damage a player would deal to a mob with this hit. Returns {damage, crit?1:0}. */
    public static double[] melee(Player p, Mobs.Mob m, double scale) {
        Stats.St st = Stats.of(p);
        Inst x = Inst.of(p.getInventory().getItemInMainHand());
        double weapon = st.get(Stat.DAMAGE);
        double dmg = (5 + weapon) * (1 + st.get(Stat.STRENGTH) / 100);
        Profile pr = Data.get(p);
        double add = pr.skill("COMBAT") * 0.04;
        if (x != null) {
            add += x.ench("sharpness") * 0.05;
            String f = m == null ? null : m.d.family;
            if ("undead".equals(f)) add += x.ench("smite") * 0.08;
            if ("arthropod".equals(f)) add += x.ench("bane") * 0.08;
            if ("ender".equals(f)) add += x.ench("ender_slayer") * 0.12;
            if ("cube".equals(f)) add += x.ench("cubism") * 0.10;
            if (m != null && x.ench("first_strike") > 0 && !m.dmg.containsKey(p.getUniqueId())) add += x.ench("first_strike") * 0.25;
            if (m != null && x.ench("execute") > 0) add += x.ench("execute") * 0.002 * (100 - 100 * m.hp / m.max);
            if (m != null && x.ench("giant_killer") > 0) add += Math.min(0.25 * x.ench("giant_killer"), x.ench("giant_killer") * 0.001 * Math.max(0, 100 * (m.max - st.maxHp()) / st.maxHp()));
        }
        if (Dungeons.inDungeon(p)) add += Dungeons.meleeBonus(p);
        dmg *= (1 + add);
        boolean crit = U.chance(st.get(Stat.CRIT_CHANCE) / 100);
        if (crit) dmg *= 1 + st.get(Stat.CRIT_DAMAGE) / 100;
        return new double[]{dmg * scale, crit ? 1 : 0};
    }

    /** Ability (magic) damage. */
    public static double magic(Player p, double base) {
        Stats.St st = Stats.of(p);
        return base * (1 + st.get(Stat.INTELLIGENCE) / 100 * 0.3) * (1 + st.get(Stat.ABILITY_DAMAGE) / 100) * (1 + Data.get(p).skill("COMBAT") * 0.04);
    }

    /** Deal damage to a mob. Returns true if it died. */
    public static boolean damage(Player p, Mobs.Mob m, double dmg, boolean crit, String kind) {
        if (m.hp <= 0) return true;
        if (m.owner != null && p != null && !m.owner.equals(p.getUniqueId())) { if (p != null) Stats.flash(p, ChatColor.RED + "That boss belongs to someone else."); return false; }
        if (m.shieldUntil > System.currentTimeMillis()) dmg *= 0.25;
        if (m.d.def > 0) dmg *= 100 / (100 + m.d.def);
        dmg = Math.max(1, Math.round(dmg));
        m.hp -= dmg;
        if (p != null) m.dmg.merge(p.getUniqueId(), dmg, Double::sum);
        indicator(m.e.getLocation().add(0, m.e.getHeight() * 0.7, 0), dmg, crit, kind);
        Mobs.name(m);
        if (p != null) {
            Stats.St st = Stats.of(p);
            st.lastCombat = System.currentTimeMillis();
            Inst x = Inst.of(p.getInventory().getItemInMainHand());
            if (x != null && kind.equals("melee")) {
                if (x.ench("life_steal") > 0) Stats.heal(p, st.maxHp() * 0.005 * x.ench("life_steal"));
                if (x.ench("fire_aspect") > 0) m.e.setFireTicks(40 * x.ench("fire_aspect"));
                if (x.ench("venomous") > 0) m.e.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, 40, 1));
                if (x.ench("thunderlord") > 0 && ++st.hits % 3 == 0) {
                    m.e.getWorld().strikeLightningEffect(m.e.getLocation());
                    Bukkit.getScheduler().runTask(SB.p, () -> damage(p, m, melee(p, m, 0.15 * x.ench("thunderlord"))[0], false, "magic"));
                }
            }
            if ("LIFESTEAL".equals(st.special)) Stats.heal(p, dmg * 0.03);
            if ("BURN".equals(st.special) && kind.equals("melee")) m.e.setFireTicks(60);
            // ferocity: extra hits
            double fer = st.get(Stat.FEROCITY);
            if (kind.equals("melee") && fer > 0 && m.hp > 0) {
                int extra = (int) (fer / 100) + (U.chance((fer % 100) / 100) ? 1 : 0);
                final double fd = dmg;
                for (int i = 0; i < extra; i++)
                    Bukkit.getScheduler().runTaskLater(SB.p, () -> { if (Mobs.LIVE.containsKey(m.e.getUniqueId())) { m.e.getWorld().playSound(m.e.getLocation(), Sound.ENTITY_IRONGOLEM_ATTACK, 0.5f, 1.6f); damage(p, m, fd, false, "ferocity"); } }, 4 + 4L * i);
            }
        }
        if (m.hp <= 0) { kill(p, m); return true; }
        return false;
    }

    /** Damage to a player from a mob (or anything): defense, absorption, death. */
    public static void hurt(Player p, double dmg, Mobs.Mob from, boolean trueDmg) {
        if (p.getGameMode() == org.bukkit.GameMode.CREATIVE || p.getGameMode() == org.bukkit.GameMode.SPECTATOR || p.isDead()) return;
        Stats.St st = Stats.of(p);
        if (!trueDmg) dmg *= 1 - st.get(Stat.DEFENSE) / (st.get(Stat.DEFENSE) + 100);
        else dmg *= 1 - st.get(Stat.TRUE_DEFENSE) / (st.get(Stat.TRUE_DEFENSE) + 100);
        if (st.absorb > 0) { double a = Math.min(st.absorb, dmg); st.absorb -= a; dmg -= a; }
        st.hp -= dmg;
        st.lastCombat = System.currentTimeMillis();
        if (from != null) {
            if ("THORNS".equals(st.special)) damage(p, from, dmg * 0.15, false, "thorns");
            if ("FROST".equals(st.special)) from.e.addPotionEffect(new PotionEffect(PotionEffectType.SLOW, 60, 2));
        }
        if (st.hp <= 0) die(p, from == null ? "died" : "was killed by " + from.d.name);
        else Stats.syncHearts(p);
    }

    public static void die(Player p, String how) {
        Stats.St st = Stats.of(p);
        Profile pr = Data.get(p);
        st.hp = st.maxHp(); st.absorb = 0;
        p.setFireTicks(0); p.setFallDistance(0);
        for (PotionEffect e : p.getActivePotionEffects()) p.removePotionEffect(e.getType());
        // the Phoenix pet saves you once a minute
        Profile.PetData pd = pr.activePet();
        if (pd != null && pd.id.startsWith("PET_PHOENIX") && !st.cd.containsKey("phoenix")) {
            st.cd.put("phoenix", System.currentTimeMillis() + 60000);
            Bukkit.getScheduler().runTaskLater(SB.p, () -> st.cd.remove("phoenix"), 1200);
            st.hp = st.maxHp() * 0.5;
            p.sendMessage(ChatColor.GOLD + "Your Phoenix pet saved you from certain death!");
            Stats.syncHearts(p);
            return;
        }
        if (Dungeons.inDungeon(p)) { Dungeons.died(p, how); return; }
        boolean safe = Islands.onOwnIsland(p) || World2.zoneAt(p.getLocation()).equals("Village");
        String loss = "";
        if (!safe && pr.purse > 0) { double lost = Math.floor(pr.purse / 2); pr.purse -= lost; loss = ChatColor.RED + " You lost " + U.n(lost) + " coins!"; }
        p.sendMessage(ChatColor.RED + "☠ " + ChatColor.GRAY + "You " + how + "." + loss);
        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_DEATH, 1, 1);
        if (Islands.onOwnIsland(p)) Islands.home(p); else World2.spawn(p);
        Stats.syncHearts(p);
        Slayers.playerDied(p);
    }

    static void indicator(Location l, double dmg, boolean crit, String kind) {
        String s;
        if (crit) {
            String n = U.nInt(dmg);
            ChatColor[] cs = {ChatColor.WHITE, ChatColor.YELLOW, ChatColor.GOLD, ChatColor.RED};
            StringBuilder b = new StringBuilder(ChatColor.WHITE + "✧");
            for (int i = 0; i < n.length(); i++) b.append(cs[i % cs.length]).append(n.charAt(i));
            s = b + "" + ChatColor.RED + "✧";
        } else if (kind.equals("magic")) s = ChatColor.AQUA + U.nInt(dmg);
        else if (kind.equals("ferocity")) s = ChatColor.RED + "⫽" + U.nInt(dmg);
        else s = ChatColor.GRAY + U.nInt(dmg);
        Location at = l.clone().add(U.R.nextDouble() - 0.5, U.R.nextDouble() * 0.5, U.R.nextDouble() - 0.5);
        ArmorStand a = U.holo(at, s);
        Bukkit.getScheduler().runTaskLater(SB.p, a::remove, 20);
    }

    /** Rewards for killing a mob, then it dies. */
    static void kill(Player killer, Mobs.Mob m) {
        // killed by fire, poison or thorns: the player who did the most damage gets the kill
        if (killer == null) {
            double best = 0;
            for (Map.Entry<UUID, Double> e : m.dmg.entrySet()) { Player o = Bukkit.getPlayer(e.getKey()); if (o != null && e.getValue() > best) { best = e.getValue(); killer = o; } }
            if (killer == null && m.owner != null) killer = Bukkit.getPlayer(m.owner);
        }
        Mobs.remove(m);
        m.e.setHealth(0);
        if (m.onDeath != null) m.onDeath.run();
        if (m.dungeon != null) Dungeons.onKill(m);   // rooms and the floor boss count every death, whoever gets the loot
        if (m.d.boss && m.owner == null) {
            // world bosses reward everyone who helped, best damage first
            java.util.List<Map.Entry<UUID, Double>> l = new java.util.ArrayList<>(m.dmg.entrySet());
            l.sort((a, b) -> Double.compare(b.getValue(), a.getValue()));
            int place = 0;
            for (Map.Entry<UUID, Double> e : l) {
                Player p = Bukkit.getPlayer(e.getKey());
                if (p == null) continue;
                place++;
                p.sendMessage(ChatColor.GOLD + "" + ChatColor.BOLD + m.d.name.toUpperCase() + " DOWN! " + ChatColor.YELLOW + "Your damage: " + U.nInt(e.getValue()) + " (#" + place + ")");
                double luck = place == 1 ? 1.5 : place <= 3 ? 1.2 : e.getValue() / m.max > 0.05 ? 1 : 0.5;
                int eyes = Bosses.eyesPlaced(p.getUniqueId());
                if (eyes > 0) { luck *= 1 + 0.1 * eyes; p.sendMessage(ChatColor.LIGHT_PURPLE + "Your " + eyes + " Summoning Eye" + (eyes > 1 ? "s" : "") + " improved your loot (+" + (10 * eyes) + "%)."); }
                reward(p, m, luck);
            }
            if (m.d.id.equals("void_dragon")) Bosses.placers.clear();
            return;
        }
        if (killer != null) reward(killer, m, 1);
    }

    static void reward(Player p, Mobs.Mob m, double luck) {
        Profile pr = Data.get(p);
        Stats.St st = Stats.of(p);
        Inst x = Inst.of(p.getInventory().getItemInMainHand());
        pr.kills.merge(m.d.id, 1L, Long::sum);
        double coins = m.d.coins * (1 + (x == null ? 0 : x.ench("scavenger") * 0.3 * Math.max(1, m.d.level / 5.0)));
        if (coins > 0) { pr.purse += coins; }
        if (m.d.xp > 0) Skills.add(p, m.d.skill, m.d.xp * (Dungeons.inDungeon(p) ? 0.5 : 1));
        if (x != null && x.ench("vampirism") > 0) Stats.heal(p, (st.maxHp() - st.hp) * 0.01 * x.ench("vampirism"));
        p.giveExp((int) Math.max(1, m.d.level / 2.0) * (1 + (x == null ? 0 : x.ench("experience"))));
        double looting = 1 + (x == null ? 0 : x.ench("looting") * 0.15);
        double mf = 1 + st.get(Stat.MAGIC_FIND) / 100;
        for (Mobs.Drop d : m.d.drops) {
            boolean rare = d.chance < 0.05;
            double ch = d.chance * looting * luck * (rare ? mf : 1);
            if (d.id.startsWith("PET_")) ch *= 1 + st.get(Stat.PET_LUCK) / 100;
            if (!U.chance(ch)) continue;
            int n = U.rint(d.min, d.max);
            if (n <= 0) continue;
            ItemStack it = Items.make(d.id, n);
            Gui.give(p, it);
            ItemDef def = Items.get(d.id);
            if (def != null && def.collection != null) Coll.add(p, def.collection, (long) n * def.collAmount);
            if (rare && def != null) {
                p.sendMessage((d.chance < 0.01 ? ChatColor.LIGHT_PURPLE + "" + ChatColor.BOLD + "CRAZY RARE DROP! " : ChatColor.GOLD + "" + ChatColor.BOLD + "RARE DROP! ")
                        + def.rarity.color + def.name + (mf > 1 ? ChatColor.AQUA + " (+" + U.n(st.get(Stat.MAGIC_FIND)) + "% ✯ Magic Find)" : ""));
                p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1, 1.8f);
            }
        }
        Quests.event(p, "KILL", m.d.id, 1);
        Slayers.onKill(p, m);
        if (m.owner != null) Slayers.bossKilled(p, m);
    }

    // ---------------------------------------------------------------- events

    static Player shooter(Entity damager) {
        if (damager instanceof Player) return (Player) damager;
        if (damager instanceof Projectile) { ProjectileSource s = ((Projectile) damager).getShooter(); if (s instanceof Player) return (Player) s; }
        return null;
    }
    static Mobs.Mob mobFrom(Entity damager) {
        if (damager instanceof Projectile) { ProjectileSource s = ((Projectile) damager).getShooter(); if (s instanceof Entity) return Mobs.get((Entity) s); }
        return Mobs.get(damager);
    }

    private final Set<UUID> hitCd = new HashSet<>();

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!SB.inSkyBlock(e.getEntity().getWorld())) return;
        Entity v = e.getEntity(), d = e.getDamager();
        Player p = shooter(d);
        if (v.getScoreboardTags().contains("sbnpc") || v.getScoreboardTags().contains("sbholo") || v.getScoreboardTags().contains("sbpet")) { e.setCancelled(true); return; }
        if (v instanceof Player) {
            if (p != null) { e.setCancelled(true); return; }   // no PvP
            Mobs.Mob m = mobFrom(d);
            e.setDamage(0);
            if (m == null) { hurt((Player) v, 10, null, false); return; }
            double dmg = m.d.dmg * m.dmgMult;
            if (d instanceof Projectile && d.getScoreboardTags().contains("sbfire")) dmg *= 1.2;
            hurt((Player) v, dmg, m, false);
            return;
        }
        Mobs.Mob m = Mobs.get(v);
        if (m == null) { if (p != null && v instanceof LivingEntity && !(v instanceof ArmorStand)) e.setDamage(0); return; }
        e.setDamage(0);
        if (p == null) { e.setCancelled(true); return; }
        if (d instanceof Arrow) {
            double base = d.hasMetadata("sbdmg") ? d.getMetadata("sbdmg").get(0).asDouble() : 5;
            boolean crit = U.chance(Stats.get(p, Stat.CRIT_CHANCE) / 100);
            if (crit) base *= 1 + Stats.get(p, Stat.CRIT_DAMAGE) / 100;
            damage(p, m, base, crit, "melee");
            d.remove();
            return;
        }
        if (d instanceof Projectile) return;
        if (!hitCd.add(p.getUniqueId())) return;   // one hit per tick
        Bukkit.getScheduler().runTask(SB.p, () -> hitCd.remove(p.getUniqueId()));
        double[] r = melee(p, m, 1);
        damage(p, m, r[0], r[1] > 0, "melee");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!SB.inSkyBlock(e.getEntity().getWorld())) return;
        if (e instanceof EntityDamageByEntityEvent) return;
        Entity v = e.getEntity();
        if (v.getScoreboardTags().contains("sbnpc") || v.getScoreboardTags().contains("sbholo") || v.getScoreboardTags().contains("sbpet")) { e.setCancelled(true); return; }
        if (v instanceof Player) {
            Player p = (Player) v;
            double max = Stats.of(p).maxHp(), raw = e.getDamage();
            e.setDamage(0);
            switch (e.getCause()) {
                case VOID: die(p, "fell into the void"); return;
                case FALL:
                    Inst b = Inst.of(p.getInventory().getBoots());
                    double ff = b == null ? 0 : b.ench("feather_falling") * 0.05;
                    Profile.PetData pd = Data.get(p).activePet();
                    if (pd != null && pd.id.startsWith("PET_CHICKEN")) { e.setCancelled(true); return; }
                    hurt(p, raw * max / 20 * 0.5 * Math.max(0, 1 - ff), null, true);
                    return;
                case STARVATION: e.setCancelled(true); return;
                default: hurt(p, raw * max / 20 * 0.6, null, true);
            }
            return;
        }
        Mobs.Mob m = Mobs.get(v);
        if (m == null) return;
        e.setDamage(0);
        switch (e.getCause()) {
            case FIRE_TICK: case FIRE: damage(null, m, Math.max(1, m.max * (m.d.boss ? 0.002 : 0.02)), false, "magic"); break;
            case POISON: case MAGIC: damage(null, m, Math.max(1, m.max * (m.d.boss ? 0.001 : 0.015)), false, "magic"); break;
            case VOID: Mobs.remove(m); break;
            case ENTITY_EXPLOSION: case BLOCK_EXPLOSION: case SUFFOCATION: case DROWNING: case FALL: case LAVA: e.setCancelled(true); break;
            default: break;
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        if (!SB.inSkyBlock(e.getEntity().getWorld())) return;
        if (e.getEntity() instanceof Player) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
        Mobs.Mob m = Mobs.get(e.getEntity());
        if (m != null) Mobs.remove(m);
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent e) {
        if (!SB.inSkyBlock(e.getEntity().getWorld())) return;
        e.setKeepInventory(true); e.setKeepLevel(true); e.getDrops().clear(); e.setDroppedExp(0); e.setDeathMessage(null);
        Bukkit.getScheduler().runTask(SB.p, () -> { if (e.getEntity().isDead()) e.getEntity().spigot().respawn(); });
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        if (!SB.inSkyBlock(e.getPlayer())) return;
        Stats.St st = Stats.of(e.getPlayer());
        st.hp = st.maxHp();
        e.setRespawnLocation(World2.spawnLoc());
    }

    @EventHandler
    public void onShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player) || !SB.inSkyBlock(e.getEntity().getWorld())) return;
        Player p = (Player) e.getEntity();
        double base = arrowDamage(p, e.getForce());
        e.getProjectile().setMetadata("sbdmg", new FixedMetadataValue(SB.p, base));
        Inst x = Inst.of(e.getBow());
        if (x != null && x.ench("infinite_quiver") > 0 && U.chance(x.ench("infinite_quiver") * 0.03)) Bukkit.getScheduler().runTask(SB.p, () -> p.getInventory().addItem(new ItemStack(org.bukkit.Material.ARROW)));
        if (x != null && x.ench("flame") > 0) e.getProjectile().setFireTicks(200);
    }

    public static double arrowDamage(Player p, float force) {
        Stats.St st = Stats.of(p);
        Inst x = Inst.of(p.getInventory().getItemInMainHand());
        double dmg = (5 + st.get(Stat.DAMAGE)) * (1 + st.get(Stat.STRENGTH) / 100) * Math.max(0.1, force);
        double add = Data.get(p).skill("COMBAT") * 0.04 + (x == null ? 0 : x.ench("power") * 0.08);
        return dmg * (1 + add);
    }

    @EventHandler
    public void onCombust(EntityCombustEvent e) {
        if (e instanceof EntityCombustByEntityEvent || e instanceof EntityCombustByBlockEvent) return;
        if (Mobs.get(e.getEntity()) != null || e.getEntity().getScoreboardTags().contains("sbnpc")) e.setCancelled(true);
    }

    @EventHandler
    public void onTarget(EntityTargetLivingEntityEvent e) {
        if (Mobs.get(e.getEntity()) != null && e.getTarget() != null && !(e.getTarget() instanceof Player)) e.setCancelled(true);
    }

    @EventHandler
    public void onExplode(EntityExplodeEvent e) { if (SB.inSkyBlock(e.getEntity().getWorld())) e.blockList().clear(); }

    @EventHandler
    public void onSplit(SlimeSplitEvent e) { if (Mobs.get(e.getEntity()) != null) e.setCancelled(true); }

    @EventHandler
    public void onChunk(ChunkUnloadEvent e) {
        // a Catacombs run keeps its rooms loaded, so mobs in rooms the party has walked away from aren't lost
        if (Dungeons.isDungeonWorld(e.getWorld()) && !Dungeons.RUNS.isEmpty()) { e.setCancelled(true); return; }
        for (Entity en : e.getChunk().getEntities()) {
            Mobs.Mob m = Mobs.get(en);
            if (m != null && !m.d.boss) Mobs.remove(m);
        }
    }

    @EventHandler
    public void onFireballHit(ProjectileHitEvent e) {
        if (e.getEntity().getScoreboardTags().contains("sbfire")) {
            Mobs.Mob m = mobFrom(e.getEntity());
            Location l = e.getEntity().getLocation();
            l.getWorld().spawnParticle(Particle.EXPLOSION_NORMAL, l, 5, 0.5, 0.5, 0.5, 0);
            if (m != null) for (Player p : Mobs.near(l, 2.5)) hurt(p, m.d.dmg * m.dmgMult * 0.8, m, false);
        }
    }

    /** Knock a mob away from a player (abilities). */
    public static void knock(Entity e, Location from, double k, double up) {
        Vector v = e.getLocation().toVector().subtract(from.toVector());
        if (v.lengthSquared() < 0.01) v = new Vector(0, 0, 1);
        e.setVelocity(v.normalize().multiply(k).setY(up));
    }
}
