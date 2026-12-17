package panes.sb;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The Auction House: Buy It Now listings and timed auctions with bids. */
public final class Auction {
    private Auction() {}

    public static final class Auc {
        public String id, seller, sellerName, item, bidder, bidderName, cat;
        public boolean bin, sellerDone, buyerDone;
        public double price, bid;
        public long end;
        boolean over() { return System.currentTimeMillis() >= end || bin && bidder != null; }
        double current() { return bidder == null ? price : bid; }
    }
    public static final class Store { public List<Auc> list = new ArrayList<>(); }
    static Store S = new Store();
    static final Map<UUID, Object[]> DRAFT = new HashMap<>();   // player -> {item, price, hours, bin}
    static final String[] CATS = {"WEAPONS", "ARMOR", "ACCESSORIES", "CONSUMABLES", "MATERIALS", "OTHER"};

    static File file() { return new File(Data.dir, "auctions.json"); }
    public static void load() { Store s = Data.read(file(), Store.class); if (s != null) S = s; }
    public static void save() { Data.write(file(), S); }

    static String catOf(ItemStack it) {
        Inst x = Inst.of(it);
        ItemDef d = x == null ? null : x.def();
        if (d == null) return "MATERIALS";
        if (d.cat.weapon()) return "WEAPONS";
        if (d.cat.armor()) return "ARMOR";
        if (d.cat == ItemDef.Cat.ACCESSORY) return "ACCESSORIES";
        if (d.cat == ItemDef.Cat.POTION || d.cat == ItemDef.Cat.CONSUMABLE || d.cat == ItemDef.Cat.BOOK) return "CONSUMABLES";
        if (d.cat == ItemDef.Cat.MATERIAL) return "MATERIALS";
        return "OTHER";
    }

    static void pay(String uuid, double coins) {
        Profile pr = Data.offline(UUID.fromString(uuid));
        if (pr == null) return;
        pr.claimCoins += coins;
        Data.saveOffline(pr);
    }

    public static void open(Player p) { browse(p, CATS[0], 0, false); }

    static void browse(Player p, String cat, int page, boolean binOnly) {
        Gui g = new Gui("Auctions - " + U.title(cat), 6);
        Material[] icons = {Material.GOLD_SWORD, Material.DIAMOND_CHESTPLATE, Material.EMERALD, Material.POTION, Material.IRON_INGOT, Material.CHEST};
        for (int i = 0; i < CATS.length; i++) { final String c = CATS[i]; g.set(i * 9, U.icon(icons[i], 0, (c.equals(cat) ? "&a&l" : "&e") + U.title(c), "&eClick to view!"), e -> browse(p, c, 0, binOnly)); }
        List<Auc> l = new ArrayList<>();
        for (Auc a : S.list) if (!a.over() && cat.equals(a.cat) && (!binOnly || a.bin)) l.add(a);
        l.sort((a, b) -> Double.compare(a.current(), b.current()));
        int per = 28;
        for (int i = 0; i < per && page * per + i < l.size(); i++) {
            Auc a = l.get(page * per + i);
            ItemStack it = Data.itemFromString(a.item);
            if (it == null) continue;
            it = Menus.withLore(it, "&8-----------------", "&7Seller: &a" + a.sellerName, a.bin ? "&7Buy it now: &6" + U.n(a.price) + " coins" : (a.bidder == null ? "&7Starting bid: &6" : "&7Top bid: &6") + U.n(a.current()) + " coins",
                    "&7Ends in: &e" + U.time(a.end - System.currentTimeMillis()), "", "&eClick to inspect!");
            int s = 10 + (i / 7) * 9 + i % 7 + 1 - 1 + 1;
            g.set(s, it, e -> view(p, a));
        }
        g.set(47, U.icon(binOnly ? Material.GOLD_BLOCK : Material.GOLD_NUGGET, "&aFilter: " + (binOnly ? "&6Buy It Now only" : "&7Everything"), "&eClick to switch!"), e -> browse(p, cat, 0, !binOnly));
        if (page > 0) g.set(45, U.icon(Material.ARROW, "&aPrevious Page"), e -> browse(p, cat, page - 1, binOnly));
        if ((page + 1) * per < l.size()) g.set(53, U.icon(Material.ARROW, "&aNext Page"), e -> browse(p, cat, page + 1, binOnly));
        g.set(50, U.icon(Material.GOLDEN_CARROT, "&aCreate Auction", "&7Sell an item to other players."), e -> create(p));
        g.set(51, U.icon(Material.BOOK, "&aYour Auctions & Bids", "&7Claim coins and items."), e -> mine(p));
        g.close(49);
        g.fill();
        g.open(p);
    }

    static void view(Player p, Auc a) {
        Gui g = new Gui("Auction View", 4);
        ItemStack it = Data.itemFromString(a.item);
        g.set(13, it);
        Profile pr = Data.get(p);
        boolean own = a.seller.equals(p.getUniqueId().toString());
        if (a.over()) g.set(31, U.icon(Material.BARRIER, "&cThis auction has ended."));
        else if (own) g.set(31, U.icon(Material.BARRIER, "&cThis is your own auction."));
        else if (a.bin) g.set(31, U.icon(Material.GOLD_NUGGET, "&6Buy It Now", "&7Price: &6" + U.n(a.price) + " coins", "", "&eClick to buy!"), e -> {
            if (a.over()) { U.no(p, "Too late!"); return; }
            if (pr.purse < a.price) { U.no(p, "You need " + U.n(a.price) + " coins."); return; }
            pr.purse -= a.price;
            a.bidder = p.getUniqueId().toString(); a.bidderName = p.getName(); a.bid = a.price; a.end = System.currentTimeMillis();
            a.buyerDone = true;
            Gui.give(p, Data.itemFromString(a.item));
            p.sendMessage(ChatColor.GOLD + "[Auction] " + ChatColor.GREEN + "You bought an item for " + ChatColor.GOLD + U.n(a.price) + " coins" + ChatColor.GREEN + "!");
            Player s = org.bukkit.Bukkit.getPlayer(UUID.fromString(a.seller));
            if (s != null) s.sendMessage(ChatColor.GOLD + "[Auction] " + ChatColor.YELLOW + p.getName() + ChatColor.GREEN + " bought your item! Claim your coins at the Auction House.");
            save();
            p.closeInventory();
        });
        else {
            double next = a.bidder == null ? a.price : Math.ceil(a.bid * 1.15);
            g.set(31, U.icon(Material.GOLD_INGOT, "&6Bid " + U.n(next) + " coins", a.bidder == null ? "&7No bids yet." : "&7Top bid: &6" + U.n(a.bid) + " &7by &a" + a.bidderName, "&7Ends in: &e" + U.time(a.end - System.currentTimeMillis()), "", "&eClick to bid!"), e -> {
                if (a.over()) { U.no(p, "Too late!"); return; }
                if (p.getUniqueId().toString().equals(a.bidder)) { U.no(p, "You're already the top bidder."); return; }
                if (pr.purse < next) { U.no(p, "You need " + U.n(next) + " coins."); return; }
                pr.purse -= next;
                if (a.bidder != null) {
                    pay(a.bidder, a.bid);
                    Player o = org.bukkit.Bukkit.getPlayer(UUID.fromString(a.bidder));
                    if (o != null) o.sendMessage(ChatColor.GOLD + "[Auction] " + ChatColor.RED + "You were outbid! Your coins are waiting at the Auction House.");
                }
                a.bidder = p.getUniqueId().toString(); a.bidderName = p.getName(); a.bid = next;
                if (a.end - System.currentTimeMillis() < 60_000) a.end = System.currentTimeMillis() + 60_000;
                p.sendMessage(ChatColor.GOLD + "[Auction] " + ChatColor.GREEN + "Bid placed: " + ChatColor.GOLD + U.n(next) + " coins" + ChatColor.GREEN + ".");
                save();
                view(p, a);
            });
        }
        g.back(27, () -> open(p));
        g.fill();
        g.open(p);
    }

    static void create(Player p) {
        Object[] d = DRAFT.computeIfAbsent(p.getUniqueId(), k -> new Object[]{null, 1000.0, 24, true});
        Gui g = new Gui("Create Auction", 5);
        ItemStack it = (ItemStack) d[0];
        g.set(13, it == null ? U.icon(Material.STONE_BUTTON, "&eClick an item in your inventory!", "&7It will be put up for sale.") : it, e -> {
            if (d[0] != null) { Gui.give(p, (ItemStack) d[0]); d[0] = null; create(p); }
        });
        double price = (Double) d[1]; int hours = (Integer) d[2]; boolean bin = (Boolean) d[3];
        g.set(29, U.icon(Material.GOLD_INGOT, "&6" + (bin ? "Price" : "Starting bid") + ": " + U.n(price), "&aLeft click: x2", "&cRight click: /2", "&7Shift: +/- 10%"), e -> {
            double v = (Double) d[1];
            if (e.isShiftClick()) v = e.isLeftClick() ? v * 1.1 : v * 0.9; else v = e.isLeftClick() ? v * 2 : v / 2;
            d[1] = Math.max(10, Math.round(v)); create(p);
        });
        int[] hs = {1, 6, 12, 24, 48};
        g.set(31, U.icon(Material.WATCH, "&eDuration: " + hours + "h", "&eClick to change!"), e -> { int i = 0; while (hs[i] != (Integer) d[2]) i++; d[2] = hs[(i + 1) % hs.length]; create(p); });
        g.set(33, U.icon(bin ? Material.GOLD_BLOCK : Material.GOLD_NUGGET, bin ? "&6Buy It Now" : "&eAuction (bids)", "&eClick to switch!"), e -> { d[3] = !(Boolean) d[3]; create(p); });
        double fee = Math.max(5, Math.round(price * 0.01)) + new int[]{20, 45, 100, 350, 1200}[java.util.Arrays.binarySearch(hs, hours)];
        g.set(40, U.icon(Material.STAINED_CLAY, 5, "&aCreate Auction", "&7Fee: &6" + U.n(fee) + " coins", "", "&eClick to confirm!"), e -> {
            if (d[0] == null) { U.no(p, "Pick an item first."); return; }
            Profile pr = Data.get(p);
            if (pr.purse < fee) { U.no(p, "You need " + U.n(fee) + " coins for the fee."); return; }
            pr.purse -= fee;
            Auc a = new Auc();
            a.id = UUID.randomUUID().toString(); a.seller = p.getUniqueId().toString(); a.sellerName = p.getName();
            a.item = Data.itemToString((ItemStack) d[0]); a.cat = catOf((ItemStack) d[0]);
            a.bin = bin; a.price = price; a.end = System.currentTimeMillis() + hours * 3600_000L;
            S.list.add(a);
            save();
            DRAFT.remove(p.getUniqueId());
            p.sendMessage(ChatColor.GOLD + "[Auction] " + ChatColor.GREEN + "Your auction is up for " + hours + " hours!");
            Quests.event(p, "AUCTION", "*", 1);
            mine(p);
        });
        g.bottom = e -> {
            ItemStack c = e.getCurrentItem();
            if (c == null || c.getType() == Material.AIR || Menus.isMenuItem(c)) return;
            if (d[0] != null) Gui.give(p, (ItemStack) d[0]);
            d[0] = c.clone();
            e.setCurrentItem(null);
            ItemDef def = Items.get(Inst.id(c));
            d[1] = (double) Math.max(10, Math.round((def == null ? 10 : def.price * 3) * c.getAmount()));
            create(p);
        };
        g.onClose = pl -> { org.bukkit.Bukkit.getScheduler().runTask(SB.p, () -> { if (!(pl.getOpenInventory().getTopInventory().getHolder() instanceof Gui) || !pl.getOpenInventory().getTitle().equals("Create Auction")) { Object[] dd = DRAFT.remove(pl.getUniqueId()); if (dd != null && dd[0] != null) Gui.give(pl, (ItemStack) dd[0]); } }); };
        g.back(36, () -> open(p));
        g.fill();
        g.open(p);
    }

    static void mine(Player p) {
        Profile pr = Data.get(p);
        String me = p.getUniqueId().toString();
        Gui g = new Gui("Your Auctions & Bids", 6);
        int slot = 10;
        if (pr.claimCoins > 0) g.set(4, U.icon(Material.GOLD_BLOCK, "&6Claim " + U.n(pr.claimCoins) + " coins", "&7From sales and refunded bids.", "", "&eClick to claim!"), e -> {
            pr.purse += pr.claimCoins; p.sendMessage(ChatColor.GREEN + "Claimed " + ChatColor.GOLD + U.n(pr.claimCoins) + " coins" + ChatColor.GREEN + "."); pr.claimCoins = 0; mine(p);
        });
        for (Auc a : new ArrayList<>(S.list)) {
            boolean seller = a.seller.equals(me), buyer = me.equals(a.bidder);
            if (!seller && !buyer) continue;
            if (slot % 9 == 8) slot += 2;
            if (slot > 43) break;
            ItemStack it = Data.itemFromString(a.item);
            if (it == null) continue;
            String state;
            if (!a.over()) state = seller ? "&7Your listing. " + (a.bidder == null ? "No bids." : "Top bid &6" + U.n(a.bid)) : "&aYou're the top bidder!";
            else if (seller) state = a.sellerDone ? "&7Done." : a.bidder != null ? "&aSold! Click to claim &6" + U.n(a.bid) : "&cNo bids. Click to take it back.";
            else state = a.buyerDone ? "&7Done." : "&aYou won! Click to claim the item.";
            g.set(slot++, Menus.withLore(it, "&8-----------------", state, a.over() ? "" : "&7Ends in &e" + U.time(a.end - System.currentTimeMillis()), seller && !a.over() && a.bidder == null ? "&cRight click to cancel." : ""), e -> {
                if (seller && !a.over() && a.bidder == null && e.isRightClick()) { a.end = 0; a.sellerDone = true; Gui.give(p, Data.itemFromString(a.item)); }
                else if (a.over() && seller && !a.sellerDone) {
                    if (a.bidder != null) pr.purse += a.bid * 0.98; else Gui.give(p, Data.itemFromString(a.item));
                    a.sellerDone = true;
                } else if (a.over() && buyer && !a.buyerDone) { Gui.give(p, Data.itemFromString(a.item)); a.buyerDone = true; }
                if (a.sellerDone && (a.bidder == null || a.buyerDone)) S.list.remove(a);
                save();
                mine(p);
            });
        }
        g.back(48, () -> open(p));
        g.close(49);
        g.fill();
        g.open(p);
    }

    /** Sellers of sold BIN items, and finished auctions, are paid when they claim; this just tidies old entries. */
    public static void tidy() {
        long week = 14L * 24 * 3600_000L;
        S.list.removeIf(a -> a.over() && System.currentTimeMillis() - a.end > week && a.sellerDone && (a.bidder == null || a.buyerDone));
    }
}
