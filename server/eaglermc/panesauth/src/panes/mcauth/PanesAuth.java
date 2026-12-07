package panes.mcauth;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import net.lax1dude.eaglercraft.backend.server.api.EnumWebSocketHeader;
import net.lax1dude.eaglercraft.backend.server.api.IEaglerLoginConnection;
import net.lax1dude.eaglercraft.backend.server.api.bungee.event.EaglercraftLoginEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.event.EventHandler;

/**
 * PanesAuth: only lets Eaglercraft players in as their own Panes account.
 *
 * Panes gives the Eaglercraft page a signed ticket ("name.expiry.signature", HMAC-SHA256 with a secret shared
 * with the Panes server). The page puts it on the server address (wss://.../mc?t=...), nginx passes it on as the
 * Authorization header, and this plugin checks it on every login: no ticket, a forged or expired one, or a
 * username that isn't the ticket's Panes name means the player is turned away.
 */
public class PanesAuth extends Plugin implements Listener {
	private byte[] secret = null;

	@Override
	public void onEnable() {
		File f = new File(getDataFolder(), "secret");
		try {
			String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim();
			if (!s.isEmpty()) secret = s.getBytes(StandardCharsets.UTF_8);
		} catch (Exception e) { /* handled below */ }
		if (secret == null) getLogger().severe("No ticket secret at " + f + ", so every Eaglercraft login will be refused. Re-run server/eaglermc-setup.sh.");
		getProxy().getPluginManager().registerListener(this, this);
	}

	@EventHandler
	public void onLogin(EaglercraftLoginEvent event) {
		IEaglerLoginConnection conn = event.getLoginConnection();
		String ticket = ticketOf(conn);
		String name = Tickets.verify(ticket, secret, System.currentTimeMillis() / 1000L);
		String asked = event.getProfileUsername();
		if (name == null) {
			if (ticket == null || ticket.isEmpty()) {
				event.setKickMessage("§cJoin Panes Minecraft from Panes while you're signed in.\n§7Open Eaglercraft 1.8.8 in Mist and pick Panes Minecraft in Multiplayer.");
				getLogger().info("Refused " + asked + ": no Panes ticket (path " + conn.getWebSocketPath() + ")");
			} else {
				event.setKickMessage("§cYour Panes sign-in for Minecraft has expired or doesn't match this server.\n§7Relaunch Eaglercraft 1.8.8 from Mist.");
				getLogger().info("Refused " + asked + ": Panes ticket didn't check out" + (secret == null ? " (no secret loaded)" : ""));
			}
			return;
		}
		String mine = Tickets.minecraftName(name);
		if (asked == null || !mine.equalsIgnoreCase(asked)) {
			event.setKickMessage("§cYou can only play as your Panes name, " + mine + ".\n§7Relaunch Eaglercraft from Panes and it will use your name.");
			getLogger().info("Refused " + asked + ": signed in to Panes as " + name);
		}
	}

	private static String ticketOf(IEaglerLoginConnection conn) {
		String h = conn.getWebSocketHeader(EnumWebSocketHeader.HEADER_AUTHORIZATION);
		if (h != null && h.startsWith("Panes ") && h.length() > 6) return h.substring(6).trim();
		String path = conn.getWebSocketPath();   // also accept ?t= on the address, in case nginx isn't passing the header
		if (path != null) {
			int q = path.indexOf('?');
			if (q >= 0) for (String kv : path.substring(q + 1).split("&")) if (kv.startsWith("t=")) {
				try { return java.net.URLDecoder.decode(kv.substring(2), "UTF-8"); } catch (Exception e) { return null; }
			}
		}
		return null;
	}
}
