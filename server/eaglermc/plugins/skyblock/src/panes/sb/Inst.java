package panes.sb;

import net.minecraft.server.v1_12_R1.NBTTagCompound;
import org.bukkit.Material;
import org.bukkit.craftbukkit.v1_12_R1.inventory.CraftItemStack;
import org.bukkit.inventory.ItemStack;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The per-item data of a SkyBlock item, kept in the item's NBT under "SB" (the SkyBlock id, reforge,
 * enchantments, hot potato books, recombobulated, dungeon stars, pet XP). Vanilla items have none and use their
 * material name (plus data value for things like logs and dyes) as their id.
 */
public final class Inst {
    public String id;
    public String reforge;
    public final Map<String, Integer> ench = new LinkedHashMap<>();
    public int hpb, stars;
    public boolean recomb;
    public double petXp;

    public Inst(String id) { this.id = id; }

    public ItemDef def() { return Items.get(id); }
    public Rarity rarity() { ItemDef d = def(); Rarity r = d == null ? Rarity.COMMON : d.rarity; return recomb ? r.up() : r; }
    public int ench(String e) { Integer v = ench.get(e); return v == null ? 0 : v; }

    public static String vanillaId(ItemStack it) {
        Material m = it.getType();
        short d = it.getDurability();
        switch (m) {
            case LOG: case LOG_2: case LEAVES: case LEAVES_2: case SAPLING: case INK_SACK: case RAW_FISH: case COOKED_FISH: case WOOL: case SAND:
            case STONE: case RED_ROSE: case DIRT: case COAL: case SKULL_ITEM: case GOLDEN_APPLE: case STAINED_CLAY: case PRISMARINE:
                return d == 0 ? m.name() : m.name() + ":" + d;
            default: return m.name();
        }
    }

    /** The SkyBlock id of any item stack (null for air). */
    public static String id(ItemStack it) {
        if (it == null || it.getType() == Material.AIR) return null;
        NBTTagCompound t = tag(it);
        if (t != null && t.hasKey("id")) return t.getString("id");
        return vanillaId(it);
    }

    private static NBTTagCompound tag(ItemStack it) {
        net.minecraft.server.v1_12_R1.ItemStack n = CraftItemStack.asNMSCopy(it);
        if (n == null || !n.hasTag() || !n.getTag().hasKey("SB")) return null;
        return n.getTag().getCompound("SB");
    }

    public static Inst of(ItemStack it) {
        String id = id(it);
        if (id == null) return null;
        Inst x = new Inst(id);
        NBTTagCompound t = tag(it);
        if (t == null) return x;
        if (t.hasKey("rf")) x.reforge = t.getString("rf");
        if (t.hasKey("en")) { NBTTagCompound e = t.getCompound("en"); for (String k : e.c()) x.ench.put(k, e.getInt(k)); }
        x.hpb = t.getInt("hpb"); x.stars = t.getInt("st"); x.recomb = t.getByte("rc") == 1; x.petXp = t.getDouble("px");
        return x;
    }

    /** Copy of the stack with this data written into its NBT. */
    public ItemStack write(ItemStack it) {
        net.minecraft.server.v1_12_R1.ItemStack n = CraftItemStack.asNMSCopy(it);
        NBTTagCompound root = n.hasTag() ? n.getTag() : new NBTTagCompound();
        NBTTagCompound t = new NBTTagCompound();
        t.setString("id", id);
        if (reforge != null) t.setString("rf", reforge);
        if (!ench.isEmpty()) { NBTTagCompound e = new NBTTagCompound(); for (Map.Entry<String, Integer> en : ench.entrySet()) e.setInt(en.getKey(), en.getValue()); t.set("en", e); }
        if (hpb > 0) t.setInt("hpb", hpb);
        if (stars > 0) t.setInt("st", stars);
        if (recomb) t.setByte("rc", (byte) 1);
        if (petXp > 0) t.setDouble("px", petXp);
        root.set("SB", t);
        n.setTag(root);
        return CraftItemStack.asBukkitCopy(n);
    }
}
