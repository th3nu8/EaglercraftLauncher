package panes.sb;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** SkyBlock crafting recipes: a 3x3 grid where each slot can need more than one item (e.g. 32 Enchanted Iron). */
public final class Recipes {
    private Recipes() {}

    public static final class Recipe {
        public final String result; public final int count; public final String unlock;
        public final String[] ids = new String[9]; public final int[] amt = new int[9];
        String key;
        Recipe(String result, int count, String unlock) { this.result = result; this.count = count; this.unlock = unlock; }
        /** Total of each ingredient. */
        public Map<String, Integer> totals() {
            Map<String, Integer> m = new LinkedHashMap<>();
            for (int i = 0; i < 9; i++) if (ids[i] != null) m.merge(ids[i], amt[i], Integer::sum);
            return m;
        }
    }

    public static final List<Recipe> ALL = new ArrayList<>();
    private static final Map<String, List<Recipe>> BY_KEY = new HashMap<>();
    public static final Map<String, List<Recipe>> BY_RESULT = new HashMap<>();

    /**
     * rows: up to 3 strings of 3 characters; map: char, id, amount, char, id, amount...
     * unlock: null (always), "COLL:ID#TIER", or a requirement like "SLAYER_ZOMBIE:3".
     */
    public static Recipe shaped(String result, int count, String unlock, String[] rows, Object... map) {
        Recipe r = new Recipe(result, count, unlock);
        Map<Character, Object[]> m = new HashMap<>();
        for (int i = 0; i < map.length; i += 3) m.put((Character) map[i], new Object[]{map[i + 1], map[i + 2]});
        for (int y = 0; y < rows.length; y++)
            for (int x = 0; x < 3 && x < rows[y].length(); x++) {
                Object[] e = m.get(rows[y].charAt(x));
                if (e == null) continue;
                r.ids[y * 3 + x] = (String) e[0];
                r.amt[y * 3 + x] = Math.max(1, Math.min(64, (Integer) e[1]));
            }
        r.key = key(r.ids);
        ALL.add(r);
        BY_KEY.computeIfAbsent(r.key, k -> new ArrayList<>()).add(r);
        BY_RESULT.computeIfAbsent(result, k -> new ArrayList<>()).add(r);
        return r;
    }

    static String key(String[] ids) {
        TreeMap<String, Integer> t = new TreeMap<>();
        for (String s : ids) if (s != null) t.merge(s, 1, Integer::sum);
        return t.toString();
    }

    /** Trim a 3x3 grid to its used rows/columns, top-left aligned. */
    static int[] trim(String[] g) {
        int minX = 3, minY = 3, maxX = -1, maxY = -1;
        for (int i = 0; i < 9; i++) if (g[i] != null) { int x = i % 3, y = i / 3; minX = Math.min(minX, x); minY = Math.min(minY, y); maxX = Math.max(maxX, x); maxY = Math.max(maxY, y); }
        return new int[]{minX, minY, maxX, maxY};
    }

    /** Find the recipe the grid makes (ids and amounts of the 9 slots), or null. */
    public static Recipe match(String[] ids, int[] amts) {
        List<Recipe> l = BY_KEY.get(key(ids));
        if (l == null) return null;
        int[] b = trim(ids);
        for (Recipe r : l) {
            int[] rb = trim(r.ids);
            if (rb[2] - rb[0] != b[2] - b[0] || rb[3] - rb[1] != b[3] - b[1]) continue;
            boolean ok = true;
            for (int y = 0; y <= b[3] - b[1] && ok; y++)
                for (int x = 0; x <= b[2] - b[0] && ok; x++) {
                    int gi = (b[1] + y) * 3 + b[0] + x, ri = (rb[1] + y) * 3 + rb[0] + x;
                    String a = ids[gi], c = r.ids[ri];
                    if (a == null ? c != null : !a.equals(c)) ok = false;
                    else if (a != null && amts[gi] < r.amt[ri]) ok = false;
                }
            if (ok) return r;
        }
        return null;
    }

    /** Where the grid's slots line up with the recipe's (grid index -> recipe index). */
    public static int[] align(Recipe r, String[] ids) {
        int[] b = trim(ids), rb = trim(r.ids), out = new int[9];
        Arrays.fill(out, -1);
        for (int y = 0; y <= b[3] - b[1]; y++)
            for (int x = 0; x <= b[2] - b[0]; x++) out[(b[1] + y) * 3 + b[0] + x] = (rb[1] + y) * 3 + rb[0] + x;
        return out;
    }
}
