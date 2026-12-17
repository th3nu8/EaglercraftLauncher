package panes.sb;

import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** Small helpers used everywhere. */
public final class U {
    private U() {}
    public static final Random R = new Random();
    private static final DecimalFormat INT = new DecimalFormat("#,###"), DEC = new DecimalFormat("#,##0.#");

    public static String c(String s) { return ChatColor.translateAlternateColorCodes('&', s); }
    public static String n(double v) { return Math.abs(v - Math.round(v)) < 0.05 ? INT.format(Math.round(v)) : DEC.format(v); }
    public static String nInt(double v) { return INT.format(Math.round(v)); }
    /** 1.2k, 3.4M */
    public static String sh(double v) {
        if (v >= 1e9) return DEC.format(v / 1e9) + "B";
        if (v >= 1e6) return DEC.format(v / 1e6) + "M";
        if (v >= 1e3) return DEC.format(v / 1e3) + "k";
        return n(v);
    }
    public static String roman(int n) {
        String[] r = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI", "XII", "XIII", "XIV", "XV"};
        return n >= 0 && n < r.length ? r[n] : String.valueOf(n);
    }
    public static String title(String id) {
        StringBuilder b = new StringBuilder();
        for (String w : id.toLowerCase().split("_")) { if (w.isEmpty()) continue; if (b.length() > 0) b.append(' '); b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1)); }
        return b.toString();
    }
    public static String time(long ms) {
        long s = Math.max(0, ms / 1000);
        if (s >= 86400) return (s / 86400) + "d " + (s % 86400 / 3600) + "h";
        if (s >= 3600) return (s / 3600) + "h " + (s % 3600 / 60) + "m";
        if (s >= 60) return (s / 60) + "m " + (s % 60) + "s";
        return s + "s";
    }
    public static boolean chance(double p) { return R.nextDouble() < p; }
    public static int rint(int a, int b) { return a >= b ? a : a + R.nextInt(b - a + 1); }

    public static void bar(Player p, String msg) { p.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(msg)); }
    public static void ding(Player p) { p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1, 1.4f); }
    public static void no(Player p, String msg) { p.sendMessage(ChatColor.RED + msg); p.playSound(p.getLocation(), Sound.ENTITY_ENDERMEN_TELEPORT, 0.6f, 0.5f); }
    public static void click(Player p) { p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f); }

    /** Plain GUI item (not a SkyBlock item). */
    public static ItemStack icon(Material m, int data, String name, List<String> lore) {
        ItemStack it = new ItemStack(m, 1, (short) data);
        ItemMeta im = it.getItemMeta();
        if (im == null) return it;
        im.setDisplayName(c(name));
        List<String> l = new ArrayList<>();
        if (lore != null) for (String s : lore) l.add(c(s));
        im.setLore(l);
        im.addItemFlags(ItemFlag.values());
        it.setItemMeta(im);
        return it;
    }
    public static ItemStack icon(Material m, int data, String name, String... lore) { return icon(m, data, name, Arrays.asList(lore)); }
    public static ItemStack icon(Material m, String name, String... lore) { return icon(m, 0, name, Arrays.asList(lore)); }
    public static ItemStack glow(ItemStack it) {
        ItemMeta im = it.getItemMeta();
        im.addEnchant(org.bukkit.enchantments.Enchantment.LURE, 1, true);
        im.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        it.setItemMeta(im);
        return it;
    }

    /** Word-wrap a description into lore lines of about 34 characters, keeping colour. */
    public static List<String> wrap(String text, String color) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isEmpty()) return out;
        StringBuilder line = new StringBuilder();
        for (String w : text.split(" ")) {
            if (line.length() + w.length() > 34 && line.length() > 0) { out.add(color + line); line.setLength(0); }
            if (line.length() > 0) line.append(' ');
            line.append(w);
        }
        if (line.length() > 0) out.add(color + line);
        return out;
    }

    public static ArmorStand holo(Location l, String text) {
        ArmorStand a = (ArmorStand) l.getWorld().spawnEntity(l, EntityType.ARMOR_STAND);
        a.setVisible(false); a.setGravity(false); a.setMarker(true); a.setSmall(true); a.setInvulnerable(true);
        a.setCustomName(c(text)); a.setCustomNameVisible(true);
        a.addScoreboardTag("sbholo");
        return a;
    }

    public static int countFree(Player p) {
        int n = 0;
        for (int i = 0; i < 36; i++) { ItemStack s = p.getInventory().getItem(i); if (s == null || s.getType() == Material.AIR) n++; }
        return n;
    }
}
