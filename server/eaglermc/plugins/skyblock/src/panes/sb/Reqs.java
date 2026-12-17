package panes.sb;

/** Requirements on items and recipes: "COMBAT:12", "SLAYER_ZOMBIE:3", "CATACOMBS:5", "COLL:WHEAT#4". */
public final class Reqs {
    private Reqs() {}

    public static String slayerName(String type) {
        switch (type) { case "ZOMBIE": return "Revenant"; case "SPIDER": return "Tarantula"; case "WOLF": return "Sven"; case "ENDER": return "Voidgloom"; default: return U.title(type); }
    }

    public static String label(String req) {
        if (req == null) return "";
        if (req.startsWith("COLL:")) {
            int h = req.lastIndexOf('#');
            Colls.C c = Colls.ALL.get(req.substring(5, h));
            return (c == null ? req.substring(5, h) : c.name) + " Collection " + U.roman(Integer.parseInt(req.substring(h + 1)));
        }
        String[] p = req.split(":");
        int lvl = Integer.parseInt(p[1]);
        if (p[0].startsWith("SLAYER_")) return slayerName(p[0].substring(7)) + " Slayer " + lvl;
        if (p[0].equals("CATACOMBS")) return "Catacombs Level " + lvl;
        return U.title(p[0]) + " Skill " + lvl;
    }

    public static boolean ok(Profile pr, String req) {
        if (req == null) return true;
        if (req.startsWith("COLL:")) {
            int h = req.lastIndexOf('#');
            String id = req.substring(5, h);
            Colls.C c = Colls.ALL.get(id);
            return c != null && c.tier(pr.coll(id)) >= Integer.parseInt(req.substring(h + 1));
        }
        String[] p = req.split(":");
        int lvl = Integer.parseInt(p[1]);
        if (p[0].startsWith("SLAYER_")) return pr.slayerLevel(p[0].substring(7)) >= lvl;
        if (p[0].equals("CATACOMBS")) return pr.cata() >= lvl;
        return pr.skill(p[0]) >= lvl;
    }
}
