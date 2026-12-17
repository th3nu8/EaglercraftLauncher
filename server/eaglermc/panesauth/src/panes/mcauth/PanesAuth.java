package panes.mcauth;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import net.lax1dude.eaglercraft.backend.server.api.EnumWebSocketHeader;
import net.lax1dude.eaglercraft.backend.server.api.IEaglerConnection;
import net.lax1dude.eaglercraft.backend.server.api.IEaglerLoginConnection;
import net.lax1dude.eaglercraft.backend.server.api.attribute.IAttributeKey;
import net.lax1dude.eaglercraft.backend.server.api.attribute.IAttributeManager;
import net.lax1dude.eaglercraft.backend.server.api.bungee.event.EaglercraftAuthCheckRequiredEvent;
import net.lax1dude.eaglercraft.backend.server.api.bungee.event.EaglercraftAuthPasswordEvent;
import net.lax1dude.eaglercraft.backend.server.api.bungee.event.EaglercraftLoginEvent;
import net.lax1dude.eaglercraft.backend.server.api.event.IEaglercraftAuthCheckRequiredEvent.EnumAuthResponse;
import net.lax1dude.eaglercraft.backend.server.api.event.IEaglercraftAuthCheckRequiredEvent.EnumAuthType;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.event.EventHandler;

/**
 * PanesAuth: only lets Eaglercraft players in as their own Panes account.
 *
 * From Mist: Panes gives the Eaglercraft page a signed ticket ("name.expiry.signature", HMAC-SHA256 with a secret
 * shared with the Panes server). The page puts it on the server address (wss://.../mc?t=...), nginx passes it on
 * as the Authorization header, and the player goes straight in as their Panes name.
 *
 * From any other Eaglercraft client: no ticket, so the client's password screen asks for the Panes password of the
 * name they're joining with. It uses Eaglercraft's EAGLER_SHA256 challenge-response: Panes hands out the account's
 * salt, this plugin adds a one-time challenge, the client answers with a hash of both and its password, and the
 * Panes server checks the answer. The password itself never leaves the player's browser. (Accounts are made in
 * Panes; the verifier is set up when someone signs in to Panes.)
 *
 * Every login is then checked again: it needs a valid ticket for that name, or a password sign-in for that name.
 */
public class PanesAuth extends Plugin implements Listener {
	private byte[] secret = null;
	private String panesUrl = "http://127.0.0.1:3100";
	private final ExecutorService pool = Executors.newCachedThreadPool(r -> { Thread t = new Thread(r, "PanesAuth"); t.setDaemon(true); return t; });
	private IAttributeKey<String> signedInAs;
	// backup for the attribute, in case the login connection isn't the object the password event saw: address|name -> name, expiry
	private final Map<String, Object[]> recent = new ConcurrentHashMap<>();

	@Override
	public void onEnable() {
		File f = new File(getDataFolder(), "secret");
		try {
			String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim();
			if (!s.isEmpty()) secret = s.getBytes(StandardCharsets.UTF_8);
		} catch (Exception e) { /* handled below */ }
		if (secret == null) getLogger().severe("No ticket secret at " + f + ", so every Eaglercraft login will be refused. Re-run server/eaglermc-setup.sh.");
		try {
			String u = new String(Files.readAllBytes(new File(getDataFolder(), "panes-url").toPath()), StandardCharsets.UTF_8).trim();
			if (!u.isEmpty()) panesUrl = u.replaceAll("/+$", "");
		} catch (Exception e) { /* default */ }
		try { signedInAs = IAttributeManager.instance().initPrivateAttribute("panesauth_password_name", String.class); }
		catch (Throwable t) { getLogger().warning("No connection attributes (" + t + "); using the backup list for password sign-ins."); }
		getProxy().getPluginManager().registerListener(this, this);
	}

	@Override
	public void onDisable() { pool.shutdownNow(); }

	/* ---------- 1. On connect: a Mist ticket skips the password; otherwise a password challenge ---------- */
	@EventHandler
	public void onAuthCheck(EaglercraftAuthCheckRequiredEvent event) {
		if (Tickets.verify(ticketOf(event.getPendingConnection()), secret, now()) != null) {
			event.setAuthRequired(EnumAuthResponse.SKIP);
			return;
		}
		final String name = str(event.getAuthUsername());
		event.setNicknameSelectionEnabled(false);
		event.setEnableCookieAuth(false);
		// challenge-response: the client hashes the password with our salt and a one-time challenge; the password
		// itself never leaves the player's browser (no "plaintext" warning either)
		event.setUseAuthType(EnumAuthType.EAGLER_SHA256);
		event.registerIntent(this);
		pool.submit(() -> {
			try {
				String r = post("{\"mode\":\"check\",\"name\":" + json(name) + "}");
				String salt = r == null ? "" : strField(r, "salt");
				if (r == null) {
					event.setAuthRequired(EnumAuthResponse.DENY);
					event.setKickMessage("§cCouldn't reach Panes to sign you in. Try again in a minute.");
				} else if (!bool(r, "ok")) {
					event.setAuthRequired(EnumAuthResponse.DENY);
					event.setKickMessage("§c" + strField(r, "message"));
				} else if (!bool(r, "exists")) {
					event.setAuthRequired(EnumAuthResponse.DENY);
					event.setKickMessage("§c" + strField(r, "message"));
				} else if (bool(r, "banned")) {
					event.setAuthRequired(EnumAuthResponse.DENY);
					event.setKickMessage("§cThe Panes account " + strField(r, "name") + " has been banned.");
				} else if (!salt.matches("[0-9a-f]{64}")) {
					event.setAuthRequired(EnumAuthResponse.DENY);
					event.setKickMessage("§c" + strField(r, "message"));
				} else {
					byte[] salting = new byte[64];
					System.arraycopy(hex(salt), 0, salting, 0, 32);
					byte[] challenge = new byte[32];
					RNG.nextBytes(challenge);
					System.arraycopy(challenge, 0, salting, 32, 32);
					event.setSaltingData(salting);
					event.setAuthRequired(EnumAuthResponse.REQUIRE);
					event.setAuthMessage("Panes Minecraft: enter the Panes password for " + strField(r, "name") + ".");
				}
			} catch (Throwable t) {
				event.setAuthRequired(EnumAuthResponse.DENY);
				event.setKickMessage("§cCouldn't sign you in. Try again in a minute.");
				getLogger().warning("Sign-in check for " + name + " failed: " + t);
			} finally {
				event.completeIntent(this);
			}
		});
	}

	/* ---------- 2. The client's answer to the challenge: Panes checks it ---------- */
	@EventHandler
	public void onPassword(EaglercraftAuthPasswordEvent event) {
		final String name = str(event.getAuthUsername());
		final byte[] response = event.getAuthPasswordDataResponse();
		final byte[] salting = event.getAuthSaltingData();
		final IEaglerLoginConnection conn = event.getLoginConnection();
		final String addr = String.valueOf(conn.getRealAddress());
		if (event.getAuthType() != EnumAuthType.EAGLER_SHA256 || response == null || response.length != 32 || salting == null || salting.length != 64) {
			event.setLoginDenied("§cThis Eaglercraft client can't sign in to Panes. Join from Mist in Panes instead.");
			return;
		}
		event.registerIntent(this);
		pool.submit(() -> {
			try {
				String r = post("{\"mode\":\"verify\",\"name\":" + json(name) + ",\"salting\":\"" + toHex(salting) + "\",\"response\":\"" + toHex(response) + "\",\"ip\":" + json(addr) + "}");
				if (r == null) { event.setLoginDenied("§cCouldn't reach Panes to check your password. Try again in a minute."); return; }
				if (!bool(r, "ok")) { event.setLoginDenied("§c" + strField(r, "message")); getLogger().info("Password sign-in refused for " + name + ": " + strField(r, "reason")); return; }
				String mine = Tickets.minecraftName(strField(r, "name"));
				event.setProfileUsername(mine);
				event.setProfileUUID(UUID.nameUUIDFromBytes(("OfflinePlayer:" + mine).getBytes(StandardCharsets.UTF_8)));
				if (signedInAs != null) { try { conn.set(signedInAs, mine); } catch (Throwable t) { /* backup below */ } }
				recent.put(addr + "|" + mine.toLowerCase(), new Object[] { mine, System.currentTimeMillis() + 120000L });
				event.setLoginAllowed();
				getLogger().info("Password sign-in for " + mine + " from the game");
			} catch (Throwable t) {
				event.setLoginDenied("§cCouldn't check your password. Try again in a minute.");
				getLogger().warning("Password sign-in for " + name + " failed: " + t);
			} finally {
				event.completeIntent(this);
			}
		});
	}

	/* ---------- 3. Every login: a valid ticket for this name, or a password sign-in for this name ---------- */
	@EventHandler
	public void onLogin(EaglercraftLoginEvent event) {
		IEaglerLoginConnection conn = event.getLoginConnection();
		String asked = event.getProfileUsername();
		String ticket = ticketOf(conn);
		String name = Tickets.verify(ticket, secret, now());
		if (name != null) {
			String mine = Tickets.minecraftName(name);
			if (asked == null || !mine.equalsIgnoreCase(asked)) {
				event.setKickMessage("§cYou can only play as your Panes name, " + mine + ".\n§7Relaunch Eaglercraft from Panes and it will use your name.");
				getLogger().info("Refused " + asked + ": signed in to Panes as " + name);
			}
			return;
		}
		String byPassword = null;
		if (signedInAs != null) { try { byPassword = conn.get(signedInAs); } catch (Throwable t) { /* backup below */ } }
		if (byPassword == null && asked != null) {
			Object[] r = recent.remove(conn.getRealAddress() + "|" + asked.toLowerCase());
			if (r != null && (Long) r[1] > System.currentTimeMillis()) byPassword = (String) r[0];
		}
		if (byPassword != null && asked != null && byPassword.equalsIgnoreCase(asked)) return;
		if (ticket != null && !ticket.isEmpty()) {
			event.setKickMessage("§cYour Panes sign-in for Minecraft has expired or doesn't match this server.\n§7Relaunch Eaglercraft 1.8.8 from Mist.");
			getLogger().info("Refused " + asked + ": Panes ticket didn't check out" + (secret == null ? " (no secret loaded)" : ""));
		} else {
			event.setKickMessage("§cSign in with your Panes account to play here.\n§7Join from Mist in Panes, or use an Eaglercraft client that asks for a password.");
			getLogger().info("Refused " + asked + ": no Panes ticket or password sign-in");
		}
	}

	/* ---------- helpers ---------- */
	private static long now() { return System.currentTimeMillis() / 1000L; }
	private static final java.security.SecureRandom RNG = new java.security.SecureRandom();
	private static byte[] hex(String h) { byte[] b = new byte[h.length() / 2]; for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(h.substring(i * 2, i * 2 + 2), 16); return b; }
	private static String toHex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x & 255)); return s.toString(); }
	private static String str(byte[] b) { return b == null ? "" : new String(b, StandardCharsets.UTF_8); }

	private static String ticketOf(IEaglerConnection conn) {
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

	/** POST to the Panes server's /api/mc/password; the response body, or null if Panes couldn't be reached. */
	private String post(String body) {
		HttpURLConnection c = null;
		try {
			c = (HttpURLConnection) new URL(panesUrl + "/api/mc/password").openConnection();
			c.setConnectTimeout(4000); c.setReadTimeout(15000);
			c.setRequestMethod("POST"); c.setDoOutput(true);
			c.setRequestProperty("Content-Type", "application/json");
			c.setRequestProperty("X-MC-Secret", secret == null ? "" : new String(secret, StandardCharsets.UTF_8));
			try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
			int code = c.getResponseCode();
			if (code != 200) { getLogger().warning("Panes answered " + code + " to a password check (is the ticket secret the same?)"); return null; }
			try (InputStream in = c.getInputStream()) {
				ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[4096]; int n;
				while ((n = in.read(buf)) > 0) { b.write(buf, 0, n); if (b.size() > 65536) break; }
				return new String(b.toByteArray(), StandardCharsets.UTF_8);
			}
		} catch (Exception e) {
			getLogger().warning("Couldn't reach Panes at " + panesUrl + ": " + e);
			return null;
		} finally { if (c != null) c.disconnect(); }
	}

	static String json(String s) {
		StringBuilder b = new StringBuilder("\"");
		for (char ch : s.toCharArray()) {
			if (ch == '"' || ch == '\\') b.append('\\').append(ch);
			else if (ch < 0x20) b.append(String.format("\\u%04x", (int) ch));
			else b.append(ch);
		}
		return b.append('"').toString();
	}
	static boolean bool(String j, String key) { return j.matches("(?s).*\"" + key + "\"\\s*:\\s*true.*"); }
	static String strField(String j, String key) {
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"" + key + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(j);
		if (!m.find()) return "";
		String s = m.group(1); StringBuilder b = new StringBuilder();
		for (int i = 0; i < s.length(); i++) {
			char ch = s.charAt(i);
			if (ch != '\\' || i + 1 >= s.length()) { b.append(ch); continue; }
			char n = s.charAt(++i);
			if (n == 'n') b.append('\n'); else if (n == 't') b.append('\t');
			else if (n == 'u' && i + 4 < s.length()) { b.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16)); i += 4; }
			else b.append(n);
		}
		return b.toString();
	}
}
