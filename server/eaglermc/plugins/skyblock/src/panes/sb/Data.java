package panes.sb;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** JSON files under plugins/PanesSkyBlock: profiles, islands, bazaar, auctions. */
public final class Data {
    private Data() {}
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static File dir;
    private static final Map<UUID, Profile> PROFILES = new ConcurrentHashMap<>();

    public static void init(File d) { dir = d; new File(dir, "profiles").mkdirs(); new File(dir, "islands").mkdirs(); }

    public static <T> T read(File f, Type t) {
        try { if (!f.exists()) return null; return GSON.fromJson(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8), t); }
        catch (Exception e) { SB.log("Couldn't read " + f + ": " + e); return null; }
    }

    public static void write(File f, Object o) {
        try {
            File tmp = new File(f.getPath() + ".tmp");
            Files.write(tmp.toPath(), GSON.toJson(o).getBytes(StandardCharsets.UTF_8));
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) { SB.log("Couldn't save " + f + ": " + e); }
    }

    public static Profile get(Player p) { return get(p.getUniqueId(), p.getName()); }

    public static Profile get(UUID u, String name) {
        Profile pr = PROFILES.get(u);
        if (pr != null) return pr;
        pr = read(new File(dir, "profiles/" + u + ".json"), Profile.class);
        if (pr == null) { pr = new Profile(); pr.firstJoin = System.currentTimeMillis(); }
        pr.uuid = u;
        if (name != null) pr.name = name;
        PROFILES.put(u, pr);
        return pr;
    }

    /** A profile for an offline player (for paying out auctions), without keeping it loaded. */
    public static Profile offline(UUID u) {
        Profile pr = PROFILES.get(u);
        if (pr != null) return pr;
        pr = read(new File(dir, "profiles/" + u + ".json"), Profile.class);
        if (pr != null) pr.uuid = u;
        return pr;
    }

    public static void saveOffline(Profile pr) { if (!PROFILES.containsKey(pr.uuid)) write(new File(dir, "profiles/" + pr.uuid + ".json"), pr); }

    public static void save(Profile pr) { pr.lastSeen = System.currentTimeMillis(); write(new File(dir, "profiles/" + pr.uuid + ".json"), pr); }
    public static void unload(UUID u) { Profile p = PROFILES.remove(u); if (p != null) save(p); }
    public static void saveAll() { for (Profile p : PROFILES.values()) save(p); }
    public static java.util.Collection<Profile> loaded() { return PROFILES.values(); }

    public static String itemToString(ItemStack it) {
        try {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            BukkitObjectOutputStream o = new BukkitObjectOutputStream(b);
            o.writeObject(it); o.close();
            return Base64.getEncoder().encodeToString(b.toByteArray());
        } catch (Exception e) { return null; }
    }

    public static ItemStack itemFromString(String s) {
        try {
            BukkitObjectInputStream in = new BukkitObjectInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(s)));
            ItemStack it = (ItemStack) in.readObject(); in.close();
            return it;
        } catch (Exception e) { return null; }
    }
}
