package panes.sb;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * SkyBlock recipes in the normal crafting grid (amounts per slot can be more than one), and the Recipe Book,
 * which crafts straight from your inventory.
 */
public final class Crafting implements Listener {

    public static void open(Player p) { p.openWorkbench(null, true); }

    static Object[] grid(CraftingInventory inv) {
        ItemStack[] m = inv.getMatrix();
        String[] ids = new String[9]; int[] amt = new int[9];
        int w = m.length == 4 ? 2 : 3;
        for (int i = 0; i < m.length; i++) {
            int gi = (i / w) * 3 + i % w;
            ids[gi] = Inst.id(m[i]);
            amt[gi] = m[i] == null ? 0 : m[i].getAmount();
        }
        return new Object[]{ids, amt, w};
    }

    static boolean anySkyblock(String[] ids) {
        for (String s : ids) { if (s == null) continue; ItemDef d = Items.get(s); if (d != null && d.vanilla == null) return true; }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepare(PrepareItemCraftEvent e) {
        if (!(e.getView().getPlayer() instanceof Player) || !SB.inSkyBlock((Player) e.getView().getPlayer())) return;
        Player p = (Player) e.getView().getPlayer();
        CraftingInventory inv = e.getInventory();
        Object[] g = grid(inv);
        String[] ids = (String[]) g[0]; int[] amt = (int[]) g[1];
        Recipes.Recipe r = Recipes.match(ids, amt);
        if (r != null && Reqs.ok(Data.get(p), r.unlock)) { inv.setResult(Items.make(r.result, r.count)); return; }
        if (anySkyblock(ids)) inv.setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onCraftClick(InventoryClickEvent e) {
        if (!(e.getInventory() instanceof CraftingInventory) || e.getSlotType() != InventoryType.SlotType.RESULT) return;
        Player p = (Player) e.getWhoClicked();
        if (!SB.inSkyBlock(p)) return;
        CraftingInventory inv = (CraftingInventory) e.getInventory();
        Object[] g = grid(inv);
        String[] ids = (String[]) g[0]; int[] amt = (int[]) g[1]; int w = (Integer) g[2];
        Recipes.Recipe r = Recipes.match(ids, amt);
        if (r == null || !Reqs.ok(Data.get(p), r.unlock)) {
            if (anySkyblock(ids)) e.setCancelled(true);
            return;
        }
        e.setCancelled(true);
        int times = e.isShiftClick() ? 64 : 1, made = 0;
        for (int t = 0; t < times; t++) {
            g = grid(inv); ids = (String[]) g[0]; amt = (int[]) g[1];
            if (Recipes.match(ids, amt) != r) break;
            ItemStack out = Items.make(r.result, r.count);
            ItemStack cursor = e.getCursor();
            if (!e.isShiftClick()) {
                if (cursor != null && cursor.getType() != Material.AIR) {
                    if (!cursor.isSimilar(out) || cursor.getAmount() + out.getAmount() > cursor.getMaxStackSize()) break;
                    cursor.setAmount(cursor.getAmount() + out.getAmount());
                } else e.getView().setCursor(out);
            } else {
                if (!p.getInventory().addItem(out).isEmpty()) break;
            }
            int[] al = Recipes.align(r, ids);
            ItemStack[] m = inv.getMatrix();
            for (int i = 0; i < m.length; i++) {
                int gi = (i / w) * 3 + i % w;
                if (al[gi] < 0 || m[i] == null) continue;
                int need = r.amt[al[gi]];
                if (m[i].getAmount() > need) m[i].setAmount(m[i].getAmount() - need);
                else if (m[i].getType() == Material.WATER_BUCKET || m[i].getType() == Material.LAVA_BUCKET) m[i] = new ItemStack(Material.BUCKET);
                else m[i] = null;
            }
            inv.setMatrix(m);
            made++;
        }
        if (made > 0) {
            crafted(p, r, made);
            Bukkit.getScheduler().runTask(SB.p, () -> {
                Object[] g2 = grid(inv);
                Recipes.Recipe r2 = Recipes.match((String[]) g2[0], (int[]) g2[1]);
                inv.setResult(r2 != null && Reqs.ok(Data.get(p), r2.unlock) ? Items.make(r2.result, r2.count) : null);
                p.updateInventory();
            });
        }
    }

    static void crafted(Player p, Recipes.Recipe r, int times) {
        ItemDef d = Items.get(r.result);
        p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 0.3f, 1.6f);
        Quests.event(p, "CRAFT", r.result, times);
        if (d != null && d.cat == ItemDef.Cat.POTION) Skills.add(p, "ALCHEMY", 10.0 * Math.max(1, d.tier) * times);
        else Skills.add(p, "FARMING", 0);
    }

    // ---------------------------------------------------------------- recipe book

    static Map<String, Integer> counts(Player p) {
        Map<String, Integer> m = new HashMap<>();
        for (ItemStack it : p.getInventory().getStorageContents()) { String id = Inst.id(it); if (id != null) m.merge(id, it.getAmount(), Integer::sum); }
        return m;
    }

    static boolean take(Player p, Map<String, Integer> need) {
        Map<String, Integer> have = counts(p);
        for (Map.Entry<String, Integer> e : need.entrySet()) if (have.getOrDefault(e.getKey(), 0) < e.getValue()) return false;
        ItemStack[] inv = p.getInventory().getStorageContents();
        Map<String, Integer> left = new HashMap<>(need);
        for (int i = 0; i < inv.length; i++) {
            String id = Inst.id(inv[i]);
            Integer l = id == null ? null : left.get(id);
            if (l == null || l <= 0) continue;
            int t = Math.min(l, inv[i].getAmount());
            left.put(id, l - t);
            if (inv[i].getAmount() > t) inv[i].setAmount(inv[i].getAmount() - t); else inv[i] = null;
        }
        p.getInventory().setStorageContents(inv);
        return true;
    }

    public static void book(Player p, String cat, int page) {
        Profile pr = Data.get(p);
        List<Recipes.Recipe> list = new ArrayList<>();
        int locked = 0;
        for (Recipes.Recipe r : Recipes.ALL) {
            ItemDef d = Items.get(r.result);
            if (d == null) continue;
            if (cat != null && !catOf(d).equals(cat)) continue;
            if (Reqs.ok(pr, r.unlock)) list.add(r); else locked++;
        }
        list.sort((a, b) -> { ItemDef x = Items.get(a.result), y = Items.get(b.result); int c = x.cat.compareTo(y.cat); return c != 0 ? c : x.rarity.compareTo(y.rarity); });
        Gui g = new Gui("Recipe Book" + (cat == null ? "" : " - " + U.title(cat)) + (page > 0 ? " (" + (page + 1) + ")" : ""), 6);
        Map<String, Integer> have = counts(p);
        int per = 36;
        for (int i = 0; i < per && page * per + i < list.size(); i++) {
            Recipes.Recipe r = list.get(page * per + i);
            ItemStack shown = Items.make(r.result, r.count);
            List<String> extra = new ArrayList<>();
            extra.add(""); extra.add("&7Ingredients:");
            boolean ok = true;
            for (Map.Entry<String, Integer> e : r.totals().entrySet()) {
                ItemDef d = Items.get(e.getKey());
                boolean enough = have.getOrDefault(e.getKey(), 0) >= e.getValue();
                ok &= enough;
                extra.add((enough ? "&a✔ " : "&c✖ ") + "&7" + e.getValue() + "x " + (d == null ? U.title(e.getKey()) : d.rarity.color + d.name));
            }
            extra.add("");
            extra.add(ok ? "&eClick to craft!" : "&cYou don't have the ingredients.");
            final boolean can = ok;
            g.set(9 + i, Menus.withLore(shown, extra.toArray(new String[0])), e -> {
                if (!can) { U.no(p, "You're missing some ingredients."); return; }
                if (U.countFree(p) == 0) { U.no(p, "Your inventory is full."); return; }
                if (!take(p, r.totals())) { U.no(p, "You're missing some ingredients."); return; }
                Gui.give(p, Items.make(r.result, r.count));
                crafted(p, r, 1);
                book(p, cat, page);
            });
        }
        String[] cats = {"WEAPONS", "ARMOR", "TOOLS", "ACCESSORIES", "MINIONS", "MATERIALS", "POTIONS", "OTHER"};
        Material[] ci = {Material.DIAMOND_SWORD, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_PICKAXE, Material.GOLD_NUGGET, Material.COBBLESTONE, Material.DIAMOND, Material.POTION, Material.CHEST};
        for (int i = 0; i < cats.length; i++) { final String c = cats[i]; g.set(i, U.icon(ci[i], 0, (c.equals(cat) ? "&a&l" : "&a") + U.title(c), "&eClick to filter!"), e -> book(p, c.equals(cat) ? null : c, 0)); }
        g.set(8, U.icon(Material.BOOK, "&aRecipe Book", "&7Unlocked: &e" + list.size(), "&7Locked: &c" + locked, "&7Raise collections, skills and", "&7slayer levels to unlock more."));
        if (page > 0) g.set(45, U.icon(Material.ARROW, "&aPrevious Page"), e -> book(p, cat, page - 1));
        if ((page + 1) * per < list.size()) g.set(53, U.icon(Material.ARROW, "&aNext Page"), e -> book(p, cat, page + 1));
        g.back(48, () -> Menus.main(p)); g.close(49);
        g.fill();
        g.open(p);
    }

    static String catOf(ItemDef d) {
        if (d.cat.weapon()) return "WEAPONS";
        if (d.cat.armor()) return "ARMOR";
        if (d.cat.tool()) return "TOOLS";
        switch (d.cat) { case ACCESSORY: return "ACCESSORIES"; case MINION: return "MINIONS"; case MATERIAL: return "MATERIALS"; case POTION: return "POTIONS"; default: return "OTHER"; }
    }
}
