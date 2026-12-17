package panes.sb;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Everything SkyBlock remembers about a player (inventory and ender chest are kept by Minecraft itself). */
public final class Profile {
    public static final class PetData { public String id; public double xp; public boolean active; public PetData() {} public PetData(String id, double xp) { this.id = id; this.xp = xp; } }
    public static final class Buff { public String name; public Map<String, Double> stats = new HashMap<>(); public long until; }

    public transient UUID uuid;
    public String name;
    public double purse, bank;
    public long bankInterestAt;
    public Map<String, Double> skills = new HashMap<>();
    public Map<String, Long> coll = new HashMap<>();
    public Map<String, Integer> questProgress = new HashMap<>();
    public Set<String> questsActive = new LinkedHashSet<>(), questsDone = new HashSet<>();
    public int island = -1;
    public List<PetData> pets = new ArrayList<>();
    public Map<String, Double> slayerXp = new HashMap<>();
    public String slayerQuest;              // e.g. "ZOMBIE:2"
    public double slayerProgress;
    public boolean slayerBossUp;
    public double cataXp;
    public Map<String, Double> classXp = new HashMap<>();
    public String dClass = "BERSERK";
    public Set<String> souls = new HashSet<>();
    public int soulsExchanged;
    public Map<String, Buff> buffs = new LinkedHashMap<>();
    public Map<String, Long> kills = new HashMap<>();
    public List<String> claimItems = new ArrayList<>();   // serialized items waiting at the Auction House / Bazaar
    public double claimCoins;
    public long firstJoin, lastSeen;
    public boolean visitors = true;
    public int dailyDay = -1;
    public List<String> dailies = new ArrayList<>();
    public Set<String> recipesSeen = new HashSet<>();
    public Map<String, Integer> floorsDone = new HashMap<>();
    public boolean menuItem = true;

    public double skillXp(String s) { Double v = skills.get(s); return v == null ? 0 : v; }
    public int skill(String s) { return Skills.level(skillXp(s)); }
    public long coll(String id) { Long v = coll.get(id); return v == null ? 0 : v; }
    public double slayer(String type) { Double v = slayerXp.get(type); return v == null ? 0 : v; }
    public int slayerLevel(String type) { return Skills.slayerLevel(slayer(type)); }
    public int cata() { return Skills.cataLevel(cataXp); }
    public PetData activePet() { for (PetData p : pets) if (p.active) return p; return null; }
}
