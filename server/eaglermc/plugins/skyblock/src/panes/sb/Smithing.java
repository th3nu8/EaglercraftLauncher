package panes.sb;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Enchanting table, anvil (books, hot potato books, recombobulators, dungeon stars) and the blacksmith's reforging. */
public final class Smithing implements Listener {

    @EventHandler
    public void onBlock(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        if (e.getPlayer().getWorld() != Islands.world || e.getPlayer().isSneaking()) return;
        Material m = e.getClickedBlock().getType();
        if (m == Material.ENCHANTMENT_TABLE) { e.setCancelled(true); enchantTable(e.getPlayer()); }
        else if (m == Material.ANVIL) { e.setCancelled(true); anvil(e.getPlayer()); }
    }

    static boolean empty(ItemStack it) { return it == null || it.getType() == Material.AIR; }

    // ---------------------------------------------------------------- enchanting

    public static void enchantTable(Player p) {
        Gui g = new Gui("Enchant Item", 6);
        g.free.add(19);
        g.onChange = () -> drawEnchants(p, g);
        drawEnchants(p, g);
        g.open(p);
    }

    static void drawEnchants(Player p, Gui g) {
        for (int i = 0; i < 54; i++) if (i != 19) g.set(i, null);
        g.set(28, U.icon(Material.ENCHANTMENT_TABLE, "&aEnchant Item", "&7Put an item in the slot above to", "&7see the enchantments it can get.", "", "&7Left click: next level", "&7Shift click: best level you can afford"));
        ItemStack it = g.inv.getItem(19);
        Inst x = Inst.of(it);
        ItemDef d = x == null ? null : x.def();
        boolean book = it != null && it.getType() == Material.BOOK && d != null && d.vanilla != null;
        if (it != null && !book && (d == null || !d.cat.gear() || d.cat == ItemDef.Cat.ACCESSORY)) {
            g.set(23, U.icon(Material.STAINED_GLASS_PANE, 14, "&cThat can't be enchanted."));
        } else if (it != null) {
            int cap = 5 + Data.get(p).skill("ENCHANTING") / 15;
            List<Enchants.E> list = new ArrayList<>();
            for (Enchants.E e : Enchants.ALL.values()) if (book || e.fits(d)) list.add(e);
            int[] slots = {12, 13, 14, 15, 16, 21, 22, 23, 24, 25, 30, 31, 32, 33, 34, 39, 40, 41, 42, 43};
            for (int i = 0; i < list.size() && i < slots.length; i++) {
                Enchants.E en = list.get(i);
                int cur = x == null || book ? 0 : x.ench(en.id), top = Math.min(en.max, cap);
                List<String> lore = new ArrayList<>(U.wrap(Enchants.describe(en.id, Math.max(1, Math.min(top, cur + 1))), ChatColor.GRAY.toString()));
                lore.add("");
                for (int l = 1; l <= top; l++) lore.add((l <= cur ? ChatColor.GREEN + "✔ " : ChatColor.GRAY + "  ") + en.name + " " + U.roman(l) + ChatColor.DARK_GRAY + " - " + ChatColor.DARK_AQUA + en.cost(l) + " levels");
                if (en.max > top) lore.add(ChatColor.DARK_GRAY + "Higher levels come from enchanted books.");
                final int curF = cur;
                g.set(slots[i], U.icon(Material.ENCHANTED_BOOK, 0, (cur >= top ? "&a" : "&9") + en.name + (cur > 0 ? " " + U.roman(cur) : ""), lore), ev -> {
                    int lvl = curF + 1;
                    if (ev.isShiftClick()) { lvl = curF; for (int l = top; l > curF; l--) if (p.getLevel() >= en.cost(l)) { lvl = l; break; } }
                    if (lvl <= curF || lvl > top) { U.no(p, "You can't go higher here."); return; }
                    if (p.getLevel() < en.cost(lvl) && p.getGameMode() != org.bukkit.GameMode.CREATIVE) { U.no(p, "You need " + en.cost(lvl) + " experience levels."); return; }
                    ItemStack cur2 = g.inv.getItem(19);
                    if (cur2 == null) return;
                    if (book) {
                        if (p.getGameMode() != org.bukkit.GameMode.CREATIVE) p.setLevel(p.getLevel() - en.cost(lvl));
                        ItemStack b = Items.make("BOOK_" + en.id.toUpperCase() + "_" + lvl, 1);
                        if (cur2.getAmount() > 1) { cur2.setAmount(cur2.getAmount() - 1); Gui.give(p, b); } else g.inv.setItem(19, b);
                    } else {
                        Inst xi = Inst.of(cur2);
                        xi.ench.keySet().removeIf(k -> Enchants.clashes(k, en.id));
                        xi.ench.put(en.id, lvl);
                        if (p.getGameMode() != org.bukkit.GameMode.CREATIVE) p.setLevel(p.getLevel() - en.cost(lvl));
                        g.inv.setItem(19, Items.make(xi, cur2.getAmount()));
                    }
                    p.playSound(p.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1, 1);
                    Skills.add(p, "ENCHANTING", en.cost(lvl) * 3.0);
                    Quests.event(p, "ENCHANT", en.id, 1);
                    drawEnchants(p, g);
                });
            }
        }
        g.close(49);
        g.fill();
    }

    // ---------------------------------------------------------------- anvil

    public static void anvil(Player p) {
        Gui g = new Gui("Anvil", 6);
        g.free.add(29); g.free.add(33);
        g.onChange = () -> drawAnvil(p, g);
        drawAnvil(p, g);
        g.open(p);
    }

    /** Result of combining a and b, with its cost in levels in [1], or null. */
    static Object[] combine(ItemStack a, ItemStack b) {
        Inst x = Inst.of(a), y = Inst.of(b);
        if (x == null || y == null) return null;
        ItemDef dx = x.def(), dy = y.def();
        if (dx == null || dy == null) return null;
        // book + book of the same enchant and level -> next level
        if (dx.cat == ItemDef.Cat.BOOK && dy.cat == ItemDef.Cat.BOOK && dx.ench.equals(dy.ench) && dx.enchLvl == dy.enchLvl && dx.enchLvl < Enchants.ALL.get(dx.ench).max)
            return new Object[]{Items.make("BOOK_" + dx.ench.toUpperCase() + "_" + (dx.enchLvl + 1), 1), dx.enchLvl * 5};
        if (!dx.cat.gear()) return null;
        if (dy.cat == ItemDef.Cat.BOOK) {
            Enchants.E e = Enchants.ALL.get(dy.ench);
            if (e == null || !e.fits(dx)) return null;
            int cur = x.ench(dy.ench), lvl = cur == dy.enchLvl && cur < e.max ? cur + 1 : Math.max(cur, dy.enchLvl);
            if (lvl == cur) return null;
            x.ench.keySet().removeIf(k -> Enchants.clashes(k, e.id));
            x.ench.put(e.id, lvl);
            return new Object[]{Items.make(x, 1), lvl * 4};
        }
        if (dy.id.equals("HOT_POTATO_BOOK")) { if (x.hpb >= 10 || !(dx.cat.weapon() || dx.cat.armor())) return null; x.hpb++; return new Object[]{Items.make(x, 1), 0}; }
        if (dy.id.equals("RECOMBOBULATOR_3000")) { if (x.recomb) return null; x.recomb = true; return new Object[]{Items.make(x, 1), 0}; }
        if ((dy.id.equals("UNDEAD_ESSENCE") || dy.id.equals("WITHER_ESSENCE")) && dx.dungeon) {
            if (x.stars >= 5) return null;
            int need = (x.stars + 1) * 10;
            boolean wither = dx.rarity.ordinal() >= Rarity.LEGENDARY.ordinal();
            if (wither != dy.id.equals("WITHER_ESSENCE") || b.getAmount() < need) return new Object[]{null, need, wither ? "WITHER_ESSENCE" : "UNDEAD_ESSENCE"};
            x.stars++;
            return new Object[]{Items.make(x, 1), 0, need};
        }
        if (dx.id.equals(dy.id)) {
            for (Map.Entry<String, Integer> en : y.ench.entrySet()) {
                int cur = x.ench(en.getKey());
                int lvl = cur == en.getValue() && cur < Enchants.ALL.get(en.getKey()).max ? cur + 1 : Math.max(cur, en.getValue());
                x.ench.put(en.getKey(), lvl);
            }
            return new Object[]{Items.make(x, 1), 10};
        }
        return null;
    }

    static void drawAnvil(Player p, Gui g) {
        for (int i = 0; i < 54; i++) if (i != 29 && i != 33) g.set(i, null);
        ItemStack a = g.inv.getItem(29), b = g.inv.getItem(33);
        g.set(20, U.icon(Material.STAINED_GLASS_PANE, 5, "&aItem to upgrade", "&7Put the item below."));
        g.set(24, U.icon(Material.STAINED_GLASS_PANE, 5, "&aItem to sacrifice", "&7An enchanted book, Hot Potato", "&7Book, Recombobulator, essence,", "&7or a copy of the same item."));
        Object[] r = empty(a) || empty(b) ? null : combine(a.clone(), b.clone());
        if (r == null || r[0] == null) {
            String why = r != null && r.length > 2 ? "&cNeeds " + r[1] + "x " + Items.get((String) r[2]).name + "." : "&7Put two items in to combine them.";
            g.set(13, U.icon(Material.BARRIER, "&cAnvil", why));
        } else {
            ItemStack out = (ItemStack) r[0];
            int cost = (Integer) r[1];
            g.set(13, Menus.withLore(out.clone(), "", cost > 0 ? "&7Cost: &3" + cost + " levels" : "&7Cost: &aFree", "&eClick to combine!"), e -> {
                if (p.getLevel() < cost && p.getGameMode() != org.bukkit.GameMode.CREATIVE) { U.no(p, "You need " + cost + " experience levels."); return; }
                if (p.getGameMode() != org.bukkit.GameMode.CREATIVE) p.setLevel(p.getLevel() - cost);
                g.inv.setItem(29, null);
                ItemStack bb = g.inv.getItem(33);
                int use = r.length > 2 ? (Integer) r[2] : 1;
                if (bb != null && bb.getAmount() > use) bb.setAmount(bb.getAmount() - use); else g.inv.setItem(33, null);
                Gui.give(p, out);
                p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 1, 1);
                drawAnvil(p, g);
            });
        }
        g.close(49);
        g.fill();
    }

    // ---------------------------------------------------------------- blacksmith

    static final long[] REFORGE_COST = {250, 500, 1000, 2500, 5000, 10000, 15000};

    public static void blacksmith(Player p) {
        Gui g = new Gui("Blacksmith", 3);
        g.set(11, U.icon(Material.ANVIL, "&aReforge", "&7Give gear a random reforge for coins,", "&7or a special one with a reforge stone.", "", "&eClick to open!"), e -> reforge(p));
        g.set(13, U.icon(Material.ANVIL, "&aAnvil", "&7Apply books, Hot Potato Books,", "&7Recombobulators and dungeon stars.", "", "&eClick to open!"), e -> anvil(p));
        g.set(15, U.icon(Material.ENCHANTMENT_TABLE, "&aEnchanting", "&7Enchant gear with your experience.", "", "&eClick to open!"), e -> enchantTable(p));
        g.close(22);
        g.fill();
        g.open(p);
    }

    public static void reforge(Player p) {
        Gui g = new Gui("Reforge Item", 5);
        g.free.add(13); g.free.add(31);
        g.onChange = () -> drawReforge(p, g);
        drawReforge(p, g);
        g.open(p);
    }

    static void drawReforge(Player p, Gui g) {
        for (int i = 0; i < 45; i++) if (i != 13 && i != 31) g.set(i, null);
        ItemStack it = g.inv.getItem(13), stone = g.inv.getItem(31);
        Inst x = Inst.of(it);
        ItemDef d = x == null ? null : x.def();
        Inst sx = Inst.of(stone);
        ItemDef sd = sx == null ? null : sx.def();
        g.set(30, U.icon(Material.STAINED_GLASS_PANE, 1, "&6Reforge Stone (optional)", "&7Put a reforge stone below the", "&7item for its special reforge."));
        if (d == null || !d.cat.gear()) {
            g.set(22, U.icon(Material.ANVIL, "&aReforge", "&7Put a weapon, armour, tool or", "&7accessory in the slot above."));
        } else {
            boolean useStone = sd != null && sd.cat == ItemDef.Cat.STONE;
            Reforges.Rf target = useStone ? Reforges.ALL.get(sd.reforge) : null;
            long cost = REFORGE_COST[Math.min(6, x.rarity().ordinal())] * (useStone ? 2 : 1);
            if (useStone && (target == null || !target.fits(d))) g.set(22, U.icon(Material.BARRIER, "&cThat stone doesn't fit this item."));
            else g.set(22, U.icon(Material.ANVIL, useStone ? "&aApply " + target.name : "&aReforge Item", useStone ? "&7Gives the item the " + target.name + " reforge." : "&7Gives a random reforge.", "", "&7Cost: &6" + U.n(cost) + " coins", "", "&eClick to reforge!"), e -> {
                Profile pr = Data.get(p);
                if (pr.purse < cost) { U.no(p, "You need " + U.n(cost) + " coins."); return; }
                Inst cur = Inst.of(g.inv.getItem(13));
                if (cur == null) return;
                String rf;
                if (useStone) {
                    rf = target.id;
                    ItemStack st = g.inv.getItem(31);
                    if (st.getAmount() > 1) st.setAmount(st.getAmount() - 1); else g.inv.setItem(31, null);
                } else {
                    List<Reforges.Rf> pool = Reforges.randomPool(d);
                    if (pool.isEmpty()) { U.no(p, "This item can't be reforged."); return; }
                    Reforges.Rf pick;
                    int tries = 0;
                    do { pick = pool.get(U.R.nextInt(pool.size())); } while (pool.size() > 1 && pick.id.equals(cur.reforge) && ++tries < 10);
                    rf = pick.id;
                }
                pr.purse -= cost;
                cur.reforge = rf;
                g.inv.setItem(13, Items.make(cur, g.inv.getItem(13).getAmount()));
                p.sendMessage(ChatColor.GREEN + "You reforged your item into " + Items.make(cur, 1).getItemMeta().getDisplayName() + ChatColor.GREEN + "!");
                p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 1, 1.2f);
                Quests.event(p, "REFORGE", rf, 1);
                drawReforge(p, g);
            });
        }
        g.close(40);
        g.fill();
    }
}
