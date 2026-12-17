package panes.sb;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Bazaar: buy and sell resources instantly, or place buy orders and sell offers that other players fill.
 * A market maker trades at a spread around each product's base price so there's always someone to trade with;
 * player orders inside the spread get filled first.
 */
public final class Bazaar {
    private Bazaar() {}

    public static final class Order {
        public String id, owner, ownerName, product; public boolean buy; public double price; public int amount, filled, claimed; public long created;
        int left() { return amount - filled; }
    }
    public static final class Book { public List<Order> orders = new ArrayList<>(); public Map<String, Double> factor = new HashMap<>(); }
    static Book B = new Book();
    static final Map<String, List<String>> PRODUCTS = new LinkedHashMap<>();
    static final String[] CATS = {"FARMING", "MINING", "COMBAT", "WOODS & FISHES", "ODDITIES"};

    static File file() { return new File(Data.dir, "bazaar.json"); }
    public static void load() {
        Book b = Data.read(file(), Book.class);
        if (b != null) B = b;
        for (String c : CATS) PRODUCTS.put(c, new ArrayList<>());
        for (Map.Entry<String, String[]> e : Items.RES.entrySet()) {
            Colls.C c = Colls.ALL.get(e.getKey());
            String cat = c == null ? "ODDITIES" : c.cat.equals("FORAGING") || c.cat.equals("FISHING") ? "WOODS & FISHES" : c.cat;
            PRODUCTS.get(cat).add(e.getKey());
            PRODUCTS.get(cat).add(e.getValue()[0]);
            if (e.getValue()[1] != null) PRODUCTS.get(cat).add(e.getValue()[1]);
        }
        for (ItemDef d : Items.ALL.values())
            if ((d.cat == ItemDef.Cat.MATERIAL || d.cat == ItemDef.Cat.STONE || d.cat == ItemDef.Cat.FUEL) && d.collection == null && d.vanilla == null && d.price > 0) PRODUCTS.get("ODDITIES").add(d.id);
        for (String id : new String[]{"HOT_POTATO_BOOK", "RECOMBOBULATOR_3000", "BOOSTER_COOKIE", "GRAND_EXPERIENCE_BOTTLE", "TITANIC_EXPERIENCE_BOTTLE", "COMPACTOR", "SUPER_COMPACTOR_3000"}) PRODUCTS.get("ODDITIES").add(id);
    }
    public static void save() { Data.write(file(), B); }

    static double base(String id) { ItemDef d = Items.get(id); return d == null ? 1 : Math.max(0.5, d.price); }
    static double f(String id) { Double v = B.factor.get(id); return v == null ? 1 : v; }
    static double mmSell(String id) { return Math.round(base(id) * 2.0 * f(id) * 10) / 10.0; }   // what you pay buying from the market
    static double mmBuy(String id) { return Math.round(base(id) * 1.2 * f(id) * 10) / 10.0; }    // what you get selling to the market
    static void drift(String id, double k) { B.factor.put(id, Math.max(0.5, Math.min(3, f(id) * k))); }
    public static void relax() { for (Map.Entry<String, Double> e : B.factor.entrySet()) e.setValue(1 + (e.getValue() - 1) * 0.98); }

    static List<Order> orders(String id, boolean buy) {
        List<Order> l = new ArrayList<>();
        for (Order o : B.orders) if (o.product.equals(id) && o.buy == buy && o.left() > 0) l.add(o);
        l.sort((a, b) -> buy ? Double.compare(b.price, a.price) : Double.compare(a.price, b.price));
        return l;
    }

    static int inInventory(Player p, String id) { return Crafting.counts(p).getOrDefault(id, 0); }

    public static void open(Player p) { category(p, CATS[0], 0); }

    static void category(Player p, String cat, int page) {
        Gui g = new Gui("Bazaar - " + U.title(cat.replace(" & ", "_and_")), 6);
        Material[] icons = {Material.GOLD_HOE, Material.DIAMOND_PICKAXE, Material.IRON_SWORD, Material.FISHING_ROD, Material.ENCHANTMENT_TABLE};
        for (int i = 0; i < CATS.length; i++) { final String c = CATS[i]; g.set(i * 9, U.icon(icons[i], 0, (c.equals(cat) ? "&a&l" : "&e") + c, "&eClick to view!"), e -> category(p, c, 0)); }
        List<String> list = PRODUCTS.get(cat);
        int per = 28, slot = 0;
        int[] slots = new int[per];
        for (int r = 0; r < 4; r++) for (int c = 0; c < 7; c++) slots[slot++] = 10 + r * 9 + c - 8 + 8;
        for (int i = 0; i < per && page * per + i < list.size(); i++) {
            String id = list.get(page * per + i);
            ItemDef d = Items.get(id);
            if (d == null) continue;
            List<Order> sells = orders(id, false), buys = orders(id, true);
            double buyNow = sells.isEmpty() ? mmSell(id) : Math.min(sells.get(0).price, mmSell(id));
            double sellNow = buys.isEmpty() ? mmBuy(id) : Math.max(buys.get(0).price, mmBuy(id));
            int s = 1 + (i / 7) * 9 + 9 + i % 7 + 1;
            g.set(s, U.icon(d.mat, d.data, d.rarity.color + d.name, "&7Buy price: &6" + U.n(buyNow) + " coins", "&7Sell price: &6" + U.n(sellNow) + " coins", "", "&eClick to view!"), e -> product(p, id));
        }
        if (page > 0) g.set(47, U.icon(Material.ARROW, "&aPrevious Page"), e -> category(p, cat, page - 1));
        if ((page + 1) * per < list.size()) g.set(53, U.icon(Material.ARROW, "&aNext Page"), e -> category(p, cat, page + 1));
        g.set(50, U.icon(Material.BOOK, "&aManage Orders", "&7Claim filled orders or cancel them."), e -> manage(p));
        g.close(49);
        g.fill();
        g.open(p);
    }

    static void product(Player p, String id) {
        ItemDef d = Items.get(id);
        Profile pr = Data.get(p);
        List<Order> sells = orders(id, false), buys = orders(id, true);
        Gui g = new Gui("Bazaar - " + d.name, 4);
        List<String> info = new ArrayList<>();
        info.add("&7Top sell offers:");
        for (int i = 0; i < 3 && i < sells.size(); i++) info.add("&8- &6" + U.n(sells.get(i).price) + " &7x" + sells.get(i).left());
        info.add("&8- &6" + U.n(mmSell(id)) + " &7(market)");
        info.add("&7Top buy orders:");
        for (int i = 0; i < 3 && i < buys.size(); i++) info.add("&8- &6" + U.n(buys.get(i).price) + " &7x" + buys.get(i).left());
        info.add("&8- &6" + U.n(mmBuy(id)) + " &7(market)");
        info.add(""); info.add("&7You have &e" + inInventory(p, id) + "&7 in your inventory.");
        g.set(4, U.icon(d.mat, d.data, d.rarity.color + d.name, info));
        int[] amounts = {1, 64, 160};
        for (int i = 0; i < amounts.length; i++) {
            int n = amounts[i];
            g.set(10 + i, U.icon(Material.GOLD_NUGGET, "&aBuy " + n + " Instantly", "&7About &6" + U.n(quote(id, n)) + " coins", "", "&eClick to buy!"), e -> { buy(p, id, n); product(p, id); });
        }
        g.set(13, U.icon(Material.GOLD_INGOT, "&aBuy to Fill Inventory", "&7Buys as many as fit.", "", "&eClick to buy!"), e -> { int fit = U.countFree(p) * Math.max(1, Items.make(id, 1).getMaxStackSize()); buy(p, id, Math.max(1, Math.min(2240, fit))); product(p, id); });
        g.set(14, U.icon(Material.HOPPER, "&6Sell Inventory Instantly", "&7Sell all &e" + inInventory(p, id) + "&7 for about", "&6" + U.n(quoteSell(id, inInventory(p, id))) + " coins", "", "&eClick to sell!"), e -> { sell(p, id); product(p, id); });
        double bp = buys.isEmpty() ? mmBuy(id) * 1.05 : buys.get(0).price + 0.1;
        double sp = sells.isEmpty() ? mmSell(id) * 0.95 : Math.max(0.1, sells.get(0).price - 0.1);
        final double fbp = Math.round(bp * 10) / 10.0, fsp = Math.round(sp * 10) / 10.0;
        int[] orderAmts = {64, 160, 640};
        for (int i = 0; i < orderAmts.length; i++) {
            int n = orderAmts[i];
            g.set(19 + i, U.icon(Material.MAP, "&aBuy Order: " + n, "&7Price each: &6" + U.n(fbp), "&7Total: &6" + U.n(fbp * n), "&7Paid now, filled when someone sells.", "", "&eClick to place!"), e -> {
                if (pr.purse < fbp * n) { U.no(p, "You need " + U.n(fbp * n) + " coins."); return; }
                pr.purse -= fbp * n;
                place(p, id, true, fbp, n);
                product(p, id);
            });
        }
        g.set(23, U.icon(Material.EMPTY_MAP, "&6Sell Offer: All", "&7Offer all &e" + inInventory(p, id) + "&7 at &6" + U.n(fsp) + " each.", "&7Filled when someone buys.", "", "&eClick to place!"), e -> {
            int n = inInventory(p, id);
            if (n == 0) { U.no(p, "You don't have any to sell."); return; }
            Map<String, Integer> need = new HashMap<>(); need.put(id, n);
            Crafting.take(p, need);
            place(p, id, false, fsp, n);
            product(p, id);
        });
        g.back(30, () -> open(p));
        g.set(32, U.icon(Material.BOOK, "&aManage Orders"), e -> manage(p));
        g.close(31);
        g.fill();
        g.open(p);
    }

    static double quote(String id, int n) {
        double cost = 0; int left = n;
        for (Order o : orders(id, false)) { if (left <= 0 || o.price > mmSell(id)) break; int t = Math.min(left, o.left()); cost += t * o.price; left -= t; }
        return cost + left * mmSell(id);
    }
    static double quoteSell(String id, int n) {
        double v = 0; int left = n;
        for (Order o : orders(id, true)) { if (left <= 0 || o.price < mmBuy(id)) break; int t = Math.min(left, o.left()); v += t * o.price; left -= t; }
        return (v + left * mmBuy(id)) * 0.99;
    }

    static void place(Player p, String id, boolean buy, double price, int n) {
        Order o = new Order();
        o.id = UUID.randomUUID().toString(); o.owner = p.getUniqueId().toString(); o.ownerName = p.getName(); o.product = id; o.buy = buy; o.price = price; o.amount = n; o.created = System.currentTimeMillis();
        B.orders.add(o);
        save();
        p.sendMessage(ChatColor.GOLD + "[Bazaar] " + ChatColor.GREEN + (buy ? "Buy order" : "Sell offer") + " placed: " + n + "x " + Items.get(id).name + " at " + U.n(price) + " each.");
        Quests.event(p, "BAZAAR", id, 1);
    }

    static void buy(Player p, String id, int n) {
        Profile pr = Data.get(p);
        double cost = quote(id, n);
        if (pr.purse < cost) { U.no(p, "You need " + U.n(cost) + " coins."); return; }
        int stack = Math.max(1, Items.make(id, 1).getMaxStackSize());
        if (U.countFree(p) * stack < n) { U.no(p, "You don't have room for that many."); return; }
        pr.purse -= cost;
        int left = n;
        for (Order o : orders(id, false)) {
            if (left <= 0 || o.price > mmSell(id)) break;
            if (o.owner.equals(p.getUniqueId().toString())) continue;
            int t = Math.min(left, o.left()); o.filled += t; left -= t;
        }
        drift(id, 1 + 0.0002 * left);
        int give = n;
        while (give > 0) { int k = Math.min(stack, give); Gui.give(p, Items.make(id, k)); give -= k; }
        p.sendMessage(ChatColor.GOLD + "[Bazaar] " + ChatColor.GREEN + "Bought " + n + "x " + Items.get(id).name + " for " + ChatColor.GOLD + U.n(cost) + " coins" + ChatColor.GREEN + ".");
        U.ding(p);
        save();
        Quests.event(p, "BAZAAR", id, 1);
    }

    static void sell(Player p, String id) {
        int n = inInventory(p, id);
        if (n == 0) { U.no(p, "You don't have any to sell."); return; }
        double v = quoteSell(id, n);
        Map<String, Integer> need = new HashMap<>(); need.put(id, n);
        if (!Crafting.take(p, need)) return;
        int left = n;
        for (Order o : orders(id, true)) {
            if (left <= 0 || o.price < mmBuy(id)) break;
            int t = Math.min(left, o.left()); o.filled += t; left -= t;
        }
        drift(id, 1 - 0.0002 * left);
        Data.get(p).purse += v;
        p.sendMessage(ChatColor.GOLD + "[Bazaar] " + ChatColor.GREEN + "Sold " + n + "x " + Items.get(id).name + " for " + ChatColor.GOLD + U.n(v) + " coins" + ChatColor.GREEN + ".");
        U.ding(p);
        save();
        Quests.event(p, "BAZAAR", id, 1);
    }

    static void manage(Player p) {
        Gui g = new Gui("Your Bazaar Orders", 6);
        Profile pr = Data.get(p);
        int slot = 10;
        for (Order o : new ArrayList<>(B.orders)) {
            if (!o.owner.equals(p.getUniqueId().toString())) continue;
            if (slot % 9 == 8) slot += 2;
            if (slot > 43) break;
            ItemDef d = Items.get(o.product);
            int ready = o.filled - o.claimed;
            g.set(slot++, U.icon(d == null ? Material.STONE : d.mat, d == null ? 0 : d.data, (o.buy ? "&aBUY " : "&6SELL ") + (d == null ? o.product : d.name),
                    "&7Price each: &6" + U.n(o.price), "&7Filled: &e" + o.filled + "/" + o.amount, ready > 0 ? "&a" + ready + " ready to claim!" : "", "", "&eLeft click to claim", "&cRight click to cancel"), e -> {
                int r = o.filled - o.claimed;
                if (e.isRightClick()) {
                    if (o.buy) pr.purse += o.left() * o.price;
                    else { int k = o.left(); while (k > 0) { int t = Math.min(64, k); Gui.give(p, Items.make(o.product, t)); k -= t; } }
                    o.amount = o.filled;
                }
                if (r > 0) {
                    if (o.buy) { int k = r; while (k > 0) { int t = Math.min(64, k); Gui.give(p, Items.make(o.product, t)); k -= t; } }
                    else pr.purse += r * o.price * 0.99;
                    o.claimed += r;
                }
                if (o.claimed >= o.amount) B.orders.remove(o);
                save();
                manage(p);
            });
        }
        g.back(48, () -> open(p));
        g.close(49);
        g.fill();
        g.open(p);
    }
}
