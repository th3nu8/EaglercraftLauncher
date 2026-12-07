package panes.mcauth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Checks Panes Minecraft tickets made by the Panes server's /api/mc/ticket. */
public final class Tickets {
	private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{3,20}");
	private Tickets() {}

	/** The Panes name in a valid, unexpired ticket, or null. */
	public static String verify(String ticket, byte[] secret, long nowSeconds) {
		if (ticket == null || secret == null || ticket.length() > 200) return null;
		String[] p = ticket.split("\\.");
		if (p.length != 3 || !NAME.matcher(p[0]).matches() || !p[1].matches("[0-9]{1,12}")) return null;
		if (Long.parseLong(p[1]) < nowSeconds) return null;
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret, "HmacSHA256"));
			byte[] want = Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal((p[0] + "." + p[1]).getBytes(StandardCharsets.UTF_8))).getBytes(StandardCharsets.US_ASCII);
			return MessageDigest.isEqual(want, p[2].getBytes(StandardCharsets.US_ASCII)) ? p[0] : null;
		} catch (Exception e) { return null; }
	}

	/** Minecraft names are at most 16 characters; Panes names up to 20 (the client cuts them the same way). */
	public static String minecraftName(String panesName) { return panesName.length() > 16 ? panesName.substring(0, 16) : panesName; }
}
