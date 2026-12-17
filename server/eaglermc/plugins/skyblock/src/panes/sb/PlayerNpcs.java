package panes.sb;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.server.v1_12_R1.*;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.craftbukkit.v1_12_R1.CraftServer;
import org.bukkit.craftbukkit.v1_12_R1.CraftWorld;
import org.bukkit.craftbukkit.v1_12_R1.entity.CraftPlayer;
import org.bukkit.craftbukkit.v1_12_R1.inventory.CraftItemStack;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * NPCs that look like players, with their own skins (like Hypixel's). They're fake players sent to each client
 * with packets; clicks on them are read from the connection. Each NPC's skin is a PNG from the Panes server
 * (images/skins/<npc id>.png in the repo), named in the profile's "textures" property; EaglerXServer downloads it
 * for Eaglercraft clients (the setup script allows 127.0.0.1 in its valid_skin_download_urls).
 * If anything here fails on a server, the NPCs fall back to villagers.
 */
public final class PlayerNpcs implements Listener {
    static final class Fake {
        final Npcs.Npc def; final EntityPlayer ep; final Location loc; final String name; final Material hand;
        final Set<UUID> shown = new HashSet<>();
        Fake(Npcs.Npc def, EntityPlayer ep, Location loc, String name, Material hand) { this.def = def; this.ep = ep; this.loc = loc; this.name = name; this.hand = hand; }
    }
    static final List<Fake> ALL = new ArrayList<>();
    static final Map<Integer, Fake> BY_ID = new HashMap<>();
    static boolean broken;
    static Field useId;
    static String skinBase = "http://127.0.0.1:3100/panesrepo/images/skins/";

    static void loadBase() {
        try {
            File f = new File(Data.dir, "skin-url.txt");
            if (f.exists()) skinBase = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim();
            else Files.write(f.toPath(), skinBase.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {}
    }

    static Material handItem(String id) {
        switch (id) {
            case "guide": return Material.BOOK; case "banker": return Material.GOLD_INGOT; case "bazaar": return Material.EMERALD;
            case "auction": return Material.GOLD_NUGGET; case "blacksmith": return Material.IRON_AXE; case "enchanter": return Material.ENCHANTED_BOOK;
            case "alchemist": return Material.POTION; case "weaponsmith": return Material.IRON_SWORD; case "armorsmith": return Material.IRON_CHESTPLATE;
            case "adventurer": return Material.BOW; case "builder": return Material.BRICK; case "petshop": return Material.BONE; case "fisherman": return Material.FISHING_ROD;
            case "slayer": return Material.DIAMOND_SWORD; case "dungeon": return Material.SKULL_ITEM; case "fairy": return Material.RED_ROSE; case "cookie": return Material.COOKIE;
            case "librarian": return Material.BOOK_AND_QUILL; case "farmer": return Material.WOOD_HOE; case "lumberjack": return Material.IRON_AXE; case "miner": return Material.IRON_PICKAXE;
            case "goldforger": return Material.GOLD_PICKAXE; case "deepwalker": return Material.DIAMOND_PICKAXE; case "gravekeeper": return Material.IRON_SPADE;
            case "arachnologist": return Material.SPIDER_EYE; case "ranger": return Material.BOW; case "firewarden": return Material.BLAZE_ROD; case "voidseeker": return Material.EYE_OF_ENDER;
            default: return null;
        }
    }

    /** Make a fake-player NPC, or return false (and use a villager instead). */
    @SuppressWarnings("unchecked")
    static boolean spawn(Npcs.Npc def, Location l) {
        if (broken) return false;
        try {
            if (useId == null) { useId = PacketPlayInUseEntity.class.getDeclaredField("a"); useId.setAccessible(true); loadBase(); }
            MinecraftServer server = ((CraftServer) Bukkit.getServer()).getServer();
            WorldServer ws = ((CraftWorld) l.getWorld()).getHandle();
            String name = "npc" + (ALL.size() + 1);
            UUID uuid = new UUID(new Random(def.id.hashCode()).nextLong() & 0xFFFFFFFFFFFF0FFFL | 0x2000L, new Random(def.id.hashCode() * 31L).nextLong());
            GameProfile gp = new GameProfile(uuid, name);
            String json = "{\"timestamp\":0,\"profileId\":\"" + uuid.toString().replace("-", "") + "\",\"profileName\":\"" + name + "\",\"textures\":{\"SKIN\":{\"url\":\"" + skinBase + def.id + ".png\"}}}";
            gp.getProperties().put("textures", new Property("textures", Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8))));
            EntityPlayer ep = new EntityPlayer(server, ws, gp, new PlayerInteractManager(ws));
            ep.setLocation(l.getX(), l.getY(), l.getZ(), l.getYaw(), 0);
            try {
                Field f = EntityHuman.class.getDeclaredField("br");
                f.setAccessible(true);
                ep.getDataWatcher().set((DataWatcherObject<Byte>) f.get(null), (byte) 0x7F);
            } catch (Throwable ignored) {}
            Fake fk = new Fake(def, ep, l, name, handItem(def.id));
            ALL.add(fk);
            BY_ID.put(ep.getId(), fk);
            return true;
        } catch (Throwable t) {
            broken = true;
            SB.log("Player NPCs aren't available on this server (" + t + "); using villagers.");
            return false;
        }
    }

    static void clear() {
        for (Player p : Bukkit.getOnlinePlayers()) for (Fake f : ALL) if (f.shown.contains(p.getUniqueId())) hide(p, f);
        ALL.clear(); BY_ID.clear();
    }

    static void send(Player p, Packet<?> pk) { ((CraftPlayer) p).getHandle().playerConnection.sendPacket(pk); }

    static void show(Player p, Fake f) {
        f.shown.add(p.getUniqueId());
        send(p, new PacketPlayOutPlayerInfo(PacketPlayOutPlayerInfo.EnumPlayerInfoAction.ADD_PLAYER, f.ep));
        send(p, new PacketPlayOutNamedEntitySpawn(f.ep));
        send(p, new PacketPlayOutEntityHeadRotation(f.ep, (byte) (f.loc.getYaw() * 256 / 360)));
        send(p, new PacketPlayOutEntityMetadata(f.ep.getId(), f.ep.getDataWatcher(), true));
        if (f.hand != null) send(p, new PacketPlayOutEntityEquipment(f.ep.getId(), EnumItemSlot.MAINHAND, CraftItemStack.asNMSCopy(new org.bukkit.inventory.ItemStack(f.hand))));
        // leave the tab list once the client has had time to fetch the skin
        Bukkit.getScheduler().runTaskLater(SB.p, () -> { if (p.isOnline()) send(p, new PacketPlayOutPlayerInfo(PacketPlayOutPlayerInfo.EnumPlayerInfoAction.REMOVE_PLAYER, f.ep)); }, 100);
    }

    static void hide(Player p, Fake f) {
        f.shown.remove(p.getUniqueId());
        send(p, new PacketPlayOutEntityDestroy(f.ep.getId()));
    }

    static int t;
    static void tick() {
        if (ALL.isEmpty()) return;
        t++;
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean here = p.getWorld() == World2.w;
            Location pl = p.getLocation();
            for (Fake f : ALL) {
                double d = here ? pl.distanceSquared(f.loc) : Double.MAX_VALUE;
                boolean on = f.shown.contains(p.getUniqueId());
                if (!on && d < 56 * 56) show(p, f);
                else if (on && d > 66 * 66) hide(p, f);
                else if (on && d < 8 * 8) {   // turn to face the player
                    double dx = pl.getX() - f.loc.getX(), dz = pl.getZ() - f.loc.getZ(), dy = pl.getY() + 1.6 - (f.loc.getY() + 1.6);
                    float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz)), pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
                    byte by = (byte) (yaw * 256 / 360), bp = (byte) (pitch * 256 / 360);
                    send(p, new PacketPlayOutEntity.PacketPlayOutEntityLook(f.ep.getId(), by, bp, true));
                    send(p, new PacketPlayOutEntityHeadRotation(f.ep, by));
                }
            }
        }
    }

    // ---------------------------------------------------------------- clicks

    static void inject(Player p) {
        if (ALL.isEmpty() && broken) return;
        try {
            Channel ch = ((CraftPlayer) p).getHandle().playerConnection.networkManager.channel;
            ch.eventLoop().submit(() -> {
                if (ch.pipeline().get("sb_npc") != null || ch.pipeline().get("packet_handler") == null) return;
                ch.pipeline().addBefore("packet_handler", "sb_npc", new ChannelDuplexHandler() {
                    @Override
                    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
                        if (msg instanceof PacketPlayInUseEntity && useId != null) {
                            Fake f = BY_ID.get(useId.getInt(msg));
                            if (f != null) { Bukkit.getScheduler().runTask(SB.p, () -> { if (p.isOnline()) Npcs.talk(p, f.def); }); return; }
                        }
                        super.channelRead(ctx, msg);
                    }
                });
            });
        } catch (Throwable t) { SB.log("Couldn't listen for NPC clicks: " + t); }
    }

    static void uninject(Player p) {
        try {
            Channel ch = ((CraftPlayer) p).getHandle().playerConnection.networkManager.channel;
            ch.eventLoop().submit(() -> { if (ch.pipeline().get("sb_npc") != null) ch.pipeline().remove("sb_npc"); });
        } catch (Throwable ignored) {}
    }

    static List<String> names() { List<String> l = new ArrayList<>(); for (Fake f : ALL) l.add(f.name); return l; }

    static void forget(Player p) { for (Fake f : ALL) f.shown.remove(p.getUniqueId()); }

    @EventHandler public void onJoin(PlayerJoinEvent e) { inject(e.getPlayer()); forget(e.getPlayer()); }
    @EventHandler public void onQuit(PlayerQuitEvent e) { forget(e.getPlayer()); uninject(e.getPlayer()); }
    @EventHandler public void onWorld(PlayerChangedWorldEvent e) { forget(e.getPlayer()); }
    @EventHandler public void onRespawn(PlayerRespawnEvent e) { forget(e.getPlayer()); }
}
