package panes.sb;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** A chest menu with click actions per slot. Slots in "free" accept the player's own items (anvil, minion fuel...). */
public class Gui implements InventoryHolder {
    public final Inventory inv;
    final Map<Integer, Consumer<InventoryClickEvent>> actions = new HashMap<>();
    public final Set<Integer> free = new HashSet<>();
    public Consumer<InventoryClickEvent> bottom;      // clicks on the player's own inventory
    public Consumer<Player> onClose;
    public Runnable onChange;                         // after a free slot changes
    boolean switching;

    public Gui(String title, int rows) { inv = Bukkit.createInventory(this, rows * 9, title.length() > 32 ? title.substring(0, 32) : title); }

    public Inventory getInventory() { return inv; }

    public Gui set(int slot, ItemStack it, Consumer<InventoryClickEvent> a) {
        inv.setItem(slot, it);
        if (a != null) actions.put(slot, a); else actions.remove(slot);
        return this;
    }
    public Gui set(int slot, ItemStack it) { return set(slot, it, null); }

    public static final ItemStack PANE = U.icon(Material.STAINED_GLASS_PANE, 15, " ");
    public Gui fill() { for (int i = 0; i < inv.getSize(); i++) if (inv.getItem(i) == null && !free.contains(i)) inv.setItem(i, PANE); return this; }
    public Gui border() {
        int rows = inv.getSize() / 9;
        for (int i = 0; i < inv.getSize(); i++) if (i < 9 || i >= inv.getSize() - 9 || i % 9 == 0 || i % 9 == 8) if (inv.getItem(i) == null) inv.setItem(i, PANE);
        return this;
    }
    public Gui close(int slot) { return set(slot, U.icon(Material.BARRIER, ChatColor.RED + "Close"), e -> e.getWhoClicked().closeInventory()); }
    public Gui back(int slot, Runnable r) { return set(slot, U.icon(Material.ARROW, ChatColor.GREEN + "Go Back"), e -> r.run()); }

    public void open(Player p) {
        InventoryHolder h = p.getOpenInventory().getTopInventory().getHolder();
        if (h instanceof Gui) ((Gui) h).switching = true;
        p.openInventory(inv);
    }

    public static class L implements Listener {
        @EventHandler(priority = EventPriority.HIGH)
        public void click(InventoryClickEvent e) {
            if (!(e.getInventory().getHolder() instanceof Gui)) return;
            Gui g = (Gui) e.getInventory().getHolder();
            Player p = (Player) e.getWhoClicked();
            int raw = e.getRawSlot();
            if (raw < 0) { e.setCancelled(true); return; }
            if (raw < g.inv.getSize()) {
                if (g.free.contains(raw) && e.getAction() != InventoryAction.COLLECT_TO_CURSOR) {
                    if (g.onChange != null) Bukkit.getScheduler().runTask(SB.p, g.onChange);
                    return;
                }
                e.setCancelled(true);
                Consumer<InventoryClickEvent> a = g.actions.get(raw);
                if (a != null) { try { a.accept(e); } catch (Exception ex) { SB.log("Menu error: " + ex); ex.printStackTrace(); p.sendMessage(ChatColor.RED + "Something went wrong with that menu. It has been logged."); } }
            } else {
                if (e.isShiftClick() || e.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
                    e.setCancelled(true);
                    if (!g.free.isEmpty() && e.isShiftClick() && e.getCurrentItem() != null) {   // shift-click into the first empty free slot
                        for (int s : g.free) if (g.inv.getItem(s) == null) { g.inv.setItem(s, e.getCurrentItem()); e.setCurrentItem(null); if (g.onChange != null) Bukkit.getScheduler().runTask(SB.p, g.onChange); break; }
                    } else if (g.bottom != null) g.bottom.accept(e);
                    return;
                }
                if (g.bottom != null) { e.setCancelled(true); g.bottom.accept(e); }
            }
            Bukkit.getScheduler().runTask(SB.p, p::updateInventory);
        }

        @EventHandler
        public void drag(InventoryDragEvent e) {
            if (!(e.getInventory().getHolder() instanceof Gui)) return;
            Gui g = (Gui) e.getInventory().getHolder();
            for (int s : e.getRawSlots()) if (s < g.inv.getSize() && !g.free.contains(s)) { e.setCancelled(true); return; }
            if (g.onChange != null) Bukkit.getScheduler().runTask(SB.p, g.onChange);
        }

        @EventHandler
        public void close(InventoryCloseEvent e) {
            if (!(e.getInventory().getHolder() instanceof Gui)) return;
            Gui g = (Gui) e.getInventory().getHolder();
            Player p = (Player) e.getPlayer();
            // hand back anything left in free slots
            for (int s : g.free) {
                ItemStack it = g.inv.getItem(s);
                if (it != null && it.getType() != Material.AIR) { give(p, it); g.inv.setItem(s, null); }
            }
            if (g.onClose != null) g.onClose.accept(p);
        }
    }

    /** Give an item, dropping it at the player's feet if their inventory is full. */
    public static void give(Player p, ItemStack it) {
        if (it == null || it.getType() == Material.AIR) return;
        for (ItemStack left : p.getInventory().addItem(it).values()) p.getWorld().dropItem(p.getLocation(), left);
    }
}
