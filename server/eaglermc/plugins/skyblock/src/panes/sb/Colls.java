package panes.sb;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Collections: how many of a resource a player has ever collected. Each tier unlocks recipes. */
public final class Colls {
    private Colls() {}

    public static final class C {
        public final String id, name, cat;
        public final long[] tiers;
        public final List<String> unlocks = new ArrayList<>();   // filled by recipe registration, per tier: "tier|itemId"
        C(String id, String name, String cat, long[] tiers) { this.id = id; this.name = name; this.cat = cat; this.tiers = tiers; }
        public int tier(long n) { int t = 0; for (long v : tiers) if (n >= v) t++; return t; }
    }

    public static final Map<String, C> ALL = new LinkedHashMap<>();
    public static final String[] CATS = {"FARMING", "MINING", "COMBAT", "FORAGING", "FISHING"};
    private static final long[] BASE = {50, 100, 250, 500, 1000, 2500, 5000, 10000, 25000, 50000, 100000};

    static C add(String id, String name, String cat, long price) {
        double scale = price <= 1 ? 2 : price >= 9 ? 0.4 : price >= 5 ? 0.6 : 1;
        long[] t = new long[BASE.length];
        for (int i = 0; i < t.length; i++) t[i] = Math.max(10, Math.round(BASE[i] * scale / 10.0) * 10);
        C c = new C(id, name, cat, t);
        ALL.put(id, c);
        return c;
    }

    /** "COLL:WHEAT#3" (collection id, then the tier after #) -> noted as an unlock of that tier. */
    public static void noteUnlock(String unlock, String result) {
        if (unlock == null || !unlock.startsWith("COLL:")) return;
        int h = unlock.lastIndexOf('#');
        C c = ALL.get(unlock.substring(5, h));
        if (c != null && !c.unlocks.contains(unlock.substring(h + 1) + "|" + result)) c.unlocks.add(unlock.substring(h + 1) + "|" + result);
    }
}
