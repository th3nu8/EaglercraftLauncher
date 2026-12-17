package panes.net;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.generator.ChunkGenerator;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

/**
 * Runs on every Paper server of the Panes network. Its role (plugins/PanesNet/role: hub, bedwars, skyblock or
 * survival) decides what else it does:
 *   every server: /hub, /play <mode>, moving players between servers through BungeeCord
 *   hub:          the hub world, the game menu, NPCs, sidebar
 *   bedwars:      builds the Bedwars lobby and maps, writes the BedWars1058 settings, joins players to the mode they picked
 */
public class PanesNet extends JavaPlugin implements Listener, PluginMessageListener {
    private static PanesNet inst;
    public static PanesNet get() { return inst; }

    /** Bungee server names. The survival server kept its original name, "main". */
    public static final String HUB = "hub", BEDWARS = "bedwars", SKYBLOCK = "skyblock", SURVIVAL = "main";

    public String role = "survival";
    public File shared;
    public final Map<String, Integer> counts = new HashMap<>();
    private Hub hub;

    @Override
    public void onLoad() {
        inst = this;
        getDataFolder().mkdirs();
        try {
            File rf = new File(getDataFolder(), "role");
            if (rf.exists()) role = new String(Files.readAllBytes(rf.toPath()), StandardCharsets.UTF_8).trim().toLowerCase();
        } catch (Exception e) { getLogger().warning("Couldn't read the role file: " + e); }
        shared = new File(System.getProperty("panes.shared", "/opt/eaglermc/shared"));
        if (role.equals("bedwars")) BedwarsSetup.writeConfig(this);
    }

    @Override
    public ChunkGenerator getDefaultWorldGenerator(String world, String id) { return new VoidGen(); }

    @Override
    public void onEnable() {
        getServer().getMessenger().registerOutgoingPluginChannel(this, "BungeeCord");
        getServer().getMessenger().registerIncomingPluginChannel(this, "BungeeCord", this);
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("Role: " + role);
        if (role.equals("hub")) { hub = new Hub(this); hub.enable(); }
        if (role.equals("bedwars")) BedwarsSetup.enable(this);
        // ask BungeeCord how many people are on each server (it needs any player to carry the request)
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            Player any = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
            if (any == null) return;
            for (String s : new String[]{HUB, BEDWARS, SKYBLOCK, SURVIVAL, "ALL"}) bungee(any, "PlayerCount", s);
        }, 40, 60);
    }

    @Override
    public void onDisable() { if (hub != null) hub.disable(); }

    public int count(String server) { Integer n = counts.get(server); return n == null ? 0 : n; }

    public void bungee(Player p, String... args) {
        try {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(b);
            for (String a : args) o.writeUTF(a);
            p.sendPluginMessage(this, "BungeeCord", b.toByteArray());
        } catch (Exception e) { getLogger().warning("BungeeCord message failed: " + e); }
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] msg) {
        if (!channel.equals("BungeeCord")) return;
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(msg));
            if (in.readUTF().equals("PlayerCount")) counts.put(in.readUTF(), in.readInt());
        } catch (Exception ignored) {}
    }

    /** Send a player to another server. mode is passed along (Bedwars uses it to join Solo, Doubles or Squads). */
    public void send(Player p, String server, String mode) {
        if (server.equals(nameOfThisServer())) {
            if (mode != null && role.equals("bedwars")) BedwarsSetup.join(p, mode);
            else if (role.equals("hub")) hub.spawn(p);
            return;
        }
        if (mode != null) {
            try {
                File d = new File(shared, "join"); d.mkdirs();
                Files.write(new File(d, p.getName().toLowerCase() + ".txt").toPath(), (server + ":" + mode).getBytes(StandardCharsets.UTF_8));
            } catch (Exception e) { getLogger().warning("Couldn't save the chosen mode: " + e); }
        }
        p.sendMessage(ChatColor.GRAY + "Sending you to " + ChatColor.YELLOW + niceName(server) + ChatColor.GRAY + "...");
        bungee(p, "Connect", server);
    }

    public String nameOfThisServer() {
        switch (role) { case "hub": return HUB; case "bedwars": return BEDWARS; case "skyblock": return SKYBLOCK; default: return SURVIVAL; }
    }

    public static String niceName(String server) {
        switch (server) { case HUB: return "the Hub"; case BEDWARS: return "Bedwars"; case SKYBLOCK: return "SkyBlock"; default: return "Survival"; }
    }

    /** The mode a player picked on another server before coming here (read once). */
    public String takeMode(Player p) {
        File f = new File(new File(shared, "join"), p.getName().toLowerCase() + ".txt");
        if (!f.exists()) return null;
        try {
            String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim();
            boolean fresh = System.currentTimeMillis() - f.lastModified() < 60_000;
            f.delete();
            if (!fresh) return null;
            int i = s.indexOf(':');
            return i > 0 && s.substring(0, i).equals(nameOfThisServer()) ? s.substring(i + 1) : null;
        } catch (Exception e) { return null; }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (role.equals("bedwars")) Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!p.isOnline()) return;
            String mode = takeMode(p);
            if (mode != null) BedwarsSetup.join(p, mode);
        }, 30);
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (!(s instanceof Player)) { s.sendMessage("Players only."); return true; }
        Player p = (Player) s;
        switch (cmd.getName().toLowerCase()) {
            case "hub":
                send(p, HUB, null);
                return true;
            case "play": {
                if (a.length == 0) { p.sendMessage(ChatColor.YELLOW + "/play bedwars [solo|doubles|squads]" + ChatColor.GRAY + ", " + ChatColor.YELLOW + "/play skyblock" + ChatColor.GRAY + ", " + ChatColor.YELLOW + "/play survival"); return true; }
                String m = a[0].toLowerCase();
                if (m.startsWith("bed") || m.equals("bw")) send(p, BEDWARS, a.length > 1 ? BedwarsSetup.group(a[1]) : null);
                else if (m.startsWith("sky") || m.equals("sb")) send(p, SKYBLOCK, null);
                else if (m.startsWith("surv")) send(p, SURVIVAL, null);
                else if (m.equals("hub") || m.equals("lobby")) send(p, HUB, null);
                else p.sendMessage(ChatColor.RED + "There's no mode called " + a[0] + ".");
                return true;
            }
        }
        return false;
    }
}
