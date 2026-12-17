package panes.sb;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Player stats: worked out from skills, armour (and set bonuses), the held item, accessories, the active pet,
 * potion buffs, slayer levels and fairy souls. SkyBlock health and mana are kept here; the vanilla hearts just
 * show the fraction of health left.
 */
public final class Stats {
    private Stats() {}

    public static final class St {
        public final Map<Stat, Double> s = new EnumMap<>(Stat.class);
        public double hp = 100, mana = 100;
        public String special;          // armour set special (BURN, FROST, THORNS, LIFESTEAL, REGEN)
        public final Map<String, Long> cd = new HashMap<>();
        public int hits;
        public long barUntil;
        public double absorb;           // shield from abilities
        public long lastCombat;
        public double get(Stat k) { Double v = s.get(k); return v == null ? 0 : v; }
        public double maxHp() { return Math.max(1, get(Stat.HEALTH)); }
        public double maxMana() { return 100 + Math.max(0, get(Stat.INTELLIGENCE)); }
    }

    private static final Map<UUID, St> ST = new HashMap<>();
    public static St of(Player p) { return ST.computeIfAbsent(p.getUniqueId(), k -> new St()); }
    public static void forget(Player p) { ST.remove(p.getUniqueId()); }
    public static double get(Player p, Stat s) { return of(p).get(s); }

    static void addAll(Map<Stat, Double> into, Map<Stat, Double> from, double k) {
        for (Map.Entry<Stat, Double> e : from.entrySet()) into.merge(e.getKey(), e.getValue() * k, Double::sum);
    }

    public static void refresh(Player p) {
        Profile pr = Data.get(p);
        St st = of(p);
        Map<Stat, Double> m = new EnumMap<>(Stat.class);
        for (Stat s : Stat.values()) m.put(s, s.base);
        for (String sk : Skills.ALL) addAll(m, Skills.perLevel(sk), pr.skill(sk));
        m.merge(Stat.HEALTH, 2.0 * pr.cata(), Double::sum);
        m.merge(Stat.HEALTH, 2.0 * pr.slayerLevel("ZOMBIE"), Double::sum);
        m.merge(Stat.CRIT_DAMAGE, 1.0 * pr.slayerLevel("SPIDER"), Double::sum);
        m.merge(Stat.STRENGTH, 1.0 * pr.slayerLevel("WOLF"), Double::sum);
        m.merge(Stat.INTELLIGENCE, 2.0 * pr.slayerLevel("ENDER"), Double::sum);
        m.merge(Stat.HEALTH, 3.0 * pr.soulsExchanged, Double::sum);
        m.merge(Stat.DEFENSE, 1.0 * pr.soulsExchanged, Double::sum);
        m.merge(Stat.STRENGTH, 1.0 * pr.soulsExchanged, Double::sum);
        m.merge(Stat.SPEED, (double) (pr.soulsExchanged / 5), Double::sum);
        PlayerInventory inv = p.getInventory();
        // armour
        Map<String, Integer> sets = new HashMap<>();
        for (ItemStack a : inv.getArmorContents()) {
            Inst x = Inst.of(a);
            ItemDef d = x == null ? null : x.def();
            if (d == null || !d.cat.armor() || !Reqs.ok(pr, d.req)) continue;
            addAll(m, Items.stats(x, d), 1);
            if (d.set != null) sets.merge(d.set, 1, Integer::sum);
        }
        st.special = null;
        for (Map.Entry<String, Integer> e : sets.entrySet())
            if (e.getValue() >= 4) { Items.SetB sb = Items.SETS.get(e.getKey()); if (sb != null) { addAll(m, sb.stats, 1); st.special = sb.special; } }
        // held weapon or tool
        Inst h = Inst.of(inv.getItemInMainHand());
        ItemDef hd = h == null ? null : h.def();
        if (hd != null && (hd.cat.weapon() || hd.cat.tool()) && Reqs.ok(pr, hd.req)) addAll(m, Items.stats(h, hd), 1);
        // accessories anywhere in the inventory: the best of each family counts, once
        Map<String, Object[]> fam = new HashMap<>();
        for (int i = 0; i < 36; i++) {
            Inst x = Inst.of(inv.getItem(i));
            ItemDef d = x == null ? null : x.def();
            if (d == null || d.cat != ItemDef.Cat.ACCESSORY || !Reqs.ok(pr, d.req)) continue;
            String f = d.family == null ? d.id : d.family;
            Object[] cur = fam.get(f);
            if (cur == null || ((Inst) cur[0]).rarity().ordinal() < x.rarity().ordinal()) fam.put(f, new Object[]{x, d});
        }
        for (Object[] o : fam.values()) addAll(m, Items.stats((Inst) o[0], (ItemDef) o[1]), 1);
        // pet
        Profile.PetData pd = pr.activePet();
        if (pd != null) {
            ItemDef d = Items.get(pd.id);
            if (d != null && Items.PETS.containsKey(d.pet)) addAll(m, Items.petStats(Items.PETS.get(d.pet), d.rarity, Items.petLevel(pd.xp, d.rarity)), 1);
        }
        // potion and cookie buffs
        long now = System.currentTimeMillis();
        pr.buffs.values().removeIf(b -> b.until < now);
        for (Profile.Buff b : pr.buffs.values())
            for (Map.Entry<String, Double> e : b.stats.entrySet()) { try { m.merge(Stat.valueOf(e.getKey()), e.getValue(), Double::sum); } catch (Exception ignored) {} }
        // dungeon class
        Dungeons.classBonus(p, pr, m);
        st.s.clear();
        st.s.putAll(m);
        // apply
        double maxHp = st.maxHp();
        if (st.hp > maxHp) st.hp = maxHp;
        if (st.mana > st.maxMana()) st.mana = st.maxMana();
        float ws = (float) Math.max(0.05, Math.min(1.0, 0.2 * Math.min(400, Math.max(0, m.get(Stat.SPEED))) / 100));
        if (Math.abs(p.getWalkSpeed() - ws) > 0.001) p.setWalkSpeed(ws);
        double scale = Math.max(20, Math.min(40, 20 + Math.floor((maxHp - 100) / 125) * 2));
        if (!p.isHealthScaled() || p.getHealthScale() != scale) { p.setHealthScaled(true); p.setHealthScale(scale); }
        try { p.getAttribute(Attribute.GENERIC_ATTACK_SPEED).setBaseValue(100); } catch (Exception ignored) {}
        syncHearts(p);
    }

    public static void syncHearts(Player p) {
        St st = of(p);
        if (p.isDead()) return;
        double v = Math.max(0.5, Math.min(20, 20 * st.hp / st.maxHp()));
        if (p.getMaxHealth() != 20) p.setMaxHealth(20);
        p.setHealth(v);
    }

    public static void heal(Player p, double amount) {
        St st = of(p);
        st.hp = Math.min(st.maxHp(), st.hp + amount);
        syncHearts(p);
    }

    /** Ticked every 10 ticks for each player. */
    static int tick;
    public static void tick() {
        tick++;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!SB.inSkyBlock(p)) continue;
            St st = of(p);
            if (tick % 2 == 0) refresh(p);
            if (tick % 4 == 0 && st.hp < st.maxHp()) {
                double regen = (st.maxHp() * 0.01 + 1.5) * st.get(Stat.HEALTH_REGEN) / 100 * ("REGEN".equals(st.special) ? 1.5 : 1);
                heal(p, regen);
            }
            if (tick % 2 == 0) st.mana = Math.min(st.maxMana(), st.mana + st.maxMana() * 0.02);
            if (p.getFoodLevel() < 20) p.setFoodLevel(20);
            if (System.currentTimeMillis() > st.barUntil) bar(p);
        }
    }

    public static void bar(Player p) {
        St st = of(p);
        String abs = st.absorb > 0 ? ChatColor.GOLD + "+" + U.nInt(st.absorb) : "";
        U.bar(p, ChatColor.RED + U.nInt(st.hp) + "/" + U.nInt(st.maxHp()) + "❤" + abs + "     "
                + ChatColor.GREEN + U.nInt(st.get(Stat.DEFENSE)) + "❈ Defense     "
                + ChatColor.AQUA + U.nInt(st.mana) + "/" + U.nInt(st.maxMana()) + "✎ Mana");
    }

    /** Show a message on the action bar for a moment instead of the stats. */
    public static void flash(Player p, String msg) { of(p).barUntil = System.currentTimeMillis() + 1500; U.bar(p, msg); }

    public static boolean useMana(Player p, int cost) {
        St st = of(p);
        Profile.PetData pd = Data.get(p).activePet();
        if (pd != null && pd.id.startsWith("PET_SHEEP")) cost = (int) Math.round(cost * 0.8);
        if (st.mana < cost) { flash(p, ChatColor.RED + "" + ChatColor.BOLD + "NOT ENOUGH MANA"); return false; }
        st.mana -= cost;
        return true;
    }

    public static boolean holding(Player p, Material m) { ItemStack it = p.getInventory().getItemInMainHand(); return it != null && it.getType() == m; }
}
